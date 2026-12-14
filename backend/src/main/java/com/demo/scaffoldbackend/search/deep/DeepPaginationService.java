package com.demo.scaffoldbackend.search.deep;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch.core.BulkResponse;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import co.elastic.clients.elasticsearch.core.bulk.BulkResponseItem;
import co.elastic.clients.elasticsearch.core.search.Hit;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 深分页演示：独立索引 kaoyan_deep_demo，seq 为 1..N 的连续整数。
 * <p>
 * 对比两种分页：
 * 1. from/size：超过 index.max_result_window（默认 10000）直接报错；
 * 2. search_after：按 seq 排序，直接以 seq=4100000 为锚点取后面的 10 条，O(1) 跳转。
 */
@Slf4j
@Service
public class DeepPaginationService {

    public static final String INDEX = "kaoyan_deep_demo";

    private final ElasticsearchClient esClient;
    private final ObjectMapper objectMapper;

    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicLong indexed = new AtomicLong(0);
    private volatile long totalTarget = 0;
    private volatile long startedAt = 0;

    public DeepPaginationService(ElasticsearchClient esClient, ObjectMapper objectMapper) {
        this.esClient = esClient;
        this.objectMapper = objectMapper;
    }

    // ==================== 异步生成数据 ====================

    public Map<String, Object> startGenerate(long total, int batchSize, int threads) {
        if (total <= 0) {
            throw new IllegalArgumentException("total 必须大于 0");
        }
        if (!running.compareAndSet(false, true)) {
            Map<String, Object> busy = new LinkedHashMap<>();
            busy.put("started", false);
            busy.put("message", "已有生成任务在运行，请等待完成");
            busy.put("indexed", indexed.get());
            busy.put("total", totalTarget);
            return busy;
        }
        indexed.set(0);
        totalTarget = total;
        startedAt = System.currentTimeMillis();

        int bs = batchSize <= 0 ? 5000 : Math.min(batchSize, 20000);
        int th = threads <= 0 ? 6 : Math.min(threads, 16);

        Thread worker = new Thread(() -> runGenerate(total, bs, th), "deep-index-generator");
        worker.setDaemon(true);
        worker.start();

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("started", true);
        data.put("index", INDEX);
        data.put("total", total);
        data.put("batchSize", bs);
        data.put("threads", th);
        data.put("message", "已开始后台写入，进度见 GET /api/search/deep/progress");
        return data;
    }

    private void runGenerate(long total, int batchSize, int threads) {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        long begin = System.currentTimeMillis();
        try {
            resetIndex(total);
            long per = total / threads;
            for (int t = 0; t < threads; t++) {
                long start = t * per + 1;
                long end = (t == threads - 1) ? total : (t + 1) * per;
                pool.submit(() -> bulkRange(start, end, batchSize));
            }
            pool.shutdown();
            pool.awaitTermination(6, TimeUnit.HOURS);
            restoreRefreshInterval();
            esClient.indices().refresh(r -> r.index(INDEX));
            long cost = System.currentTimeMillis() - begin;
            log.info("[DEEP] 生成完成：{} 条，耗时 {} 秒，平均 {} 条/秒",
                    indexed.get(), cost / 1000,
                    indexed.get() * 1000 / Math.max(cost, 1));
        } catch (Exception e) {
            log.error("[DEEP] 生成失败：{}", e.getMessage(), e);
        } finally {
            pool.shutdownNow();
            running.set(false);
        }
    }

    private void resetIndex(long total) throws Exception {
        try {
            if (esClient.indices().exists(e -> e.index(INDEX)).value()) {
                esClient.indices().delete(d -> d.index(INDEX));
            }
        } catch (IOException ignore) {
            // 索引不存在时忽略
        }
        String body = "{"
                + "\"settings\":{"
                + "\"number_of_shards\":1,"
                + "\"number_of_replicas\":0,"
                + "\"refresh_interval\":\"-1\","
                + "\"translog.durability\":\"async\","
                + "\"translog.sync_interval\":\"30s\""
                + "},"
                + "\"mappings\":{\"properties\":{"
                + "\"seq\":{\"type\":\"long\"},"
                + "\"title\":{\"type\":\"text\"},"
                + "\"content\":{\"type\":\"text\"},"
                + "\"ts\":{\"type\":\"long\"}"
                + "}}}";
        esClient.indices().create(c -> c.index(INDEX).withJson(new StringReader(body)));
        log.info("[DEEP] 索引 {} 已重建，目标写入 {} 条", INDEX, total);
    }

