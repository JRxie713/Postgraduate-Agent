package com.demo.scaffoldbackend.schoolanalytics.controller;

import com.demo.scaffoldbackend.common.result.Result;
import com.demo.scaffoldbackend.schoolanalytics.pipeline.PipelineLogBuffer;
import com.demo.scaffoldbackend.schoolanalytics.pipeline.PipelineStatusService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 链路观测接口（第 5 组）
 *
 * <p>给「智能择校 → 运行链路」页提供数据：两条计算引擎的状态、Flink 最近窗口结果、
 * 以及内存缓冲里的结构化埋点日志。</p>
 *
 * <p>为什么不做成管理员专属：这三个接口返回的都是聚合指标与脱敏日志
 * （userId 已由 {@link PipelineLogBuffer} 处理成 u***），学生账号也能用来理解
 * 「我点一下院校，数据流到了哪里」，反而更有教学价值。</p>
 */
@RestController
@RequestMapping("/api/school/pipeline")
public class PipelineController {

    private final PipelineStatusService statusService;

    public PipelineController(PipelineStatusService statusService) {
        this.statusService = statusService;
    }

    /** 链路总览：Kafka、Spring 微批、Flink 作业、日志缓冲 */
    @GetMapping("/status")
    public Result<Map<String, Object>> status() {
        return Result.success(statusService.status());
    }

    /** 最近 N 个 Flink 窗口结果，按时间倒序 */
    @GetMapping("/windows")
    public Result<List<Map<String, Object>>> windows(@RequestParam(defaultValue = "5") Integer limit) {
        return Result.success(statusService.recentWindows(limit));
    }

    /** 结构化日志：可按事件类型、级别过滤 */
    @GetMapping("/logs")
    public Result<List<PipelineLogBuffer.Entry>> logs(@RequestParam(defaultValue = "120") Integer limit,
                                                      @RequestParam(required = false) String eventType,
                                                      @RequestParam(required = false) String level) {
        return Result.success(statusService.logs(limit, eventType, level));
    }
}
