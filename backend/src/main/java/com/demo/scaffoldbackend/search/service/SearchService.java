package com.demo.scaffoldbackend.search.service;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import co.elastic.clients.elasticsearch.core.search.Hit;
import com.demo.scaffoldbackend.search.document.SearchDocument;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 上层搜索能力：全文检索（关键词高亮 + 拼音错别字容错）、搜索联想、BM25 + 向量混合语义检索。
 * <p>
 * 查询 DSL 统一用 JSON 字符串经 {@code withJson} 提交，规避不同版本客户端 Builder API 的差异；
 * 所有 ES 调用在 Controller 层兜底，ES 不可用时返回友好错误，不抛 500 栈。
 */
@Service
public class SearchService {

    private static final Logger log = LoggerFactory.getLogger(SearchService.class);

    /** 标题权重最高，答案、解析、要点等业务字段次之，正文保留基础权重。 */
    private static final String KEYWORD_FIELDS = "[\"title^3.0\",\"content\",\"optionInfo^1.5\","
            + "\"refAnswer^1.5\",\"analysis^1.2\",\"examSubjects\",\"refBooks\","
            + "\"subTags^1.2\",\"keyPoints^1.2\",\"reference\"]";

    private static final String SCORE_SORT = "\"sort\":[{\"_score\":{\"order\":\"desc\"}},"
            + "{\"docType\":{\"order\":\"asc\"}},{\"bizId\":{\"order\":\"asc\"}}]";

    /** BM25 与 cosine 分别归一化到 [0,1]，避免原始分数量纲不同导致向量权重失效。 */
    private static final String HYBRID_SCORE_SCRIPT = "double bm25 = Math.max(_score, 0.0);"
            + "double keywordScore = bm25 / (bm25 + 1.0);"
            + "double vectorScore = 0.0;"
            + "if (doc['vector'].size() != 0) {"
            + "vectorScore = (1.0 + cosineSimilarity(params.query_vector, 'vector')) / 2.0;"
            + "}"
            + "return params.keyword_weight * keywordScore + params.vector_weight * vectorScore;";

    private final ElasticsearchClient esClient;
    private final ObjectMapper objectMapper;
    private final PinyinService pinyinService;
    private final EmbeddingService embeddingService;

    @Value("${search.index-name:kaoyan_search}")
    private String indexName;

    @Value("${search.default-size:10}")
    private int defaultSize;

    @Value("${search.ranking.keyword-weight:0.65}")
    private double keywordWeight;

    @Value("${search.ranking.vector-weight:0.35}")
    private double vectorWeight;

    public SearchService(ElasticsearchClient esClient,
                         ObjectMapper objectMapper,
                         PinyinService pinyinService,
                         EmbeddingService embeddingService) {
        this.esClient = esClient;
        this.objectMapper = objectMapper;
        this.pinyinService = pinyinService;
        this.embeddingService = embeddingService;
    }

    // ===== 文档类型（前端筛选 chip 用） =====

    public List<Map<String, String>> docTypes() {
        List<Map<String, String>> list = new ArrayList<>();
        list.add(type("question", "题目"));
        list.add(type("school_major", "院校专业"));
        list.add(type("policy", "政策"));
        list.add(type("interview", "面试"));
        return list;
    }

