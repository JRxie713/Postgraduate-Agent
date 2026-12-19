package com.demo.scaffoldbackend.learning;

import com.demo.scaffoldbackend.common.exception.BusinessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Duration;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** MySQL profile row serializes all devices; Redis is an expendable live-session mirror. */
@Service
@org.springframework.context.annotation.DependsOn("learningSchemaInitializer")
public class LearningSessionService {

    private final JdbcTemplate db;
    private final StringRedisTemplate redis;
    private final Clock clock;

    @Value("${interview.reminder.max-session-minutes:60}")
    private int maxInterviewMinutes = 60;

    @Autowired
    public LearningSessionService(JdbcTemplate db, StringRedisTemplate redis) {
        this(db, redis, Clock.systemUTC());
    }

    LearningSessionService(JdbcTemplate db, StringRedisTemplate redis, Clock clock) {
        this.db = db;
        this.redis = redis;
        this.clock = clock;
    }

    // 添加用户行锁
    void lock(int userId) {
        db.update("insert ignore into study_profile(user_id) values (?)", userId);
        db.queryForObject("select user_id from study_profile where user_id=? for update", Integer.class, userId);
        db.update(
            "update study_session set status='ENDED' where user_id=? and source='MOCK' and owner_token='exam-countdown' and status<>'ENDED'",
            userId
        );
    }

    @Transactional
    public Map<String, Object> start(int userId, String source, String subject, Integer businessId, String owner) {
        if (!Set.of("PRACTICE", "INTERVIEW", "MOCK").contains(source)) {
            throw new BusinessException(400, "未知学习来源");
        }
        if (owner == null || owner.length() < 16 || owner.length() > 64) {
            throw new BusinessException(
                400,
                "计时标识无效"
            );
        }
        if (subject == null) {
            subject = "";
        }
        if (subject.length() > 64) {
            throw new BusinessException(400, "科目名称过长");
        }
        lock(userId);
        long now = (clock.millis() / 1000) * 1000;
        Long deadline = validateBusiness(userId, source, businessId, now);
        List<Map<String, Object>> existing = db.queryForList(
            "select * from study_session where user_id=? and status in ('RUNNING','PAUSED') order by started_ms desc",
            userId
        );
        for (Map<String, Object> row : existing) {
            boolean same =
                source.equals(row.get("source")) &&
                Objects.equals(businessId, row.get("business_id")) &&
                (!"PRACTICE".equals(source) || Objects.equals(subject, row.get("subject")));
            boolean mine = owner.equals(row.get("owner_token"));
            if (
                "RUNNING".equals(row.get("status")) && now - num(row, "checkpoint_ms") <= StudyTime.HEARTBEAT_TIMEOUT_MS
            ) {
                if (same && mine) {
                    return row;
                }
                throw new BusinessException(409, "已有学习计时正在运行，请先暂停或结束（可能在其他标签页或设备）");
            }
            if (same) {
                db.update(
                    "update study_session set status='RUNNING', owner_token=?, checkpoint_ms=? where id=?",
                    owner,
                    now,
                    row.get("id")
                );
                return mirror(find(userId, String.valueOf(row.get("id"))));
            }
            db.update("update study_session set status='ENDED' where id=?", row.get("id"));
        }
        String id = UUID.randomUUID().toString();
        db.update(
            "insert into study_session(id,user_id,source,subject,business_id,owner_token,status,"
                + "started_ms,checkpoint_ms,deadline_ms) values (?,?,?,?,?,?,'RUNNING',?,?,?)",
            id,
            userId,
            source,
            subject,
            businessId,
            owner,
            now,
            now,
            deadline
        );
        return mirror(find(userId, id));
    }

    @Transactional
    public Map<String, Object> action(int userId, String id, String owner, String action) {
        if (!Set.of("heartbeat", "pause", "end", "suspend").contains(action)) {
            throw new BusinessException(
                400,
                "未知计时操作"
            );
        }
        lock(userId);
        Map<String, Object> row = find(userId, id);
        if (!Objects.equals(owner, row.get("owner_token"))) {
            throw new BusinessException(
                409,
                "计时已由其他页面接管，请刷新"
            );
        }
        if ("ENDED".equals(row.get("status"))) {
            return row;
        }
        long now = (clock.millis() / 1000) * 1000;
        long checkpoint = num(row, "checkpoint_ms");
        Long deadline = row.get("deadline_ms") == null ? null : num(row, "deadline_ms");
        if (
            !"PRACTICE".equals(row.get("source")) &&
            "RUNNING".equals(row.get("status")) &&
            (deadline == null || now < deadline)
        ) {
            // Closed business sessions cannot continue earning time via a stale browser.
            try {
                validateBusiness(
                    userId,
                    String.valueOf(row.get("source")),
                    ((Number) row.get("business_id")).intValue(),
                    now
                );
            } catch (BusinessException e) {
                action = "end";
                now = checkpoint;
            }
        }
        // 后端根据检查点计算时长
        long end =
            "RUNNING".equals(row.get("status")) && !"suspend".equals(action)
                ? StudyTime.confirmedEnd(checkpoint, now, deadline)
                : checkpoint;
        long added = 0;
        for (StudyTime.Slice slice : StudyTime.split(checkpoint, end)) {
            String event = UUID.randomUUID().toString();
            db.update(
                "insert into study_segment(id,session_id,user_id,study_date,source,subject,start_ms,end_ms,seconds) values (?,?,?,?,?,?,?,?,?)",
                event,
                id,
                userId,
                slice.date(),
                row.get("source"),
                row.get("subject"),
                slice.start(),
                slice.end(),
                slice.seconds()
            );
            db.update(
                "insert into study_outbox(event_id,user_id,study_date) values (?,?,?)",
                event,
                userId,
                slice.date()
            );
            added += slice.seconds();
        }
        boolean expired = now - checkpoint > StudyTime.HEARTBEAT_TIMEOUT_MS;
        String status =
            "end".equals(action) || (deadline != null && now >= deadline)
                ? "ENDED"
                : "pause".equals(action) || "suspend".equals(action) || expired || "PAUSED".equals(row.get("status"))
                  ? "PAUSED"
                  : "RUNNING";
        db.update(
            "update study_session set total_seconds=total_seconds+?, checkpoint_ms=?,status=? where id=?",
            added,
            "RUNNING".equals(status) ? checkpoint + added * 1000 : now,
            status,
            id
        );
        return mirror(find(userId, id));
    }

