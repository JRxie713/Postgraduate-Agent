package com.demo.scaffoldbackend.search.controller;

import com.demo.scaffoldbackend.common.result.Result;
import com.demo.scaffoldbackend.search.service.SearchService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 成员 1 · 上层搜索能力接口封装：
 * <ul>
 *   <li>全文检索（关键词高亮 + 拼音错别字容错）</li>
 *   <li>搜索联想提示</li>
 *   <li>语义搜索（关键词 BM25 + embedding 向量相似度加权，失败自动降级全文）</li>
 * </ul>
 * 面向登录用户，走默认安全规则（anyRequest().authenticated()），无需改 SecurityConfig。
 */
@RestController
@RequestMapping("/api/search")
@PreAuthorize("hasAuthority('search:view')")
public class SearchController {

    private static final Logger log = LoggerFactory.getLogger(SearchController.class);

    private final SearchService searchService;

    public SearchController(SearchService searchService) {
        this.searchService = searchService;
    }

    /**
     * 全文检索：匹配关键词高亮展示，自动用拼音容错错别字 / 同音词。
     */
    @GetMapping
    public Result<Map<String, Object>> search(@RequestParam(required = false) String keyword,
                                              @RequestParam(required = false) String docType,
                                              @RequestParam(defaultValue = "1") int page,
                                              @RequestParam(defaultValue = "10") int size) {
        try {
            return Result.success(searchService.search(keyword, docType, page, size));
        } catch (Exception e) {
            log.error("[SEARCH] 全文检索失败：{}", e.getMessage());
            return Result.error(500, "搜索服务暂不可用：" + e.getMessage());
        }
    }

    /**
     * 搜索联想提示：输入时返回匹配的标题候选（前缀 + 拼音纠错 + 模糊）。
     */
    @GetMapping("/suggest")
    public Result<Map<String, Object>> suggest(@RequestParam(required = false) String keyword,
                                               @RequestParam(defaultValue = "8") int limit) {
        try {
            return Result.success(searchService.suggest(keyword, limit));
        } catch (Exception e) {
            log.error("[SEARCH] 联想提示失败：{}", e.getMessage());
            return Result.error(500, "联想服务暂不可用：" + e.getMessage());
        }
    }

    /**
     * 语义搜索：关键词 BM25 与向量余弦相似度归一化后加权；embedding 不可用或无命中时降级为全文搜索。
     */
    @GetMapping("/semantic")
    public Result<Map<String, Object>> semantic(@RequestParam(required = false) String keyword,
                                                @RequestParam(defaultValue = "1") int page,
                                                @RequestParam(defaultValue = "10") int size) {
        try {
            return Result.success(searchService.semantic(keyword, page, size));
        } catch (Exception e) {
            log.error("[SEARCH] 语义检索失败：{}", e.getMessage());
            return Result.error(500, "语义搜索暂不可用：" + e.getMessage());
        }
    }

    /**
     * 可筛选的文档类型列表（前端筛选 chip 用）。
     */
    @GetMapping("/types")
    public Result<List<Map<String, String>>> types() {
        return Result.success(searchService.docTypes());
    }
}
