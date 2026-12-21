package com.demo.scaffoldbackend.mock.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.demo.scaffoldbackend.common.exception.BusinessException;
import com.demo.scaffoldbackend.mapper.MockAnswerRecordMapper;
import com.demo.scaffoldbackend.mapper.MockExamRecordMapper;
import com.demo.scaffoldbackend.mapper.MockPaperMapper;
import com.demo.scaffoldbackend.mapper.MockQuestionSnapshotMapper;
import com.demo.scaffoldbackend.mapper.MockSubjectiveGradeMapper;
import com.demo.scaffoldbackend.mock.dto.MockAnswerDTO;
import com.demo.scaffoldbackend.mock.dto.MockStartDTO;
import com.demo.scaffoldbackend.mock.entity.MockAnswerRecord;
import com.demo.scaffoldbackend.mock.entity.MockExamRecord;
import com.demo.scaffoldbackend.mock.entity.MockPaper;
import com.demo.scaffoldbackend.mock.entity.MockQuestionSnapshot;
import com.demo.scaffoldbackend.mock.entity.MockSubjectiveGrade;
import com.demo.scaffoldbackend.mock.vo.MockAnswerSaveVO;
import com.demo.scaffoldbackend.mock.vo.MockExamStartVO;
import com.demo.scaffoldbackend.mock.vo.MockHistoryVO;
import com.demo.scaffoldbackend.mock.vo.MockOptionVO;
import com.demo.scaffoldbackend.mock.vo.MockPaperVO;
import com.demo.scaffoldbackend.mock.vo.MockQuestionVO;
import com.demo.scaffoldbackend.mock.vo.MockReportQuestionVO;
import com.demo.scaffoldbackend.mock.vo.MockReportVO;
import com.demo.scaffoldbackend.mock.vo.MockSubjectiveUploadVO;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 独立模考与主观题 AI 批改业务实现。
 */
@Service
public class MockExamService {

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final String STATUS_ONGOING = "ONGOING";
    private static final String STATUS_SUBMITTING = "SUBMITTING";
    private static final String STATUS_SUBMITTED = "SUBMITTED";
    private static final String TYPE_SUBJECTIVE = "SUBJECTIVE";

    private final MockPaperMapper paperMapper;
    private final MockQuestionSnapshotMapper snapshotMapper;
    private final MockSubjectiveGradeMapper gradeMapper;
    private final MockExamRecordMapper examMapper;
    private final MockAnswerRecordMapper answerMapper;
    private final MockFileService fileService;
    private final AiGradingService aiGradingService;
    private final ObjectMapper objectMapper;

    public MockExamService(MockPaperMapper paperMapper,
                           MockQuestionSnapshotMapper snapshotMapper,
                           MockSubjectiveGradeMapper gradeMapper,
                           MockExamRecordMapper examMapper,
                           MockAnswerRecordMapper answerMapper,
                           MockFileService fileService,
                           AiGradingService aiGradingService,
                           ObjectMapper objectMapper) {
        this.paperMapper = paperMapper;
        this.snapshotMapper = snapshotMapper;
        this.gradeMapper = gradeMapper;
        this.examMapper = examMapper;
        this.answerMapper = answerMapper;
        this.fileService = fileService;
        this.aiGradingService = aiGradingService;
        this.objectMapper = objectMapper;
    }

    // ===== 试卷列表 =====

    public List<MockPaperVO> listPapers() {
        List<MockPaper> papers = paperMapper.selectList(new LambdaQueryWrapper<MockPaper>()
                .eq(MockPaper::getStatus, "ENABLED")
                .orderByAsc(MockPaper::getId));
        List<MockPaperVO> result = new ArrayList<>();
        if (papers.isEmpty()) {
            return result;
        }
        Map<Integer, Integer> questionCounts = questionCountsOf(papers);
        for (MockPaper paper : papers) {
            MockPaperVO vo = new MockPaperVO();
            vo.setId(paper.getId());
            vo.setPaperName(paper.getPaperName());
            vo.setExamSubject(paper.getExamSubject());
            vo.setDurationMinutes(durationMinutesOf(paper));
            vo.setDurationSeconds(durationSecondsOf(paper));
            vo.setTotalScore(paper.getTotalScore());
            vo.setDescription(paper.getDescription());
            vo.setQuestionCount(questionCounts.getOrDefault(paper.getId(), 0));
            result.add(vo);
        }
        return result;
    }

