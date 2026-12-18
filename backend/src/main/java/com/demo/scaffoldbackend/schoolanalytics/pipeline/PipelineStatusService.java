package com.demo.scaffoldbackend.schoolanalytics.pipeline;

import com.demo.scaffoldbackend.schoolanalytics.kafka.ConsumerLagMonitor;
import com.demo.scaffoldbackend.schoolanalytics.kafka.SchoolBehaviorProducer;
import com.demo.scaffoldbackend.schoolanalytics.service.HeatAggregatorService;
import com.demo.scaffoldbackend.schoolanalytics.service.SchoolDlqService;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 链路状态汇总：把两条计算引擎（Spring 5 秒微批、Flink 窗口作业）的运行态读成一份 JSON
 *
 * <p>关键设计：后端不直接调用 Flink 的 REST API，只读 Flink 作业主动写进 Redis 的心跳。
 * 这样 Flink 跑在 Docker、跑在 WSL、甚至跑在另一台机器上，后端都不用改地址，
 * 作业停了心跳自然过期，页面显示「未运行」，不会出现连接超时拖慢页面。</p>
 */
@Service
public class PipelineStatusService {

    /** Flink 作业写的心跳键，值是 epochMillis|processed|windowCount */
    private static final String HEARTBEAT_KEY = "flink:heat:hb";

    /** Flink 已处理事件计数 */
    private static final String PROCESSED_KEY = "flink:heat:processed";

    /** Flink 每个窗口写一个 Hash：flink:heat:window:{yyyy-MM-dd HH:mm:ss} */
    private static final String WINDOW_PREFIX = "flink:heat:window:";

    /** 窗口索引 ZSet，score 是窗口结束时间戳，供倒序取最近几个窗口 */
    private static final String WINDOW_INDEX = "flink:heat:window:index";

