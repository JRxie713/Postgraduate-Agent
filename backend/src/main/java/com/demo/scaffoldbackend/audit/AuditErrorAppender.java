package com.demo.scaffoldbackend.audit;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.springframework.stereotype.Component;
import java.util.UUID;

/** Captures ERROR logs, including exceptions caught inside Kafka consumers. No request payload is stored. */
@Component
public class AuditErrorAppender extends AbstractAppender {
    private final AuditStore store;
    private final ThreadLocal<Boolean> recording = ThreadLocal.withInitial(() -> false);
    private final java.util.Map<String, Long> recent = new java.util.concurrent.ConcurrentHashMap<>();

    public AuditErrorAppender(AuditStore store) {
        super("AuditErrors", null, null, true, Property.EMPTY_ARRAY);
        this.store = store;
    }

    @PostConstruct
    public void attach() {
        start();
        ((org.apache.logging.log4j.core.Logger) LogManager.getRootLogger()).addAppender(this);
    }

    @PreDestroy
    public void detach() {
        ((org.apache.logging.log4j.core.Logger) LogManager.getRootLogger()).removeAppender(this);
        stop();
    }

    @Override
    public void append(LogEvent event) {
        boolean pushFailure = event.getLoggerName().endsWith("DashboardEvents") && event.getLevel().isMoreSpecificThan(Level.WARN);
        if ((!event.getLevel().isMoreSpecificThan(Level.ERROR) && !pushFailure) || recording.get()) {
            return;
        }
        recording.set(true);
        try {
            String trace = event.getContextData().getValue("traceId");
            if (trace == null) {
                long now = System.currentTimeMillis();
                Long previous = recent.put(event.getLoggerName(), now);
                if (previous != null && now - previous < 15000) {
                    return;
                }
                trace = UUID.randomUUID().toString();
            }
            StringBuilder detail = new StringBuilder(event.getLoggerName());
            if (event.getThrown() != null) {
                detail.append("\n").append(event.getThrown().getClass().getName());
                for (StackTraceElement frame : event.getThrown().getStackTrace()) {
                    detail.append("\n at ").append(frame);
                }
            }
            store.record("ERROR", trace, "system", event.getLoggerName().contains("kafka") ? "Kafka" : "系统",
                pushFailure ? "推送事件投递失败" : "系统异常", "FAILURE", 0, detail.toString());
        } catch (RuntimeException ignored) {
            // File logging remains available when the database is unavailable. Never recurse into logging.
        } finally {
            recording.remove();
        }
    }
}
