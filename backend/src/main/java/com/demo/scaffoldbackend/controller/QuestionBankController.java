package com.demo.scaffoldbackend.controller;

import com.demo.scaffoldbackend.common.result.PageResult;
import com.demo.scaffoldbackend.common.result.Result;
import com.demo.scaffoldbackend.dto.ExamPaperDTO;
import com.demo.scaffoldbackend.dto.ExamQuestionDTO;
import com.demo.scaffoldbackend.dto.QuestionContentDTO;
import com.demo.scaffoldbackend.vo.ExamPaperVO;
import com.demo.scaffoldbackend.vo.ExamQuestionVO;
import com.demo.scaffoldbackend.vo.QuestionContentVO;
import jakarta.validation.Valid;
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

import java.util.List;

/**
 * 题库模块
 */
@RestController
@RequestMapping("/api/question-bank")
@PreAuthorize("hasAuthority('mock:view')")
public class QuestionBankController {

    // ===== 试卷 =====

    /** 分页查询试卷列表（可按科目过滤） */
    @GetMapping("/paper")
    public Result<PageResult<ExamPaperVO>> listPapers(@RequestParam(defaultValue = "1") Integer page,
                                                      @RequestParam(defaultValue = "10") Integer size,
                                                      @RequestParam(required = false) String examSubject) {
        return null;
    }

    /** 根据科目查询试卷列表 */
    @GetMapping("/paper/subject/{examSubject}")
    public Result<List<ExamPaperVO>> listPapersBySubject(@PathVariable String examSubject) {
        return null;
    }

    /** 根据ID查询试卷 */
    @GetMapping("/paper/{id}")
    public Result<ExamPaperVO> getPaperById(@PathVariable Integer id) {
        return null;
    }

    /** 新增试卷 */
    @PostMapping("/paper")
    @PreAuthorize("hasAuthority('mock:manage')")
    public Result<ExamPaperVO> createPaper(@Valid @RequestBody ExamPaperDTO paperDTO) {
        return null;
    }

    /** 更新试卷 */
    @PutMapping("/paper/{id}")
    @PreAuthorize("hasAuthority('mock:manage')")
    public Result<ExamPaperVO> updatePaper(@PathVariable Integer id, @Valid @RequestBody ExamPaperDTO paperDTO) {
        return null;
    }

    /** 删除试卷 */
    @DeleteMapping("/paper/{id}")
    @PreAuthorize("hasAuthority('mock:manage')")
    public Result<Boolean> deletePaper(@PathVariable Integer id) {
        return null;
    }

    // ===== 题目 =====

    /** 根据试卷ID查询题目列表 */
    @GetMapping("/question/paper/{paperId}")
    public Result<List<ExamQuestionVO>> listQuestionsByPaperId(@PathVariable Integer paperId) {
        return null;
    }

    /** 分页查询题目列表 */
    @GetMapping("/question")
    public Result<PageResult<ExamQuestionVO>> listQuestions(@RequestParam(defaultValue = "1") Integer page,
                                                            @RequestParam(defaultValue = "10") Integer size) {
        return null;
    }

    /** 根据ID查询题目 */
    @GetMapping("/question/{id}")
    public Result<ExamQuestionVO> getQuestionById(@PathVariable Integer id) {
        return null;
    }

    /** 新增题目 */
    @PostMapping("/question")
    @PreAuthorize("hasAuthority('mock:manage')")
    public Result<ExamQuestionVO> createQuestion(@Valid @RequestBody ExamQuestionDTO questionDTO) {
        return null;
    }

    /** 更新题目 */
    @PutMapping("/question/{id}")
    @PreAuthorize("hasAuthority('mock:manage')")
    public Result<ExamQuestionVO> updateQuestion(@PathVariable Integer id, @Valid @RequestBody ExamQuestionDTO questionDTO) {
        return null;
    }

    /** 删除题目 */
    @DeleteMapping("/question/{id}")
    @PreAuthorize("hasAuthority('mock:manage')")
    public Result<Boolean> deleteQuestion(@PathVariable Integer id) {
        return null;
    }

    // ===== 题目内容 =====

    /** 根据ID查询题目内容 */
    @GetMapping("/content/{id}")
    public Result<QuestionContentVO> getContentById(@PathVariable Integer id) {
        return null;
    }

    /** 新增题目内容 */
    @PostMapping("/content")
    @PreAuthorize("hasAuthority('mock:manage')")
    public Result<QuestionContentVO> createContent(@Valid @RequestBody QuestionContentDTO contentDTO) {
        return null;
    }

    /** 更新题目内容 */
    @PutMapping("/content/{id}")
    @PreAuthorize("hasAuthority('mock:manage')")
    public Result<QuestionContentVO> updateContent(@PathVariable Integer id, @Valid @RequestBody QuestionContentDTO contentDTO) {
        return null;
    }

    /** 删除题目内容 */
    @DeleteMapping("/content/{id}")
    @PreAuthorize("hasAuthority('mock:manage')")
    public Result<Boolean> deleteContent(@PathVariable Integer id) {
        return null;
    }
}
