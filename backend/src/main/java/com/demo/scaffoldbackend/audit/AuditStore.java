package com.demo.scaffoldbackend.audit;

import com.demo.scaffoldbackend.dashboard.DashboardEvents;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
public class AuditStore {
    private final JdbcTemplate db;
    private final ObjectProvider<DashboardEvents> events;

    public AuditStore(JdbcTemplate db, ObjectProvider<DashboardEvents> events) {
        this.db = db;
        this.events = events;
    }

    @PostConstruct
    public void initialize() {
        db.execute("create table if not exists platform_audit (id bigint auto_increment primary key, "
            + "kind varchar(16) not null, trace_id varchar(64) not null, actor varchar(100) not null, "
            + "module varchar(100) not null, action varchar(200) not null, outcome varchar(16) not null, "
            + "duration_ms bigint not null, detail text, created_at timestamp not null, "
            + "index audit_time(created_at), index audit_trace(trace_id))");
    }

    public void record(String kind, String trace, String actor, String module, String action,
        String outcome, long duration, String detail) {
        db.update("insert into platform_audit(kind,trace_id,actor,module,action,outcome,duration_ms,detail,created_at) "
            + "values (?,?,?,?,?,?,?,?,?)", kind, trace, actor, module, action, outcome, duration, detail,
            Timestamp.valueOf(LocalDateTime.now()));
        DashboardEvents publisher = events.getIfAvailable();
        if (publisher != null) {
            publisher.changed();
        }
    }

    public long errors() {
        return db.queryForObject("select count(*) from platform_audit where kind='ERROR' and created_at>=?",
            Long.class, Timestamp.valueOf(java.time.LocalDate.now().atStartOfDay()));
    }

    public Map<String, Object> list(String kind, String actor, String module, String outcome, String trace,
        LocalDateTime from, LocalDateTime to, int page) {
        StringBuilder where = new StringBuilder(" where kind=?");
        List<Object> args = new ArrayList<>();
        args.add(kind);
        for (var entry : Map.of("actor", actor, "module", module, "outcome", outcome, "trace_id", trace).entrySet()) {
            if (!entry.getValue().isBlank()) {
                where.append(" and ").append(entry.getKey()).append("=?");
                args.add(entry.getValue());
            }
        }
        if (from != null) { where.append(" and created_at>=?"); args.add(Timestamp.valueOf(from)); }
        if (to != null) { where.append(" and created_at<=?"); args.add(Timestamp.valueOf(to)); }
        long total = db.queryForObject("select count(*) from platform_audit" + where, Long.class, args.toArray());
        args.add(15);
        args.add((Math.max(1, Math.min(page, 100000)) - 1) * 15);
        return Map.of("total", total, "records", db.queryForList(
            "select * from platform_audit" + where + " order by id desc limit ? offset ?", args.toArray()),
            "todayErrors", errors());
    }
}
