package com.demo.scaffoldbackend.schoolanalytics.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.demo.scaffoldbackend.mapper.SchoolBehaviorEventMapper;
import com.demo.scaffoldbackend.schoolanalytics.entity.SchoolBehaviorEventRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 事件重放补偿服务（第 5 组）
 *
 * <p>崩溃或缓存丢失后，Redis 里的热度榜、日计数属于可重建缓存：权威明细已经落在
 * {@code school_behavior_event} 表。本服务按事件时间升序重放这些明细，先清掉目标院校
 * 在 Redis 里的旧计数，再按事件逐条累加，使看板结果与事件明细一致。</p>
 *
 * <p>重建范围与在线微批 {@code HeatAggregatorService#writeRedis} 对齐：热度榜 ZSet、
 * 四类日计数 Hash、地区热度 ZSet；小时明细 Hash 与分钟趋势属于辅助缓存，由在线窗口
 * 后续刷新，不在这里重写。MySQL 的 {@code school_heat_stat} 是权威汇总，重放不改动它。</p>
 */
@Service
public class HeatRecoveryService {

    private static final Logger log = LoggerFactory.getLogger(HeatRecoveryService.class);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    /** 单次补偿最多重放的事件条数，防止误把全表历史灌进内存 */
    private static final int MAX_REPLAY = 5000;

    /** 热度权重，与 SchoolBehaviorService 保持一致；STAY 额外按停留分钟最多加 3 分 */
    private static final Map<String, Integer> WEIGHTS = Map.of(
            "VIEW", 1,
            "SEARCH", 2,
            "FAVORITE", 5,
            "UNFAVORITE", -3,
            "COMPARE", 3,
            "POLICY_CLICK", 2,
            "STAY", 1);

    private final SchoolBehaviorEventMapper behaviorMapper;
    private final StringRedisTemplate redis;

    public HeatRecoveryService(SchoolBehaviorEventMapper behaviorMapper,
                               StringRedisTemplate redis) {
        this.behaviorMapper = behaviorMapper;
        this.redis = redis;
    }

    /**
     * 按行为事件明细重建 Redis 热度计数。
     *
     * @param userId    用户 ID，可空；为空表示不按用户过滤
     * @param schoolName 院校名，可空；为空表示不按院校过滤
     * @return 重放条数、涉及院校数与过滤范围
     */
    public Map<String, Object> replay(Integer userId, String schoolName) {
        LambdaQueryWrapper<SchoolBehaviorEventRecord> wrapper = new LambdaQueryWrapper<>();
        if (userId != null) {
            wrapper.eq(SchoolBehaviorEventRecord::getUserId, userId);
        }
        if (schoolName != null && !schoolName.isBlank()) {
            wrapper.eq(SchoolBehaviorEventRecord::getSchoolName, schoolName.trim());
        }
        wrapper.isNotNull(SchoolBehaviorEventRecord::getSchoolName)
                .ne(SchoolBehaviorEventRecord::getSchoolName, "")
                .orderByAsc(SchoolBehaviorEventRecord::getEventTime)
                .last("LIMIT " + MAX_REPLAY);
        List<SchoolBehaviorEventRecord> events = behaviorMapper.selectList(wrapper);

        Map<String, Object> result = new LinkedHashMap<>();
        if (events.isEmpty()) {
            result.put("replayed", 0);
            result.put("schools", 0);
            result.put("scope", describe(userId, schoolName));
            return result;
        }

        Set<String> schools = new HashSet<>();
        // 1) 清掉目标院校/地区在 Redis 里的旧计数，保证重放结果以事件明细为准
        for (SchoolBehaviorEventRecord event : events) {
            String date = dateOf(event.getEventTime());
            removeSchoolCounters(date, event.getSchoolName());
            if (event.getRegion() != null && !event.getRegion().isBlank()) {
                redis.opsForZSet().remove(regionKey(date), event.getRegion());
            }
        }

        // 2) 按事件时间升序逐条重建
        int replayed = 0;
        for (SchoolBehaviorEventRecord event : events) {
            String school = event.getSchoolName();
            if (school == null || school.isBlank()) {
                continue;
            }
            String date = dateOf(event.getEventTime());
            int weight = weightOf(event.getEventType(), event.getDurationMs());

            redis.opsForZSet().incrementScore(heatKey(date), school, weight);
            expire(heatKey(date), 7 * 86400L);
            schools.add(school);

            if (event.getRegion() != null && !event.getRegion().isBlank()) {
                redis.opsForZSet().incrementScore(regionKey(date), event.getRegion(), weight);
                expire(regionKey(date), 7 * 86400L);
            }
            incrementDaily(date, school, event.getEventType());
            replayed++;
        }

        result.put("replayed", replayed);
        result.put("schools", schools.size());
        result.put("scope", describe(userId, schoolName));
        log.info("事件重放补偿完成：重放 {} 条，涉及院校 {} 所，范围={}", replayed, schools.size(),
                describe(userId, schoolName));
        return result;
    }

    /** 清掉某院校在某天的热度榜成员与四个日计数字段 */
    private void removeSchoolCounters(String date, String school) {
        if (school == null || school.isBlank()) {
            return;
        }
        redis.opsForZSet().remove(heatKey(date), school);
        deleteDailyField(date, school, "VIEW");
        deleteDailyField(date, school, "SEARCH");
        deleteDailyField(date, school, "FAVORITE");
        deleteDailyField(date, school, "COMPARE");
    }

    /** 按事件类型累加日计数；取消收藏把收藏日计数减回 */
    private void incrementDaily(String date, String school, String eventType) {
        switch (eventType == null ? "" : eventType) {
            case "VIEW" -> incrementDailyField(date, school, "VIEW", 1);
            case "SEARCH" -> incrementDailyField(date, school, "SEARCH", 1);
            case "FAVORITE" -> incrementDailyField(date, school, "FAVORITE", 1);
            case "COMPARE" -> incrementDailyField(date, school, "COMPARE", 1);
            case "UNFAVORITE" -> incrementDailyField(date, school, "FAVORITE", -1);
            default -> {
                // POLICY_CLICK / STAY 只进热度分，不单独写日计数
            }
        }
    }

    private void incrementDailyField(String date, String school, String type, long delta) {
        String key = dailyKey(type, date);
        redis.opsForHash().increment(key, school, delta);
        expire(key, 7 * 86400L);
    }

    private void deleteDailyField(String date, String school, String type) {
        redis.opsForHash().delete(dailyKey(type, date), school);
    }

    private int weightOf(String eventType, Integer durationMs) {
        int base = WEIGHTS.getOrDefault(eventType == null ? "" : eventType, 1);
        if ("STAY".equals(eventType) && durationMs != null) {
            base += Math.min(durationMs / 60000, 3);
        }
        return base;
    }

    private static String dateOf(LocalDateTime eventTime) {
        return (eventTime == null ? LocalDate.now() : eventTime.toLocalDate()).format(DATE);
    }

    private static String heatKey(String date) {
        return "school:analytics:heat:" + date;
    }

    private static String regionKey(String date) {
        return "school:analytics:region:" + date;
    }

    private static String dailyKey(String type, String date) {
        return "school:analytics:daily:" + type + ":" + date;
    }

    private void expire(String key, long seconds) {
        try {
            redis.expire(key, java.time.Duration.ofSeconds(seconds));
        } catch (Exception ignored) {
            // 过期时间刷新失败不影响本次重建，下一个窗口还会再写
        }
    }

    private static String describe(Integer userId, String schoolName) {
        if (schoolName != null && !schoolName.isBlank()) {
            return "院校=" + schoolName + (userId == null ? "" : ", 用户=" + userId);
        }
        return userId == null ? "全部事件" : "用户=" + userId;
    }
}
