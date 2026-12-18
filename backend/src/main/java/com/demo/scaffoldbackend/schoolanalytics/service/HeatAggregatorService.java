package com.demo.scaffoldbackend.schoolanalytics.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.demo.scaffoldbackend.mapper.SchoolBehaviorEventMapper;
import com.demo.scaffoldbackend.mapper.SchoolHeatStatMapper;
import com.demo.scaffoldbackend.schoolanalytics.entity.SchoolBehaviorEventRecord;
import com.demo.scaffoldbackend.schoolanalytics.entity.SchoolHeatStat;
import com.demo.scaffoldbackend.schoolanalytics.kafka.SchoolBehaviorEvent;
import com.demo.scaffoldbackend.schoolanalytics.kafka.SchoolBehaviorProducer;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 热度流式聚合器（第 5 组核心）
 *
 * <p>数据流：前端埋点 → 结构化日志 → Kafka(school-behavior-events)
 * → 本类接收 → 内存窗口（5 秒微批）→ Redis 实时看板 + MySQL 小时统计。</p>
 *
 * <p>为什么用微批而不是逐条写库：埋点是高频写、弱一致场景，逐条写 Redis/MySQL
 * 会把 IO 放大数倍；把 5 秒内同一院校的事件先在内存里合并，再一次写出去，
 * 既降低写放大，也让「同一院校 + 同一小时」的统计天然具备幂等条件。</p>
 *
 * <p>并发与可靠性约定：消费线程与刷出线程通过 windowLock 原子交换窗口，
 * 不会出现「窗口已被摘走、旧对象还在被 add」的丢计数；MySQL 写入放在事务里，
 * 失败时把整批窗口放回内存并在下一个 5 秒重试，Kafka 位点只在事务提交后 ack。
 * 事件表以 event_id 唯一索引做幂等：Kafka 位点提交失败导致重放时，重复事件只跳过
 * 统计、不重复累加；Redis 与用户画像属于可重建缓存，崩溃可能丢失尚未刷出的增量。</p>
 */
@Service
public class HeatAggregatorService {

    private static final Logger log = LoggerFactory.getLogger(HeatAggregatorService.class);

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("yyyy-MM-dd-HH");
    private static final DateTimeFormatter MINUTE = DateTimeFormatter.ofPattern("HH:mm");
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    /** 单条事件落库失败的最大重试次数，超过后转入死信主题并提交位点，避免坏消息无限阻塞窗口 */
    private static final int MAX_RETRY = 3;

    private final StringRedisTemplate redis;
    private final SchoolHeatStatMapper heatStatMapper;
    private final SchoolBehaviorEventMapper behaviorMapper;
    private final ObjectMapper objectMapper;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final TransactionTemplate transactionTemplate;

    /** 保护窗口与事件缓冲区，消费线程累加、刷出线程交换都必须持锁 */
    private final Object windowLock = new Object();

    /** 防止定时刷出与 @PreDestroy 同时执行 */
    private final ReentrantLock flushLock = new ReentrantLock();

    private volatile boolean shuttingDown = false;

    /** key = 院校 + "|" + 事件小时，保证 23:59 的事件不会被算进次日 */
    private Map<String, Counters> schoolWindow = new LinkedHashMap<>();

    /** 用户 -> 画像增量（Redis Hash 与院校兴趣 ZSet） */
    private Map<Integer, UserWindow> userWindow = new LinkedHashMap<>();

    /** 待落库的原始事件（带 Kafka ack），和窗口一起批量刷出 */
    private List<PendingEvent> eventBuffer = new ArrayList<>();

    /** 已消费事件总数，供健康检查与演示观察 */
    private final AtomicLong consumedTotal = new AtomicLong();

    /** 最近一次成功刷出的时间戳（毫秒），0 表示还没刷出过；供「运行链路」页面做双引擎对比 */
    private volatile long lastFlushAt = 0L;

    /** 最近一次刷出的院校数 */
    private volatile int lastFlushSchools = 0;

    /** 最近一次刷出的事件条数 */
    private volatile int lastFlushEvents = 0;

