package com.demo.scaffoldbackend.controller;

import com.demo.scaffoldbackend.learning.LearningStatisticsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class DashboardManagementTest {
    JdbcTemplate jdbc;
    DashboardController controller;

    @BeforeEach
    void setup() {
        jdbc = new JdbcTemplate(
            new DriverManagerDataSource(
                "jdbc:h2:mem:" + UUID.randomUUID()
                    + ";MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=USER",
                "sa",
                ""
            )
        );
        jdbc.execute("create table user (id int primary key, user_role varchar(30), create_time timestamp)");
        jdbc.execute("create table school_major (school varchar(100))");
        jdbc.execute("create table question_content (id int)");
        jdbc.execute("create table policy_notice (id int)");
        controller = new DashboardController(
            jdbc,
            mock(StringRedisTemplate.class),
            mock(LearningStatisticsService.class)
        );
    }

    @SuppressWarnings("unchecked")
    Map<String, Object> statistics() {
        return ReflectionTestUtils.invokeMethod(controller, "managementStatistics");
    }

    @Test
    @SuppressWarnings("unchecked")
    void registrationWindowIncludesBothBoundariesAndFillsMissingDays() {
        LocalDate today = LocalDate.now();
        LocalDate[] dates = {
            today.minusDays(30),
            today.minusDays(29),
            today.minusDays(1),
            today,
            today.plusDays(1)
        };
        for (int i = 0; i < dates.length; i++) {
            jdbc.update("insert into user values (?, 'STUDENT', ?)", i, dates[i].atStartOfDay());
        }
        Map<String, Object> result = statistics();
        assertEquals(1L, result.get("todayNewUsers"));
        List<Map<String, Object>> days = (List<Map<String, Object>>) result.get("registrations");
        assertEquals(30, days.size());
        assertEquals(today.minusDays(29).toString(), days.get(0).get("date"));
        assertEquals(1L, days.get(0).get("count"));
        assertEquals(0L, days.get(1).get("count"));
        assertEquals(today.toString(), days.get(29).get("date"));
        assertEquals(
            3L,
            days.stream()
                .mapToLong(day -> ((Number) day.get("count")).longValue())
                .sum()
        );
    }

    @Test
    @SuppressWarnings("unchecked")
    void resourcesDeduplicateSchoolsAndRolesKeepUnclassifiedUsers() {
        jdbc.update("insert into school_major values ('院校甲'), ('院校甲'), ('院校乙'), (''), (null)");
        jdbc.update("insert into question_content values (1), (2)");
        jdbc.update("insert into policy_notice values (1)");
        jdbc.update(
            "insert into user values (1, 'ADMIN', current_timestamp), "
                + "(2, null, current_timestamp), (3, '', current_timestamp)"
        );
        Map<String, Object> result = statistics();
        Map<String, Object> resources = (Map<String, Object>) result.get("resources");
        assertEquals(2L, resources.get("schools"));
        assertEquals(5L, resources.get("majors"));
        assertEquals(2L, resources.get("questions"));
        assertEquals(1L, resources.get("policies"));
        List<Map<String, Object>> roles = (List<Map<String, Object>>) result.get("roles");
        assertEquals(2, roles.size());
        assertTrue(
            roles.stream().anyMatch(role ->
                "UNKNOWN".equals(role.get("name"))
                    && ((Number) role.get("value")).longValue() == 2
            )
        );
    }

    @Test
    @SuppressWarnings("unchecked")
    void emptyDatabaseReturnsZeroCountsAndThirtyDays() {
        Map<String, Object> result = statistics();
        assertEquals(0L, result.get("todayNewUsers"));
        assertTrue(((List<?>) result.get("roles")).isEmpty());
        List<Map<String, Object>> days = (List<Map<String, Object>>) result.get("registrations");
        assertEquals(30, days.size());
        assertTrue(days.stream().allMatch(day -> Long.valueOf(0).equals(day.get("count"))));
    }
}