    /** 一次聚合查询算出各试卷题量，避免逐套卷子各查一次（N+1）。 */
    private Map<Integer, Integer> questionCountsOf(List<MockPaper> papers) {
        List<Integer> paperIds = new ArrayList<>();
        for (MockPaper paper : papers) {
            paperIds.add(paper.getId());
        }
        List<Map<String, Object>> rows = snapshotMapper.selectMaps(new QueryWrapper<MockQuestionSnapshot>()
                .select("paper_id", "COUNT(*) AS total")
                .in("paper_id", paperIds)
                .groupBy("paper_id"));
        Map<Integer, Integer> counts = new HashMap<>();
        for (Map<String, Object> row : rows) {
            if (row == null) {
                continue;
            }
            Object paperId = row.get("paper_id");
            Object total = row.get("total");
            if (paperId instanceof Number id && total instanceof Number count) {
                counts.put(id.intValue(), count.intValue());
            }
        }
        return counts;
    }

    // ===== 开始考试 =====

    @Transactional
    public MockExamStartVO start(MockStartDTO dto, Integer userId) {
        if (dto == null || dto.getPaperId() == null) {
            throw new BusinessException(400, "请选择要作答的试卷");
        }
        MockPaper paper = requirePaper(dto.getPaperId());
        LocalDateTime now = LocalDateTime.now();

        // 进行中的考试始终先恢复；已到期的记录由前端立即交卷，只结算截止前已保存的答案。
        // 试卷中途被下架也允许续考，否则学生一刷新就被 409 挡住，记录会永远停在 ONGOING。
        List<MockExamRecord> ongoing = examMapper.selectList(new LambdaQueryWrapper<MockExamRecord>()
                .eq(MockExamRecord::getUserId, userId)
                .eq(MockExamRecord::getPaperId, paper.getId())
                .eq(MockExamRecord::getExamStatus, STATUS_ONGOING)
                .orderByDesc(MockExamRecord::getId));
        if (!ongoing.isEmpty()) {
            return buildStart(ongoing.get(0), paper);
        }

        if (!"ENABLED".equalsIgnoreCase(paper.getStatus())) {
            throw new BusinessException(409, "该试卷已下架，无法开始新的模考");
        }
        if (snapshotsOf(paper.getId()).isEmpty()) {
            throw new BusinessException(409, "该试卷暂无题目");
        }

        MockExamRecord exam = new MockExamRecord();
        exam.setUserId(userId);
        exam.setPaperId(paper.getId());
        exam.setStartTime(now);
        exam.setExamStatus(STATUS_ONGOING);
        exam.setCreateTime(now);
        exam.setUpdateTime(now);
        examMapper.insert(exam);
        return buildStart(exam, paper);
    }

    // ===== 自动保存答案 =====

    @Transactional
    public MockAnswerSaveVO saveAnswer(Integer examId, MockAnswerDTO dto, Integer userId) {
        MockExamRecord exam = ensureExam(examId, userId);
        ensureOngoing(exam);
        if (dto == null || dto.getQuestionId() == null) {
            throw new BusinessException(400, "题目ID不能为空");
        }
        MockQuestionSnapshot snapshot = snapshotMapper.selectById(dto.getQuestionId());
        if (snapshot == null || !snapshot.getPaperId().equals(exam.getPaperId())) {
            throw new BusinessException(404, "题目不存在或不属于当前试卷");
        }
        MockAnswerRecord record = upsertAnswer(exam, snapshot.getId(), dto.getUserAnswer());

        MockAnswerSaveVO vo = new MockAnswerSaveVO();
        vo.setQuestionId(snapshot.getId());
        vo.setUserAnswer(record.getUserAnswer());
        vo.setSaved(Boolean.TRUE);
        vo.setAnswerTime(format(record.getAnswerTime()));
        return vo;
    }

    // ===== 主观题文本 / 图片上传（图片自动 OCR） =====