    /** 心跳超过这个时间没更新，就认为 Flink 作业已停 */
    private static final long HEARTBEAT_TTL_MS = 60_000L;

    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.of("Asia/Shanghai"));

    private final StringRedisTemplate redis;
    private final HeatAggregatorService aggregatorService;
    private final ConsumerLagMonitor lagMonitor;
    private final SchoolDlqService dlqService;

    public PipelineStatusService(StringRedisTemplate redis,
                                 HeatAggregatorService aggregatorService,
                                 ConsumerLagMonitor lagMonitor,
                                 SchoolDlqService dlqService) {
        this.redis = redis;
        this.aggregatorService = aggregatorService;
        this.lagMonitor = lagMonitor;
        this.dlqService = dlqService;
    }

    /** 整条链路的状态：Kafka → 两条引擎 → 缓冲 */
    public Map<String, Object> status() {
        Map<String, Object> data = new LinkedHashMap<>();

        Map<String, Object> kafka = new LinkedHashMap<>();
        kafka.put("topic", "school-behavior-events");
        kafka.put("dlqTopic", SchoolBehaviorProducer.DLQ_TOPIC);
        kafka.put("partitions", 3);
        kafka.put("springGroup", "school-analytics-stream");
        kafka.put("flinkGroup", "school-analytics-flink");
        kafka.put("consumerLag", lagMonitor.totalLag());
        kafka.put("lagPartitions", lagMonitor.lagPartitions());
        kafka.put("lagCheckedAt", format(lagMonitor.lastCheckAt()));
        kafka.put("dlqCount", dlqService.count());
        data.put("kafka", kafka);

        // 引擎一：Spring 自己的 5 秒微批（原有链路，保持不变）
        Map<String, Object> spring = new LinkedHashMap<>();
        spring.put("name", "Spring 5s 微批");
        spring.put("online", true);
        spring.put("consumedTotal", aggregatorService.consumedTotal());
        spring.put("lastFlushAt", format(aggregatorService.lastFlushAt()));
        spring.put("lastFlushSchools", aggregatorService.lastFlushSchools());
        spring.put("lastFlushEvents", aggregatorService.lastFlushEvents());
        data.put("spring", spring);

        // 引擎二：Flink 旁路作业（读它写进 Redis 的心跳）
        Map<String, Object> flink = new LinkedHashMap<>();
        flink.put("name", "Flink 5s 窗口");
        String heartbeat = safeGet(HEARTBEAT_KEY);
        long now = System.currentTimeMillis();
        if (heartbeat == null || heartbeat.isBlank()) {
            flink.put("online", false);
            flink.put("processed", 0);
            flink.put("windows", 0);
            flink.put("lastHeartbeat", "");
        } else {
            String[] parts = heartbeat.split("\\|");
            long beatAt = parseLong(parts, 0);
            flink.put("online", now - beatAt <= HEARTBEAT_TTL_MS);
            flink.put("processed", parseLong(parts, 1));
            flink.put("windows", parseLong(parts, 2));
            flink.put("lastHeartbeat", format(beatAt));
        }
        flink.put("processedKey", safeGet(PROCESSED_KEY) == null ? "0" : safeGet(PROCESSED_KEY));
        data.put("flink", flink);

        // 日志缓冲：让前端知道「有东西可看」还是「还没产生」
        Map<String, Object> logs = new LinkedHashMap<>();
        logs.put("buffered", PipelineLogBuffer.size());
        data.put("logs", logs);

        data.put("serverTime", format(now));
        return data;
    }

    /** 最近 N 个 Flink 窗口的结果，用于和微批结果对照 */
    public List<Map<String, Object>> recentWindows(int limit) {
        List<Map<String, Object>> result = new ArrayList<>();
        int size = Math.max(1, Math.min(limit, 20));
        Set<String> keys = redis.opsForZSet().reverseRange(WINDOW_INDEX, 0, size - 1);
        if (keys == null || keys.isEmpty()) {
            return result;
        }
        for (String key : keys) {
            Map<Object, Object> hash = redis.opsForHash().entries(WINDOW_PREFIX + key);
            if (hash == null || hash.isEmpty()) {
                // 窗口 Hash 的 TTL（30 分钟）比索引 ZSet 短，过期后索引里会留下取不到数据的脏成员，
                // 表现为「索引有 5 条、页面却空着」。读到缺失就顺手摘掉，下次不再占位。
                evictStaleWindow(key);
                continue;
            }
            Map<String, Object> window = new LinkedHashMap<>();
            window.put("window", key);
            window.put("totalScore", number(hash.get("_total")));
            window.put("events", number(hash.get("_events")));
            window.put("schools", number(hash.get("_schools")));

            List<Map<String, Object>> items = new ArrayList<>();
            for (Map.Entry<Object, Object> entry : hash.entrySet()) {
                String field = String.valueOf(entry.getKey());
                if (field.startsWith("_") || !field.startsWith("s:")) {
                    continue;
                }
                String school = field.substring(2);
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("school", school);
                item.put("score", number(entry.getValue()));
                item.put("events", number(hash.get("c:" + school)));
                items.add(item);
            }
            items.sort((a, b) -> Long.compare((Long) b.get("score"), (Long) a.get("score")));
            window.put("items", items.size() > 8 ? items.subList(0, 8) : items);
            result.add(window);
        }
        return result;
    }

    /** 最近日志，直接读环形缓冲 */
    public List<PipelineLogBuffer.Entry> logs(int limit, String eventType, String level) {
        return PipelineLogBuffer.recent(limit, eventType, level);
    }

    /** 摘掉索引里已经取不到数据的窗口成员，失败就算了，下次读到时再试 */
    private void evictStaleWindow(String key) {
        try {
            redis.opsForZSet().remove(WINDOW_INDEX, key);
        } catch (Exception e) {
            // 清理属于顺手动作，不能影响本次查询
        }
    }

    private String safeGet(String key) {
        try {
            return redis.opsForValue().get(key);
        } catch (Exception e) {
            // Redis 没起时页面也要能打开，只是显示为 0 / 未运行
            return null;
        }
    }

    private static long parseLong(String[] parts, int index) {
        if (parts.length <= index) {
            return 0L;
        }
        try {
            return Long.parseLong(parts[index].trim());
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    private static long number(Object value) {
        if (value == null) {
            return 0L;
        }
        try {
            return Long.parseLong(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    private static String format(long epochMillis) {
        if (epochMillis <= 0) {
            return "";
        }
        return TIME.format(Instant.ofEpochMilli(epochMillis));
    }

    /** 给前端展示「几点几分」用的本地时间，避免只给时间戳看不懂 */
    public static String localTime(long epochMillis) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMillis), ZoneId.of("Asia/Shanghai"))
                .format(DateTimeFormatter.ofPattern("HH:mm:ss"));
    }
}
