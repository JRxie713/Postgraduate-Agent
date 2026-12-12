package com.demo.scaffoldbackend.learning;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.util.Properties;
import java.util.Map;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;

/** Opt-in read-only test against the local MySQL driver, without changing business data. */
@EnabledIfEnvironmentVariable(named = "LEARNING_MYSQL_SMOKE", matches = "true")
class MySqlLearningCompatibilityTest {

    private JdbcTemplate database() throws Exception {
        var config = new Properties();
        try (var reader = Files.newBufferedReader(Path.of(".env"))) {
            config.load(reader);
        }
        var source = new DriverManagerDataSource(
            config.getProperty(
                "DB_URL",
                "jdbc:mysql://127.0.0.1:" +
                    config.getProperty("DB_PORT", "3380") +
                    "/kaoyan?serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true"
            ),
            config.getProperty("DB_USERNAME"),
            config.getProperty("DB_PASSWORD")
        );
        return new JdbcTemplate(source);
    }

    @Test
    void actualMySqlDatetimeValuesAreAccepted() throws Exception {
        var db = database();
        var row = db.queryForMap(
            "select cast('2026-12-12 10:00:00' as datetime) as start_time, cast('2026-12-12 11:00:00' as datetime) as create_time"
        );
        System.out.println("Actual MySQL DATETIME Java type: " + row.get("start_time").getClass().getName());
        assertEquals(
            StudyTime.epochMillis(LocalDateTime.of(2026, 12, 12, 10, 0)),
            StudyTime.epochMillis(row.get("start_time"))
        );
        assertEquals(
            3_600_000,
            StudyTime.epochMillis(row.get("create_time")) - StudyTime.epochMillis(row.get("start_time"))
        );
    }

    @Test
    void startEndpointsUseActualMySqlAndRollbackAllTestWrites() throws Exception {
        var db = database();
        var users = db.queryForList("select id from user where user_name='test1'");
        org.junit.jupiter.api.Assumptions.assumeFalse(users.isEmpty(), "Local test1 account is absent");
        int userId = ((Number) users.get(0).get("id")).intValue();
        var redis = mock(StringRedisTemplate.class, RETURNS_DEEP_STUBS);
        var service = new LearningSessionService(db, redis);
        var mvc = MockMvcBuilders.standaloneSetup(
            new LearningController(service, new LearningStatisticsService(db, service, redis))
        )
            .setControllerAdvice(new com.demo.scaffoldbackend.common.exception.GlobalExceptionHandler())
            .build();
        var tx = new TransactionTemplate(
            new DataSourceTransactionManager(java.util.Objects.requireNonNull(db.getDataSource()))
        );
        try {
            SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(String.valueOf(userId), "test", java.util.List.of())
            );
            int checked = 0;
            for (var entry : Map.of("INTERVIEW", "interview_session", "MOCK", "mock_exam").entrySet()) {
                var rows = db.queryForList(
                    "select id from " + entry.getValue() + " where user_id=? order by id desc limit 1",
                    userId
                );
                if (rows.isEmpty()) continue;
                String body =
                    "{\"source\":\"" +
                    entry.getKey() +
                    "\",\"businessId\":" +
                    rows.get(0).get("id") +
                    ",\"subject\":\"\",\"ownerToken\":\"mysql-compatibility-test-owner\"}";
                String response = tx.execute(status -> {
                    try {
                        return mvc
                            .perform(post("/api/learning/sessions").contentType("application/json").content(body))
                            .andReturn()
                            .getResponse()
                            .getContentAsString();
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    } finally {
                        status.setRollbackOnly();
                    }
                });
                var result = new tools.jackson.databind.ObjectMapper().readTree(response);
                int code = result.get("code").asInt();
                assertTrue(code == 200 || code == 409, entry.getKey() + " endpoint returned " + response);
                System.out.println(
                    "Actual MySQL " + entry.getKey() + " start endpoint code: " + code + " (writes rolled back)"
                );
                checked++;
            }
            org.junit.jupiter.api.Assumptions.assumeTrue(checked > 0, "No local business records");
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
