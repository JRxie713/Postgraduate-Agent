package com.demo.scaffoldbackend.schoolanalytics.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.demo.scaffoldbackend.mapper.SchoolBehaviorEventMapper;
import com.demo.scaffoldbackend.mapper.SchoolHeatStatMapper;
import com.demo.scaffoldbackend.schoolanalytics.entity.SchoolBehaviorEventRecord;
import com.demo.scaffoldbackend.schoolanalytics.entity.SchoolHeatStat;
import com.demo.scaffoldbackend.schoolanalytics.kafka.SchoolBehaviorEvent;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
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
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 热度流式聚合器（第 5 组核心）
 *
 * <p>数据流：前端埋点 → 结构化日志 → Kafka(school-behavior-events)
 * → 本类接收 → 内存窗口（5 秒微批）→ Redis 实时看板 + MySQL 小时统计。</p>
 *
 * <p>为什么用微批而不是逐条写库：埋点是高频写、弱一致场景，逐条写 Redis/MySQL
 * 会把 IO 放大数倍；把 5 秒内同一院校的事件先在内存里合并，再一次写出去，
 * 既降低写放大，也让「同一院校 + 同一小时」的统计天然具备幂等条件。</p>
 */
@Service
public class HeatAggregatorService {

    private static final Logger log = LoggerFactory.getLogger(HeatAggregatorService.class);

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("yyyy-MM-dd-HH");
    private static final DateTimeFormatter MINUTE = DateTimeFormatter.ofPattern("HH:mm");
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private final StringRedisTemplate redis;
    private final SchoolHeatStatMapper heatStatMapper;
    private final SchoolBehaviorEventMapper behaviorMapper;
    private final ObjectMapper objectMapper;

    /** 院校 -> 5 秒窗口内的增量计数 */
    private final Map<String, Counters> schoolWindow = new ConcurrentHashMap<>();

    /** 用户 -> 画像增量（Redis Hash 与院校兴趣 ZSet） */
    private final Map<Integer, UserWindow> userWindow = new ConcurrentHashMap<>();

    /** 待落库的原始事件，和窗口一起批量刷出 */
    private final ConcurrentLinkedQueue<SchoolBehaviorEvent> eventBuffer = new ConcurrentLinkedQueue<>();

    /** 已消费事件总数，供健康检查与演示观察 */
    private final AtomicLong consumedTotal = new AtomicLong();

    public HeatAggregatorService(StringRedisTemplate redis,
                                 SchoolHeatStatMapper heatStatMapper,
                                 SchoolBehaviorEventMapper behaviorMapper,
                                 ObjectMapper objectMapper) {
        this.redis = redis;
        this.heatStatMapper = heatStatMapper;
        this.behaviorMapper = behaviorMapper;
        this.objectMapper = objectMapper;
    }

    /** Kafka 消费线程调用：只做内存累加，不产生 IO */
    public void accumulate(SchoolBehaviorEvent event) {
        if (event == null || event.getEventType() == null) {
            return;
        }
        int weight = event.getWeight() == null ? 1 : event.getWeight();
        String school = event.getSchoolName();
        if (school != null && !school.isBlank()) {
            Counters counters = schoolWindow.computeIfAbsent(school, k -> new Counters());
            counters.add(event.getEventType(), weight, event.getDurationMs() == null ? 0 : event.getDurationMs());
            if (event.getRegion() != null && !event.getRegion().isBlank()) {
                counters.region = event.getRegion();
            }
        }
        if (event.getUserId() != null) {
            UserWindow window = userWindow.computeIfAbsent(event.getUserId(), k -> new UserWindow());
            window.add(event, weight);
        }
        eventBuffer.offer(event);
        consumedTotal.incrementAndGet();
    }

    /** 每 5 秒把窗口刷入 Redis 与 MySQL；单机演示足够，多实例部署时应改为分区消费 */
    @Scheduled(initialDelay = 5000, fixedDelay = 5000)
    public void flush() {
        if (schoolWindow.isEmpty() && eventBuffer.isEmpty()) {
            return;
        }
        try {
            Map<String, Counters> snapshot = drainSchoolWindow();
            Map<Integer, UserWindow> userSnapshot = drainUserWindow();
            List<SchoolBehaviorEvent> events = drainEvents();

            if (!snapshot.isEmpty()) {
                writeRedis(snapshot);
                writeDatabase(snapshot);
            }
            if (!userSnapshot.isEmpty()) {
                writeUserProfile(userSnapshot);
            }
            if (!events.isEmpty()) {
                persistEvents(events);
            }
            log.info("热度窗口已刷出：院校 {} 所，事件 {} 条，累计消费 {} 条",
                    snapshot.size(), events.size(), consumedTotal.get());
        } catch (Exception e) {
            // 聚合属于旁路统计，失败不能让定时任务中断
            log.error("热度窗口刷出失败：{}", e.getMessage(), e);
        }
    }

    /** 应用关闭前尽量把窗口落盘 */
    @PreDestroy
    public void flushOnShutdown() {
        flush();
    }