    public MockSubjectiveUploadVO uploadSubjective(Integer examId, Integer questionId, String text,
                                                   MultipartFile file, Integer userId) {
        MockExamRecord exam = ensureExam(examId, userId);
        ensureOngoing(exam);
        if (questionId == null) {
            throw new BusinessException(400, "题目ID不能为空");
        }
        MockQuestionSnapshot snapshot = snapshotMapper.selectById(questionId);
        if (snapshot == null || !snapshot.getPaperId().equals(exam.getPaperId())) {
            throw new BusinessException(404, "题目不存在或不属于当前试卷");
        }
        if (!TYPE_SUBJECTIVE.equalsIgnoreCase(snapshot.getQType())) {
            throw new BusinessException(400, "仅主观题支持图片上传");
        }

        String answerText = text == null ? "" : text.trim();
        String imageUrl = null;
        String ocrText = null;
        boolean ocrApplied = false;

        if (file != null && !file.isEmpty()) {
            try {
                imageUrl = fileService.store(file);
                if (answerText.isEmpty() && aiGradingService.aiEnabled()) {
                    byte[] bytes = file.getBytes();
                    String recognized = aiGradingService.ocr(bytes, file.getContentType());
                    if (recognized != null && !recognized.isBlank()) {
                        answerText = recognized.trim();
                        ocrText = answerText;
                        ocrApplied = true;
                    }
                }
            } catch (IOException e) {
                throw new BusinessException(500, "读取上传图片失败，请重试");
            }
        }

        if (answerText.isEmpty() && imageUrl == null) {
            throw new BusinessException(400, "请填写文字答案或上传作答图片");
        }

        upsertAnswer(exam, questionId, answerText.isEmpty() ? null : answerText);
        upsertGradeDraft(exam, snapshot, answerText, ocrText, imageUrl);

        MockSubjectiveUploadVO vo = new MockSubjectiveUploadVO();
        vo.setQuestionId(questionId);
        vo.setAnswerText(answerText);
        vo.setOcrText(ocrText);
        vo.setImageUrl(imageUrl);
        vo.setOcrApplied(ocrApplied);
        return vo;
    }

    // ===== 交卷与自动判分 =====