    @Transactional
    public Map<String, Object> current(int userId) {
        lock(userId);
        // No unconfirmed tail is invented when the browser disappears.
        db.update(
            "update study_session set status='PAUSED' where user_id=? and status='RUNNING' and checkpoint_ms<?",
            userId,
            clock.millis() - StudyTime.HEARTBEAT_TIMEOUT_MS
        );
        db.update(
            "update study_session set status='ENDED' where user_id=? and deadline_ms<=? and status in ('RUNNING','PAUSED')",
            userId,
            clock.millis()
        );
        List<Map<String, Object>> rows = db.queryForList(
            "select * from study_session where user_id=? and status in ('RUNNING','PAUSED') order by started_ms desc limit 1",
            userId
        );
        if (rows.isEmpty()) {
            return null;
        }
        var row = rows.get(0);
        if (!"PRACTICE".equals(row.get("source"))) {
            try {
                validateBusiness(
                    userId,
                    String.valueOf(row.get("source")),
                    ((Number) row.get("business_id")).intValue(),
                    clock.millis()
                );
            } catch (BusinessException e) {
                db.update("update study_session set status='ENDED' where id=?", row.get("id"));
                return null;
            }
        }
        return row;
    }

    @Transactional
    public void goal(int userId, int minutes) {
        if (minutes < 1 || minutes > 720) {
            throw new BusinessException(400, "每日目标须在 1 到 720 分钟之间");
        }
        lock(userId);
        db.update("update study_profile set goal_minutes=? where user_id=?", minutes, userId);
    }

    @Transactional
    public void finishBusiness(int userId, String source, int businessId) {
        lock(userId);
        for (var row : db.queryForList(
            "select id,owner_token from study_session where user_id=? and source=? and business_id=? and status in ('RUNNING','PAUSED')",
            userId,
            source,
            businessId
        )) {
            action(userId, String.valueOf(row.get("id")), String.valueOf(row.get("owner_token")), "end");
        }
    }

    private Long validateBusiness(int userId, String source, Integer businessId, long now) {
        if ("PRACTICE".equals(source)) {
            return null;
        }
        if (businessId == null) {
            throw new BusinessException(400, "请先开始面试或模考");
        }
        List<Map<String, Object>> rows;
        if ("MOCK".equals(source)) {
            rows = db.queryForList(
                "select e.start_time,p.duration_minutes,p.duration_seconds,e.exam_status from mock_exam e join mock_paper p"
                    + " on p.id=e.paper_id where e.id=? and e.user_id=?",
                businessId,
                userId
            );
            if (
                rows.isEmpty() || !"ONGOING".equalsIgnoreCase(String.valueOf(rows.get(0).get("exam_status")))
            ) {
                throw new BusinessException(409, "考试已结束");
            }
            Map<String, Object> r = rows.get(0);
            Number durationSeconds = (Number) r.get("duration_seconds");
            long durationMillis = durationSeconds != null && durationSeconds.longValue() > 0
                ? durationSeconds.longValue() * 1000
                : ((Number) r.get("duration_minutes")).longValue() * 60_000;
            long end = StudyTime.epochMillis(r.get("start_time")) + durationMillis;
            if (now >= end) {
                throw new BusinessException(409, "考试时间已到");
            }
            return end;
        }
        rows = db.queryForList(
            "select status,create_time from interview_session where id=? and user_id=?",
            businessId,
            userId
        );
        if (
            rows.isEmpty() || !"ongoing".equalsIgnoreCase(String.valueOf(rows.get(0).get("status")))
        ) {
            throw new BusinessException(409, "面试已结束");
        }
        long end = StudyTime.epochMillis(rows.get(0).get("create_time")) + maxInterviewMinutes * 60_000L;
        if (now >= end) {
            throw new BusinessException(409, "面试时间已到");
        }
        return end;
    }

    private Map<String, Object> find(int userId, String id) {
        List<Map<String, Object>> rows = db.queryForList(
            "select * from study_session where id=? and user_id=?",
            id,
            userId
        );
        if (rows.isEmpty()) {
            throw new BusinessException(404, "计时记录不存在");
        }
        return rows.get(0);
    }

    private Map<String, Object> mirror(Map<String, Object> row) {
        try {
            redis
                .opsForValue()
                .set(
                    "learning:active:" + row.get("user_id"),
                    row.get("id") + "|" + row.get("status"),
                    Duration.ofSeconds(90)
                );
        } catch (RuntimeException ignored) {
            /* Durable session remains usable if cache is unavailable. */
        }
        return row;
    }

    static long num(Map<String, Object> row, String key) {
        return ((Number) row.get(key)).longValue();
    }
}
