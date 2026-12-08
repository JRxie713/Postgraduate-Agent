package com.demo.scaffoldbackend.search.canal;

import com.alibaba.otter.canal.client.CanalConnector;
import com.alibaba.otter.canal.client.CanalConnectors;
import com.alibaba.otter.canal.protocol.CanalEntry;
import com.alibaba.otter.canal.protocol.Message;
import com.demo.scaffoldbackend.search.document.SearchDocument;
import com.demo.scaffoldbackend.search.service.EmbeddingService;
import com.demo.scaffoldbackend.search.sync.SearchDocumentConverter;
import com.google.protobuf.InvalidProtocolBufferException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;
import org.springframework.stereotype.Component;

import jakarta.annotation.PreDestroy;
import java.net.InetSocketAddress;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Canal 增量消费者：订阅 MySQL binlog，把搜索表的增删改实时同步到 ES。
 * <p>
 * - 独立后台线程，断线自动重连，canal-server 未启动时不阻断应用启动；
 * - 仅处理 question_content / school_major / policy_notice / interview_question_bank 四张表；
 * - INSERT/UPDATE → 按文档 id upsert；DELETE → 按文档 id 删除。
 */
@Component
public class CanalConsumer {

    private static final Logger log = LoggerFactory.getLogger(CanalConsumer.class);

    private final ElasticsearchOperations esOps;
    private final SearchDocumentConverter converter;
    private final EmbeddingService embeddingService;

    @Value("${canal.enabled:true}")
    private boolean enabled;

    @Value("${canal.server:127.0.0.1:11111}")
    private String server;

    @Value("${canal.destination:example}")
    private String destination;

    @Value("${canal.username:}")
    private String username;

    @Value("${canal.password:}")
    private String password;

    @Value("${canal.subscribe:kaoyan\\..*}")
    private String subscribe;

    @Value("${canal.batch-size:100}")
    private int batchSize;

    @Value("${canal.poll-interval-ms:1000}")
    private long pollIntervalMs;

    private final AtomicBoolean running = new AtomicBoolean(false);
    private ExecutorService executor;

    public CanalConsumer(ElasticsearchOperations esOps, SearchDocumentConverter converter,
                         EmbeddingService embeddingService) {
        this.esOps = esOps;
        this.converter = converter;
        this.embeddingService = embeddingService;
    }

    /** Spring 容器就绪后启动（由 CanalConsumerBoot 触发，避免依赖未就绪）。 */
    public void start() {
        if (!enabled) {
            log.info("[CANAL] 已禁用增量同步（canal.enabled=false）");
            return;
        }
        if (!running.compareAndSet(false, true)) {
            return;
        }
        executor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "canal-es-consumer");
            t.setDaemon(true);
            return t;
        });
        executor.submit(this::loop);
        log.info("[CANAL] 增量消费者已启动，目标 {} / {}", server, destination);
    }

    @PreDestroy
    public void stop() {
        running.set(false);
        if (executor != null) {
            executor.shutdownNow();
            try {
                executor.awaitTermination(3, TimeUnit.SECONDS);
            } catch (InterruptedException ignore) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private void loop() {
        while (running.get()) {
            CanalConnector connector = null;
            try {
                String[] hp = server.split(":");
                InetSocketAddress addr = new InetSocketAddress(hp[0], Integer.parseInt(hp[1].trim()));
                connector = CanalConnectors.newSingleConnector(addr, destination, username, password);
                connector.connect();
                connector.subscribe(subscribe);
                connector.rollback();
                log.info("[CANAL] 已连接 canal-server {}，订阅规则：{}", server, subscribe);

                while (running.get()) {
                    Message msg = connector.getWithoutAck(batchSize);
                    long batchId = msg.getId();
                    int size = msg.getEntries().size();
                    if (batchId == -1 || size == 0) {
                        Thread.sleep(pollIntervalMs);
                        continue;
                    }
                    try {
                        handleEntries(msg.getEntries());
                    } catch (Exception e) {
                        log.error("[CANAL] 处理批次失败：{}", e.getMessage());
                    }
                    connector.ack(batchId);
                }
            } catch (Exception e) {
                if (running.get()) {
                    log.warn("[CANAL] 连接/消费异常，5s 后重连：{}", e.getMessage());
                    try {
                        Thread.sleep(5000);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            } finally {
                if (connector != null) {
                    try {
                        connector.disconnect();
                    } catch (Exception ignore) {
                    }
                }
            }
        }
        log.info("[CANAL] 增量消费者已停止");
    }

    private void handleEntries(List<CanalEntry.Entry> entries) throws InvalidProtocolBufferException {
        for (CanalEntry.Entry entry : entries) {
            if (entry.getEntryType() != CanalEntry.EntryType.ROWDATA) {
                continue;
            }
            CanalEntry.RowChange rowChange = CanalEntry.RowChange.parseFrom(entry.getStoreValue());
            String table = entry.getHeader().getTableName();
            if (!SearchDocumentConverter.isSearchTable(table)) {
                continue;
            }
            CanalEntry.EventType eventType = rowChange.getEventType();
            for (CanalEntry.RowData rowData : rowChange.getRowDatasList()) {
                switch (eventType) {
                    case INSERT, UPDATE -> upsert(table, rowData.getAfterColumnsList());
                    case DELETE -> delete(table, rowData.getBeforeColumnsList());
                    default -> { /* 忽略其他事件 */ }
                }
            }
        }
    }

    private void upsert(String table, List<CanalEntry.Column> columns) {
        Map<String, Object> row = toRowMap(columns);
        SearchDocument doc = converter.fromRow(table, row);
        if (doc == null) {
            return;
        }
        // 增量单条计算语义向量（失败为 null，不影响落库）
        embeddingService.fillVectors(List.of(doc));
        esOps.save(doc);
        log.debug("[CANAL] upsert {} -> {}", table, doc.getId());
    }

    private void delete(String table, List<CanalEntry.Column> columns) {
        Map<String, Object> row = toRowMap(columns);
        String docType = SearchDocumentConverter.docTypeOf(table);
        Object id = row.get("id");
        if (docType == null || id == null) {
            return;
        }
        esOps.delete(docType + ":" + id, SearchDocument.class);
        log.debug("[CANAL] delete {} -> {}:{}", table, docType, id);
    }

    private Map<String, Object> toRowMap(List<CanalEntry.Column> columns) {
        Map<String, Object> map = new HashMap<>();
        for (CanalEntry.Column col : columns) {
            map.put(col.getName(), col.getIsNull() ? null : col.getValue());
        }
        return map;
    }
}