    public MockReportVO submit(Integer examId, Integer userId) {
        MockExamRecord exam = ensureExam(examId, userId);
        if (STATUS_SUBMITTED.equalsIgnoreCase(exam.getExamStatus())) {
            return report(examId, userId);
        }
        if (STATUS_SUBMITTING.equalsIgnoreCase(exam.getExamStatus())) {
            throw new BusinessException(409, "本次模考正在评分，请稍后查看报告");
        }
        if (!STATUS_ONGOING.equalsIgnoreCase(exam.getExamStatus())) {
            throw new BusinessException(409, "当前考试状态不允许交卷");
        }
        MockPaper paper = requirePaper(exam.getPaperId());
        List<MockQuestionSnapshot> snapshots = snapshotsOf(paper.getId());
        if (snapshots.isEmpty()) {
            throw new BusinessException(400, "试卷暂无题目，无法交卷");
        }

        LocalDateTime submitTime = LocalDateTime.now();
        int claimed = examMapper.update(null, new UpdateWrapper<MockExamRecord>()
                .set("exam_status", STATUS_SUBMITTING)
                .set("submit_time", submitTime)
                .set("update_time", submitTime)
                .eq("id", examId)
                .eq("user_id", userId)
                .eq("exam_status", STATUS_ONGOING));
        if (claimed != 1) {
            MockExamRecord latest = ensureExam(examId, userId);
            if (STATUS_SUBMITTED.equalsIgnoreCase(latest.getExamStatus())) {
                return report(examId, userId);
            }
            throw new BusinessException(409, "本次模考正在交卷，请勿重复提交");
        }
        exam.setExamStatus(STATUS_SUBMITTING);
        exam.setSubmitTime(submitTime);

        try {
            // AI/OCR 等外部调用不放在数据库事务中，避免逐题请求长期占用连接。
            Map<Integer, MockAnswerRecord> answerMap = answersOf(exam.getId());
            Map<Integer, MockSubjectiveGrade> gradeMap = gradesOf(exam.getId());
            double objectiveScore = 0;
            double objectiveTotal = 0;
            double subjectiveScore = 0;
            double subjectiveTotal = 0;

            for (MockQuestionSnapshot snapshot : snapshots) {
                double maxScore = snapshot.getScore() == null ? 0 : snapshot.getScore();
                MockAnswerRecord record = answerMap.get(snapshot.getId());
                String answer = record == null ? null : record.getUserAnswer();

                if (TYPE_SUBJECTIVE.equalsIgnoreCase(snapshot.getQType())) {
                    AiGradingService.GradeResult result = aiGradingService.grade(
                            snapshot.getQuestionText(), snapshot.getReferenceAnswer(), snapshot.getKeywords(),
                            answer, maxScore);
                    MockSubjectiveGrade grade = gradeMap.get(snapshot.getId());
                    if (grade == null) {
                        grade = new MockSubjectiveGrade();
                        grade.setExamId(exam.getId());
                        grade.setQuestionId(snapshot.getId());
                        grade.setUserId(userId);
                        grade.setMaxScore(maxScore);
                        grade.setCreateTime(submitTime);
                    }
                    grade.setAnswerText(answer);
                    grade.setScore(result.getScore());
                    grade.setAiComment(result.getComment());
                    grade.setImprovement(result.getImprovement());
                    grade.setGradeSource(result.getSource());
                    grade.setMaxScore(maxScore);
                    grade.setUpdateTime(submitTime);
                    if (grade.getId() == null) {
                        gradeMapper.insert(grade);
                    } else {
                        gradeMapper.updateById(grade);
                    }

                    if (record != null) {
                        record.setIsCorrect(null);
                        record.setScoreObtain(result.getScore());
                        record.setUpdateTime(submitTime);
                        answerMapper.updateById(record);
                    }
                    subjectiveScore += result.getScore();
                    subjectiveTotal += maxScore;
                } else {
                    boolean correct = isCorrect(snapshot.getQType(), snapshot.getReferenceAnswer(), answer);
                    double obtain = correct ? maxScore : 0;
                    if (record != null) {
                        record.setIsCorrect(correct);
                        record.setScoreObtain(obtain);
                        record.setUpdateTime(submitTime);
                        answerMapper.updateById(record);
                    }
                    objectiveScore += obtain;
                    objectiveTotal += maxScore;
                }
            }

            double total = round1(objectiveScore + subjectiveScore);
            exam.setScore(total);
            exam.setExamStatus(STATUS_SUBMITTED);
            exam.setEstimateRange("客观题 " + numberText(objectiveScore) + "/" + numberText(objectiveTotal)
                    + " · 主观题 " + numberText(subjectiveScore) + "/" + numberText(subjectiveTotal));
            exam.setUpdateTime(LocalDateTime.now());
            examMapper.updateById(exam);
            return report(examId, userId);
        } catch (RuntimeException ex) {
            // 评分过程中出现异常时允许重试；已生成的逐题结果会在下次交卷时覆盖。
            examMapper.update(null, new UpdateWrapper<MockExamRecord>()
                    .set("exam_status", STATUS_ONGOING)
                    .set("submit_time", null)
                    .set("update_time", LocalDateTime.now())
                    .eq("id", examId)
                    .eq("exam_status", STATUS_SUBMITTING));
            exam.setExamStatus(STATUS_ONGOING);
            exam.setSubmitTime(null);
            throw ex;
        }
    }

    // ===== 成绩报告 =====

