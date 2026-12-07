package com.demo.scaffoldbackend.search.service;

import com.demo.scaffoldbackend.search.document.SearchDocument;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 文本向量化服务：调用 OpenAI 兼容的 {@code /embeddings} 接口生成语义向量。
 *
 * <p>通过环境变量开启（与 AI 评分共用密钥）：</p>
 * <ul>
 *   <li>{@code MOCK_AI_API_KEY}：为空时不计算向量，语义搜索自动降级为全文搜索；</li>
 *   <li>{@code MOCK_AI_BASE_URL}：默认 https://api.openai.com/v1；</li>
 *   <li>{@code search.embedding.model}：默认 text-embedding-3-small；</li>
 *   <li>{@code search.embedding.dims}：默认 1536，须与模型输出维度一致；</li>
 *   <li>{@code search.embedding.enabled}：默认 true，可整体关闭。</li>
 * </ul>
 * 全量同步走批量（input 数组，一次 HTTP 多条），增量同步走单条；结果带本地缓存避免重复计算。
 */
@Service
public class EmbeddingService {

    private static final Logger log = LoggerFactory.getLogger(EmbeddingService.class);
    private static final int CACHE_MAX = 5000;

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final String apiKey;
    private final String baseUrl;
    private final String model;
    private final boolean enabled;
    private final int dims;
    private final int batchSize;
    /** 向量来源：auto=优先接口、失败回退本地；api=只用接口；local=只用本地词法向量 */
    private final String provider;

    /** 接口失败后的冷却时间，期间直接用本地向量，避免每次请求都等超时 */
    private static final long API_RETRY_INTERVAL_MS = 5 * 60 * 1000L;
    private volatile long apiRetryAt = 0L;

    private final Map<String, float[]> cache = new ConcurrentHashMap<>();

    public EmbeddingService(ObjectMapper objectMapper,
                            @Value("${search.embedding.api-key:}") String apiKey,
                            @Value("${search.embedding.base-url:https://api.openai.com/v1}") String baseUrl,
                            @Value("${search.embedding.model:text-embedding-3-small}") String model,
                            @Value("${search.embedding.enabled:true}") boolean enabled,
                            @Value("${search.embedding.provider:auto}") String provider,
                            @Value("${search.embedding.dims:1536}") int dims,
                            @Value("${search.embedding.batch-size:64}") int batchSize) {
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        String base = baseUrl == null ? "" : baseUrl.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        this.baseUrl = base;
        this.model = (model == null || model.isBlank()) ? "text-embedding-3-small" : model.trim();
        this.enabled = enabled;
        this.provider = (provider == null || provider.isBlank()) ? "auto" : provider.trim().toLowerCase();
        this.dims = dims <= 0 ? 1536 : dims;
        this.batchSize = batchSize <= 0 ? 64 : batchSize;
    }

    /** 是否启用向量化（接口不可用时会回退本地向量，因此只要开关打开即可用）。 */
    public boolean enabled() {
        return enabled;
    }

    /** 当前实际使用的向量来源，便于日志排查。 */
    public String providerName() {
        return apiUsable() ? "api" : "local";
    }

    /** 外部接口当前是否可用：开关打开、未强制 local、配置了密钥且不在失败冷却期。 */
    private boolean apiUsable() {
        return enabled && !"local".equals(provider) && !apiKey.isEmpty()
                && System.currentTimeMillis() >= apiRetryAt;
    }

    public int dims() {
        return dims;
    }

    /**
     * 单条文本向量化；未开启返回 null。带本地缓存。
     * <p>接口不可用（未配置/报错/冷却期）时按 provider 配置回退本地词法向量。</p>
     */
    public float[] embed(String text) {
        if (!enabled || text == null || text.isBlank()) {
            return null;
        }
        float[] cached = cache.get(text);
        if (cached != null) {
            return cached;
        }
        if (apiUsable()) {
            try {
                Map<String, Object> payload = new LinkedHashMap<>();
                payload.put("model", model);
                payload.put("input", text);
                float[] v = acceptVector(requestEmbedding(payload, 0));
                if (v != null) {
                    putCache(text, v);
                    return v;
                }
            } catch (Exception e) {
                markApiFailure(e);
            }
        }
        if ("api".equals(provider)) {
            return null;
        }
        float[] local = localEmbed(text);
        putCache(text, local);
        return local;
    }

