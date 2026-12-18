package com.demo.scaffoldbackend.schoolanalytics.controller;

import com.demo.scaffoldbackend.common.result.Result;
import com.demo.scaffoldbackend.schoolanalytics.entity.SchoolDlqRecord;
import com.demo.scaffoldbackend.schoolanalytics.pipeline.PipelineLogBuffer;
import com.demo.scaffoldbackend.schoolanalytics.pipeline.PipelineStatusService;
import com.demo.scaffoldbackend.schoolanalytics.service.HeatRecoveryService;
import com.demo.scaffoldbackend.schoolanalytics.service.SchoolDlqService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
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
    private final SchoolDlqService dlqService;
    private final HeatRecoveryService recoveryService;

    public PipelineController(PipelineStatusService statusService,
                              SchoolDlqService dlqService,
                              HeatRecoveryService recoveryService) {
        this.statusService = statusService;
        this.dlqService = dlqService;
        this.recoveryService = recoveryService;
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

    /** 死信事件列表：重试超限被隔离的坏消息，含错误原因与重试次数 */
    @GetMapping("/dlq")
    public Result<List<SchoolDlqRecord>> dlq(@RequestParam(defaultValue = "20") Integer limit) {
        return Result.success(dlqService.list(limit));
    }

    /** 把一条死信原始载荷重新投回主主题，由主链路按 event_id 幂等补偿消费 */
    @PreAuthorize("hasAuthority('pipeline:manage')")
    @PostMapping("/dlq/{id}/replay")
    public Result<SchoolDlqRecord> replayDlq(@PathVariable Long id) {
        return Result.success(dlqService.replay(id));
    }

    /** 按行为事件明细重放，重建 Redis 热度榜、日计数与地区热度（MySQL 权威明细不动） */
    @PreAuthorize("hasAuthority('pipeline:manage')")
    @PostMapping("/recovery/replay")
    public Result<Map<String, Object>> replayEvents(@RequestParam(required = false) Integer userId,
                                                   @RequestParam(required = false) String schoolName) {
        return Result.success(recoveryService.replay(userId, schoolName));
    }
}