    public HeatAggregatorService(StringRedisTemplate redis,
                                 SchoolHeatStatMapper heatStatMapper,
                                 SchoolBehaviorEventMapper behaviorMapper,
                                 ObjectMapper objectMapper,
                                 KafkaTemplate<String, String> kafkaTemplate,
                                 PlatformTransactionManager transactionManager) {
        this.redis = redis;
        this.heatStatMapper = heatStatMapper;
        this.behaviorMapper = behaviorMapper;
        this.objectMapper = objectMapper;
        this.kafkaTemplate = kafkaTemplate;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    /** Kafka 消费线程调用：只做内存累加，不产生 IO；ack 延迟到落库成功 */
    public void accumulate(SchoolBehaviorEvent event, String payload, Acknowledgment acknowledgment) {
        if (event == null || event.getEventType() == null) {
            if (acknowledgment != null) {
                acknowledgment.acknowledge();
            }
            return;
        }
        int weight = event.getWeight() == null ? 1 : event.getWeight();
        String school = event.getSchoolName();
        LocalDateTime eventTime = toLocalDateTime(event.getEventTime());

        synchronized (windowLock) {
            if (school != null && !school.isBlank()) {
                String bucketKey = school + "|" + eventTime.format(HOUR);
                Counters counters = schoolWindow.computeIfAbsent(bucketKey, k -> new Counters());
                counters.school = school;
                counters.eventTime = eventTime;
                counters.add(event.getEventType(), weight,
                        event.getDurationMs() == null ? 0 : event.getDurationMs());
                if (event.getRegion() != null && !event.getRegion().isBlank()) {
                    counters.region = event.getRegion();
                }
            }
            if (event.getUserId() != null) {
                UserWindow window = userWindow.computeIfAbsent(event.getUserId(), k -> new UserWindow());
                window.add(event, weight);
            }
            eventBuffer.add(new PendingEvent(event, payload, acknowledgment));
        }
        consumedTotal.incrementAndGet();
    }

    /** 每 5 秒把窗口刷入 Redis 与 MySQL；单机演示足够，多实例部署时应改为分区消费 */
    @Scheduled(initialDelay = 5000, fixedDelay = 5000)
    public void flush() {
        if (shuttingDown) {
            return;
        }
        if (!flushLock.tryLock()) {
            return;
        }
        try {
            flushInternal();
        } finally {
            flushLock.unlock();
        }
    }

    /** 应用关闭前尽量把窗口落盘，等正在执行的刷出结束后再刷一次 */
    @PreDestroy
    public void flushOnShutdown() {
        shuttingDown = true;
        flushLock.lock();
        try {
            flushInternal();
        } finally {
            flushLock.unlock();
        }
    }

    /** 已消费事件数，供接口展示链路是否在流动 */
    public long consumedTotal() {
        return consumedTotal.get();
    }

    /** 最近一次成功刷出的时间戳（毫秒），0 表示还没刷出过 */
    public long lastFlushAt() {
        return lastFlushAt;
    }

    /** 最近一次刷出的院校数 */
    public int lastFlushSchools() {
        return lastFlushSchools;
    }

    /** 最近一次刷出的事件条数 */
    public int lastFlushEvents() {
        return lastFlushEvents;
    }

    private void flushInternal() {
        Batch batch = drain();
        if (batch.isEmpty()) {
            return;
        }

        // 1) MySQL 事务：事件明细 + 小时统计，要么全成功，要么全回滚
        try {
            transactionTemplate.executeWithoutResult(status -> {
                List<PendingEvent> duplicates = persistEvents(batch.events);
                // Kafka 重放时，event_id 已存在：把重复事件从聚合窗口扣掉，避免热度翻倍
                subtractDuplicates(batch.schools, batch.users, duplicates);
                writeDatabase(batch.schools);
            });
        } catch (Exception e) {
            // 失败：未超限的事件放回内存下一个 5 秒重试；重试超过上限的坏消息转死信并提交位点，
            // 避免一条坏消息反复失败、阻塞整个窗口和后续事件的位点提交。
            List<PendingEvent> dead = splitToDlq(batch, e);
            if (!batch.events.isEmpty()) {
                requeue(batch);
            }
            log.error("热度窗口落库失败：转死信 {} 条，回内存重试 {} 条，院校 {} 所，原因={}",
                    dead.size(), batch.events.size(), batch.schools.size(), e.getMessage(), e);
            return;
        }

        // 2) 事务提交成功后再提交 Kafka 位点，Event 不会因为 5 秒窗口丢失
        acknowledge(batch.events);

        // 3) Redis 是实时看板缓存，失败不回滚 MySQL，只记录告警
        try {
            writeRedis(batch.schools);
        } catch (Exception e) {
            log.error("Redis 热度写入失败（MySQL 已落库，不回滚）：{}", e.getMessage(), e);
        }

        // 4) 用户画像只存在 Redis。位点此时已提交；进程崩溃会丢失尚未刷出的画像增量，
        //    但原始事件已落 MySQL，可按 school_behavior_event 重算，属于可接受缓存语义。
        try {
            writeUserProfile(batch.users);
        } catch (Exception e) {
            requeueUsers(batch.users);
            log.error("用户画像刷出失败，已放回内存等待重试（位点已提交，崩溃后需由事件表重算）：{}",
                    e.getMessage(), e);
        }

        // 5) 记录本次刷出指标，供「运行链路」页面和 Flink 作业做双引擎对比
        lastFlushAt = System.currentTimeMillis();
        lastFlushSchools = batch.schools.size();
        lastFlushEvents = batch.events.size();

        log.info("热度窗口已刷出：院校 {} 个窗口，事件 {} 条，累计消费 {} 条",
                batch.schools.size(), batch.events.size(), consumedTotal.get());
    }

    // ================= 窗口快照 =================

    /** 原子交换窗口：锁内只做 O(1) 换引用，消费线程马上可以继续累加新窗口 */
    private Batch drain() {
        synchronized (windowLock) {
            Batch batch = new Batch(schoolWindow, userWindow, eventBuffer);
            schoolWindow = new LinkedHashMap<>();
            userWindow = new LinkedHashMap<>();
            eventBuffer = new ArrayList<>();
            return batch;
        }
    }

    /** 落库失败时把整批窗口合并回当前窗口，等下一次刷出重试 */
    private void requeue(Batch batch) {
        synchronized (windowLock) {
            for (Map.Entry<String, Counters> entry : batch.schools.entrySet()) {
                Counters target = schoolWindow.computeIfAbsent(entry.getKey(), k -> new Counters());
                target.mergeFrom(entry.getValue());
            }
            for (Map.Entry<Integer, UserWindow> entry : batch.users.entrySet()) {
                UserWindow target = userWindow.computeIfAbsent(entry.getKey(), k -> new UserWindow());
                target.mergeFrom(entry.getValue());
            }
            eventBuffer.addAll(batch.events);
        }
    }

    private void requeueUsers(Map<Integer, UserWindow> users) {
        synchronized (windowLock) {
            for (Map.Entry<Integer, UserWindow> entry : users.entrySet()) {
                UserWindow target = userWindow.computeIfAbsent(entry.getKey(), k -> new UserWindow());
                target.mergeFrom(entry.getValue());
            }
        }
    }

    private void acknowledge(List<PendingEvent> events) {
        for (PendingEvent pending : events) {
            ackOne(pending);
        }
    }

    /** 单条位点提交；失败只告警，数据已落库，重启后由 event_id 幂等兜底 */
    private void ackOne(PendingEvent pending) {
        if (pending.acknowledgment == null) {
            return;
        }
        try {
            pending.acknowledgment.acknowledge();
        } catch (Exception e) {
            log.warn("Kafka 位点提交失败（数据已落库，重启后可能重复消费）：{}", e.getMessage());
        }
    }

    /**
     * 把重试达到上限的事件分流到死信主题。
     *
     * <p>超限事件先从本批聚合窗口扣除（口径与 Kafka 重放去重一致），再写死信、提交位点；
     * 其余事件保留在 batch.events 里随窗口一起回内存重试。</p>
     *
     * @return 转入死信的事件列表
     */
    private List<PendingEvent> splitToDlq(Batch batch, Exception cause) {
        List<PendingEvent> dead = new ArrayList<>();
        List<PendingEvent> retryable = new ArrayList<>();
        synchronized (windowLock) {
            for (PendingEvent pending : batch.events) {
                pending.retryCount++;
                if (pending.retryCount >= MAX_RETRY) {
                    dead.add(pending);
                } else {
                    retryable.add(pending);
                }
            }
        }
        if (!dead.isEmpty()) {
            subtractDuplicates(batch.schools, batch.users, dead);
            for (PendingEvent pending : dead) {
                sendToDlq(pending, cause);
                ackOne(pending);
            }
        }
        batch.events.clear();
        batch.events.addAll(retryable);
        return dead;
    }

    /** 把坏消息原始载荷、异常原因与重试次数写入死信主题，供事后排查与人工补偿 */
    private void sendToDlq(PendingEvent pending, Exception cause) {
        SchoolBehaviorEvent event = pending.event;
        try {
            Map<String, Object> dead = new LinkedHashMap<>();
            dead.put("eventId", event.getEventId());
            dead.put("userId", event.getUserId());
            dead.put("eventType", event.getEventType());
            dead.put("schoolName", event.getSchoolName());
            dead.put("payload", pending.payload);
            dead.put("error", cause == null || cause.getMessage() == null ? "unknown" : cause.getMessage());
            dead.put("retryCount", pending.retryCount);
            dead.put("failedAt", System.currentTimeMillis());
            String key = event.getSchoolName() == null || event.getSchoolName().isBlank()
                    ? "user-" + event.getUserId() : event.getSchoolName();
            kafkaTemplate.send(SchoolBehaviorProducer.DLQ_TOPIC, key,
                    objectMapper.writeValueAsString(dead));
            log.warn("事件已转入死信主题：eventId={}, type={}, school={}, retry={}",
                    event.getEventId(), event.getEventType(), event.getSchoolName(), pending.retryCount);
        } catch (Exception dlqEx) {
            // 死信也失败只能落日志：原消息位点已提交，继续阻塞会拖垮后续所有事件
            log.error("死信消息转发失败：eventId={}, 原因={}", event.getEventId(), dlqEx.getMessage());
        }
    }

    // ================= Redis 实时层 =================

    private void writeRedis(Map<String, Counters> snapshot) {
        for (Map.Entry<String, Counters> entry : snapshot.entrySet()) {
            Counters c = entry.getValue();
            // 整窗都是 Kafka 重放的重复事件时，扣减后为 0，不要制造空的趋势桶
            if (c.score == 0 && c.total() == 0) {
                continue;
            }
            String school = c.school == null ? entry.getKey() : c.school;
            LocalDateTime eventTime = c.eventTime == null ? LocalDateTime.now(ZONE) : c.eventTime;
            String date = eventTime.toLocalDate().format(DATE);
            String hourKey = eventTime.format(HOUR);
            String minute = eventTime.format(MINUTE);

            // 1) 今日热度榜（ZSet）
            String heatKey = "school:analytics:heat:" + date;
            redis.opsForZSet().incrementScore(heatKey, school, c.score);
            expireJittered(heatKey, 7 * 86400L);

            // 2) 小时明细（Hash），用于趋势与排行榜明细
            String statKey = "school:analytics:stat:" + hourKey;
            incrementHash(statKey, "VIEW", c.view);
            incrementHash(statKey, "SEARCH", c.search);
            incrementHash(statKey, "FAVORITE", c.favorite);
            incrementHash(statKey, "CANCEL", c.cancel);
            incrementHash(statKey, "COMPARE", c.compare);
            incrementHash(statKey, "POLICY_CLICK", c.policyClick);
            incrementHash(statKey, "STAY_SECONDS", c.staySeconds);
            expireJittered(statKey, 48 * 3600L);

            // 3) 日汇总计数（Hash），排行榜直接读取，避免扫全部小时键
            String viewKey = "school:analytics:daily:VIEW:" + date;
            String searchKey = "school:analytics:daily:SEARCH:" + date;
            String favoriteKey = "school:analytics:daily:FAVORITE:" + date;
            String compareKey = "school:analytics:daily:COMPARE:" + date;
            incrementHash(viewKey, school, c.view);
            incrementHash(searchKey, school, c.search);
            incrementHash(favoriteKey, school, c.favorite);
            incrementHash(compareKey, school, c.compare);
            expireJittered(viewKey, 7 * 86400L);
            expireJittered(searchKey, 7 * 86400L);
            expireJittered(favoriteKey, 7 * 86400L);
            expireJittered(compareKey, 7 * 86400L);

            // 4) 分钟级趋势（Hash：分钟 -> JSON 增量）
            String trendKey = "school:analytics:trend:" + school + ":" + date;
            mergeTrend(trendKey, minute, c);
            expireJittered(trendKey, 3 * 86400L);

            // 5) 地区热度（ZSet）
            if (c.region != null && !c.region.isBlank()) {
                String regionKey = "school:analytics:region:" + date;
                redis.opsForZSet().incrementScore(regionKey, c.region, c.score);
                expireJittered(regionKey, 7 * 86400L);
            }
        }
    }

    private void incrementHash(String key, String field, long delta) {
        if (delta == 0) {
            return;
        }
        redis.opsForHash().increment(key, field, delta);
    }

    /** TTL 叠加 0~10% 随机抖动，避免一批缓存同一时刻集中过期造成缓存雪崩 */
    private void expireJittered(String key, long baseSeconds) {
        long jitter = ThreadLocalRandom.current().nextLong(0, Math.max(1, baseSeconds / 10));
        try {
            redis.expire(key, java.time.Duration.ofSeconds(baseSeconds + jitter));
        } catch (Exception ignored) {
            // 过期时间刷新失败不影响本次聚合，下一个窗口还会再写
        }
    }

    /** 分钟桶是「读-改-写」，窗口很小且单实例消费，热点冲突可忽略 */
    private void mergeTrend(String key, String minute, Counters c) {
        Object raw = redis.opsForHash().get(key, minute);
        Counters bucket = new Counters();
        if (raw != null) {
            try {
                bucket = objectMapper.readValue(raw.toString(), Counters.class);
            } catch (Exception ignored) {
                bucket = new Counters();
            }
        }
        bucket.view += c.view;
        bucket.search += c.search;
        bucket.favorite += c.favorite;
        bucket.compare += c.compare;
        bucket.policyClick += c.policyClick;
        bucket.staySeconds += c.staySeconds;
        bucket.score += c.score;
        try {
            redis.opsForHash().put(key, minute, objectMapper.writeValueAsString(bucket));
        } catch (Exception e) {
            log.debug("趋势桶写入失败：{}", e.getMessage());
        }
    }

    // ================= MySQL 持久层 =================

    private void writeDatabase(Map<String, Counters> snapshot) {
        for (Map.Entry<String, Counters> entry : snapshot.entrySet()) {
            Counters c = entry.getValue();
            String school = c.school == null ? entry.getKey() : c.school;
            LocalDateTime eventTime = c.eventTime == null ? LocalDateTime.now(ZONE) : c.eventTime;
            LocalDateTime statHour = eventTime.withMinute(0).withSecond(0).withNano(0);

            SchoolHeatStat stat = heatStatMapper.selectOne(new LambdaQueryWrapper<SchoolHeatStat>()
                    .eq(SchoolHeatStat::getSchoolName, school)
                    .eq(SchoolHeatStat::getStatHour, statHour));
            if (stat == null) {
                stat = new SchoolHeatStat();
                stat.setSchoolName(school);
                stat.setStatHour(statHour);
                stat.setViewCount((int) c.view);
                stat.setSearchCount((int) c.search);
                stat.setFavoriteCount((int) c.favorite);
                stat.setCancelCount((int) c.cancel);
                stat.setCompareCount((int) c.compare);
                stat.setPolicyClickCount((int) c.policyClick);
                stat.setStaySeconds((int) c.staySeconds);
                stat.setHeatScore((double) c.score);
                stat.setCreateTime(LocalDateTime.now(ZONE));
                stat.setUpdateTime(LocalDateTime.now(ZONE));
                heatStatMapper.insert(stat);
            } else {
                stat.setViewCount(nvl(stat.getViewCount()) + (int) c.view);
                stat.setSearchCount(nvl(stat.getSearchCount()) + (int) c.search);
                stat.setFavoriteCount(nvl(stat.getFavoriteCount()) + (int) c.favorite);
                stat.setCancelCount(nvl(stat.getCancelCount()) + (int) c.cancel);
                stat.setCompareCount(nvl(stat.getCompareCount()) + (int) c.compare);
                stat.setPolicyClickCount(nvl(stat.getPolicyClickCount()) + (int) c.policyClick);
                stat.setStaySeconds(nvl(stat.getStaySeconds()) + (int) c.staySeconds);
                stat.setHeatScore((stat.getHeatScore() == null ? 0D : stat.getHeatScore()) + (double) c.score);
                stat.setUpdateTime(LocalDateTime.now(ZONE));
                heatStatMapper.updateById(stat);
            }
        }
    }

    /**
     * 逐条幂等写入事件明细。
     *
     * <p>event_id 唯一索引 + INSERT IGNORE：重复消息插入 0 行，返回给调用方从统计中扣除。</p>
     */
    private List<PendingEvent> persistEvents(List<PendingEvent> events) {
        List<PendingEvent> duplicates = new ArrayList<>();
        for (PendingEvent pending : events) {
            SchoolBehaviorEvent event = pending.event;
            SchoolBehaviorEventRecord record = new SchoolBehaviorEventRecord();
            record.setEventId(event.getEventId());
            record.setUserId(event.getUserId());
            record.setEventType(event.getEventType());
            record.setSchoolName(event.getSchoolName());
            record.setMajorName(event.getMajorName());
            record.setRegion(event.getRegion());
            record.setPage(event.getPage());
            record.setSource(event.getSource());
            record.setDurationMs(event.getDurationMs());
            record.setEventTime(toLocalDateTime(event.getEventTime()));
            record.setCreateTime(LocalDateTime.now(ZONE));
            if (behaviorMapper.insertIgnore(record) == 0) {
                duplicates.add(pending);
            }
        }
        return duplicates;
    }

    /** 把已处理过的重复事件从内存聚合中扣除，保证统计只累加新事件 */
    private void subtractDuplicates(Map<String, Counters> schools,
                                    Map<Integer, UserWindow> users,
                                    List<PendingEvent> duplicates) {
        for (PendingEvent pending : duplicates) {
            SchoolBehaviorEvent event = pending.event;
            int weight = event.getWeight() == null ? 1 : event.getWeight();
            String school = event.getSchoolName();
            if (school != null && !school.isBlank()) {
                String bucketKey = school + "|" + toLocalDateTime(event.getEventTime()).format(HOUR);
                Counters counters = schools.get(bucketKey);
                if (counters != null) {
                    counters.subtract(event.getEventType(), weight,
                            event.getDurationMs() == null ? 0 : event.getDurationMs());
                }
            }
            if (event.getUserId() != null) {
                UserWindow window = users.get(event.getUserId());
                if (window != null) {
                    window.subtract(event, weight);
                }
            }
        }
    }

    // ================= 用户画像 =================

    private void writeUserProfile(Map<Integer, UserWindow> snapshot) {
        String date = LocalDate.now(ZONE).format(DATE);
        for (Map.Entry<Integer, UserWindow> entry : snapshot.entrySet()) {
            Integer userId = entry.getKey();
            UserWindow window = entry.getValue();

            String counterKey = "school:analytics:user:counters:" + userId + ":" + date;
            incrementHash(counterKey, "VIEW", window.view);
            incrementHash(counterKey, "SEARCH", window.search);
            incrementHash(counterKey, "FAVORITE", window.favorite);
            incrementHash(counterKey, "COMPARE", window.compare);
            incrementHash(counterKey, "POLICY_CLICK", window.policyClick);
            incrementHash(counterKey, "STAY_SECONDS", window.staySeconds);
            expireJittered(counterKey, 2 * 86400L);

            String schoolKey = "school:analytics:user:schools:" + userId + ":" + date;
            for (Map.Entry<String, Integer> touch : window.schoolScores.entrySet()) {
                if (touch.getValue() == 0) {
                    continue;
                }
                redis.opsForZSet().incrementScore(schoolKey, touch.getKey(), touch.getValue());
            }
            expireJittered(schoolKey, 2 * 86400L);
            redis.opsForHash().put(counterKey, "UPDATED_AT", String.valueOf(System.currentTimeMillis()));
        }
    }

    private LocalDateTime toLocalDateTime(Long epochMillis) {
        if (epochMillis == null) {
            return LocalDateTime.now(ZONE);
        }
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMillis), ZONE);
    }

    private int nvl(Integer value) {
        return value == null ? 0 : value;
    }

    /**
     * 单个院校在窗口内的增量
     *
     * <p>字段名同时用于 Redis Hash 的 JSON 序列化，保持简洁的短字段。</p>
     */
    public static class Counters {
        public long view;
        public long search;
        public long favorite;
        public long cancel;
        public long compare;
        public long policyClick;
        public long staySeconds;
        public long score;

        /** 仅在内存窗口内使用，不参与序列化 */
        public transient String school;
        public transient String region;
        public transient LocalDateTime eventTime;

        public void add(String eventType, int weight, int durationMs) {
            switch (eventType) {
                case "VIEW" -> view++;
                case "SEARCH" -> search++;
                case "FAVORITE" -> favorite++;
                case "UNFAVORITE" -> cancel++;
                case "COMPARE" -> compare++;
                case "POLICY_CLICK" -> policyClick++;
                case "STAY" -> staySeconds += Math.max(1, durationMs / 1000);
                default -> {
                    // 未知类型只计总分，避免脏事件把明细字段污染
                }
            }
            score += weight;
        }

        /** 与 add 完全对称，用于扣除 Kafka 重放的重复事件 */
        public void subtract(String eventType, int weight, int durationMs) {
            switch (eventType) {
                case "VIEW" -> view--;
                case "SEARCH" -> search--;
                case "FAVORITE" -> favorite--;
                case "UNFAVORITE" -> cancel--;
                case "COMPARE" -> compare--;
                case "POLICY_CLICK" -> policyClick--;
                case "STAY" -> staySeconds -= Math.max(1, durationMs / 1000);
                default -> {
                }
            }
            score -= weight;
        }

        public void mergeFrom(Counters other) {
            view += other.view;
            search += other.search;
            favorite += other.favorite;
            cancel += other.cancel;
            compare += other.compare;
            policyClick += other.policyClick;
            staySeconds += other.staySeconds;
            score += other.score;
            if (school == null) {
                school = other.school;
            }
            if (region == null) {
                region = other.region;
            }
            if (eventTime == null) {
                eventTime = other.eventTime;
            }
        }

        public long total() {
            return view + search + favorite + cancel + compare + policyClick + staySeconds;
        }
    }

    /** 用户窗口增量：事件计数 + 院校兴趣分 */
    private static class UserWindow {
        long view;
        long search;
        long favorite;
        long compare;
        long policyClick;
        long staySeconds;
        final Map<String, Integer> schoolScores = new LinkedHashMap<>();

        void add(SchoolBehaviorEvent event, int weight) {
            switch (event.getEventType()) {
                case "VIEW" -> view++;
                case "SEARCH" -> search++;
                case "FAVORITE" -> favorite++;
                case "COMPARE" -> compare++;
                case "POLICY_CLICK" -> policyClick++;
                case "STAY" -> staySeconds += Math.max(1, (event.getDurationMs() == null ? 0 : event.getDurationMs()) / 1000);
                default -> {
                }
            }
            String school = event.getSchoolName();
            if (school != null && !school.isBlank() && weight != 0) {
                schoolScores.merge(school, weight, Integer::sum);
            }
        }

        /** 扣除重复事件，与 add 对称 */
        void subtract(SchoolBehaviorEvent event, int weight) {
            switch (event.getEventType()) {
                case "VIEW" -> view--;
                case "SEARCH" -> search--;
                case "FAVORITE" -> favorite--;
                case "COMPARE" -> compare--;
                case "POLICY_CLICK" -> policyClick--;
                case "STAY" -> staySeconds -= Math.max(1, (event.getDurationMs() == null ? 0 : event.getDurationMs()) / 1000);
                default -> {
                }
            }
            String school = event.getSchoolName();
            if (school != null && !school.isBlank() && weight != 0) {
                schoolScores.merge(school, -weight, Integer::sum);
            }
        }

        void mergeFrom(UserWindow other) {
            view += other.view;
            search += other.search;
            favorite += other.favorite;
            compare += other.compare;
            policyClick += other.policyClick;
            staySeconds += other.staySeconds;
            for (Map.Entry<String, Integer> entry : other.schoolScores.entrySet()) {
                schoolScores.merge(entry.getKey(), entry.getValue(), Integer::sum);
            }
        }
    }

    /** 一批待刷出的窗口快照 */
    private static class Batch {
        final Map<String, Counters> schools;
        final Map<Integer, UserWindow> users;
        final List<PendingEvent> events;

        Batch(Map<String, Counters> schools, Map<Integer, UserWindow> users, List<PendingEvent> events) {
            this.schools = schools;
            this.users = users;
            this.events = events;
        }

        boolean isEmpty() {
            return schools.isEmpty() && users.isEmpty() && events.isEmpty();
        }
    }

    /** 原始事件 + 原始消息载荷 + 对应的 Kafka 位点提交句柄 + 落库重试次数 */
    private static class PendingEvent {
        final SchoolBehaviorEvent event;
        final String payload;
        final Acknowledgment acknowledgment;
        int retryCount;

        PendingEvent(SchoolBehaviorEvent event, String payload, Acknowledgment acknowledgment) {
            this.event = event;
            this.payload = payload;
            this.acknowledgment = acknowledgment;
        }
    }
}
