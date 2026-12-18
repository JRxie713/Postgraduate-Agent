package com.demo.scaffoldbackend.search.controller;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import com.demo.scaffoldbackend.common.result.Result;
import com.demo.scaffoldbackend.search.sync.FullIndexSyncRunner;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;

/**
 * 搜索管理接口（仅管理员）：重建索引、查看索引状态。
 */
@RestController
@RequestMapping("/api/admin/search")
@PreAuthorize("hasAuthority('search:manage')")
public class SearchAdminController {

    private final FullIndexSyncRunner fullIndexSyncRunner;
    private final ElasticsearchClient esClient;

    @Value("${search.index-name:kaoyan_search}")
    private String indexName;

    public SearchAdminController(FullIndexSyncRunner fullIndexSyncRunner, ElasticsearchClient esClient) {
        this.fullIndexSyncRunner = fullIndexSyncRunner;
        this.esClient = esClient;
    }

    /** 重建索引并全量同步（会清空已有搜索数据）。 */
    @PostMapping("/rebuild")
    public Result<Map<String, Object>> rebuild() {
        int count = fullIndexSyncRunner.rebuildAll();
        Map<String, Object> data = new HashMap<>();
        data.put("index", indexName);
        data.put("synced", count);
        return Result.success(data);
    }

    /** 查看索引文档数与健康状态。 */
    @GetMapping("/stats")
    public Result<Map<String, Object>> stats() {
        Map<String, Object> data = new HashMap<>();
        try {
            long count = esClient.count(c -> c.index(indexName)).count();
            data.put("index", indexName);
            data.put("docCount", count);
            data.put("status", "ok");
        } catch (Exception e) {
            data.put("index", indexName);
            data.put("status", "error: " + e.getMessage());
        }
        return Result.success(data);
    }
}
