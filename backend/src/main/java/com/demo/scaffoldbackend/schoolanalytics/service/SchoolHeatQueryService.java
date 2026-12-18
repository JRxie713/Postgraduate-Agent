package com.demo.scaffoldbackend.schoolanalytics.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.demo.scaffoldbackend.common.exception.BusinessException;
import com.demo.scaffoldbackend.mapper.SchoolBehaviorEventMapper;
import com.demo.scaffoldbackend.mapper.SchoolHeatStatMapper;
import com.demo.scaffoldbackend.schoolanalytics.entity.SchoolHeatStat;
import com.demo.scaffoldbackend.schoolanalytics.service.HeatAggregatorService.Counters;
import com.demo.scaffoldbackend.schoolanalytics.vo.BehaviorProfileVO;
import com.demo.scaffoldbackend.schoolanalytics.vo.HeatRankingVO;
import com.demo.scaffoldbackend.schoolanalytics.vo.HeatTrendVO;
import com.demo.scaffoldbackend.schoolanalytics.vo.HistoryViewVO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 热度查询服务
 *
 * <p>读的都是消费端已经聚合好的 Redis 结构，接口本身不做任何重计算：
 * 排行榜读 ZSet、明细读日/小时 Hash、趋势读分钟桶 Hash、画像读用户 Hash + ZSet。</p>
 */
@Service
public class SchoolHeatQueryService {

    private static final Logger log = LoggerFactory.getLogger(SchoolHeatQueryService.class);

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter MINUTE = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("yyyy-MM-dd-HH");

    private final StringRedisTemplate redis;
    private final SchoolHeatStatMapper heatStatMapper;
    private final SchoolBehaviorEventMapper behaviorMapper;
    private final ObjectMapper objectMapper;

    public SchoolHeatQueryService(StringRedisTemplate redis,
                                  SchoolHeatStatMapper heatStatMapper,
                                  SchoolBehaviorEventMapper behaviorMapper,
                                  ObjectMapper objectMapper) {
        this.redis = redis;
        this.heatStatMapper = heatStatMapper;
        this.behaviorMapper = behaviorMapper;
        this.objectMapper = objectMapper;
    }

    /** 当前用户历史浏览记录：按院校去重，最近浏览时间倒序 */
    public List<HistoryViewVO> historyViews(Integer userId, int limit) {
        int size = Math.max(1, Math.min(limit, 30));
        return behaviorMapper.selectRecentViews(userId, size);
    }

    /** 今日热度榜：Redis ZSet 优先，Redis 无数据时回落到 MySQL 小时统计求和 */
    public List<HeatRankingVO> ranking(int limit, String date) {
        String day = normalizeDay(date);
        String heatKey = "school:analytics:heat:" + day;

        List<HeatRankingVO> list = new ArrayList<>();
        Set<org.springframework.data.redis.core.ZSetOperations.TypedTuple<String>> tuples =
                redis.opsForZSet().reverseRangeWithScores(heatKey, 0, Math.max(0, limit - 1));
        if (tuples != null && !tuples.isEmpty()) {
            int rank = 1;
            for (org.springframework.data.redis.core.ZSetOperations.TypedTuple<String> tuple : tuples) {
                HeatRankingVO vo = new HeatRankingVO();
                vo.setRank(rank++);
                vo.setSchool(tuple.getValue());
                vo.setScore(tuple.getScore() == null ? 0D : round(tuple.getScore()));
                vo.setViewCount(dailyCounter("VIEW", day, tuple.getValue()));
                vo.setFavoriteCount(dailyCounter("FAVORITE", day, tuple.getValue()));
                vo.setCompareCount(dailyCounter("COMPARE", day, tuple.getValue()));
                list.add(vo);
            }
            return list;
        }
        return rankingFromDatabase(limit, day);
    }

    /** 地区热度：用于看板右侧的地区条形图 */
    public List<HeatRankingVO> regionRanking(int limit, String date) {
        String day = normalizeDay(date);
        Set<org.springframework.data.redis.core.ZSetOperations.TypedTuple<String>> tuples =
                redis.opsForZSet().reverseRangeWithScores("school:analytics:region:" + day, 0, Math.max(0, limit - 1));
        List<HeatRankingVO> list = new ArrayList<>();
        if (tuples == null) {
            return list;
        }
        int rank = 1;
        for (org.springframework.data.redis.core.ZSetOperations.TypedTuple<String> tuple : tuples) {
            HeatRankingVO vo = new HeatRankingVO();
            vo.setRank(rank++);
            vo.setSchool(tuple.getValue());
            vo.setScore(tuple.getScore() == null ? 0D : round(tuple.getScore()));
            list.add(vo);
        }
        return list;
    }

