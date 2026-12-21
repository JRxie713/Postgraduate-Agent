package com.demo.scaffoldbackend.controller;

import com.demo.scaffoldbackend.common.result.PageResult;
import com.demo.scaffoldbackend.common.result.Result;
import com.demo.scaffoldbackend.dto.AnswerInterviewDTO;
import com.demo.scaffoldbackend.dto.CreateInterviewSessionDTO;
import com.demo.scaffoldbackend.dto.EnglishReviewDTO;
import com.demo.scaffoldbackend.dto.FollowUpDTO;
import com.demo.scaffoldbackend.dto.InterviewRecordDTO;
import com.demo.scaffoldbackend.service.InterviewService;
import com.demo.scaffoldbackend.vo.EnglishReviewVO;
import com.demo.scaffoldbackend.vo.FinalInterviewReportVO;
import com.demo.scaffoldbackend.vo.InterviewRecordVO;
import com.demo.scaffoldbackend.vo.InterviewReminderVO;
import com.demo.scaffoldbackend.vo.InterviewSessionVO;
import com.demo.scaffoldbackend.vo.InterviewTurnVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 复试 AI 训练模块
 *
 * <p>端到端闭环：开始面试 → 多轮问答（AI 点评）→ 压力追问 → 结束生成五维报告；
 * 另提供英语自我介绍批改。题目来自题库，AI 只负责评分与点评。</p>
 */
@RestController
@RequestMapping("/api/interview")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('interview:view')")
public class InterviewController {

    private final InterviewService interviewService;
    private final com.demo.scaffoldbackend.learning.LearningSessionService learningSessions;

    /** 单场面试最长时长（分钟），与 Quartz 自动放弃共用同一个配置项 */
    @Value("${interview.reminder.max-session-minutes:60}")
    private int maxSessionMinutes;

    // ==================== 会话 / 问答 / 报告 ====================

