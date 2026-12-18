package com.demo.scaffoldbackend.search.deep;

import com.demo.scaffoldbackend.common.result.Result;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 深分页演示接口（登录后访问）：
 * <ul>
 *   <li>POST /api/search/deep/generate：后台生成 N 条演示数据（默认 1000 万）</li>
 *   <li>GET  /api/search/deep：search_after 深分页，取 anchor 之后的 size 条</li>
 *   <li>GET  /api/search/deep/offset：from/size 普通分页，用于对比失败</li>
 *   <li>GET  /api/search/deep/progress：生成进度</li>
 *   <li>GET  /api/search/deep/stats：索引文档数与 max_result_window</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/search/deep")
@PreAuthorize("hasAuthority('search:manage')")
public class DeepPaginationController {

    private static final Logger log = LoggerFactory.getLogger(DeepPaginationController.class);

    private final DeepPaginationService service;

    public DeepPaginationController(DeepPaginationService service) {
        this.service = service;
    }

    @PostMapping("/generate")
    public Result<Map<String, Object>> generate(@RequestParam(defaultValue = "10000000") long total,
                                                @RequestParam(defaultValue = "5000") int batchSize,
                                                @RequestParam(defaultValue = "6") int threads) {
        try {
            return Result.success(service.startGenerate(total, batchSize, threads));
        } catch (Exception e) {
            log.error("[DEEP] 启动生成失败：{}", e.getMessage());
            return Result.error(500, "启动生成失败：" + e.getMessage());
        }
    }

    @GetMapping
    public Result<Map<String, Object>> search(@RequestParam(required = false) String keyword,
                                              @RequestParam(defaultValue = "4100000") long anchor,
                                              @RequestParam(defaultValue = "10") int size) {
        try {
            return Result.success(service.deepSearch(keyword, anchor, size));
        } catch (Exception e) {
            log.error("[DEEP] search_after 查询失败：{}", e.getMessage());
            return Result.error(500, "深分页查询失败：" + e.getMessage());
        }
    }

    @GetMapping("/offset")
    public Result<Map<String, Object>> offset(@RequestParam(defaultValue = "4100000") int from,
                                              @RequestParam(defaultValue = "10") int size) {
        try {
            return Result.success(service.offsetSearch(from, size));
        } catch (Exception e) {
            log.error("[DEEP] from/size 查询失败：{}", e.getMessage());
            return Result.error(500, "普通分页查询失败：" + e.getMessage());
        }
    }

    @GetMapping("/progress")
    public Result<Map<String, Object>> progress() {
        return Result.success(service.progress());
    }

    @GetMapping("/stats")
    public Result<Map<String, Object>> stats() {
        try {
            return Result.success(service.stats());
        } catch (Exception e) {
            log.error("[DEEP] 读取索引状态失败：{}", e.getMessage());
            return Result.error(500, "读取索引状态失败：" + e.getMessage());
        }
    }
}
