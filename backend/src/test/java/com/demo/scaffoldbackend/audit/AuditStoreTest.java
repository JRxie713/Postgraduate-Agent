package com.demo.scaffoldbackend.audit;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import com.demo.scaffoldbackend.dashboard.DashboardEvents;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class AuditStoreTest {
    @Test
    @SuppressWarnings("unchecked")
    void persistsFiltersPaginatesAndKeepsExceptionDetails() {
        var db = new JdbcTemplate(new DriverManagerDataSource(
            "jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE", "sa", ""));
        var store = new AuditStore(db, new StaticListableBeanFactory().getBeanProvider(DashboardEvents.class));
        store.initialize();
        for (int i = 0; i < 17; i++) {
            store.record("OPERATION", "trace-" + i, "admin", "user", "PUT /api/user/1", "SUCCESS", 5, "");
        }
        store.record("ERROR", "failed-trace", "system", "Kafka", "消费失败", "FAILURE", 0, "stack frame");
        var first = store.list("OPERATION", "admin", "user", "SUCCESS", "", null, null, 1);
        assertEquals(17L, first.get("total"));
        assertEquals(15, ((List<?>) first.get("records")).size());
        assertEquals(2, ((List<?>) store.list("OPERATION", "admin", "", "", "", null, null, 2).get("records")).size());
        assertEquals(0L, store.list("OPERATION", "' or 1=1 --", "", "", "", null, null, 1).get("total"));
        var errors = store.list("ERROR", "", "Kafka", "", "failed-trace", LocalDateTime.now().minusDays(1), null, 1);
        assertEquals(1L, errors.get("total"));
        assertEquals(1L, errors.get("todayErrors"));
        assertEquals("stack frame", ((List<Map<String, Object>>) errors.get("records")).get(0).get("detail"));
    }
}
