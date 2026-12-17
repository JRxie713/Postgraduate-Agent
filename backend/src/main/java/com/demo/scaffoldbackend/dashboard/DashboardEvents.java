package com.demo.scaffoldbackend.dashboard;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** Kafka broadcasts invalidation events; each node pushes authorized snapshots to its local clients. */
@Service("dashboardEvents")
public class DashboardEvents {
    public static final String TOPIC = "dashboard-updates";
    private static final Logger log = LoggerFactory.getLogger(DashboardEvents.class);
    private final KafkaTemplate<String, String> kafka;
    private final AtomicBoolean pending = new AtomicBoolean();
    private final Map<SseEmitter, Client> clients = new ConcurrentHashMap<>();
    private final String nodeGroup = "dashboard-sse-" + UUID.randomUUID();
    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(2, task -> {
        Thread thread = new Thread(task, "dashboard-push");
        thread.setDaemon(true);
        return thread;
    });

    public DashboardEvents(KafkaTemplate<String, String> kafka) {
        this.kafka = kafka;
    }

    public String getNodeGroup() {
        return nodeGroup;
    }

    @PostConstruct
    public void start() {
        scheduler.scheduleWithFixedDelay(this::publish, 500, 500, TimeUnit.MILLISECONDS);
        scheduler.scheduleWithFixedDelay(this::flush, 500, 500, TimeUnit.MILLISECONDS);
    }

    @PreDestroy
    public void stop() {
        scheduler.shutdownNow();
        clients.keySet().forEach(SseEmitter::complete);
        clients.clear();
    }

    public void changed() {
        pending.set(true);
    }

    // Coalesce bursts of writes. Failed sends stay pending and retry without failing business requests.
    public void publish() {
        if (!pending.compareAndSet(true, false)) {
            return;
        }
        try {
            kafka.send(TOPIC, "snapshot", "changed").whenComplete((result, failure) -> {
                if (failure != null) {
                    pending.set(true);
                    log.warn("大屏更新事件投递失败，将重试", failure);
                }
            });
        } catch (RuntimeException failure) {
            pending.set(true);
            log.warn("大屏更新事件尚未投递，将重试", failure);
        }
    }

    // Every application instance must receive the event, rather than load-balancing it across SSE nodes.
    // __listener refers to this instance without resolving its still-initializing Spring bean again.
    @KafkaListener(topics = TOPIC, groupId = "#{__listener.nodeGroup}",
        properties = {"auto.offset.reset=latest"})
    public void consume(String event) {
        clients.values().forEach(client -> client.dirty.set(true));
    }

    public SseEmitter connect(Supplier<Object> snapshot, BooleanSupplier authorized) {
        SseEmitter emitter = new SseEmitter(30 * 60 * 1000L);
        Client client = new Client(emitter, snapshot, authorized);
        clients.put(emitter, client);
        emitter.onCompletion(() -> clients.remove(emitter));
        emitter.onTimeout(() -> {
            clients.remove(emitter);
            emitter.complete();
        });
        emitter.onError(failure -> clients.remove(emitter));
        return emitter;
    }

    // Only dirty subscriptions query data. Heartbeats keep the transport alive; they do not poll statistics.
    public void flush() {
        long now = System.currentTimeMillis();
        clients.values().forEach(client -> {
            boolean dirty = client.dirty.getAndSet(false);
            if (!dirty && now - client.lastSent < 20_000) {
                return;
            }
            try {
                if (!client.authorized.getAsBoolean()) {
                    client.emitter.send(SseEmitter.event().name("expired").data("expired"));
                    clients.remove(client.emitter);
                    client.emitter.complete();
                    return;
                }
                if (dirty) {
                    client.emitter.send(SseEmitter.event().name("snapshot").data(client.snapshot.get()));
                } else {
                    client.emitter.send(SseEmitter.event().comment("heartbeat"));
                }
                client.lastSent = now;
            } catch (Exception failure) {
                if (failure instanceof RuntimeException) {
                    log.warn("大屏数据快照推送失败", failure);
                }
                clients.remove(client.emitter);
                client.emitter.completeWithError(failure);
            }
        });
    }

    @Scheduled(cron = "0 0 0 * * *", zone = "Asia/Shanghai")
    public void rollover() {
        changed();
    }

    private static class Client {
        final SseEmitter emitter;
        final Supplier<Object> snapshot;
        final BooleanSupplier authorized;
        final AtomicBoolean dirty = new AtomicBoolean(true);
        long lastSent;

        Client(SseEmitter emitter, Supplier<Object> snapshot, BooleanSupplier authorized) {
            this.emitter = emitter;
            this.snapshot = snapshot;
            this.authorized = authorized;
        }
    }
}
