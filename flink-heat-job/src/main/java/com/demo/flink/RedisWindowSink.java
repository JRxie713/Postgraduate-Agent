package com.demo.flink;

import org.apache.flink.configuration.Configuration;
import org.apache.flink.streaming.api.functions.sink.RichSinkFunction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import redis.clients.jedis.Jedis;

import java.util.HashMap;
import java.util.Map;

/**
 * Redis 写入：一个窗口一条 Hash + 一个全局心跳
 *
 * <p>键设计刻意和 Spring 微批的 school:analytics:* 分开，前缀统一是 flink:heat:*，
 * 好处是两条链路的结果可以并存对比，也不会互相覆盖。</p>
 *
 * <pre>
 * flink:heat:window:{yyyy-MM-dd HH:mm:ss}   Hash：_total/_events/_schools + s:院校 / c:院校
 * flink:heat:window:index                    ZSet：score=窗口结束时间戳，member=窗口 key
 * flink:heat:processed                       String：累计处理事件数
 * flink:heat:hb                              String：心跳 epochMillis|processed|windows，90 秒过期
 * </pre>
 *
 * <p>心跳是前端「运行链路」页面判断 Flink 是否在跑的唯一依据：
 * 作业停了以后键自然过期，页面显示「未运行」，不需要后端去探活。</p>
 */
public class RedisWindowSink extends RichSinkFunction<HeatWindowJob.WindowResult> {

    private static final long serialVersionUID = 1L;

    private static final Logger LOG = LoggerFactory.getLogger(RedisWindowSink.class);

    private static final String WINDOW_PREFIX = "flink:heat:window:";
    private static final String WINDOW_INDEX = "flink:heat:window:index";
    private static final String PROCESSED_KEY = "flink:heat:processed";
    private static final String HEARTBEAT_KEY = "flink:heat:hb";

    /** 窗口明细保留 30 分钟，够前端翻最近几批，又不至于把 Redis 撑大 */
    private static final int WINDOW_TTL_SECONDS = 1800;

    private final String host;
    private final int port;

    private transient Jedis jedis;
    private transient long processedTotal;
    private transient long windowCount;

    /** 心跳线程：哪怕一直没有事件，也能让前端看到「作业活着」 */
    private transient Thread heartbeatThread;
    private transient volatile boolean running;

    public RedisWindowSink(String host, int port) {
        this.host = host;
        this.port = port;
    }

    @Override
    public void open(Configuration parameters) {
        connect();
        String restored = jedis.get(PROCESSED_KEY);
        processedTotal = restored == null ? 0L : Long.parseLong(restored);
        startHeartbeat();
    }

    /**
     * 独立心跳：每 5 秒续期一次 flink:heat:hb
     *
     * <p>用单独的 Jedis 连接，因为 Jedis 实例不是线程安全的，不能和主线程共用。
     * 线程设为 daemon，作业取消时随 JVM 一起退出。</p>
     */
    private void startHeartbeat() {
        running = true;
        heartbeatThread = new Thread(() -> {
            Jedis beat = new Jedis(host, port, 3000);
            while (running) {
                try {
                    if (!beat.isConnected()) {
                        beat.connect();
                    }
                    beat.setex(HEARTBEAT_KEY, 90,
                            System.currentTimeMillis() + "|" + processedTotal + "|" + windowCount);
                } catch (Exception e) {
                    LOG.warn("心跳写入失败：{}", e.getMessage());
                }
                try {
                    Thread.sleep(5000L);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
            try {
                beat.close();
            } catch (Exception ignored) {
                // 退出时关闭失败可以忽略
            }
        }, "flink-heat-heartbeat");
        heartbeatThread.setDaemon(true);
        heartbeatThread.start();
    }

    private void connect() {
        jedis = new Jedis(host, port, 3000);
    }

    @Override
    public void invoke(HeatWindowJob.WindowResult value, Context context) {
        if (value == null || value.windowKey == null) {
            return;
        }
        try {
            writeWindow(value);
        } catch (Exception e) {
            LOG.warn("写 Redis 失败，重连后重试一次：{}", e.getMessage());
            // Redis 短暂不可用：重连再写一次，仍失败就丢这一批（旁路作业不影响主链路）
            try {
                close();
                connect();
                writeWindow(value);
            } catch (Exception retry) {
                LOG.error("窗口写入最终失败，丢弃窗口 {}：{}", value.windowKey, retry.getMessage());
            }
        }
        writeHeartbeat();
    }

    private void writeWindow(HeatWindowJob.WindowResult value) {
        String windowKey = WINDOW_PREFIX + value.windowKey;
        Map<String, String> hash = new HashMap<>();
        hash.put("_total", String.valueOf(value.totalScore));
        hash.put("_events", String.valueOf(value.eventCount));
        hash.put("_schools", String.valueOf(value.schoolCount));
        for (HeatWindowJob.SchoolScore item : value.schools) {
            hash.put("s:" + item.school, String.valueOf(item.score));
            hash.put("c:" + item.school, String.valueOf(item.events));
        }
        jedis.hset(windowKey, hash);
        jedis.expire(windowKey, WINDOW_TTL_SECONDS);

        // 索引的 score 用窗口结束时间，后端 reverseRange 就能拿到最近几个窗口
        long endMillis = Math.max(System.currentTimeMillis(), mapWindowToMillis(value.windowKey));
        jedis.zadd(WINDOW_INDEX, endMillis, value.windowKey);
        jedis.zremrangeByRank(WINDOW_INDEX, 0, -21);

        processedTotal += value.eventCount;
        windowCount++;
        jedis.set(PROCESSED_KEY, String.valueOf(processedTotal));

        LOG.info("Flink 窗口刷出：窗口 {}，院校 {} 所，事件 {} 条，总分 {}，累计 {} 条",
                value.windowKey, value.schoolCount, value.eventCount, value.totalScore, processedTotal);
    }

    private void writeHeartbeat() {
        String beat = System.currentTimeMillis() + "|" + processedTotal + "|" + windowCount;
        jedis.setex(HEARTBEAT_KEY, 90, beat);
    }

    private long mapWindowToMillis(String windowKey) {
        try {
            java.time.LocalDateTime time = java.time.LocalDateTime.parse(
                    windowKey.replace(' ', 'T'),
                    java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss"));
            return time.atZone(java.time.ZoneId.of("Asia/Shanghai")).toInstant().toEpochMilli();
        } catch (Exception e) {
            return System.currentTimeMillis();
        }
    }

    @Override
    public void close() {
        running = false;
        if (heartbeatThread != null) {
            heartbeatThread.interrupt();
            heartbeatThread = null;
        }
        if (jedis != null) {
            try {
                jedis.close();
            } catch (Exception ignored) {
                // 关闭失败不影响作业退出
            }
            jedis = null;
        }
    }
}