    public MockReportVO report(Integer examId, Integer userId) {
        MockExamRecord exam = ensureExam(examId, userId);
        if (STATUS_SUBMITTING.equalsIgnoreCase(exam.getExamStatus())) {
            throw new BusinessException(409, "本次模考正在评分，请稍后查看报告");
        }
        if (!STATUS_SUBMITTED.equalsIgnoreCase(exam.getExamStatus())) {
            throw new BusinessException(409, "本次模考尚未交卷，暂无成绩报告");
        }
        MockPaper paper = requirePaper(exam.getPaperId());
        List<MockQuestionSnapshot> snapshots = snapshotsOf(paper.getId());
        Map<Integer, MockAnswerRecord> answerMap = answersOf(exam.getId());
        Map<Integer, MockSubjectiveGrade> gradeMap = gradesOf(exam.getId());

        double objectiveScore = 0;
        double objectiveTotal = 0;
        double subjectiveScore = 0;
        double subjectiveTotal = 0;
        int objectiveCount = 0;
        int correctCount = 0;
        List<MockReportQuestionVO> questions = new ArrayList<>();

        for (MockQuestionSnapshot snapshot : snapshots) {
            double maxScore = snapshot.getScore() == null ? 0 : snapshot.getScore();
            MockAnswerRecord record = answerMap.get(snapshot.getId());
            String answer = record == null ? null : record.getUserAnswer();

            MockReportQuestionVO question = new MockReportQuestionVO();
            question.setId(snapshot.getId());
            question.setQuestionNo(snapshot.getQuestionNo());
            question.setQType(snapshot.getQType());
            question.setQuestionText(snapshot.getQuestionText());
            question.setOptions(parseOptions(snapshot.getOptionsJson()));
            question.setReferenceAnswer(snapshot.getReferenceAnswer());
            question.setAnalysis(snapshot.getAnalysis());
            question.setUserAnswer(answer);
            question.setMaxScore(maxScore);

            if (TYPE_SUBJECTIVE.equalsIgnoreCase(snapshot.getQType())) {
                MockSubjectiveGrade grade = gradeMap.get(snapshot.getId());
                double obtain = grade != null && grade.getScore() != null ? grade.getScore() : 0;
                question.setScoreObtain(obtain);
                question.setAiComment(grade == null ? "未评分" : grade.getAiComment());
                question.setImprovement(grade == null ? null : grade.getImprovement());
                question.setGradeSource(grade == null ? "RULE" : grade.getGradeSource());
                question.setImageUrl(grade == null ? null : grade.getImageUrl());
                question.setOcrText(grade == null ? null : grade.getOcrText());
                subjectiveScore += obtain;
                subjectiveTotal += maxScore;
            } else {
                boolean correct = record != null && Boolean.TRUE.equals(record.getIsCorrect());
                double obtain = record != null && record.getScoreObtain() != null
                        ? record.getScoreObtain() : (correct ? maxScore : 0);
                question.setCorrect(correct);
                question.setScoreObtain(obtain);
                if (correct) {
                    correctCount++;
                }
                objectiveCount++;
                objectiveScore += obtain;
                objectiveTotal += maxScore;
            }
            questions.add(question);
        }

        double total = exam.getScore() != null ? exam.getScore() : round1(objectiveScore + subjectiveScore);
        double accuracy = objectiveCount == 0 ? 0 : round1(correctCount * 100.0 / objectiveCount);

        MockReportVO vo = new MockReportVO();
        vo.setExamId(exam.getId());
        vo.setPaperId(paper.getId());
        vo.setPaperName(paper.getPaperName());
        vo.setExamSubject(paper.getExamSubject());
        vo.setScore(total);
        vo.setTotalScore(paper.getTotalScore());
        vo.setObjectiveScore(round1(objectiveScore));
        vo.setObjectiveTotalScore(round1(objectiveTotal));
        vo.setSubjectiveScore(round1(subjectiveScore));
        vo.setSubjectiveTotalScore(round1(subjectiveTotal));
        vo.setObjectiveCorrectCount(correctCount);
        vo.setObjectiveQuestionCount(objectiveCount);
        vo.setObjectiveAccuracy(accuracy);
        vo.setStartTime(format(exam.getStartTime()));
        vo.setSubmitTime(format(exam.getSubmitTime()));
        vo.setDurationUsedMinutes(durationUsed(exam));
        vo.setEstimateRange(exam.getEstimateRange());
        vo.setOverallComment(overallComment(total, paper.getTotalScore(), accuracy,
                subjectiveScore, subjectiveTotal));
        vo.setQuestions(questions);
        return vo;
    }

    // ===== 历史记录 =====

    public List<MockHistoryVO> history(Integer userId) {
        List<MockExamRecord> exams = examMapper.selectList(new LambdaQueryWrapper<MockExamRecord>()
                .eq(MockExamRecord::getUserId, userId)
                .orderByDesc(MockExamRecord::getId)
                .last("LIMIT 50"));
        Map<Integer, MockPaper> paperCache = new HashMap<>();
        Map<Integer, Map<Integer, String>> typeCache = new HashMap<>();
        List<MockHistoryVO> result = new ArrayList<>();

        for (MockExamRecord exam : exams) {
            MockPaper paper = paperCache.get(exam.getPaperId());
            if (paper == null && !paperCache.containsKey(exam.getPaperId())) {
                paper = paperMapper.selectById(exam.getPaperId());
                paperCache.put(exam.getPaperId(), paper);
            }
            Map<Integer, String> types = typeCache.get(exam.getPaperId());
            if (types == null) {
                types = new LinkedHashMap<>();
                for (MockQuestionSnapshot snapshot : snapshotsOf(exam.getPaperId())) {
                    types.put(snapshot.getId(), snapshot.getQType());
                }
                typeCache.put(exam.getPaperId(), types);
            }
            double objectiveScore = 0;
            double subjectiveScore = 0;
            for (MockAnswerRecord record : answerRecordsOf(exam.getId())) {
                String type = types.get(record.getQuestionId());
                if (type == null || record.getScoreObtain() == null) {
                    continue;
                }
                if (TYPE_SUBJECTIVE.equalsIgnoreCase(type)) {
                    subjectiveScore += record.getScoreObtain();
                } else {
                    objectiveScore += record.getScoreObtain();
                }
            }

            MockHistoryVO vo = new MockHistoryVO();
            vo.setExamId(exam.getId());
            vo.setPaperId(exam.getPaperId());
            vo.setPaperName(paper == null ? "试卷已删除" : paper.getPaperName());
            vo.setExamSubject(paper == null ? null : paper.getExamSubject());
            vo.setScore(exam.getScore());
            vo.setTotalScore(paper == null ? null : paper.getTotalScore());
            vo.setExamStatus(exam.getExamStatus());
            vo.setStartTime(format(exam.getStartTime()));
            vo.setSubmitTime(format(exam.getSubmitTime()));
            vo.setObjectiveScore(round1(objectiveScore));
            vo.setSubjectiveScore(round1(subjectiveScore));
            result.add(vo);
        }
        return result;
    }

