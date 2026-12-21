package com.demo.scaffoldbackend.mock.controller;

import com.demo.scaffoldbackend.common.result.Result;
import com.demo.scaffoldbackend.mock.dto.MockAnswerDTO;
import com.demo.scaffoldbackend.mock.dto.MockStartDTO;
import com.demo.scaffoldbackend.mock.service.MockExamService;
import com.demo.scaffoldbackend.mock.support.MockAuthUtil;
import com.demo.scaffoldbackend.mock.vo.MockAnswerSaveVO;
import com.demo.scaffoldbackend.mock.vo.MockExamStartVO;
import com.demo.scaffoldbackend.mock.vo.MockHistoryVO;
import com.demo.scaffoldbackend.mock.vo.MockPaperVO;
import com.demo.scaffoldbackend.mock.vo.MockReportVO;
import com.demo.scaffoldbackend.mock.vo.MockSubjectiveUploadVO;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import java.util.List;

/**
 * 组员 3：独立模考与主观题 AI 批改接口。
 *
 * <p>接口前缀：/api/mock，全部要求登录（JWT）。</p>
 */
@RestController
@RequestMapping("/api/mock")
@PreAuthorize("hasAuthority('mock:view')")
public class MockExamModuleController {

    private final MockExamService mockExamService;
    private final com.demo.scaffoldbackend.learning.LearningSessionService learningSessions;

    public MockExamModuleController(
        MockExamService mockExamService,
        com.demo.scaffoldbackend.learning.LearningSessionService learningSessions
    ) {
        this.mockExamService = mockExamService;
        this.learningSessions = learningSessions;
    }

    /** 模考试卷列表 */
    @GetMapping("/papers")
    public Result<List<MockPaperVO>> papers() {
        return Result.success(mockExamService.listPapers());
    }

    /** 开始考试：生成考试记录与开始/截止时间；进行中记录优先续考，到期记录进入结算 */
    @PostMapping("/exams/start")
    public Result<MockExamStartVO> start(@Valid @RequestBody MockStartDTO dto) {
        return Result.success(mockExamService.start(dto, MockAuthUtil.currentUserId()));
    }

    /** 自动保存答案 */
    @PutMapping("/exams/{id}/answers")
    public Result<MockAnswerSaveVO> saveAnswer(@PathVariable Integer id, @Valid @RequestBody MockAnswerDTO dto) {
        return Result.success(mockExamService.saveAnswer(id, dto, MockAuthUtil.currentUserId()));
    }

    /** 主观题上传：文字或图片；图片自动 OCR，未配置 OCR 时保留图片并提示补充文字 */
    @PostMapping(value = "/exams/{id}/subjective-upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<MockSubjectiveUploadVO> subjectiveUpload(
        @PathVariable Integer id,
        @RequestParam Integer questionId,
        @RequestParam(required = false) String text,
        @RequestParam(required = false) MultipartFile file
    ) {
        return Result.success(
            mockExamService.uploadSubjective(id, questionId, text, file, MockAuthUtil.currentUserId())
        );
    }

    /** 交卷：客观题自动判分，主观题 AI/规则评分并汇总总分 */
    @PostMapping("/exams/{id}/submit")
    public Result<MockReportVO> submit(@PathVariable Integer id) {
        Integer userId = MockAuthUtil.currentUserId();
        MockReportVO report = mockExamService.submit(id, userId);
        learningSessions.finishBusiness(userId, "MOCK", id);
        return Result.success(report);
    }

    /** 成绩报告 */
    @GetMapping("/exams/{id}/report")
    public Result<MockReportVO> report(@PathVariable Integer id) {
        return Result.success(mockExamService.report(id, MockAuthUtil.currentUserId()));
    }

    /** 历史模考记录 */
    @GetMapping("/exams/history")
    public Result<List<MockHistoryVO>> history() {
        return Result.success(mockExamService.history(MockAuthUtil.currentUserId()));
    }
}