    /**
     * 批量向量化：返回与入参等长的列表，空白位置为 null（保持下标对齐）。
     * <p>接口失败时，未取到向量的位置统一用本地词法向量补齐。</p>
     */
    public List<float[]> embedBatch(List<String> texts) {
        List<float[]> result = new ArrayList<>(Collections.nCopies(texts == null ? 0 : texts.size(), null));
        if (!enabled || texts == null || texts.isEmpty()) {
            return result;
        }
        // 只把非空文本送去调用，并记录原始下标以便回填
        List<Integer> origIndex = new ArrayList<>();
        List<String> inputs = new ArrayList<>();
        for (int i = 0; i < texts.size(); i++) {
            String t = texts.get(i);
            if (t == null || t.isBlank()) {
                continue;
            }
            float[] cached = cache.get(t);
            if (cached != null) {
                result.set(i, cached);
                continue;
            }
            origIndex.add(i);
            inputs.add(t);
        }
        if (inputs.isEmpty()) {
            return result;
        }
        if (apiUsable()) {
            try {
                Map<String, Object> payload = new LinkedHashMap<>();
                payload.put("model", model);
                payload.put("input", inputs);
                List<float[]> vectors = requestEmbeddingBatch(payload);
                for (int k = 0; k < vectors.size() && k < origIndex.size(); k++) {
                    float[] v = acceptVector(vectors.get(k));
                    if (v != null) {
                        int idx = origIndex.get(k);
                        result.set(idx, v);
                        putCache(texts.get(idx), v);
                    }
                }
            } catch (Exception e) {
                markApiFailure(e);
            }
        }
        if (!"api".equals(provider)) {
            for (int k = 0; k < origIndex.size(); k++) {
                int idx = origIndex.get(k);
                if (result.get(idx) == null) {
                    float[] local = localEmbed(texts.get(idx));
                    result.set(idx, local);
                    putCache(texts.get(idx), local);
                }
            }
        }
        return result;
    }

    /**
     * 为一批文档计算并填充 vector 字段（全量 / 增量同步共用）。
     */
    public void fillVectors(List<SearchDocument> docs) {
        if (!enabled() || docs == null || docs.isEmpty()) {
            return;
        }
        for (int i = 0; i < docs.size(); i += batchSize) {
            List<SearchDocument> sub = docs.subList(i, Math.min(i + batchSize, docs.size()));
            List<String> inputs = new ArrayList<>(sub.size());
            for (SearchDocument d : sub) {
                inputs.add(embedTextOf(d));
            }
            List<float[]> vectors = embedBatch(inputs);
            for (int j = 0; j < sub.size(); j++) {
                float[] v = vectors.get(j);
                if (v != null) {
                    sub.get(j).setVector(v);
                }
            }
        }
    }

    private String embedTextOf(SearchDocument d) {
        String t = d.getTitle() == null ? "" : d.getTitle();
        String c = d.getContent() == null ? "" : d.getContent();
        return (t + " " + c).trim();
    }

    private void putCache(String key, float[] value) {
        if (cache.size() >= CACHE_MAX) {
            cache.clear();
        }
        cache.put(key, value);
    }

    /** 校验接口返回的向量维度，与索引 mapping 不一致时丢弃，避免写入时报错。 */
    private float[] acceptVector(float[] v) {
        if (v == null) {
            return null;
        }
        if (v.length != dims) {
            log.warn("[SEARCH] embedding 维度不符（期望 {}，实际 {}），已忽略该结果", dims, v.length);
            return null;
        }
        return v;
    }