    /** 某院校最近 N 分钟的分钟级趋势 */
    public HeatTrendVO trend(String school, int minutes) {
        LocalDateTime now = LocalDateTime.now(ZONE).withSecond(0).withNano(0);
        int span = Math.max(5, Math.min(minutes, 180));
        String day = now.format(DATE);
        String trendKey = "school:analytics:trend:" + school + ":" + day;

        Map<Object, Object> buckets = redis.opsForHash().entries(trendKey);
        Map<String, Counters> parsed = new HashMap<>();
        for (Map.Entry<Object, Object> entry : buckets.entrySet()) {
            try {
                parsed.put(String.valueOf(entry.getKey()),
                        objectMapper.readValue(String.valueOf(entry.getValue()), Counters.class));
            } catch (Exception e) {
                // 单个桶解析失败不影响整条趋势，但要留痕便于排查脏数据
                log.warn("趋势分钟桶解析失败 key={}，原因：{}", entry.getKey(), e.getMessage());
            }
        }

        List<HeatTrendVO.Point> points = new ArrayList<>();
        for (int i = span - 1; i >= 0; i--) {
            String label = now.minusMinutes(i).format(MINUTE);
            Counters counter = parsed.get(label);
            HeatTrendVO.Point point = new HeatTrendVO.Point();
            point.setMinute(label);
            point.setViewCount(counter == null ? 0L : counter.view);
            point.setFavoriteCount(counter == null ? 0L : counter.favorite);
            point.setCompareCount(counter == null ? 0L : counter.compare);
            point.setScore(counter == null ? 0D : (double) counter.score);
            points.add(point);
        }

        HeatTrendVO vo = new HeatTrendVO();
        vo.setSchool(school);
        vo.setPoints(points);
        vo.setTotalScore(todayScore(school));
        vo.setDirection(directionOf(points));
        return vo;
    }

    /** 用户实时特征画像 */
    public BehaviorProfileVO profile(Integer userId) {
        String day = LocalDate.now(ZONE).format(DATE);
        String counterKey = "school:analytics:user:counters:" + userId + ":" + day;
        Map<Object, Object> counters = redis.opsForHash().entries(counterKey);

        BehaviorProfileVO vo = new BehaviorProfileVO();
        vo.setUserId(userId);
        vo.setUpdatedAt(longOf(counters, "UPDATED_AT"));
        vo.setViewCount(longOf(counters, "VIEW"));
        vo.setSearchCount(longOf(counters, "SEARCH"));
        vo.setFavoriteCount(longOf(counters, "FAVORITE"));
        vo.setCompareCount(longOf(counters, "COMPARE"));
        vo.setPolicyClickCount(longOf(counters, "POLICY_CLICK"));
        vo.setStaySeconds(longOf(counters, "STAY_SECONDS"));
        vo.setActiveScore(activeScore(vo));
        vo.setActiveLabel(activeLabel(vo.getActiveScore()));

        String schoolKey = "school:analytics:user:schools:" + userId + ":" + day;
        Set<org.springframework.data.redis.core.ZSetOperations.TypedTuple<String>> schools =
                redis.opsForZSet().reverseRangeWithScores(schoolKey, 0, 2);
        List<BehaviorProfileVO.TopSchool> topSchools = new ArrayList<>();
        if (schools != null) {
            for (org.springframework.data.redis.core.ZSetOperations.TypedTuple<String> tuple : schools) {
                BehaviorProfileVO.TopSchool item = new BehaviorProfileVO.TopSchool();
                item.setSchool(tuple.getValue());
                item.setScore(tuple.getScore() == null ? 0D : round(tuple.getScore()));
                topSchools.add(item);
            }
        }
        vo.setTopSchools(topSchools);
        return vo;
    }

    /** 某院校今日累计热度，Redis 优先，缺失时读库；空结果写短 TTL 空标记防缓存穿透 */
    public double todayScore(String school) {
        String day = LocalDate.now(ZONE).format(DATE);
        Double score = redis.opsForZSet().score("school:analytics:heat:" + day, school);
        if (score != null) {
            return round(score);
        }
        String nullKey = "school:analytics:null:score:" + school + ":" + day;
        if (Boolean.TRUE.equals(redis.hasKey(nullKey))) {
            return 0D;
        }
        LocalDateTime start = LocalDate.now(ZONE).atStartOfDay();
        List<SchoolHeatStat> rows = heatStatMapper.selectList(new LambdaQueryWrapper<SchoolHeatStat>()
                .eq(SchoolHeatStat::getSchoolName, school)
                .ge(SchoolHeatStat::getStatHour, start));
        double sum = rows.stream().mapToDouble(r -> r.getHeatScore() == null ? 0D : r.getHeatScore()).sum();
        if (sum <= 0) {
            markNullValue(nullKey);
        }
        return round(sum);
    }