    /** 已消费事件数，供接口展示链路是否在流动 */
    public long consumedTotal() {
        return consumedTotal.get();
    }

    // ================= 窗口快照 =================

    private Map<String, Counters> drainSchoolWindow() {
        Map<String, Counters> snapshot = new LinkedHashMap<>();
        for (Map.Entry<String, Counters> entry : schoolWindow.entrySet()) {
            Counters counters = schoolWindow.remove(entry.getKey());
            if (counters != null && counters.total() > 0) {
                snapshot.put(entry.getKey(), counters);
            }
        }
        return snapshot;
    }

    private Map<Integer, UserWindow> drainUserWindow() {
        Map<Integer, UserWindow> snapshot = new LinkedHashMap<>();
        for (Map.Entry<Integer, UserWindow> entry : userWindow.entrySet()) {
            UserWindow window = userWindow.remove(entry.getKey());
            if (window != null) {
                snapshot.put(entry.getKey(), window);
            }
        }
        return snapshot;
    }

    private List<SchoolBehaviorEvent> drainEvents() {
        List<SchoolBehaviorEvent> list = new ArrayList<>();
        SchoolBehaviorEvent event;
        while (list.size() < 5000 && (event = eventBuffer.poll()) != null) {
            list.add(event);
        }
        return list;
    }

    // ================= Redis 实时层 =================

    private void writeRedis(Map<String, Counters> snapshot) {
        String date = LocalDate.now(ZONE).format(DATE);
        String hourKey = LocalDateTime.now(ZONE).format(HOUR);
        String minute = LocalDateTime.now(ZONE).format(MINUTE);

        for (Map.Entry<String, Counters> entry : snapshot.entrySet()) {
            String school = entry.getKey();
            Counters c = entry.getValue();

            // 1) 今日热度榜（ZSet）
            String heatKey = "school:analytics:heat:" + date;
            redis.opsForZSet().incrementScore(heatKey, school, c.score);
            redis.expire(heatKey, java.time.Duration.ofDays(7));

            // 2) 小时明细（Hash），用于趋势与排行榜明细
            String statKey = "school:analytics:stat:" + hourKey;
            incrementHash(statKey, "VIEW", c.view);
            incrementHash(statKey, "SEARCH", c.search);
            incrementHash(statKey, "FAVORITE", c.favorite);
            incrementHash(statKey, "CANCEL", c.cancel);
            incrementHash(statKey, "COMPARE", c.compare);
            incrementHash(statKey, "POLICY_CLICK", c.policyClick);
            incrementHash(statKey, "STAY_SECONDS", c.staySeconds);
            redis.expire(statKey, java.time.Duration.ofHours(48));

            // 3) 日汇总计数（Hash），排行榜直接读取，避免扫全部小时键
            incrementHash("school:analytics:daily:VIEW:" + date, school, c.view);
            incrementHash("school:analytics:daily:SEARCH:" + date, school, c.search);
            incrementHash("school:analytics:daily:FAVORITE:" + date, school, c.favorite);
            incrementHash("school:analytics:daily:COMPARE:" + date, school, c.compare);
            redis.expire("school:analytics:daily:VIEW:" + date, java.time.Duration.ofDays(7));

            // 4) 分钟级趋势（Hash：分钟 -> JSON 增量）
            String trendKey = "school:analytics:trend:" + school + ":" + date;
            mergeTrend(trendKey, minute, c);
            redis.expire(trendKey, java.time.Duration.ofDays(3));

            // 5) 地区热度（ZSet）
            if (entry.getValue().region != null && !entry.getValue().region.isBlank()) {
                redis.opsForZSet().incrementScore("school:analytics:region:" + date,
                        entry.getValue().region, c.score);
            }
        }
    }

    private void incrementHash(String key, String field, long delta) {
        if (delta == 0) {
            return;
        }
        redis.opsForHash().increment(key, field, delta);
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
        LocalDateTime statHour = LocalDateTime.now(ZONE).withMinute(0).withSecond(0).withNano(0);
        for (Map.Entry<String, Counters> entry : snapshot.entrySet()) {
            String school = entry.getKey();
            Counters c = entry.getValue();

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

    private void persistEvents(List<SchoolBehaviorEvent> events) {
        for (SchoolBehaviorEvent event : events) {
            SchoolBehaviorEventRecord record = new SchoolBehaviorEventRecord();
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
            behaviorMapper.insert(record);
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
            redis.expire(counterKey, java.time.Duration.ofDays(2));

            String schoolKey = "school:analytics:user:schools:" + userId + ":" + date;
            for (Map.Entry<String, Integer> touch : window.schoolScores.entrySet()) {
                if (touch.getValue() == 0) {
                    continue;
                }
                redis.opsForZSet().incrementScore(schoolKey, touch.getKey(), touch.getValue());
            }
            redis.expire(schoolKey, java.time.Duration.ofDays(2));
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
        public transient String region;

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
    }
}