    private void markApiFailure(Exception e) {
        apiRetryAt = System.currentTimeMillis() + API_RETRY_INTERVAL_MS;
        log.warn("[SEARCH] embedding 接口不可用（{}），{} 分钟内改用本地向量兜底",
                e.getMessage(), API_RETRY_INTERVAL_MS / 60000);
    }

    /**
     * 本地兜底向量：中文按「单字 + 相邻双字」切分，英文/数字按词切分，
     * 哈希到固定维度后做 L2 归一化。属于词法向量（无大模型语义理解），
     * 用于外部 embedding 服务不可用时仍能走 knn 检索。
     */
    public float[] localEmbed(String text) {
        float[] v = new float[dims];
        if (text == null || text.isBlank()) {
            v[0] = 1f;
            return v;
        }
        String s = text.toLowerCase();
        char prevCjk = 0;
        StringBuilder word = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            boolean cjk = Character.UnicodeScript.of(ch) == Character.UnicodeScript.HAN;
            if (cjk) {
                if (word.length() > 0) {
                    addToken(v, "w:" + word);
                    word.setLength(0);
                }
                addToken(v, "c:" + ch);
                if (prevCjk != 0) {
                    addToken(v, "b:" + prevCjk + ch);
                }
                prevCjk = ch;
            } else if (Character.isLetterOrDigit(ch)) {
                prevCjk = 0;
                word.append(ch);
            } else {
                if (word.length() > 0) {
                    addToken(v, "w:" + word);
                    word.setLength(0);
                }
                prevCjk = 0;
            }
        }
        if (word.length() > 0) {
            addToken(v, "w:" + word);
        }
        double norm = 0d;
        for (float x : v) {
            norm += x * x;
        }
        norm = Math.sqrt(norm);
        if (norm == 0d) {
            v[0] = 1f;
            return v;
        }
        for (int i = 0; i < v.length; i++) {
            v[i] = (float) (v[i] / norm);
        }
        return v;
    }

    private void addToken(float[] v, String token) {
        int h = token.hashCode();
        h ^= (h >>> 16);
        v[Math.floorMod(h, v.length)] += 1f;
    }

    // ===== HTTP 调用 =====

    private float[] requestEmbedding(Map<String, Object> payload, int index) throws Exception {
        String body = httpPost(payload);
        Map<?, ?> root = objectMapper.readValue(body, Map.class);
        Object data = root.get("data");
        if (!(data instanceof List<?> list) || list.isEmpty()) {
            throw new IllegalStateException("embedding 响应缺少 data");
        }
        Object first = list.get(0);
        if (!(first instanceof Map<?, ?> m)) {
            throw new IllegalStateException("embedding 响应格式异常");
        }
        return parseFloatArray(m.get("embedding"));
    }

    private List<float[]> requestEmbeddingBatch(Map<String, Object> payload) throws Exception {
        String body = httpPost(payload);
        Map<?, ?> root = objectMapper.readValue(body, Map.class);
        Object data = root.get("data");
        List<float[]> result = new ArrayList<>();
        if (data instanceof List<?> list) {
            // 按响应顺序收集；正常情况下服务端按 input 顺序返回并带 index 字段
            for (Object item : list) {
                if (item instanceof Map<?, ?> m) {
                    result.add(parseFloatArray(m.get("embedding")));
                } else {
                    result.add(null);
                }
            }
        }
        return result;
    }

    private String httpPost(Map<String, Object> payload) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/embeddings"))
                .timeout(Duration.ofSeconds(30))
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(
                        objectMapper.writeValueAsString(payload), StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IllegalStateException("embedding 接口返回 HTTP " + response.statusCode());
        }
        return response.body();
    }

    private float[] parseFloatArray(Object value) {
        if (!(value instanceof List<?> list) || list.isEmpty()) {
            return null;
        }
        float[] v = new float[list.size()];
        for (int i = 0; i < list.size(); i++) {
            Object e = list.get(i);
            v[i] = (e instanceof Number n) ? n.floatValue() : 0f;
        }
        return v;
    }
}