    // ===== 内部工具 =====

    private MockExamStartVO buildStart(MockExamRecord exam, MockPaper paper) {
        Map<Integer, MockAnswerRecord> answerMap = answersOf(exam.getId());
        Map<Integer, MockSubjectiveGrade> gradeMap = gradesOf(exam.getId());
        List<MockQuestionVO> questions = new ArrayList<>();
        for (MockQuestionSnapshot snapshot : snapshotsOf(paper.getId())) {
            MockQuestionVO question = new MockQuestionVO();
            question.setId(snapshot.getId());
            question.setQuestionNo(snapshot.getQuestionNo());
            question.setQType(snapshot.getQType());
            question.setQuestionText(snapshot.getQuestionText());
            question.setOptions(parseOptions(snapshot.getOptionsJson()));
            question.setScore(snapshot.getScore());
            MockAnswerRecord record = answerMap.get(snapshot.getId());
            question.setUserAnswer(record == null ? null : record.getUserAnswer());
            MockSubjectiveGrade grade = gradeMap.get(snapshot.getId());
            question.setImageUrl(grade == null ? null : grade.getImageUrl());
            questions.add(question);
        }

        LocalDateTime startTime = exam.getStartTime() == null ? LocalDateTime.now() : exam.getStartTime();
        LocalDateTime deadline = startTime.plusSeconds(durationSecondsOf(paper));

        MockExamStartVO vo = new MockExamStartVO();
        vo.setExamId(exam.getId());
        vo.setPaperId(paper.getId());
        vo.setPaperName(paper.getPaperName());
        vo.setExamSubject(paper.getExamSubject());
        vo.setDurationMinutes(durationMinutesOf(paper));
        vo.setDurationSeconds(durationSecondsOf(paper));
        vo.setTotalScore(paper.getTotalScore());
        vo.setStartTime(format(startTime));
        vo.setDeadlineTime(format(deadline));
        vo.setStartEpochMillis(toEpoch(startTime));
        vo.setDeadlineEpochMillis(toEpoch(deadline));
        vo.setExamStatus(exam.getExamStatus());
        vo.setQuestions(questions);
        return vo;
    }

    private MockAnswerRecord upsertAnswer(MockExamRecord exam, Integer questionId, String userAnswer) {
        MockAnswerRecord record = answerMapper.selectOne(new LambdaQueryWrapper<MockAnswerRecord>()
                .eq(MockAnswerRecord::getMockExamId, exam.getId())
                .eq(MockAnswerRecord::getQuestionId, questionId)
                .last("LIMIT 1"));
        LocalDateTime now = LocalDateTime.now();
        if (record == null) {
            record = new MockAnswerRecord();
            record.setMockExamId(exam.getId());
            record.setUserId(exam.getUserId());
            record.setPaperId(exam.getPaperId());
            record.setQuestionId(questionId);
            record.setUserAnswer(userAnswer);
            record.setAnswerTime(now);
            record.setCreateTime(now);
            record.setUpdateTime(now);
            answerMapper.insert(record);
        } else {
            record.setUserAnswer(userAnswer);
            record.setAnswerTime(now);
            record.setUpdateTime(now);
            answerMapper.updateById(record);
        }
        return record;
    }