    private Map<String, String> type(String value, String label) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("value", value);
        m.put("label", label);
        return m;
    }

    // ===== 全文检索：标题/正文多字段匹配 + 拼音容错 + 关键词高亮 =====

    public Map<String, Object> search(String keyword, String docType, int page, int size) throws Exception {
        String kw = keyword == null ? "" : keyword.trim();
        int sz = size <= 0 ? defaultSize : size;
        int pg = Math.max(0, page - 1);
        int from = pg * sz;
        String pinyin = pinyinService.toPinyin(kw);

        String json = buildFulltextQuery(kw, pinyin, docType, from, sz);
        SearchResponse<SearchDocument> resp = execute(json);

        List<Map<String, Object>> items = parseItems(resp, kw);
        long total = resp.hits().total() == null ? items.size() : resp.hits().total().value();

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("keyword", kw);
        data.put("pinyin", pinyin);
        data.put("docType", docType);
        data.put("total", total);
        data.put("page", page);
        data.put("size", sz);
        data.put("items", items);
        return data;
    }

    // ===== 搜索联想：前缀 + 拼音 + 模糊，返回去重后的标题列表 =====

    public Map<String, Object> suggest(String keyword, int limit) throws Exception {
        String kw = keyword == null ? "" : keyword.trim();
        int lim = limit <= 0 ? 8 : limit;
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("keyword", kw);

        List<String> suggestions = new ArrayList<>();
        if (kw.isEmpty()) {
            data.put("pinyin", null);
            data.put("suggestions", suggestions);
            return data;
        }
        String pinyin = pinyinService.toPinyin(kw);
        int fetch = Math.max(lim * 3, 10);

        StringBuilder sb = new StringBuilder();
        sb.append("{\"size\":").append(fetch)
                .append(",\"_source\":[\"title\",\"docType\"]")
                .append(",\"query\":{\"bool\":{\"should\":[")
                .append("{\"match_phrase_prefix\":{\"title\":").append(str(kw)).append("}}");
        if (pinyin != null && !pinyin.isBlank()) {
            sb.append(",{\"match\":{\"titlePinyin\":").append(str(pinyin)).append("}}");
        }
        sb.append(",{\"match\":{\"title\":{\"query\":").append(str(kw)).append(",\"fuzziness\":\"AUTO\"}}}")
                .append("],\"minimum_should_match\":1}}}");

        SearchResponse<SearchDocument> resp = execute(sb.toString());
        Set<String> seen = new LinkedHashSet<>();
        for (Hit<SearchDocument> hit : resp.hits().hits()) {
            SearchDocument src = hit.source();
            if (src != null && src.getTitle() != null && seen.add(src.getTitle()) && seen.size() >= lim) {
                break;
            }
        }
        suggestions.addAll(seen);
        data.put("pinyin", pinyin);
        data.put("suggestions", suggestions);
        return data;
    }

    // ===== 语义检索：关键词 BM25 + 向量相似度加权；embedding 失败 / 无结果降级全文 =====

    public Map<String, Object> semantic(String keyword, int page, int size) throws Exception {
        String kw = keyword == null ? "" : keyword.trim();
        int sz = size <= 0 ? defaultSize : size;
        int currentPage = Math.max(1, page);
        int from = (currentPage - 1) * sz;
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("keyword", kw);
        data.put("page", currentPage);
        data.put("size", sz);

        if (kw.isEmpty()) {
            data.put("mode", "empty");
            data.put("total", 0);
            data.put("items", new ArrayList<>());
            return data;
        }

        float[] qv = embeddingService.embed(kw);
        String mode;
        SearchResponse<SearchDocument> resp;
        if (qv == null) {
            mode = "fallback_fulltext";
            String pinyin = pinyinService.toPinyin(kw);
            resp = execute(buildFulltextQuery(kw, pinyin, null, from, sz));
        } else {
            mode = "hybrid";
            String pinyin = pinyinService.toPinyin(kw);
            resp = execute(buildHybridQuery(kw, pinyin, qv, from, sz));
            if (resp.hits().hits().isEmpty()) {
                log.info("[SEARCH] 混合检索无命中，降级为全文检索：{}", kw);
                mode = "fallback_fulltext";
                resp = execute(buildFulltextQuery(kw, pinyin, null, from, sz));
            }
        }

        List<Map<String, Object>> items = parseItems(resp, kw);
        long total = resp.hits().total() == null ? items.size() : resp.hits().total().value();
        data.put("mode", mode);
        data.put("ranking", "hybrid".equals(mode) ? "bm25_vector" : "bm25");
        if ("hybrid".equals(mode)) {
            data.put("keywordWeight", keywordWeight);
            data.put("vectorWeight", vectorWeight);
        }
        data.put("total", total);
        data.put("items", items);
        return data;
    }

    // ===== 内部工具 =====

    String buildFulltextQuery(String kw, String pinyin, String docType, int from, int size) {
        return "{\"from\":" + from + ",\"size\":" + size
                + ",\"_source\":{\"excludes\":[\"vector\"]}"
                + ",\"query\":" + buildKeywordQuery(kw, pinyin, docType, 1)
                + "," + SCORE_SORT + "}";
    }

    /** 混合查询：关键词得分作为 script_score 的 _score，再叠加当前查询向量与文档向量的余弦相似度。 */
    String buildHybridQuery(String kw, String pinyin, float[] queryVector, int from, int size) throws Exception {
        return "{\"from\":" + from + ",\"size\":" + size
                + ",\"_source\":{\"excludes\":[\"vector\"]}"
                + ",\"query\":{\"script_score\":{\"query\":"
                + buildKeywordQuery(kw, pinyin, null, 0)
                + ",\"script\":{\"source\":" + str(HYBRID_SCORE_SCRIPT)
                + ",\"params\":{\"keyword_weight\":" + keywordWeight
                + ",\"vector_weight\":" + vectorWeight
                + ",\"query_vector\":" + objectMapper.writeValueAsString(queryVector)
                + "}}}},"
                + SCORE_SORT + "}";
    }

    private String buildKeywordQuery(String kw, String pinyin, String docType, int minimumShouldMatch) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"bool\":{\"should\":[")
                .append("{\"multi_match\":{\"query\":").append(str(kw))
                .append(",\"fields\":").append(KEYWORD_FIELDS).append(",\"type\":\"best_fields\"}}");
        if (pinyin != null && !pinyin.isBlank()) {
            sb.append(",{\"multi_match\":{\"query\":").append(str(pinyin))
                    .append(",\"fields\":[\"titlePinyin^2\",\"contentPinyin\"],\"type\":\"best_fields\"}}");
        }
        sb.append(",{\"match\":{\"title\":{\"query\":").append(str(kw)).append(",\"fuzziness\":\"AUTO\"}}}")
                .append("],\"minimum_should_match\":").append(minimumShouldMatch);
        if (docType != null && !docType.isBlank()) {
            sb.append(",\"filter\":{\"term\":{\"docType\":").append(str(docType.trim())).append("}}");
        } else if (minimumShouldMatch == 0) {
            // ES 9 中只有 should 且 minimum_should_match=0 时可能返回空集；match_all 过滤器保证向量-only 文档也参与评分。
            sb.append(",\"filter\":{\"match_all\":{}}");
        }
        return sb.append("}}").toString();
    }

    private SearchResponse<SearchDocument> execute(String json) throws Exception {
        return esClient.search(b -> b.index(indexName).withJson(new StringReader(json)), SearchDocument.class);
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> parseItems(SearchResponse<SearchDocument> resp, String keyword) {
        List<Map<String, Object>> items = new ArrayList<>();
        for (Hit<SearchDocument> hit : resp.hits().hits()) {
            SearchDocument src = hit.source();
            if (src == null) {
                continue;
            }
            Map<String, Object> item = objectMapper.convertValue(src, Map.class);
            if (hit.score() != null && !Double.isNaN(hit.score())) {
                item.put("relevanceScore", hit.score());
            }
            item.put("highlightedTitle", highlightTitle(src.getTitle(), keyword));
            item.put("highlightedContent", highlightSnippet(src.getContent(), keyword));
            items.add(item);
        }
        return items;
    }

    /** 标题高亮（整段，不做截断）。 */
    private String highlightTitle(String title, String keyword) {
        if (title == null) {
            return "";
        }
        return render(title, 0, title.length(), rangesIn(title, keyword, 0, title.length()));
    }

    /** 正文摘要高亮：命中处前后取窗口，未命中则截断前 160 字。 */
    private String highlightSnippet(String content, String keyword) {
        if (content == null) {
            return "";
        }
        int limit = 160;
        List<int[]> all = rangesIn(content, keyword, 0, content.length());
        if (all.isEmpty()) {
            return escapeHtml(content.length() > limit ? content.substring(0, limit) + "…" : content);
        }
        int start = Math.max(0, all.get(0)[0] - 40);
        int end = Math.min(content.length(), start + limit);
        if (end - start < limit) {
            start = Math.max(0, end - limit);
        }
        String html = render(content, start, end, rangesIn(content, keyword, start, end));
        if (start > 0) {
            html = "…" + html;
        }
        if (end < content.length()) {
            html = html + "…";
        }
        return html;
    }

    /**
     * 找出 [from,to) 内的命中区间：优先原文匹配，其次拼音同音匹配（错别字）。
     */
    private List<int[]> rangesIn(String text, String keyword, int from, int to) {
        List<int[]> ranges = new ArrayList<>();
        if (text == null || text.isEmpty() || keyword == null || keyword.isBlank()) {
            return ranges;
        }
        String kw = keyword.trim();
        String lowerText = text.toLowerCase(Locale.ROOT);
        LinkedHashSet<String> terms = new LinkedHashSet<>();
        terms.add(kw);
        for (String part : kw.split("\\s+")) {
            if (!part.isBlank()) {
                terms.add(part);
            }
        }
        for (String term : terms) {
            String t = term.toLowerCase(Locale.ROOT);
            int cursor = 0;
            while (true) {
                int i = lowerText.indexOf(t, cursor);
                if (i < 0 || ranges.size() >= 50) {
                    break;
                }
                if (i >= from && i + t.length() <= to) {
                    ranges.add(new int[]{i, i + t.length()});
                }
                cursor = i + t.length();
            }
        }
        if (ranges.isEmpty()) {
            // 原文没命中（多为错别字），退化为拼音同音匹配
            for (int[] r : pinyinService.findPinyinRanges(text, kw)) {
                if (r[0] >= from && r[1] <= to) {
                    ranges.add(r);
                }
            }
        }
        ranges.sort(Comparator.comparingInt(r -> r[0]));
        return ranges;
    }

    /** 渲染 [from,to) 子串，命中区间包 &lt;mark&gt;，其余做 HTML 转义。 */
    private String render(String text, int from, int to, List<int[]> ranges) {
        StringBuilder sb = new StringBuilder();
        int cursor = from;
        for (int[] r : ranges) {
            if (r[0] < cursor || r[1] > to) {
                continue;
            }
            sb.append(escapeHtml(text.substring(cursor, r[0])));
            sb.append("<mark>").append(escapeHtml(text.substring(r[0], r[1]))).append("</mark>");
            cursor = r[1];
        }
        sb.append(escapeHtml(text.substring(cursor, to)));
        return sb.toString();
    }

    private String escapeHtml(String s) {
        if (s == null || s.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&' -> sb.append("&amp;");
                case '<' -> sb.append("&lt;");
                case '>' -> sb.append("&gt;");
                case '"' -> sb.append("&quot;");
                case '\'' -> sb.append("&#39;");
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }

    /** 把字符串安全序列化为 JSON 字符串字面量（含引号、转义）。 */
    private String str(String s) {
        try {
            return objectMapper.writeValueAsString(s == null ? "" : s);
        } catch (Exception e) {
            return "\"\"";
        }
    }
}
