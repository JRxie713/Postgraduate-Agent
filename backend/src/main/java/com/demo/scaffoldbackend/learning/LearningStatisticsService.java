package com.demo.scaffoldbackend.learning;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.data.redis.core.StringRedisTemplate;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Reads durable facts so a delayed Kafka consumer never hides confirmed study time. */
@Service
public class LearningStatisticsService {

    private final JdbcTemplate db;
    private final LearningSessionService sessions;
    private final StringRedisTemplate redis;

    public LearningStatisticsService(JdbcTemplate db, LearningSessionService sessions, StringRedisTemplate redis) {
        this.db = db;
        this.sessions = sessions;
        this.redis = redis;
    }

    public long todaySeconds(Integer userId) {
        return userId == null
            ? value("select coalesce(sum(seconds),0) from study_segment where study_date=?", StudyTime.today())
            : value(
                  "select coalesce(sum(seconds),0) from study_segment where study_date=? and user_id=?",
                  StudyTime.today(),
                  userId
              );
    }

    public Map<String, Object> summary(int userId, int days) {
        return summary(userId, days, YearMonth.from(StudyTime.today()));
    }

    public Map<String, Object> summary(int userId, int days, YearMonth calendarMonth) {
        int range = days == 7 ? 7 : 30;
        LocalDate today = StudyTime.today();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("current", sessions.current(userId));
        long goal = value("select goal_minutes from study_profile where user_id=?", userId);
        out.put("goalMinutes", goal);
        long todaySeconds = todaySeconds(userId);
        out.put("todaySeconds", todaySeconds);
        out.put("totalSeconds", value("select coalesce(sum(seconds),0) from study_segment where user_id=?", userId));
        out.put("achieved", todaySeconds >= goal * 60);
        List<Map<String, Object>> history = db.queryForList(
            "select study_date,sum(seconds) as seconds from study_segment where user_id=? group by study_date order by study_date desc",
            userId
        );
        Map<LocalDate, Long> totals = new HashMap<>();
        for (Map<String, Object> row : history) {
            totals.put(LocalDate.parse(row.get("study_date").toString()), ((Number) row.get("seconds")).longValue());
        }
        int streak = 0;
        LocalDate cursor = todaySeconds >= goal * 60 ? today : today.minusDays(1);
        while (totals.getOrDefault(cursor, 0L) >= goal * 60) {
            streak++;
            cursor = cursor.minusDays(1);
        }
        out.put("streak", streak);
        List<Map<String, Object>> trend = new ArrayList<>();
        for (int i = range - 1; i >= 0; i--) {
            LocalDate date = today.minusDays(i);
            long seconds = totals.getOrDefault(date, 0L);
            trend.add(Map.of("date", date.toString(), "seconds", seconds, "achieved", seconds >= goal * 60));
        }
        out.put("trend", trend);
        List<Map<String, Object>> calendar = new ArrayList<>();
        for (int day = 1; day <= calendarMonth.lengthOfMonth(); day++) {
            LocalDate date = calendarMonth.atDay(day);
            long seconds = totals.getOrDefault(date, 0L);
            calendar.add(
                Map.of(
                    "date",
                    date.toString(),
                    "seconds",
                    seconds,
                    "achieved",
                    !date.isAfter(today) && seconds >= goal * 60
                )
            );
        }
        out.put("calendar", calendar);
        out.put("calendarMonth", calendarMonth.toString());
        out.put(
            "sources",
            db.queryForList(
                "select source,sum(seconds) as seconds from study_segment where user_id=? and study_date=? group by source",
                userId,
                today
            )
        );
        out.put(
            "subjects",
            db.queryForList(
                "select case when subject='' then '未分类' else subject end as subject,"
                    + "sum(seconds) as seconds from study_segment"
                    + " where user_id=? and study_date>=? group by subject order by seconds desc",
                userId,
                today.minusDays(range - 1)
            )
        );
        out.put(
            "records",
            db.queryForList(
                "select id,source,subject,business_id,status,started_ms,total_seconds from study_session"
                    + " where user_id=? order by started_ms desc limit 15",
                userId
            )
        );
        out.put(
            "practice",
            db.queryForMap(
                "select count(*) as answered,coalesce(sum(is_correct=1),0) as correct from practice_record"
                    + " where user_id=? and answer_time>=? and answer_time<?",
                userId,
                today.atStartOfDay(),
                today.plusDays(1).atStartOfDay()
            )
        );
        out.put(
            "mockScores",
            db.queryForList(
                "select id,score,submit_time from mock_exam where user_id=? and exam_status='SUBMITTED' order by submit_time desc limit 7",
                userId
            )
        );
        out.put(
            "interviews",
            db.queryForMap(
                "select count(*) as completed,coalesce(avg(score),0) as averageScore from interview_session where user_id=? and status='finished'",
                userId
            )
        );
        out.put(
            "tasks",
            db.queryForMap(
                "select coalesce(sum(t.task_status='DONE'),0) as done,coalesce(sum(t.task_status='TODO'),0) as todo"
                    + " from plan_task t join study_plan p on p.id=t.plan_id where p.user_id=?",
                userId
            )
        );
        out.put("ranking", ranking(today));
        out.put(
            "pendingEvents",
            value(
                "select count(*) from study_outbox o left join study_consumed_event c on c.event_id=o.event_id"
                    + " where o.user_id=? and c.event_id is null",
                userId
            )
        );
        out.put("updatedAt", Instant.now().toString());
        return out;
    }

    private List<Map<String, Object>> ranking(LocalDate date) {
        try {
            String key = "learning:rank:" + date;
            long pending = value(
                "select count(*) from study_outbox o left join study_consumed_event c on c.event_id=o.event_id"
                    + " where o.study_date=? and c.event_id is null",
                date
            );
            long students = value("select count(distinct user_id) from study_segment where study_date=?", date);
            Long cached = redis.opsForZSet().size(key);
            if (pending == 0 && cached != null && cached == students && students > 0) {
                // 读取排行榜，按秒数排序
                var scores = redis.opsForZSet().reverseRangeWithScores(key, 0, 9);
                if (scores != null && !scores.isEmpty()) {
                    List<Map<String, Object>> result = new ArrayList<>();
                    for (var score : scores) {
                        int id = Integer.parseInt(Objects.requireNonNull(score.getValue()));
                        var names = db.queryForList(
                            "select coalesce(nullif(real_name,''),user_name) as name from user where id=?",
                            id
                        );
                        result.add(
                            Map.of(
                                "user_id",
                                id,
                                "name",
                                names.isEmpty() ? "同学 " + id : names.get(0).get("name"),
                                "seconds",
                                score.getScore() == null ? 0 : score.getScore().longValue()
                            )
                        );
                    }
                    return result;
                }
            }
        } catch (RuntimeException ignored) {
            /* Cache misses and Redis outages fall back to durable facts. */
        }
        return db.queryForList(
            "select s.user_id,coalesce(nullif(u.real_name,''),u.user_name) as name,sum(s.seconds) as seconds"
                + " from study_segment s join user u on u.id=s.user_id where study_date=?"
                + " group by s.user_id,u.real_name,u.user_name order by seconds desc,s.user_id limit 10",
            date
        );
    }

    private long value(String sql, Object... args) {
        Long result = db.queryForObject(sql, Long.class, args);
        return result == null ? 0 : result;
    }
}
