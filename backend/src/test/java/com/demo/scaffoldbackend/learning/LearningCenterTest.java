package com.demo.scaffoldbackend.learning;

import com.demo.scaffoldbackend.common.exception.BusinessException;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LearningCenterTest {

    JdbcTemplate db;
    MutableClock clock;
    LearningSessionService service;
    TransactionTemplate tx;
    StringRedisTemplate redis;
    DataSourceTransactionManager manager;
    final String owner = "owner-token-for-tab-one";

    @BeforeEach
    void setup() throws Exception {
        var ds = new JdbcDataSource();
        ds.setURL(
            "jdbc:h2:mem:" +
                UUID.randomUUID() +
                ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=USER;DB_CLOSE_DELAY=-1"
        );
        db = new JdbcTemplate(ds);
        String schema = Files.readString(Path.of("../docs/sql/modules/06-learning-center.sql")).replace("\r\n", "\n");
        assertEquals(
            schema.replace("USE kaoyan;\n", ""),
            Files.readString(Path.of("src/main/resources/db/learning-center.sql")).replace("\r\n", "\n")
        );
        schema = schema.replaceAll("(?m)^--.*$", "").replace("USE kaoyan;", "").replace("SET NAMES utf8mb4;", "");
        for (String statement : schema.split(";")) if (!statement.isBlank()) db.execute(statement);
        db.execute(
            "create table mock_paper(id int primary key,duration_minutes int,duration_seconds int,exam_subject varchar(64) default '数学')"
        );
        db.execute(
            "create table mock_exam(id int primary key,user_id int,paper_id int,start_time timestamp,exam_status varchar(20),score double,submit_time timestamp)"
        );
        db.execute(
            "create table interview_session(id int primary key,user_id int,status varchar(20),create_time timestamp,score double)"
        );
        db.execute("create table practice_record(user_id int,is_correct int,answer_time timestamp)");
        db.execute("create table plan_task(plan_id int,task_status varchar(20))");
        db.execute("create table study_plan(id int,user_id int)");
        db.execute("create table user(id int,user_name varchar(50),real_name varchar(50))");
        db.update("insert into user values(1,'student','小明')");
        redis = mock(StringRedisTemplate.class, RETURNS_DEEP_STUBS);
        clock = new MutableClock(StudyTime.today().atTime(10, 0).atZone(StudyTime.ZONE).toInstant().toEpochMilli());
        service = new LearningSessionService(db, redis, clock);
        manager = new DataSourceTransactionManager(ds);
        tx = new TransactionTemplate(manager);
    }

    Map<String, Object> start(String source, Integer business, String token) {
        return tx.execute(status -> service.start(1, source, "数学", business, token));
    }

    Map<String, Object> action(Map<String, Object> session, String kind) {
        return tx.execute(status -> service.action(1, session.get("id").toString(), owner, kind));
    }

    long sum() {
        return db.queryForObject("select coalesce(sum(seconds),0) from study_segment", Long.class);
    }

    @Test
    void heartbeatPauseAndResumeExcludePause() {
        var session = start("PRACTICE", null, owner);
        clock.add(20);
        action(session, "heartbeat");
        clock.add(10);
        action(session, "pause");
        clock.add(600);
        start("PRACTICE", null, owner);
        clock.add(15);
        var ended = action(session, "end");
        assertEquals(45, sum());
        assertEquals(45, ((Number) ended.get("total_seconds")).longValue());
        action(session, "end");
        assertEquals(45, sum());
        assertEquals(3, db.queryForObject("select count(*) from study_outbox", Integer.class));
    }

    @Test
    void duplicateStartAndHeartbeatAreIdempotent() {
        var first = start("PRACTICE", null, owner);
        assertEquals(first.get("id"), start("PRACTICE", null, owner).get("id"));
        clock.add(20);
        action(first, "heartbeat");
        action(first, "heartbeat");
        assertEquals(20, sum());
    }

    @Test
    void otherTabsAndSourcesCannotOverlap() {
        start("PRACTICE", null, owner);
        assertThrows(BusinessException.class, () -> start("PRACTICE", null, "owner-token-for-tab-two"));
        assertEquals(1, db.queryForObject("select count(*) from study_session", Integer.class));
    }

    @Test
    void concurrentDevicesSerializeOnProfileRow() throws Exception {
        var pool = Executors.newFixedThreadPool(2);
        try {
            var latch = new CountDownLatch(1);
            var futures = new ArrayList<Future<Boolean>>();
            for (int i = 0; i < 2; i++) {
                final int index = i;
                futures.add(
                    pool.submit(() -> {
                        latch.await();
                        try {
                            start("PRACTICE", null, "concurrent-device-token-" + index);
                            return true;
                        } catch (BusinessException e) {
                            return false;
                        }
                    })
                );
            }
            latch.countDown();
            int won = 0;
            for (var f : futures) if (f.get(5, TimeUnit.SECONDS)) won++;
            assertEquals(1, won);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void disconnectDoesNotInventOfflineTime() {
        var s = start("PRACTICE", null, owner);
        clock.add(20);
        action(s, "heartbeat");
        clock.add(90);
        var paused = action(s, "heartbeat");
        assertEquals("PAUSED", paused.get("status"));
        assertEquals(20, sum());
        start("PRACTICE", null, owner);
        clock.add(5);
        action(s, "end");
        assertEquals(25, sum());
    }

    @Test
    void explicitNetworkSuspensionDiscardsEvenShortUnconfirmedGap() {
        var s = start("PRACTICE", null, owner);
        clock.add(20);
        action(s, "heartbeat");
        clock.add(30);
        action(s, "suspend");
        assertEquals(20, sum());
        start("PRACTICE", null, owner);
        clock.add(10);
        action(s, "end");
        assertEquals(30, sum());
    }

    @Test
    void midnightSplitsIntoCorrectShanghaiDates() {
        clock.now = Instant.parse("2026-12-12T15:59:50Z").toEpochMilli();
        var s = start("PRACTICE", null, owner);
        clock.add(20);
        action(s, "end");
        var rows = db.queryForList("select study_date,seconds from study_segment order by study_date");
        assertEquals(2, rows.size());
        assertEquals("2026-12-12", rows.get(0).get("study_date").toString());
        assertEquals(10, ((Number) rows.get(0).get("seconds")).longValue());
        assertEquals("2026-12-13", rows.get(1).get("study_date").toString());
        assertEquals(20, sum());
    }

    @Test
    void anotherUserCannotReadOrStopSession() {
        var s = start("PRACTICE", null, owner);
        clock.add(10);
        assertThrows(BusinessException.class, () ->
            tx.execute(status -> service.action(2, s.get("id").toString(), owner, "end"))
        );
        assertThrows(BusinessException.class, () ->
            tx.execute(status -> service.action(1, s.get("id").toString(), "other-token", "end"))
        );
        assertEquals(0, sum());
    }

    @Test
    void mockDeadlineCapsStudyAndRepeatEntryResumesSameRecord() {
        db.update("insert into mock_paper(id,duration_minutes) values(1,1)");
        db.update(
            "insert into mock_exam(id,user_id,paper_id,start_time,exam_status) values(1,1,1,?,'ONGOING')",
            Instant.ofEpochMilli(clock.now).atZone(StudyTime.ZONE).toLocalDateTime()
        );
        var s = start("MOCK", 1, owner);
        clock.add(20);
        action(s, "heartbeat");
        assertEquals(s.get("id"), start("MOCK", 1, owner).get("id"));
        clock.add(45);
        assertEquals("ENDED", action(s, "heartbeat").get("status"));
        assertEquals(60, sum());
    }

    @Test
    void mockSecondsDurationOverridesMinutes() {
        db.update("insert into mock_paper(id,duration_minutes,duration_seconds) values(1,1,30)");
        db.update(
            "insert into mock_exam(id,user_id,paper_id,start_time,exam_status) values(1,1,1,?,'ONGOING')",
            Instant.ofEpochMilli(clock.now).atZone(StudyTime.ZONE).toLocalDateTime()
        );
        var session = start("MOCK", 1, owner);
        clock.add(31);
        assertEquals("ENDED", action(session, "heartbeat").get("status"));
        assertEquals(30, sum());
    }

    void mockPaper(int minutes) {
        db.update("insert into mock_paper(id,duration_minutes) values(1,?)", minutes);
        db.update(
            "insert into mock_exam(id,user_id,paper_id,start_time,exam_status) values(1,1,1,?,'ONGOING')",
            Instant.ofEpochMilli(clock.now).atZone(StudyTime.ZONE).toLocalDateTime()
        );
    }

    @Test
    void mockExitAndDashboardRefreshNeverAccrueBackgroundTime() {
        mockPaper(10);
        clock.add(40);
        var session = start("MOCK", 1, owner);
        assertEquals(0, sum());
        clock.add(20);
        action(session, "heartbeat");
        clock.add(10);
        action(session, "pause");
        var statistics = new LearningStatisticsService(db, service, redis);
        clock.add(90);
        tx.executeWithoutResult(status -> service.current(1));
        assertEquals(30, statistics.todaySeconds(1));
        clock.add(90);
        tx.executeWithoutResult(status -> service.current(1));
        assertEquals(30, statistics.todaySeconds(1));
        start("MOCK", 1, owner);
        clock.add(20);
        action(session, "pause");
        assertEquals(50, sum());
    }

    @Test
    void mockEarlySubmissionExcludesGradingAndLaterVisits() {
        mockPaper(10);
        start("MOCK", 1, owner);
        clock.add(60);
        tx.executeWithoutResult(status -> service.finishBusiness(1, "MOCK", 1));
        var submitted = Instant.ofEpochMilli(clock.now).atZone(StudyTime.ZONE).toLocalDateTime();
        clock.add(120);
        db.update("update mock_exam set exam_status='SUBMITTED',submit_time=? where id=1", submitted);
        tx.executeWithoutResult(status -> service.current(1));
        assertEquals(60, sum());
    }

    @Test
    void failedSubmissionCanStartAnotherForegroundInterval() {
        mockPaper(10);
        start("MOCK", 1, owner);
        clock.add(30);
        tx.executeWithoutResult(status -> service.finishBusiness(1, "MOCK", 1));
        clock.add(10);
        var resumed = start("MOCK", 1, owner);
        clock.add(20);
        action(resumed, "heartbeat");
        assertEquals(50, sum());
    }

    @Test
    void oldAutonomousCountdownIsRetiredWithoutInventingNewTime() {
        mockPaper(10);
        long from = clock.now;
        tx.executeWithoutResult(status -> service.lock(1));
        db.update(
            "insert into study_session(id,user_id,source,subject,business_id,owner_token,status,started_ms,checkpoint_ms,total_seconds) values ('legacy',1,'MOCK','数学',1,'exam-countdown','RUNNING',?,?,20)",
            from,
            from + 20000
        );
        db.update(
            "insert into study_segment(id,session_id,user_id,study_date,source,subject,start_ms,end_ms,seconds) values ('old','legacy',1,?,'MOCK','数学',?,?,20)",
            StudyTime.today(),
            from,
            from + 20000
        );
        clock.add(60);
        assertNull(tx.execute(status -> service.current(1)));
        assertEquals(20, sum());
        var fresh = start("MOCK", 1, owner);
        clock.add(10);
        action(fresh, "pause");
        assertEquals(30, sum());
    }

    @Test
    void mockForegroundIntervalsSplitAcrossShanghaiMidnight() {
        clock.now = Instant.parse("2026-12-12T15:59:50Z").toEpochMilli();
        mockPaper(1);
        var session = start("MOCK", 1, owner);
        clock.add(20);
        action(session, "heartbeat");
        assertEquals(20, sum());
        assertEquals(2, db.queryForObject("select count(distinct study_date) from study_segment", Integer.class));
    }

    @Test
    void invalidOrFinishedBusinessCannotStart() {
        assertThrows(BusinessException.class, () -> start("MOCK", 999, owner));
        db.update(
            "insert into interview_session values(1,1,'finished',?,88)",
            Instant.ofEpochMilli(clock.now).atZone(StudyTime.ZONE).toLocalDateTime()
        );
        assertThrows(BusinessException.class, () -> start("INTERVIEW", 1, owner));
    }

    @Test
    void mysqlLocalDateTimeIsAcceptedInBothBusinessValidators() {
        var mysql = mock(JdbcTemplate.class);
        var started = Instant.ofEpochMilli(clock.now).atZone(StudyTime.ZONE).toLocalDateTime();
        when(mysql.queryForList(startsWith("select e.start_time"), eq(1), eq(1))).thenReturn(
            List.of(new HashMap<>(Map.of("start_time", started, "duration_minutes", 60, "exam_status", "ONGOING")))
        );
        when(mysql.queryForList(startsWith("select status,create_time"), eq(1), eq(1))).thenReturn(
            List.of(new HashMap<>(Map.of("create_time", started, "status", "ongoing")))
        );
        var validators = new LearningSessionService(mysql, redis, clock);
        Long mockEnd = org.springframework.test.util.ReflectionTestUtils.invokeMethod(
            validators,
            "validateBusiness",
            1,
            "MOCK",
            1,
            clock.now
        );
        Long interviewEnd = org.springframework.test.util.ReflectionTestUtils.invokeMethod(
            validators,
            "validateBusiness",
            1,
            "INTERVIEW",
            1,
            clock.now
        );
        assertEquals(clock.now + 3_600_000, mockEnd);
        assertEquals(mockEnd, interviewEnd);
        assertEquals(StudyTime.epochMillis(started), StudyTime.epochMillis(java.sql.Timestamp.valueOf(started)));
    }

    @Test
    void businessFinishSavesTailBeforeGrading() {
        db.update(
            "insert into interview_session values(1,1,'ongoing',?,null)",
            Instant.ofEpochMilli(clock.now).atZone(StudyTime.ZONE).toLocalDateTime()
        );
        start("INTERVIEW", 1, owner);
        clock.add(12);
        tx.executeWithoutResult(status -> service.finishBusiness(1, "INTERVIEW", 1));
        assertEquals(12, sum());
        assertNull(tx.execute(status -> service.current(1)));
    }

    @Test
    void transactionFailureRollsBackTimeAndOutboxTogether() {
        var s = start("PRACTICE", null, owner);
        clock.add(20);
        tx.executeWithoutResult(status -> {
            service.action(1, s.get("id").toString(), owner, "heartbeat");
            status.setRollbackOnly();
        });
        assertEquals(0, sum());
        assertEquals(0, db.queryForObject("select count(*) from study_outbox", Integer.class));
    }

    @Test
    void kafkaReplayUsesAbsoluteTotalsAndCanRebuildProjection() {
        var s = start("PRACTICE", null, owner);
        clock.add(20);
        action(s, "heartbeat");
        String event = db.queryForObject("select event_id from study_outbox limit 1", String.class);
        @SuppressWarnings("unchecked")
        KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
        when(kafka.send(anyString(), anyString(), anyString())).thenReturn(CompletableFuture.completedFuture(null));
        var pipeline = new LearningEventPipeline(db, kafka, redis, manager);
        pipeline.consume(event);
        pipeline.consume(event);
        assertEquals(20, db.queryForObject("select seconds from study_daily", Long.class));
        clock.add(20);
        action(s, "end");
        pipeline.consume(event);
        assertEquals(40, db.queryForObject("select seconds from study_daily", Long.class));
        assertEquals(1, db.queryForObject("select count(*) from study_consumed_event", Integer.class));
    }

    @Test
    void summaryUnifiesFactsAndStaysUsableBeforeKafkaConsumes() {
        var s = start("PRACTICE", null, owner);
        clock.add(60);
        action(s, "end");
        tx.executeWithoutResult(status -> service.goal(1, 1));
        var stats = new LearningStatisticsService(db, service, redis);
        var summary = stats.summary(1, 7);
        assertEquals(60L, summary.get("todaySeconds"));
        assertEquals(true, summary.get("achieved"));
        assertEquals(1, summary.get("streak"));
        assertEquals(1L, summary.get("pendingEvents"));
        assertEquals(60, stats.todaySeconds(null));
        assertEquals(60, stats.todaySeconds(1));
    }

    @Test
    void redisOutageDoesNotLoseConfirmedTime() {
        when(redis.opsForValue()).thenThrow(new IllegalStateException("cache offline"));
        var s = start("PRACTICE", null, owner);
        clock.add(20);
        action(s, "end");
        assertEquals(20, sum());
        var stats = new LearningStatisticsService(db, service, redis);
        assertEquals(20L, stats.summary(1, 7).get("todaySeconds"));
    }

    @Test
    void kafkaFailureLeavesDurableEventPending() {
        var s = start("PRACTICE", null, owner);
        clock.add(20);
        action(s, "end");
        @SuppressWarnings("unchecked")
        KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
        when(kafka.send(anyString(), anyString(), anyString())).thenReturn(
            CompletableFuture.failedFuture(new IllegalStateException("broker offline"))
        );
        new LearningEventPipeline(db, kafka, redis, manager).publish();
        assertEquals(0, db.queryForObject("select sent from study_outbox", Integer.class));
        assertEquals(20, sum());
    }

    @Test
    void consumerCacheFailureRemainsSafeToRetry() {
        var s = start("PRACTICE", null, owner);
        clock.add(20);
        action(s, "end");
        String event = db.queryForObject("select event_id from study_outbox", String.class);
        doThrow(new IllegalStateException("cache offline")).when(redis).expire(anyString(), any(Duration.class));
        var pipeline = new LearningEventPipeline(db, mock(KafkaTemplate.class), redis, manager);
        assertThrows(IllegalStateException.class, () -> pipeline.consume(event));
        assertThrows(IllegalStateException.class, () -> pipeline.consume(event));
        assertEquals(20, db.queryForObject("select seconds from study_daily", Long.class));
        assertEquals(1, db.queryForObject("select count(*) from study_consumed_event", Integer.class));
    }

    @Test
    void expiredInterviewCannotBeResumedFromPausedRecord() {
        db.update(
            "insert into interview_session values(1,1,'ongoing',?,null)",
            Instant.ofEpochMilli(clock.now).atZone(StudyTime.ZONE).toLocalDateTime()
        );
        var s = start("INTERVIEW", 1, owner);
        clock.add(10);
        action(s, "pause");
        db.update("update interview_session set status='abandoned' where id=1");
        assertNull(tx.execute(status -> service.current(1)));
        assertThrows(BusinessException.class, () -> start("INTERVIEW", 1, owner));
        assertEquals(10, sum());
    }

    @Test
    void calendarCoversWholeSelectedMonthIndependentlyOfTrendRange() {
        var stats = new LearningStatisticsService(db, service, redis);
        var summary = stats.summary(1, 7, YearMonth.of(2024, 2));
        var calendar = (List<Map<String, Object>>) summary.get("calendar");
        assertEquals(29, calendar.size());
        assertEquals("2024-02-01", calendar.get(0).get("date"));
        assertEquals("2024-02-29", calendar.get(28).get("date"));
        assertEquals(7, ((List<?>) summary.get("trend")).size());
        assertEquals("2024-02", summary.get("calendarMonth"));
    }

    @Test
    void calendarLightsOnlyDatesMeetingTheCurrentGoal() {
        var session = start("PRACTICE", null, owner);
        clock.add(60);
        action(session, "end");
        var stats = new LearningStatisticsService(db, service, redis);
        tx.executeWithoutResult(status -> service.goal(1, 1));
        var summary = stats.summary(1, 7, YearMonth.from(StudyTime.today()));
        var calendar = (List<Map<String, Object>>) summary.get("calendar");
        var today = calendar
            .stream()
            .filter(day -> day.get("date").equals(StudyTime.today().toString()))
            .findFirst()
            .orElseThrow();
        assertEquals(true, today.get("achieved"));
        assertEquals(
            1,
            calendar
                .stream()
                .filter(day -> Boolean.TRUE.equals(day.get("achieved")))
                .count()
        );
        tx.executeWithoutResult(status -> service.goal(1, 2));
        calendar = (List<Map<String, Object>>) stats.summary(1, 30, YearMonth.from(StudyTime.today())).get("calendar");
        assertTrue(calendar.stream().noneMatch(day -> Boolean.TRUE.equals(day.get("achieved"))));
    }

    static class MutableClock extends Clock {

        long now;

        MutableClock(long now) {
            this.now = now;
        }

        void add(int seconds) {
            now += seconds * 1000L;
        }

        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        public Clock withZone(ZoneId zone) {
            return this;
        }

        public Instant instant() {
            return Instant.ofEpochMilli(now);
        }

        public long millis() {
            return now;
        }
    }
}