    private void upsertGradeDraft(MockExamRecord exam, MockQuestionSnapshot snapshot, String answerText,
                                  String ocrText, String imageUrl) {
        MockSubjectiveGrade grade = gradeMapper.selectOne(new LambdaQueryWrapper<MockSubjectiveGrade>()
                .eq(MockSubjectiveGrade::getExamId, exam.getId())
                .eq(MockSubjectiveGrade::getQuestionId, snapshot.getId())
                .last("LIMIT 1"));
        LocalDateTime now = LocalDateTime.now();
        if (grade == null) {
            grade = new MockSubjectiveGrade();
            grade.setExamId(exam.getId());
            grade.setQuestionId(snapshot.getId());
            grade.setUserId(exam.getUserId());
            grade.setAnswerText(answerText);
            grade.setOcrText(ocrText);
            grade.setImageUrl(imageUrl);
            grade.setMaxScore(snapshot.getScore());
            grade.setCreateTime(now);
            grade.setUpdateTime(now);
            gradeMapper.insert(grade);
        } else {
            grade.setAnswerText(answerText);
            if (ocrText != null) {
                grade.setOcrText(ocrText);
            }
            if (imageUrl != null) {
                grade.setImageUrl(imageUrl);
            }
            grade.setMaxScore(snapshot.getScore());
            grade.setUpdateTime(now);
            gradeMapper.updateById(grade);
        }
    }

    private MockExamRecord ensureExam(Integer examId, Integer userId) {
        if (examId == null) {
            throw new BusinessException(400, "模考ID不能为空");
        }
        MockExamRecord exam = examMapper.selectById(examId);
        if (exam == null) {
            throw new BusinessException(404, "模考记录不存在");
        }
        if (userId != null && !userId.equals(exam.getUserId())) {
            throw new BusinessException(403, "无权访问他人的模考记录");
        }
        return exam;
    }

    private void ensureOngoing(MockExamRecord exam) {
        if (!STATUS_ONGOING.equalsIgnoreCase(exam.getExamStatus())) {
            throw new BusinessException(409, STATUS_SUBMITTING.equalsIgnoreCase(exam.getExamStatus())
                    ? "本次模考正在评分，不能继续作答" : "本次模考已交卷，不能继续作答");
        }
        MockPaper paper = requirePaper(exam.getPaperId());
        LocalDateTime deadline = exam.getStartTime().plusSeconds(durationSecondsOf(paper));
        if (!LocalDateTime.now().isBefore(deadline)) {
            throw new BusinessException(409, "考试时间已结束，答案已锁定，请交卷查看报告");
        }
    }

    private MockPaper requirePaper(Integer paperId) {
        MockPaper paper = paperMapper.selectById(paperId);
        if (paper == null) {
            throw new BusinessException(404, "试卷不存在");
        }
        return paper;
    }

    private int durationMinutesOf(MockPaper paper) {
        return paper.getDurationMinutes() == null || paper.getDurationMinutes() <= 0
                ? 60 : paper.getDurationMinutes();
    }

    private int durationSecondsOf(MockPaper paper) {
        Integer seconds = paper.getDurationSeconds();
        return seconds != null && seconds > 0 ? seconds : durationMinutesOf(paper) * 60;
    }

    private List<MockQuestionSnapshot> snapshotsOf(Integer paperId) {
        return snapshotMapper.selectList(new LambdaQueryWrapper<MockQuestionSnapshot>()
                .eq(MockQuestionSnapshot::getPaperId, paperId)
                .orderByAsc(MockQuestionSnapshot::getQuestionNo)
                .orderByAsc(MockQuestionSnapshot::getId));
    }

    private List<MockAnswerRecord> answerRecordsOf(Integer examId) {
        return answerMapper.selectList(new LambdaQueryWrapper<MockAnswerRecord>()
                .eq(MockAnswerRecord::getMockExamId, examId));
    }

    private Map<Integer, MockAnswerRecord> answersOf(Integer examId) {
        Map<Integer, MockAnswerRecord> map = new HashMap<>();
        for (MockAnswerRecord record : answerRecordsOf(examId)) {
            map.put(record.getQuestionId(), record);
        }
        return map;
    }