    private void bulkRange(long from, long to, int batchSize) {
        for (long cursor = from; cursor <= to; cursor += batchSize) {
            final long start = cursor;
            final long end = Math.min(to, start + batchSize - 1);
            try {
                BulkResponse resp = esClient.bulk(b -> {
                    for (long seq = start; seq <= end; seq++) {
                        final long id = seq;
                        final Map<String, Object> doc = buildDoc(id);
                        b.operations(op -> op.index(idx -> idx
                                .index(INDEX)
                                .id(String.valueOf(id))
                                .document(doc)));
                    }
                    return b;
                });
                if (resp.errors()) {
                    for (BulkResponseItem item : resp.items()) {
                        if (item.error() != null) {
                            log.warn("[DEEP] 写入失败 id={}：{}", item.id(), item.error().reason());
                            break;
                        }
                    }
                }
                long done = indexed.addAndGet(end - start + 1);
                if (done % 200000 < batchSize) {
                    log.info("[DEEP] 进度 {}/{}（{}%）", done, totalTarget,
                            done * 100 / Math.max(totalTarget, 1));
                }
            } catch (Exception e) {
                log.error("[DEEP] 批次 {}-{} 写入异常：{}", start, end, e.getMessage());
            }
        }
    }

    private Map<String, Object> buildDoc(long seq) {
        Map<String, Object> doc = new HashMap<>(4);
        doc.put("seq", seq);
        doc.put("title", "考研模拟文档 第" + seq + "篇");
        doc.put("content", "这是一篇关于考研复习与复试面试的模拟文档，编号" + seq
                + "，内容涉及计算机、数据结构、算法、数据库与分布式系统等关键词。");
        doc.put("ts", 1700000000000L + seq);
        return doc;
    }

    private void restoreRefreshInterval() throws Exception {
        esClient.indices().putSettings(s -> s.index(INDEX)
                .withJson(new StringReader("{\"index\":{\"refresh_interval\":\"1s\"}}")));
    }

    // ==================== 查询 ====================

