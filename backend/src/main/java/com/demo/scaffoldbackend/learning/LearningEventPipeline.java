package com.demo.scaffoldbackend.learning;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.time.Duration;
import com.demo.scaffoldbackend.dashboard.DashboardEvents;

/** Transactional outbox + at-least-once delivery + idempotent absolute projections. */
@Component
@org.springframework.context.annotation.DependsOn("learningSchemaInitializer")
public class LearningEventPipeline {

    private static final Logger log = LoggerFactory.getLogger(LearningEventPipeline.class);
    private final JdbcTemplate db;
    private final KafkaTemplate<String, String> kafka;
    private final StringRedisTemplate redis;
    private final TransactionTemplate tx;

    public LearningEventPipeline(
        JdbcTemplate db,
        KafkaTemplate<String, String> kafka,
        StringRedisTemplate redis,
        PlatformTransactionManager manager
    ) {
        this.db = db;
        this.kafka = kafka;
        this.redis = redis;
        this.tx = new TransactionTemplate(manager);
        this.tx.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    // 定时将学习时长事件从数据库中取出并发送到 Kafka
    @Scheduled(fixedDelay = 5000, initialDelay = 15000)
    public void publish() {
        try {
            for (var event : db.queryForList(
                "select o.event_id,o.user_id from study_outbox o left join study_consumed_event c"
                    + " on c.event_id=o.event_id where c.event_id is null and o.last_sent_ms<?"
                    + " order by o.created_at limit 50",
                System.currentTimeMillis() - 60_000
            )) {
                kafka
                    .send(
                        LearningKafkaConfig.TOPIC,
                        String.valueOf(event.get("user_id")),
                        String.valueOf(event.get("event_id"))
                    )
                    .get(3, TimeUnit.SECONDS);
                db.update(
                    "update study_outbox set sent=1,last_sent_ms=? where event_id=?",
                    System.currentTimeMillis(),
                    event.get("event_id")
                );
            }
        } catch (Exception e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            log.warn("学习时长事件尚未投递，将自动重试: {}", e.getMessage());
        }
    }

    /**
     * 消费 Kafka 中的学习时长事件，更新用户的学习时长，并更新 consumed_event 表。
     * 消费者组：learning-center-v1
     * 消费者工厂：learningKafkaFactory
     */
    @KafkaListener(
        topics = LearningKafkaConfig.TOPIC,
        groupId = "learning-center-v1",
        containerFactory = "learningKafkaFactory"
    )
    public void consume(String eventId) {
        Map<String, Object> projection = tx.execute(status -> {
            // 获取学习时长事件
            var events = db.queryForList("select user_id,study_date from study_outbox where event_id=?", eventId);
            if (events.isEmpty()) {
                throw new IllegalStateException("Unknown learning event: " + eventId);
            }
            var event = events.get(0);
            db.queryForObject(
                "select user_id from study_profile where user_id=? for update",
                Integer.class,
                event.get("user_id")
            );
            // Recompute from facts: safe for repeats, out-of-order delivery, and Kafka replay.
            Long seconds = db.queryForObject(
                "select coalesce(sum(seconds),0) from study_segment where user_id=? and study_date=?",
                Long.class,
                event.get("user_id"),
                event.get("study_date")
            );
            db.update(
                "insert into study_daily(user_id,study_date,seconds) values (?,?,?) on duplicate key update seconds=?",
                event.get("user_id"),
                event.get("study_date"),
                seconds,
                seconds
            );
            db.update("insert ignore into study_consumed_event(event_id) values (?)", eventId);
            event.put("seconds", seconds);
            return event;
        });
        if (projection == null) {
            return;
        }
        String key = "learning:rank:" + projection.get("study_date");
        // 把用户ID和当天累计秒数写进 Redis
        redis.execute(
            new org.springframework.data.redis.core.script.DefaultRedisScript<>(
                "local old=redis.call('zscore',KEYS[1],ARGV[1]);"
                    + " if not old or tonumber(old)<=tonumber(ARGV[2])"
                    + " then redis.call('zadd',KEYS[1],ARGV[2],ARGV[1]) end; return 1",
                Long.class
            ),
            List.of(key),
            String.valueOf(projection.get("user_id")),
            String.valueOf(projection.get("seconds"))
        );
        redis.expire(key, Duration.ofDays(32));
        // Notify only after both durable statistics and the ranking projection are updated.
        kafka.send(DashboardEvents.TOPIC, "snapshot", "changed").join();
    }
}