    /** 空结果短 TTL 标记：短时间内重复查询不存在/零热度院校不再回打数据库 */
    private void markNullValue(String key) {
        try {
            redis.opsForValue().set(key, "1", java.time.Duration.ofSeconds(60L));
        } catch (Exception ignored) {
            // 空标记写入失败不影响本次查询，下一次请求再回源即可
        }
    }

    /** 今日该院校某一类行为总量，供对比页与排行榜展示 */
    public long todayCount(String school, String eventType) {
        String day = LocalDate.now(ZONE).format(DATE);
        Object value = redis.opsForHash().get("school:analytics:daily:" + eventType + ":" + day, school);
        return value == null ? 0L : Long.parseLong(String.valueOf(value));
    }

    // ================= 内部方法 =================

    /** 日期参数统一校验，非法值返回业务码 400，而不是让 LocalDate.parse 抛 500 */
    private String normalizeDay(String date) {
        if (date == null || date.isBlank()) {
            return LocalDate.now(ZONE).format(DATE);
        }
        try {
            return LocalDate.parse(date, DATE).format(DATE);
        } catch (DateTimeParseException e) {
            throw new BusinessException(400, "date 参数格式应为 yyyy-MM-dd");
        }
    }

    private List<HeatRankingVO> rankingFromDatabase(int limit, String day) {
        LocalDateTime start = LocalDate.parse(day).atStartOfDay();
        List<SchoolHeatStat> rows = heatStatMapper.selectList(new LambdaQueryWrapper<SchoolHeatStat>()
                .ge(SchoolHeatStat::getStatHour, start)
                .orderByDesc(SchoolHeatStat::getHeatScore));
        Map<String, HeatRankingVO> merged = new LinkedHashMap<>();
        for (SchoolHeatStat row : rows) {
            HeatRankingVO vo = merged.computeIfAbsent(row.getSchoolName(), k -> {
                HeatRankingVO item = new HeatRankingVO();
                item.setSchool(k);
                item.setScore(0D);
                item.setViewCount(0L);
                item.setFavoriteCount(0L);
                item.setCompareCount(0L);
                return item;
            });
            vo.setScore(vo.getScore() + (row.getHeatScore() == null ? 0D : row.getHeatScore()));
            vo.setViewCount(vo.getViewCount() + (row.getViewCount() == null ? 0 : row.getViewCount()));
            vo.setFavoriteCount(vo.getFavoriteCount() + (row.getFavoriteCount() == null ? 0 : row.getFavoriteCount()));
            vo.setCompareCount(vo.getCompareCount() + (row.getCompareCount() == null ? 0 : row.getCompareCount()));
        }
        List<HeatRankingVO> list = new ArrayList<>(merged.values());
        list.sort((a, b) -> Double.compare(b.getScore(), a.getScore()));
        int rank = 1;
        for (HeatRankingVO vo : list) {
            vo.setRank(rank++);
            vo.setScore(round(vo.getScore()));
        }
        return list.size() > limit ? new ArrayList<>(list.subList(0, limit)) : list;
    }

    private long dailyCounter(String type, String day, String school) {
        Object value = redis.opsForHash().get("school:analytics:daily:" + type + ":" + day, school);
        return value == null ? 0L : Long.parseLong(String.valueOf(value));
    }

    private String directionOf(List<HeatTrendVO.Point> points) {
        if (points.size() < 4) {
            return "FLAT";
        }
        double head = points.subList(0, points.size() / 2).stream().mapToDouble(HeatTrendVO.Point::getScore).sum();
        double tail = points.subList(points.size() / 2, points.size()).stream().mapToDouble(HeatTrendVO.Point::getScore).sum();
        if (tail > head * 1.2) {
            return "UP";
        }
        if (head > tail * 1.2) {
            return "DOWN";
        }
        return "FLAT";
    }

    private int activeScore(BehaviorProfileVO vo) {
        long total = vo.getViewCount() * 2 + vo.getSearchCount() * 3 + vo.getFavoriteCount() * 8
                + vo.getCompareCount() * 5 + vo.getPolicyClickCount() * 3 + vo.getStaySeconds() / 60 * 2;
        return (int) Math.min(100L, total);
    }

    private String activeLabel(int score) {
        if (score >= 60) {
            return "高活跃：正在密集比较目标院校";
        }
        if (score >= 25) {
            return "稳定关注：已形成初步择校意向";
        }
        if (score > 0) {
            return "轻度浏览：仍在了解阶段";
        }
        return "暂无行为：完成一次浏览或收藏即可生成画像";
    }

    private long longOf(Map<Object, Object> map, String field) {
        Object value = map.get(field);
        return value == null ? 0L : Long.parseLong(String.valueOf(value));
    }

    private double round(double value) {
        return Math.round(value * 10D) / 10D;
    }
}