    private Map<Integer, MockSubjectiveGrade> gradesOf(Integer examId) {
        Map<Integer, MockSubjectiveGrade> map = new HashMap<>();
        List<MockSubjectiveGrade> grades = gradeMapper.selectList(new LambdaQueryWrapper<MockSubjectiveGrade>()
                .eq(MockSubjectiveGrade::getExamId, examId));
        for (MockSubjectiveGrade grade : grades) {
            map.put(grade.getQuestionId(), grade);
        }
        return map;
    }

    @SuppressWarnings("unchecked")
    private List<MockOptionVO> parseOptions(String optionsJson) {
        if (optionsJson == null || optionsJson.isBlank()) {
            return List.of();
        }
        try {
            List<Map<String, Object>> raw = objectMapper.readValue(optionsJson, List.class);
            List<MockOptionVO> options = new ArrayList<>();
            for (Map<String, Object> item : raw) {
                MockOptionVO option = new MockOptionVO();
                option.setKey(String.valueOf(item.get("key")));
                option.setText(String.valueOf(item.get("text")));
                options.add(option);
            }
            return options;
        } catch (Exception e) {
            return List.of();
        }
    }

    private boolean isCorrect(String qType, String referenceAnswer, String userAnswer) {
        if (referenceAnswer == null || userAnswer == null || userAnswer.isBlank()) {
            return false;
        }
        String reference = normalizeAnswer(qType, referenceAnswer);
        String answer = normalizeAnswer(qType, userAnswer);
        return !reference.isEmpty() && reference.equals(answer);
    }

    private String normalizeAnswer(String qType, String value) {
        String text = value.trim().toUpperCase().replaceAll("\\s+", "");
        if ("MULTIPLE".equalsIgnoreCase(qType)) {
            List<Character> chars = new ArrayList<>();
            for (char c : text.toCharArray()) {
                if ((c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')) {
                    chars.add(c);
                }
            }
            Collections.sort(chars);
            StringBuilder builder = new StringBuilder();
            for (char c : chars) {
                if (builder.length() == 0 || builder.charAt(builder.length() - 1) != c) {
                    builder.append(c);
                }
            }
            return builder.toString();
        }
        if ("JUDGE".equalsIgnoreCase(qType)) {
            if ("正确".equals(text) || "对".equals(text) || "TRUE".equals(text) || "T".equals(text)) {
                return "T";
            }
            if ("错误".equals(text) || "错".equals(text) || "FALSE".equals(text) || "F".equals(text)) {
                return "F";
            }
        }
        if ("SINGLE".equalsIgnoreCase(qType)) {
            return text.replaceAll("[^A-Z0-9]", "");
        }
        return text;
    }

    private String overallComment(double score, Double paperTotal, double accuracy,
                                  double subjectiveScore, double subjectiveTotal) {
        double total = paperTotal == null || paperTotal <= 0 ? 0 : paperTotal;
        double ratio = total == 0 ? 0 : score / total;
        StringBuilder comment = new StringBuilder();
        if (ratio >= 0.85) {
            comment.append("整体表现优秀，知识点掌握扎实，建议保持节奏并尝试更高难度题目。");
        } else if (ratio >= 0.6) {
            comment.append("整体表现良好，基础较稳，建议针对失分题回顾知识点并做同类变式训练。");
        } else {
            comment.append("整体仍有提升空间，建议先回归基础概念，结合错题解析逐题复盘后再进行下一次模考。");
        }
        if (accuracy > 0 && accuracy < 60) {
            comment.append("客观题正确率偏低，建议加强基础题训练。");
        }
        if (subjectiveTotal > 0 && subjectiveScore / subjectiveTotal < 0.5) {
            comment.append("主观题得分偏低，注意答题步骤与关键得分点。");
        }
        return comment.toString();
    }

    private int durationUsed(MockExamRecord exam) {
        if (exam.getStartTime() == null || exam.getSubmitTime() == null) {
            return 0;
        }
        long minutes = ChronoUnit.MINUTES.between(exam.getStartTime(), exam.getSubmitTime());
        return (int) Math.max(0, minutes);
    }

    private String format(LocalDateTime time) {
        return time == null ? null : TIME_FORMAT.format(time);
    }

    private Long toEpoch(LocalDateTime time) {
        return time == null ? null : time.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    private double round1(double value) {
        return Math.round(value * 10) / 10.0;
    }

    private String numberText(double value) {
        if (value == Math.rint(value)) {
            return String.valueOf((long) value);
        }
        return String.valueOf(round1(value));
    }
}