    /** 面试配置：前端单场倒计时使用 */
    @GetMapping("/config")
    public Result<Map<String, Object>> config() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("maxSessionMinutes", maxSessionMinutes);
        return Result.success(data);
    }

    /** 开始一场模拟面试 */
    @PostMapping("/sessions")
    public Result<InterviewSessionVO> startSession(@Valid @RequestBody CreateInterviewSessionDTO dto) {
        return Result.success(interviewService.startSession(dto.getUserId(), dto));
    }

    /** 查询某用户的历史面试 */
    @GetMapping("/sessions")
    public Result<List<InterviewSessionVO>> listSessions(@RequestParam Integer userId) {
        return Result.success(interviewService.listSessions(userId));
    }

    /** 超时未作答提醒（前端轮询，与 Quartz 任务使用同一阈值） */
    @GetMapping("/reminders")
    public Result<List<InterviewReminderVO>> reminders(@RequestParam Integer userId) {
        return Result.success(interviewService.listIdleReminders(userId));
    }

    /** 未读报告提醒（Quartz 按 interview.reminder.cron 扫描后写入 Redis，前端轮询读取） */
    @GetMapping("/report-reminders")
    public Result<List<InterviewSessionVO>> reportReminders(@RequestParam Integer userId) {
        return Result.success(interviewService.listUnreadReportReminders(userId));
    }

    /** 放弃一场进行中的面试 */
    @PostMapping("/sessions/{id}/abandon")
    public Result<Void> abandon(@PathVariable Integer id) {
        learningSessions.finishBusiness(
            com.demo.scaffoldbackend.mock.support.MockAuthUtil.currentUserId(),
            "INTERVIEW",
            id
        );
        interviewService.abandonSession(id);
        return Result.success(null);
    }

    /** 心跳：用户点"继续作答"后刷新活跃时间，超时提醒重新计时 */
    @PostMapping("/sessions/{id}/heartbeat")
    public Result<Void> heartbeat(@PathVariable Integer id) {
        interviewService.touchSession(id);
        return Result.success(null);
    }

    /** 查询会话详情 */
    @GetMapping("/sessions/{id}")
    public Result<InterviewSessionVO> getSession(@PathVariable Integer id) {
        return Result.success(interviewService.getSession(id));
    }

    /** 获取当前待作答的题目 */
    @GetMapping("/sessions/{id}/question")
    public Result<InterviewTurnVO> getQuestion(@PathVariable Integer id) {
        return Result.success(interviewService.getCurrentQuestion(id));
    }

    /** 已作答的历史轮次（回看上一题的评价） */
    @GetMapping("/sessions/{id}/turns")
    public Result<List<InterviewTurnVO>> listAnsweredTurns(@PathVariable Integer id) {
        return Result.success(interviewService.listAnsweredTurns(id));
    }

    /** 提交本轮回答（返回 AI 点评与评分） */
    @PostMapping("/sessions/{id}/answers")
    public Result<InterviewTurnVO> submitAnswer(@PathVariable Integer id, @Valid @RequestBody AnswerInterviewDTO dto) {
        dto.setSessionId(id);
        return Result.success(interviewService.submitAnswer(id, dto));
    }

    /** 基于某轮回答生成压力追问 */
    @PostMapping("/sessions/{id}/follow-up")
    public Result<InterviewTurnVO> followUp(@PathVariable Integer id, @Valid @RequestBody FollowUpDTO dto) {
        dto.setSessionId(id);
        return Result.success(interviewService.generateFollowUp(id, dto));
    }

    /** 结束面试并生成五维报告 */
    @PostMapping("/sessions/{id}/finish")
    public Result<FinalInterviewReportVO> finish(@PathVariable Integer id) {
        learningSessions.finishBusiness(
            com.demo.scaffoldbackend.mock.support.MockAuthUtil.currentUserId(),
            "INTERVIEW",
            id
        );
        return Result.success(interviewService.finishSession(id));
    }

    /** 查询面试报告 */
    @GetMapping("/sessions/{id}/report")
    public Result<FinalInterviewReportVO> getReport(@PathVariable Integer id) {
        return Result.success(interviewService.getReport(id));
    }

    /** 自我介绍批改（中英文自适应，传 userId 时保存批改记录） */
    @PostMapping("/english-introduction/review")
    public Result<EnglishReviewVO> reviewEnglish(@Valid @RequestBody EnglishReviewDTO dto) {
        return Result.success(interviewService.reviewEnglish(dto.getUserId(), dto.getIntroduction()));
    }

    /** 自我介绍批改历史 */
    @GetMapping("/english-introductions")
    public Result<List<EnglishReviewVO>> listEnglishReviews(@RequestParam Integer userId) {
        return Result.success(interviewService.listEnglishReviews(userId));
    }

    // ==================== 历史训练记录（旧表 interview_record） ====================

    /** 根据用户ID查询复试训练记录列表 */
    @GetMapping("/user/{userId}")
    public Result<List<InterviewRecordVO>> listByUserId(@PathVariable Integer userId) {
        return null;
    }

    /** 分页查询复试训练记录列表 */
    @PreAuthorize("hasAuthority('interview:manage')")
    @GetMapping
    public Result<PageResult<InterviewRecordVO>> list(
        @RequestParam(defaultValue = "1") Integer page,
        @RequestParam(defaultValue = "10") Integer size
    ) {
        return null;
    }

    /** 根据ID查询复试训练记录 */
    @PreAuthorize("hasAuthority('interview:manage')")
    @GetMapping("/{id}")
    public Result<InterviewRecordVO> getById(@PathVariable Integer id) {
        return null;
    }

    /** 新增复试训练记录 */
    @PreAuthorize("hasAuthority('interview:manage')")
    @PostMapping
    public Result<InterviewRecordVO> create(@Valid @RequestBody InterviewRecordDTO recordDTO) {
        return null;
    }

    /** 更新复试训练记录 */
    @PreAuthorize("hasAuthority('interview:manage')")
    @PutMapping("/{id}")
    public Result<InterviewRecordVO> update(@PathVariable Integer id, @Valid @RequestBody InterviewRecordDTO recordDTO) {
        return null;
    }

    /** 删除复试训练记录 */
    @PreAuthorize("hasAuthority('interview:manage')")
    @DeleteMapping("/{id}")
    public Result<Boolean> delete(@PathVariable Integer id) {
        return null;
    }
}
