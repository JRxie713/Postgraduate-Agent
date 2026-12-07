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
 * 上层搜索能力：全文检索（关键词高亮 + 拼音错别字容错）、搜索联想、语义（knn）检索。
 * <p>
 * 查询 DSL 统一用 JSON 字符串经 {@code withJson} 提交，规避不同版本客户端 Builder API 的差异；
 * 所有 ES 调用在 Controller 层兜底，ES 不可用时返回友好错误，不抛 500 栈。
 */
@Service
public class SearchService {

    private static final Logger log = LoggerFactory.getLogger(SearchService.class);

    private final ElasticsearchClient esClient;
    private final ObjectMapper objectMapper;
    private final PinyinService pinyinService;
    private final EmbeddingService embeddingService;

    @Value("${search.index-name:kaoyan_search}")
    private String indexName;

    @Value("${search.default-size:10}")
    private int defaultSize;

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

    // ===== 语义检索：query -> embedding -> knn；embedding 失败 / 无结果降级全文 =====

    public Map<String, Object> semantic(String keyword, int size) throws Exception {
        String kw = keyword == null ? "" : keyword.trim();
        int sz = size <= 0 ? defaultSize : size;
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("keyword", kw);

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
            resp = execute(buildFulltextQuery(kw, pinyin, null, 0, sz));
        } else {
            mode = "semantic";
            String vec = objectMapper.writeValueAsString(qv);
            int numCandidates = Math.max(sz * 5, 50);
            String json = "{\"size\":" + sz
                    + ",\"_source\":{\"excludes\":[\"vector\"]}"
                    + ",\"knn\":{\"field\":\"vector\",\"query_vector\":" + vec
                    + ",\"k\":" + sz + ",\"num_candidates\":" + numCandidates + "}}";
            resp = execute(json);
            // knn 无命中（向量缺失 / 无数据）时降级全文，保证「能搜出来」
            if (resp.hits().hits().isEmpty()) {
                log.info("[SEARCH] 语义检索无命中，降级为全文检索：{}", kw);
                mode = "fallback_fulltext";
                String pinyin = pinyinService.toPinyin(kw);
                resp = execute(buildFulltextQuery(kw, pinyin, null, 0, sz));
            }
        }

        List<Map<String, Object>> items = parseItems(resp, kw);
        long total = resp.hits().total() == null ? items.size() : resp.hits().total().value();
        data.put("mode", mode);
        data.put("total", total);
        data.put("items", items);
        return data;
    }

    // ===== 内部工具 =====

    private String buildFulltextQuery(String kw, String pinyin, String docType, int from, int size) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"from\":").append(from).append(",\"size\":").append(size)
                .append(",\"_source\":{\"excludes\":[\"vector\"]}")
                .append(",\"query\":{\"bool\":{\"should\":[")
                .append("{\"multi_match\":{\"query\":").append(str(kw))
                .append(",\"fields\":[\"title^2\",\"content\"],\"type\":\"best_fields\"}}");
        if (pinyin != null && !pinyin.isBlank()) {
            sb.append(",{\"multi_match\":{\"query\":").append(str(pinyin))
                    .append(",\"fields\":[\"titlePinyin^2\",\"contentPinyin\"],\"type\":\"best_fields\"}}");
        }
        sb.append(",{\"match\":{\"title\":{\"query\":").append(str(kw)).append(",\"fuzziness\":\"AUTO\"}}}")
                .append("],\"minimum_should_match\":1");
        if (docType != null && !docType.isBlank()) {
            sb.append(",\"filter\":{\"term\":{\"docType\":").append(str(docType.trim())).append("}}");
        }
        sb.append("}}").append("}");
        return sb.toString();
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