    public Map<String, Object> progress() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("running", running.get());
        data.put("indexed", indexed.get());
        data.put("total", totalTarget);
        data.put("percent", totalTarget <= 0 ? 0 : indexed.get() * 100 / totalTarget);
        data.put("elapsedSeconds", startedAt <= 0 ? 0 : (System.currentTimeMillis() - startedAt) / 1000);
        return data;
    }

    public Map<String, Object> stats() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        boolean exists = esClient.indices().exists(e -> e.index(INDEX)).value();
        data.put("index", INDEX);
        data.put("exists", exists);
        data.put("docCount", exists ? esClient.count(c -> c.index(INDEX)).count() : 0);
        data.put("maxResultWindow", exists ? maxResultWindow() : 0);
        return data;
    }

    private long maxResultWindow() {
        try {
            String body = esClient.indices().getSettings(g -> g.index(INDEX)).toString();
            int i = body.indexOf("max_result_window=");
            if (i < 0) {
                return 10000;
            }
            int j = i + "max_result_window=".length();
            int k = j;
            while (k < body.length() && Character.isDigit(body.charAt(k))) {
                k++;
            }
            return Long.parseLong(body.substring(j, k));
        } catch (IOException e) {
            return 10000;
        }
    }

    /** search_after 深分页：直接定位到 anchor 之后。 */
    public Map<String, Object> deepSearch(String keyword, long anchor, int size) throws Exception {
        int sz = size <= 0 ? 10 : Math.min(size, 100);
        String kw = keyword == null ? "" : keyword.trim();

        String query = kw.isEmpty()
                ? "{\"match_all\":{}}"
                : "{\"match\":{\"content\":" + jsonStr(kw) + "}}";

        String dsl = "{"
                + "\"size\":" + sz + ","
                + "\"track_total_hits\":false,"
                + "\"_source\":[\"seq\",\"title\",\"content\"],"
                + "\"query\":" + query + ","
                + "\"sort\":[{\"seq\":\"asc\"}],"
                + "\"search_after\":[" + anchor + "]"
                + "}";

        long t0 = System.currentTimeMillis();
        SearchResponse<Map> resp = esClient.search(
                s -> s.index(INDEX).withJson(new StringReader(dsl)), Map.class);
        long took = System.currentTimeMillis() - t0;

        List<Map<String, Object>> items = new ArrayList<>();
        long nextAnchor = anchor;
        for (Hit<Map> hit : resp.hits().hits()) {
            Map<?, ?> src = hit.source();
            if (src == null) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("seq", src.get("seq"));
            row.put("title", src.get("title"));
            row.put("content", src.get("content"));
            items.add(row);
            Object seq = src.get("seq");
            if (seq instanceof Number) {
                nextAnchor = ((Number) seq).longValue();
            }
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("mode", "search_after");
        data.put("index", INDEX);
        data.put("keyword", kw);
        data.put("anchor", anchor);
        data.put("size", sz);
        data.put("tookMillis", took);
        data.put("tookReportedByEs", resp.took());
        data.put("items", items);
        data.put("nextAnchor", items.isEmpty() ? null : nextAnchor);
        data.put("explain", "search_after 以 seq 为排序键直接跳过前 " + anchor + " 条，不依赖 from 偏移");
        return data;
    }

    /** 普通 from/size：用于证明深偏移会被 ES 拒绝。 */
    public Map<String, Object> offsetSearch(int from, int size) {
        int sz = size <= 0 ? 10 : Math.min(size, 100);
        int f = Math.max(from, 0);
        String dsl = "{"
                + "\"from\":" + f + ","
                + "\"size\":" + sz + ","
                + "\"track_total_hits\":false,"
                + "\"_source\":[\"seq\",\"title\",\"content\"],"
                + "\"query\":{\"match\":{\"content\":\"考研\"}},"
                + "\"sort\":[{\"seq\":\"asc\"}]"
                + "}";
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("mode", "from_size");
        data.put("index", INDEX);
        data.put("from", f);
        data.put("size", sz);
        long t0 = System.currentTimeMillis();
        try {
            SearchResponse<Map> resp = esClient.search(
                    s -> s.index(INDEX).withJson(new StringReader(dsl)), Map.class);
            long took = System.currentTimeMillis() - t0;
            List<Map<String, Object>> items = new ArrayList<>();
            for (Hit<Map> hit : resp.hits().hits()) {
                Map<?, ?> src = hit.source();
                if (src != null) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("seq", src.get("seq"));
                    row.put("title", src.get("title"));
                    items.add(row);
                }
            }
            data.put("success", true);
            data.put("tookMillis", took);
            data.put("items", items);
        } catch (Exception e) {
            data.put("success", false);
            data.put("tookMillis", System.currentTimeMillis() - t0);
            data.put("error", extractErrorReason(e));
            data.put("explain", "from+size 超过 index.max_result_window（默认 10000）时 ES 直接拒绝，"
                    + "这就是深分页必须改用 search_after 的原因");
        }
        return data;
    }

    /** 把 ES 异常里嵌套的 root cause 串起来，便于前端直接看到 Result window is too large。 */
    private String extractErrorReason(Exception e) {
        try {
            if (e instanceof co.elastic.clients.elasticsearch._types.ElasticsearchException ee) {
                StringBuilder sb = new StringBuilder();
                co.elastic.clients.elasticsearch._types.ErrorCause cause = ee.error();
                int depth = 0;
                while (cause != null && depth < 6) {
                    String reason = cause.reason();
                    if (reason != null && !reason.isBlank() && sb.indexOf(reason) < 0) {
                        if (sb.length() > 0) {
                            sb.append(" <- ");
                        }
                        sb.append(reason);
                    }
                    cause = cause.causedBy();
                    depth++;
                }
                if (sb.length() > 0) {
                    return sb.toString();
                }
            }
        } catch (Exception ignore) {
            // 回退到原始 message
        }
        return e.getMessage();
    }

    private String jsonStr(String s) {
        try {
            return objectMapper.writeValueAsString(s);
        } catch (Exception e) {
            return "\"\"";
        }
    }
}
