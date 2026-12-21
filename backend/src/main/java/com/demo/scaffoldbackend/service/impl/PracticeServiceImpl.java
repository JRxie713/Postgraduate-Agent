package com.demo.scaffoldbackend.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.demo.scaffoldbackend.common.exception.BusinessException;
import com.demo.scaffoldbackend.common.result.PageResult;
import com.demo.scaffoldbackend.dto.PracticeAnswerDTO;
import com.demo.scaffoldbackend.entity.ExamQuestion;
import com.demo.scaffoldbackend.entity.PracticeRecord;
import com.demo.scaffoldbackend.entity.QuestionContent;
import com.demo.scaffoldbackend.entity.WrongQuestion;
import com.demo.scaffoldbackend.mapper.ExamQuestionMapper;
import com.demo.scaffoldbackend.mapper.MockAnswerRecordMapper;
import com.demo.scaffoldbackend.mapper.MockExamRecordMapper;
import com.demo.scaffoldbackend.mapper.MockPaperMapper;
import com.demo.scaffoldbackend.mapper.MockQuestionSnapshotMapper;
import com.demo.scaffoldbackend.mapper.PracticeRecordMapper;
import com.demo.scaffoldbackend.mapper.QuestionContentMapper;
import com.demo.scaffoldbackend.mapper.WrongQuestionMapper;
import com.demo.scaffoldbackend.mock.entity.MockAnswerRecord;
import com.demo.scaffoldbackend.mock.entity.MockExamRecord;
import com.demo.scaffoldbackend.mock.entity.MockPaper;
import com.demo.scaffoldbackend.mock.entity.MockQuestionSnapshot;
import com.demo.scaffoldbackend.service.PracticeAiGenerator;
import com.demo.scaffoldbackend.service.PracticeQuestionSupport;
import com.demo.scaffoldbackend.service.PracticeService;
import com.demo.scaffoldbackend.vo.PracticeAnswerResultVO;
import com.demo.scaffoldbackend.vo.PracticeOptionsVO;
import com.demo.scaffoldbackend.vo.PracticeQuestionVO;
import com.demo.scaffoldbackend.vo.PracticeRecordDetailVO;
import com.demo.scaffoldbackend.vo.PracticeRecordVO;
import com.demo.scaffoldbackend.vo.PracticeSummaryVO;
import com.demo.scaffoldbackend.vo.QuestionOptionVO;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * 刷题训练服务实现
 *
 * <p>题目内容复用 question_content / exam_question，新增 practice_record 记录日常练习行为；
 * 答错时自动写入 wrong_question，重复答错累加错误次数。</p>
 */
@Service
@RequiredArgsConstructor
public class PracticeServiceImpl implements PracticeService {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(PracticeServiceImpl.class);

    private static final String MASTERY_MASTERED = "MASTERED";
    private static final String MASTERY_UNMASTERED = "UNMASTERED";

    /** 题目来源：题库原有 / 模考错题 / 日常错题 / AI 同知识点变式 */
    private static final String SOURCE_BANK = "BANK";
    private static final String SOURCE_MOCK_WRONG = "MOCK_WRONG";
    private static final String SOURCE_WRONG_BOOK = "WRONG_BOOK";
    private static final String SOURCE_AI = "AI";

    private static final String DEFAULT_DIFFICULTY = "中等";
    private static final String MOCK_WRONG_KNOWLEDGE_POINT = "模考错题强化";

    /** 练习题库所属试卷 ID（02-practice.sql 初始化的“日常练习题库”，exam_question.paper_id 非空约束） */
    private static final Integer DEFAULT_PRACTICE_PAPER_ID = 9001;

    private final ExamQuestionMapper examQuestionMapper;
    private final QuestionContentMapper questionContentMapper;
    private final WrongQuestionMapper wrongQuestionMapper;
    private final PracticeRecordMapper practiceRecordMapper;
    private final PracticeQuestionSupport questionSupport;
    private final PracticeAiGenerator aiGenerator;
    private final MockExamRecordMapper mockExamRecordMapper;
    private final MockAnswerRecordMapper mockAnswerRecordMapper;
    private final MockQuestionSnapshotMapper mockQuestionSnapshotMapper;
    private final MockPaperMapper mockPaperMapper;
    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    @Override
    public PageResult<PracticeQuestionVO> pageQuestions(Integer userId, int page, int size, String examSubject,
                                                        String chapter, String knowledgePoint, String difficulty,
                                                        String keyword) {
        validatePage(page, size);
        // 进入题库练习前，先把模考等模块产生的错题同步进题库，保证题库数据随练习记录增长
        if (userId != null) {
            try {
                importMockWrongQuestions(userId, 100, null, null);
            } catch (Exception e) {
                log.warn("[PRACTICE] 同步模考错题到题库失败: {}", e.getMessage());
            }
        }
        LambdaQueryWrapper<ExamQuestion> wrapper = Wrappers.lambdaQuery();
        wrapper.eq(hasText(examSubject), ExamQuestion::getExamSubject, trim(examSubject))
                .eq(hasText(chapter), ExamQuestion::getChapter, trim(chapter))
                .eq(hasText(knowledgePoint), ExamQuestion::getKnowledgePoint, trim(knowledgePoint))
                .eq(hasText(difficulty), ExamQuestion::getDifficulty, trim(difficulty));

        if (hasText(keyword)) {
            List<Integer> contentIds = questionContentMapper.selectList(Wrappers.<QuestionContent>lambdaQuery()
                            .select(QuestionContent::getId)
                            .like(QuestionContent::getQuestionText, keyword.trim()))
                    .stream().map(QuestionContent::getId).toList();
            if (contentIds.isEmpty()) {
                return PageResult.of(0, page, size, List.of());
            }
            wrapper.in(ExamQuestion::getContentId, contentIds);
        }

        Page<ExamQuestion> result = examQuestionMapper.selectPage(Page.of(page, size),
                wrapper.orderByAsc(ExamQuestion::getId));
        return PageResult.of(result.getTotal(), page, size, assembleQuestions(result.getRecords(), userId));
    }

    @Override
    public PracticeQuestionVO getQuestion(Integer userId, Integer questionId) {
        ExamQuestion question = requireQuestion(questionId);
        QuestionContent content = requireContent(question.getContentId());
        return assembleQuestions(List.of(question), userId).stream().findFirst()
                .orElseGet(() -> buildQuestion(question, content, false));
    }

    @Override
    @Transactional
    public PracticeAnswerResultVO submitAnswer(Integer userId, PracticeAnswerDTO dto) {
        if (dto == null || dto.getQuestionId() == null) {
            throw new BusinessException(400, "题目ID不能为空");
        }
        if (!hasText(dto.getUserAnswer())) {
            throw new BusinessException(400, "请先选择答案");
        }
        ExamQuestion question = requireQuestion(dto.getQuestionId());
        QuestionContent content = requireContent(question.getContentId());
        List<QuestionOptionVO> options = questionSupport.parseOptions(content.getOptionInfo());
        boolean correct = questionSupport.judge(dto.getUserAnswer(), content.getRefAnswer(), options);

        LocalDateTime now = LocalDateTime.now();
        PracticeRecord record = new PracticeRecord();
        record.setUserId(userId);
        record.setQuestionId(question.getId());
        record.setContentId(question.getContentId());
        record.setExamSubject(question.getExamSubject());
        record.setChapter(question.getChapter());
        record.setKnowledgePoint(question.getKnowledgePoint());
        record.setQType(question.getQType());
        record.setDifficulty(question.getDifficulty());
        record.setUserAnswer(dto.getUserAnswer().trim());
        record.setCorrectAnswer(content.getRefAnswer());
        record.setIsCorrect(correct);
        record.setAnswerTime(now);
        record.setCreateTime(now);
        practiceRecordMapper.insert(record);

        WrongQuestion wrongQuestion = findWrongQuestion(userId, question.getId());
        boolean newlyAdded = false;
        if (wrongQuestion == null) {
            if (!correct) {
                wrongQuestion = new WrongQuestion();
                wrongQuestion.setUserId(userId);
                wrongQuestion.setQuestionId(question.getId());
                wrongQuestion.setWrongReason("日常练习答错");
                wrongQuestion.setMasteryLevel(MASTERY_UNMASTERED);
                wrongQuestion.setAddTime(now);
                wrongQuestion.setReviewCount(0);
                wrongQuestion.setWrongCount(1);
                wrongQuestion.setCreateTime(now);
                wrongQuestion.setUpdateTime(now);
                wrongQuestionMapper.insert(wrongQuestion);
                newlyAdded = true;
            }
        } else {
            int reviews = wrongQuestion.getReviewCount() == null ? 0 : wrongQuestion.getReviewCount();
            wrongQuestion.setReviewCount(reviews + 1);
            if (!correct) {
                int wrongCount = wrongQuestion.getWrongCount() == null ? 0 : wrongQuestion.getWrongCount();
                wrongQuestion.setWrongCount(wrongCount + 1);
                wrongQuestion.setWrongReason("日常练习答错");
                // 曾经标记已掌握但再次答错，重新回到未掌握
                wrongQuestion.setMasteryLevel(MASTERY_UNMASTERED);
            }
            wrongQuestion.setUpdateTime(now);
            wrongQuestionMapper.updateById(wrongQuestion);
        }

        PracticeAnswerResultVO vo = new PracticeAnswerResultVO();
        vo.setQuestionId(question.getId());
        vo.setUserAnswer(dto.getUserAnswer().trim());
        vo.setCorrectAnswer(content.getRefAnswer());
        vo.setCorrect(correct);
        vo.setAnalysis(content.getAnalysis());
        vo.setQuestionText(content.getQuestionText());
        vo.setNewlyAdded(newlyAdded);
        if (wrongQuestion != null) {
            vo.setWrongQuestionId(wrongQuestion.getId());
            Integer wrongCount = wrongQuestion.getWrongCount();
            vo.setWrongCount(wrongCount == null ? Integer.valueOf(1) : wrongCount);
            vo.setMasteryLevel(wrongQuestion.getMasteryLevel());
        }
        return vo;
    }

    @Override
    public PageResult<PracticeRecordVO> pageRecords(Integer userId, int page, int size, String examSubject,
                                                    String knowledgePoint, Boolean onlyWrong, Boolean today) {
        validatePage(page, size);
        LambdaQueryWrapper<PracticeRecord> wrapper = Wrappers.<PracticeRecord>lambdaQuery()
                .eq(PracticeRecord::getUserId, userId)
                .eq(hasText(examSubject), PracticeRecord::getExamSubject, trim(examSubject))
                .eq(hasText(knowledgePoint), PracticeRecord::getKnowledgePoint, trim(knowledgePoint))
                .eq(Boolean.TRUE.equals(onlyWrong), PracticeRecord::getIsCorrect, Boolean.FALSE)
                .ge(Boolean.TRUE.equals(today), PracticeRecord::getAnswerTime, LocalDate.now().atStartOfDay())
                .orderByDesc(PracticeRecord::getAnswerTime)
                .orderByDesc(PracticeRecord::getId);
        Page<PracticeRecord> result = practiceRecordMapper.selectPage(Page.of(page, size), wrapper);

        Map<Integer, QuestionContent> contents = loadContents(result.getRecords().stream()
                .map(PracticeRecord::getContentId).filter(java.util.Objects::nonNull).distinct().toList());
        List<PracticeRecordVO> records = result.getRecords().stream().map(item -> {
            PracticeRecordVO vo = new PracticeRecordVO();
            vo.setId(item.getId());
            vo.setQuestionId(item.getQuestionId());
            vo.setExamSubject(item.getExamSubject());
            vo.setChapter(item.getChapter());
            vo.setKnowledgePoint(item.getKnowledgePoint());
            vo.setQType(item.getQType());
            vo.setDifficulty(item.getDifficulty());
            vo.setUserAnswer(item.getUserAnswer());
            vo.setCorrectAnswer(item.getCorrectAnswer());
            vo.setCorrect(item.getIsCorrect());
            vo.setAnswerTime(item.getAnswerTime());
            QuestionContent content = contents.get(item.getContentId());
            if (content != null) {
                vo.setQuestionText(content.getQuestionText());
            }
            return vo;
        }).toList();
        return PageResult.of(result.getTotal(), page, size, records);
    }

    @Override
    public PracticeRecordDetailVO recordDetail(Integer userId, Long id) {
        String cacheKey = "practice:record:detail:" + userId + ":" + id;
        try {
            String cached = redis.opsForValue().get(cacheKey);
            if (cached != null) {
                return objectMapper.readValue(cached, PracticeRecordDetailVO.class);
            }
        } catch (Exception ignore) {
            // 缓存异常不影响主流程，回源数据库
        }

        PracticeRecord record = practiceRecordMapper.selectById(id);
        if (record == null) {
            throw new BusinessException(404, "练习记录不存在");
        }
        if (!java.util.Objects.equals(record.getUserId(), userId)) {
            throw new BusinessException(403, "无权查看他人的练习记录");
        }
        QuestionContent content = record.getContentId() == null ? null
                : questionContentMapper.selectById(record.getContentId());

        PracticeRecordDetailVO vo = new PracticeRecordDetailVO();
        vo.setId(record.getId());
        vo.setQuestionId(record.getQuestionId());
        vo.setExamSubject(record.getExamSubject());
        vo.setChapter(record.getChapter());
        vo.setKnowledgePoint(record.getKnowledgePoint());
        vo.setQType(record.getQType());
        vo.setDifficulty(record.getDifficulty());
        vo.setUserAnswer(record.getUserAnswer());
        vo.setCorrectAnswer(record.getCorrectAnswer());
        vo.setCorrect(record.getIsCorrect());
        vo.setAnswerTime(record.getAnswerTime());
        if (content != null) {
            vo.setQuestionText(content.getQuestionText());
            vo.setOptions(questionSupport.parseOptions(content.getOptionInfo()));
            vo.setAnalysis(content.getAnalysis());
        }
        try {
            redis.opsForValue().set(cacheKey, objectMapper.writeValueAsString(vo), Duration.ofMinutes(30));
        } catch (Exception ignore) {
            // Redis 不可用时仅降级为不走缓存
        }
        return vo;
    }

    @Override
    public PracticeSummaryVO summary(Integer userId) {
        LocalDateTime todayStart = LocalDate.now().atStartOfDay();
        long total = practiceRecordMapper.selectCount(Wrappers.<PracticeRecord>lambdaQuery()
                .eq(PracticeRecord::getUserId, userId));
        long correct = practiceRecordMapper.selectCount(Wrappers.<PracticeRecord>lambdaQuery()
                .eq(PracticeRecord::getUserId, userId)
                .eq(PracticeRecord::getIsCorrect, Boolean.TRUE));
        long today = practiceRecordMapper.selectCount(Wrappers.<PracticeRecord>lambdaQuery()
                .eq(PracticeRecord::getUserId, userId)
                .ge(PracticeRecord::getAnswerTime, todayStart));
        long wrongTotal = wrongQuestionMapper.selectCount(Wrappers.<WrongQuestion>lambdaQuery()
                .eq(WrongQuestion::getUserId, userId));
        long mastered = wrongQuestionMapper.selectCount(Wrappers.<WrongQuestion>lambdaQuery()
                .eq(WrongQuestion::getUserId, userId)
                .eq(WrongQuestion::getMasteryLevel, MASTERY_MASTERED));

        PracticeSummaryVO vo = new PracticeSummaryVO();
        vo.setTotal((int) total);
        vo.setCorrectCount((int) correct);
        vo.setTodayCount((int) today);
        vo.setWrongTotal((int) wrongTotal);
        vo.setMasteredCount((int) mastered);
        vo.setAccuracy(total == 0 ? 0.0 : Math.round(correct * 1000.0 / total) / 10.0);
        return vo;
    }

    @Override
    public List<PracticeQuestionVO> similarQuestions(Integer userId, Integer questionId, int limit) {
        ExamQuestion origin = requireQuestion(questionId);
        QuestionContent originContent = requireContent(origin.getContentId());
        int safeLimit = Math.max(1, Math.min(limit, 20));

        // 专项训练：优先由 AI 围绕这道错题生成同知识点变式题，并落库成为可作答的题目。
        List<ExamQuestion> generated = generateVariants(origin, originContent, safeLimit);
        if (!generated.isEmpty()) {
            List<PracticeQuestionVO> result = assembleQuestions(generated, userId);
            result.forEach(item -> item.setSource(SOURCE_AI));
            return result;
        }

        // AI 不可用时才回退到题库中的同知识点 / 同章节题目。
        List<ExamQuestion> similar = querySimilar(origin, true, safeLimit);
        if (similar.isEmpty()) {
            similar = querySimilar(origin, false, safeLimit);
        }
        if (similar.isEmpty() && hasText(origin.getExamSubject())) {
            similar = examQuestionMapper.selectList(Wrappers.<ExamQuestion>lambdaQuery()
                    .eq(ExamQuestion::getExamSubject, origin.getExamSubject())
                    .ne(ExamQuestion::getId, origin.getId())
                    .last("LIMIT " + safeLimit));
        }
        List<PracticeQuestionVO> result = assembleQuestions(similar, userId);
        result.forEach(item -> item.setSource(SOURCE_BANK));
        return result;
    }

    /**
     * 每日一练：错题重练 + AI 同知识点变式 + 题库补齐。
     *
     * <p>数据来源按业务约定固定为两部分：模考错题（不足时用日常错题补）和
     * 基于这些错题由 AI 生成的同知识点新题；剩余题量再从题库随机补齐。</p>
     */
    @Override
    public List<PracticeQuestionVO> dailyQuestions(Integer userId, int count, String examSubject, String difficulty) {
        int safeCount = Math.max(1, Math.min(count, 50));
        List<PracticeQuestionVO> result = new ArrayList<>();
        Set<String> usedTexts = new HashSet<>();
        Set<Integer> usedIds = new HashSet<>();

        // 1. 模考错题：把用户模考答错的客观题快照导入题库后优先练。
        int wrongQuota = Math.max(1, safeCount / 3);
        List<ExamQuestion> mockWrong = importMockWrongQuestions(userId, wrongQuota, examSubject, difficulty);
        appendQuestions(result, usedTexts, usedIds, mockWrong, userId, SOURCE_MOCK_WRONG);

        // 模考错题不足时，用日常错题本里的错题补齐“错题重练”部分。
        if (result.size() < wrongQuota) {
            List<ExamQuestion> wrongBook = loadWrongBookQuestions(userId, wrongQuota - result.size(), examSubject, difficulty);
            appendQuestions(result, usedTexts, usedIds, wrongBook, userId, SOURCE_WRONG_BOOK);
        }

        // 2. AI 变式：基于上述错题生成相同知识点的新题（不超过剩余题量）。
        int aiQuota = Math.min(Math.max(1, safeCount / 3), Math.max(0, safeCount - result.size()));
        List<ExamQuestion> aiQuestions = generateDailyVariants(userId, mockWrong, aiQuota, examSubject, difficulty);
        appendQuestions(result, usedTexts, usedIds, aiQuestions, userId, SOURCE_AI);

        // 3. 题库随机补齐，保证题量满足用户设置。
        if (result.size() < safeCount) {
            int remain = safeCount - result.size();
            LambdaQueryWrapper<ExamQuestion> wrapper = Wrappers.<ExamQuestion>lambdaQuery()
                    .eq(hasText(examSubject), ExamQuestion::getExamSubject, trim(examSubject))
                    .eq(hasText(difficulty), ExamQuestion::getDifficulty, trim(difficulty))
                    .notIn(!usedIds.isEmpty(), ExamQuestion::getId, usedIds)
                    .last("ORDER BY RAND() LIMIT " + remain);
            appendQuestions(result, usedTexts, usedIds,
                    examQuestionMapper.selectList(wrapper), userId, SOURCE_BANK);
        }
        return result;
    }

    @Override
    public PracticeOptionsVO options() {        List<ExamQuestion> questions = examQuestionMapper.selectList(Wrappers.<ExamQuestion>lambdaQuery()
                .select(ExamQuestion::getExamSubject, ExamQuestion::getChapter,
                        ExamQuestion::getKnowledgePoint, ExamQuestion::getDifficulty));

        Set<String> subjects = new LinkedHashSet<>();
        Set<String> difficulties = new LinkedHashSet<>();
        Map<String, Set<String>> chapterMap = new LinkedHashMap<>();
        Map<String, Set<String>> pointMap = new LinkedHashMap<>();
        for (ExamQuestion question : questions) {
            String subject = hasText(question.getExamSubject()) ? question.getExamSubject().trim() : "未分类";
            subjects.add(subject);
            if (hasText(question.getDifficulty())) {
                difficulties.add(question.getDifficulty().trim());
            }
            if (hasText(question.getChapter())) {
                chapterMap.computeIfAbsent(subject, key -> new LinkedHashSet<>()).add(question.getChapter().trim());
            }
            if (hasText(question.getKnowledgePoint())) {
                pointMap.computeIfAbsent(subject, key -> new LinkedHashSet<>()).add(question.getKnowledgePoint().trim());
            }
        }

        PracticeOptionsVO vo = new PracticeOptionsVO();
        vo.setSubjects(new ArrayList<>(subjects));
        vo.setDifficulties(new ArrayList<>(difficulties));
        vo.setChapters(toListMap(chapterMap));
        vo.setKnowledgePoints(toListMap(pointMap));
        return vo;
    }

    /** 组装后按 id / 题干去重追加，避免错题、AI 题与题库补齐重复 */
    private void appendQuestions(List<PracticeQuestionVO> target, Set<String> usedTexts, Set<Integer> usedIds,
                                 List<ExamQuestion> questions, Integer userId, String source) {
        for (PracticeQuestionVO vo : assembleQuestions(questions, userId)) {
            if (!usedIds.add(vo.getId())) {
                continue;
            }
            String text = vo.getQuestionText() == null ? "" : vo.getQuestionText().trim();
            if (!text.isEmpty() && !usedTexts.add(text)) {
                continue;
            }
            vo.setSource(source);
            target.add(vo);
        }
    }

    /** 围绕原题生成同知识点变式题，并落库为可作答的题库题目 */
    private List<ExamQuestion> generateVariants(ExamQuestion origin, QuestionContent content, int limit) {
        List<PracticeAiGenerator.GeneratedQuestion> generated = aiGenerator.generate(
                origin.getExamSubject(), origin.getChapter(), origin.getKnowledgePoint(),
                content.getQuestionText(), content.getRefAnswer(), limit);
        List<ExamQuestion> result = new ArrayList<>();
        for (PracticeAiGenerator.GeneratedQuestion item : generated) {
            result.add(persistGenerated(origin, item));
        }
        return result;
    }

    /** 日常训练中的 AI 部分：优先基于模考错题，没有模考错题时基于错题本错题 */
    private List<ExamQuestion> generateDailyVariants(Integer userId, List<ExamQuestion> mockWrong, int quota,
                                                     String examSubject, String difficulty) {
        if (!aiGenerator.isEnabled() || quota <= 0) {
            return List.of();
        }
        List<ExamQuestion> origins = new ArrayList<>();
        if (mockWrong != null && !mockWrong.isEmpty()) {
            origins.addAll(mockWrong);
        } else {
            origins.addAll(loadWrongBookQuestions(userId, 2, examSubject, difficulty));
        }
        if (origins.isEmpty()) {
            return List.of();
        }
        List<ExamQuestion> result = new ArrayList<>();
        int originCount = Math.min(origins.size(), 2);
        int perOrigin = Math.max(1, (int) Math.ceil((double) quota / originCount));
        for (int i = 0; i < originCount && result.size() < quota; i++) {
            ExamQuestion origin = origins.get(i);
            QuestionContent content = origin.getContentId() == null ? null
                    : questionContentMapper.selectById(origin.getContentId());
            if (content == null) {
                continue;
            }
            int need = Math.min(perOrigin, quota - result.size());
            result.addAll(generateVariants(origin, content, need));
        }
        return result;
    }

    private ExamQuestion persistGenerated(ExamQuestion origin, PracticeAiGenerator.GeneratedQuestion generated) {
        String text = generated.getQuestionText() == null ? "" : generated.getQuestionText().trim();
        if (text.isEmpty()) {
            throw new BusinessException(500, "AI 生成的题目内容为空");
        }
        LocalDateTime now = LocalDateTime.now();
        QuestionContent content = findContentByText(text);
        if (content == null) {
            content = new QuestionContent();
            content.setQuestionText(text);
            content.setOptionInfo(toOptionJson(generated.getOptions()));
            content.setRefAnswer(generated.getAnswer());
            content.setAnalysis(generated.getAnalysis());
            content.setCreateTime(now);
            content.setUpdateTime(now);
            questionContentMapper.insert(content);
        }
        ExamQuestion question = findQuestionByContentId(content.getId());
        if (question != null) {
            return question;
        }
        question = new ExamQuestion();
        question.setPaperId(DEFAULT_PRACTICE_PAPER_ID);
        question.setContentId(content.getId());
        question.setExamSubject(origin.getExamSubject());
        question.setChapter(origin.getChapter());
        question.setKnowledgePoint(hasText(generated.getKnowledgePoint())
                ? generated.getKnowledgePoint().trim() : origin.getKnowledgePoint());
        question.setQType("单选题");
        question.setDifficulty(hasText(origin.getDifficulty()) ? origin.getDifficulty() : DEFAULT_DIFFICULTY);
        question.setScore(origin.getScore());
        question.setCreateTime(now);
        question.setUpdateTime(now);
        examQuestionMapper.insert(question);
        return question;
    }

    /**
     * 把用户模考答错的单选题快照导入刷题题库，作为“日常训练来自模考错题”的数据来源。
     * 通过题干判重，重复调用不会产生重复题目。
     */
    private List<ExamQuestion> importMockWrongQuestions(Integer userId, int limit,
                                                        String examSubject, String difficulty) {
        if (userId == null || limit <= 0) {
            return List.of();
        }
        List<MockExamRecord> exams = mockExamRecordMapper.selectList(Wrappers.<MockExamRecord>lambdaQuery()
                .eq(MockExamRecord::getUserId, userId)
                .orderByDesc(MockExamRecord::getId));
        if (exams.isEmpty()) {
            return List.of();
        }
        List<Integer> examIds = exams.stream().map(MockExamRecord::getId)
                .filter(Objects::nonNull).toList();
        if (examIds.isEmpty()) {
            return List.of();
        }
        List<MockAnswerRecord> wrongAnswers = mockAnswerRecordMapper.selectList(Wrappers.<MockAnswerRecord>lambdaQuery()
                .in(MockAnswerRecord::getMockExamId, examIds)
                .eq(MockAnswerRecord::getIsCorrect, Boolean.FALSE)
                .orderByDesc(MockAnswerRecord::getId));
        if (wrongAnswers.isEmpty()) {
            return List.of();
        }

        Set<Integer> paperIds = wrongAnswers.stream().map(MockAnswerRecord::getPaperId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Integer, String> paperSubjects = new HashMap<>();
        if (!paperIds.isEmpty()) {
            for (MockPaper paper : mockPaperMapper.selectBatchIds(paperIds)) {
                paperSubjects.put(paper.getId(), paper.getExamSubject());
            }
        }
        Map<Integer, Integer> snapshotPaper = new HashMap<>();
        LinkedHashSet<Integer> snapshotIds = new LinkedHashSet<>();
        for (MockAnswerRecord answer : wrongAnswers) {
            Integer snapshotId = answer.getQuestionId();
            if (snapshotId == null) {
                continue;
            }
            snapshotPaper.putIfAbsent(snapshotId, answer.getPaperId());
            snapshotIds.add(snapshotId);
            if (snapshotIds.size() >= limit * 4) {
                break;
            }
        }
        if (snapshotIds.isEmpty()) {
            return List.of();
        }
        Map<Integer, MockQuestionSnapshot> snapshots = mockQuestionSnapshotMapper.selectBatchIds(snapshotIds)
                .stream().collect(Collectors.toMap(MockQuestionSnapshot::getId, Function.identity(), (a, b) -> a));

        List<ExamQuestion> result = new ArrayList<>();
        for (Integer snapshotId : snapshotIds) {
            if (result.size() >= limit) {
                break;
            }
            MockQuestionSnapshot snapshot = snapshots.get(snapshotId);
            if (snapshot == null || snapshot.getQuestionText() == null || snapshot.getQuestionText().isBlank()) {
                continue;
            }
            String qType = snapshot.getQType() == null ? "" : snapshot.getQType().trim().toUpperCase(Locale.ROOT);
            // 只导入选项键为 A-H 的客观题（单选/多选）；判断题键位为 T/F、主观题无法点选作答，不混入刷题页
            if (!"SINGLE".equals(qType) && !"MULTIPLE".equals(qType)) {
                continue;
            }
            Integer paperId = snapshotPaper.get(snapshotId);
            String subject = paperId == null ? null : paperSubjects.get(paperId);
            if (hasText(examSubject) && !trim(examSubject).equals(subject)) {
                continue;
            }
            if (hasText(difficulty) && !trim(difficulty).equals(DEFAULT_DIFFICULTY)) {
                continue;
            }
            result.add(importSnapshot(snapshot, subject));
        }
        return result;
    }

    private ExamQuestion importSnapshot(MockQuestionSnapshot snapshot, String subject) {
        LocalDateTime now = LocalDateTime.now();
        QuestionContent content = findContentByText(snapshot.getQuestionText());
        if (content == null) {
            content = new QuestionContent();
            content.setQuestionText(snapshot.getQuestionText());
            content.setOptionInfo(snapshot.getOptionsJson());
            content.setRefAnswer(snapshot.getReferenceAnswer());
            content.setAnalysis(snapshot.getAnalysis());
            content.setCreateTime(now);
            content.setUpdateTime(now);
            questionContentMapper.insert(content);
        }
        ExamQuestion question = findQuestionByContentId(content.getId());
        if (question != null) {
            return question;
        }
        question = new ExamQuestion();
        question.setPaperId(DEFAULT_PRACTICE_PAPER_ID);
        question.setContentId(content.getId());
        question.setExamSubject(subject);
        question.setChapter("模考错题");
        question.setKnowledgePoint(MOCK_WRONG_KNOWLEDGE_POINT);
        question.setQType(snapshot.getQType() != null
                && "MULTIPLE".equalsIgnoreCase(snapshot.getQType().trim()) ? "多选题" : "单选题");
        question.setDifficulty(DEFAULT_DIFFICULTY);
        question.setScore(snapshot.getScore());
        question.setCreateTime(now);
        question.setUpdateTime(now);
        examQuestionMapper.insert(question);
        return question;
    }

    /** 用户错题本中尚未掌握的题目，作为错题重练来源 */
    private List<ExamQuestion> loadWrongBookQuestions(Integer userId, int limit,
                                                      String examSubject, String difficulty) {
        if (userId == null || limit <= 0) {
            return List.of();
        }
        List<WrongQuestion> wrongs = wrongQuestionMapper.selectList(Wrappers.<WrongQuestion>lambdaQuery()
                .eq(WrongQuestion::getUserId, userId)
                .ne(WrongQuestion::getMasteryLevel, MASTERY_MASTERED)
                .orderByDesc(WrongQuestion::getId));
        if (wrongs.isEmpty()) {
            return List.of();
        }
        LinkedHashSet<Integer> questionIds = wrongs.stream().map(WrongQuestion::getQuestionId)
                .filter(Objects::nonNull).collect(Collectors.toCollection(LinkedHashSet::new));
        if (questionIds.isEmpty()) {
            return List.of();
        }
        Map<Integer, ExamQuestion> questionMap = examQuestionMapper.selectBatchIds(questionIds).stream()
                .collect(Collectors.toMap(ExamQuestion::getId, Function.identity(), (a, b) -> a));
        List<ExamQuestion> result = new ArrayList<>();
        for (Integer questionId : questionIds) {
            if (result.size() >= limit) {
                break;
            }
            ExamQuestion question = questionMap.get(questionId);
            if (question == null) {
                continue;
            }
            if (hasText(examSubject) && !trim(examSubject).equals(question.getExamSubject())) {
                continue;
            }
            if (hasText(difficulty) && !trim(difficulty).equals(question.getDifficulty())) {
                continue;
            }
            result.add(question);
        }
        return result;
    }

    private QuestionContent findContentByText(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        List<QuestionContent> list = questionContentMapper.selectList(Wrappers.<QuestionContent>lambdaQuery()
                .eq(QuestionContent::getQuestionText, text)
                .orderByAsc(QuestionContent::getId)
                .last("LIMIT 1"));
        return list.isEmpty() ? null : list.get(0);
    }

    private ExamQuestion findQuestionByContentId(Integer contentId) {
        if (contentId == null) {
            return null;
        }
        List<ExamQuestion> list = examQuestionMapper.selectList(Wrappers.<ExamQuestion>lambdaQuery()
                .eq(ExamQuestion::getContentId, contentId)
                .orderByAsc(ExamQuestion::getId)
                .last("LIMIT 1"));
        return list.isEmpty() ? null : list.get(0);
    }

    private String toOptionJson(List<QuestionOptionVO> options) {
        ArrayNode array = objectMapper.createArrayNode();
        if (options != null) {
            for (QuestionOptionVO option : options) {
                ObjectNode node = array.addObject();
                node.put("key", option.getKey());
                node.put("text", option.getText());
            }
        }
        return array.toString();
    }

    private List<ExamQuestion> querySimilar(ExamQuestion origin, boolean byKnowledgePoint, int limit) {
        LambdaQueryWrapper<ExamQuestion> wrapper = Wrappers.<ExamQuestion>lambdaQuery()
                .ne(ExamQuestion::getId, origin.getId());
        if (byKnowledgePoint) {
            if (!hasText(origin.getKnowledgePoint())) {
                return List.of();
            }
            wrapper.eq(ExamQuestion::getKnowledgePoint, origin.getKnowledgePoint());
        } else {
            if (!hasText(origin.getChapter())) {
                return List.of();
            }
            wrapper.eq(ExamQuestion::getChapter, origin.getChapter());
        }
        wrapper.last("LIMIT " + limit);
        return examQuestionMapper.selectList(wrapper);
    }

    private List<PracticeQuestionVO> assembleQuestions(List<ExamQuestion> questions, Integer userId) {
        if (questions == null || questions.isEmpty()) {
            return List.of();
        }
        List<Integer> questionIds = questions.stream().map(ExamQuestion::getId).toList();
        List<Integer> contentIds = questions.stream().map(ExamQuestion::getContentId)
                .filter(java.util.Objects::nonNull).distinct().toList();
        Map<Integer, QuestionContent> contents = loadContents(contentIds);
        Set<Integer> wrongIds = userId == null ? Set.of()
                : wrongQuestionMapper.selectList(Wrappers.<WrongQuestion>lambdaQuery()
                        .eq(WrongQuestion::getUserId, userId)
                        .in(WrongQuestion::getQuestionId, questionIds))
                .stream().map(WrongQuestion::getQuestionId).collect(Collectors.toSet());

        List<PracticeQuestionVO> result = new ArrayList<>();
        for (ExamQuestion question : questions) {
            QuestionContent content = contents.get(question.getContentId());
            if (content == null) {
                continue;
            }
            result.add(buildQuestion(question, content, wrongIds.contains(question.getId())));
        }
        return result;
    }

    private PracticeQuestionVO buildQuestion(ExamQuestion question, QuestionContent content, boolean wrong) {
        PracticeQuestionVO vo = new PracticeQuestionVO();
        vo.setId(question.getId());
        vo.setContentId(question.getContentId());
        vo.setExamSubject(question.getExamSubject());
        vo.setChapter(question.getChapter());
        vo.setKnowledgePoint(question.getKnowledgePoint());
        vo.setQType(question.getQType());
        vo.setDifficulty(question.getDifficulty());
        vo.setScore(question.getScore());
        vo.setQuestionText(content.getQuestionText());
        vo.setOptions(questionSupport.parseOptions(content.getOptionInfo()));
        vo.setWrong(wrong);
        vo.setSource(SOURCE_BANK);
        return vo;
    }

    private Map<Integer, QuestionContent> loadContents(List<Integer> contentIds) {
        if (contentIds == null || contentIds.isEmpty()) {
            return Map.of();
        }
        return questionContentMapper.selectBatchIds(contentIds).stream()
                .collect(Collectors.toMap(QuestionContent::getId, Function.identity(), (a, b) -> a));
    }

    private WrongQuestion findWrongQuestion(Integer userId, Integer questionId) {
        List<WrongQuestion> list = wrongQuestionMapper.selectList(Wrappers.<WrongQuestion>lambdaQuery()
                .eq(WrongQuestion::getUserId, userId)
                .eq(WrongQuestion::getQuestionId, questionId)
                .orderByAsc(WrongQuestion::getId)
                .last("LIMIT 1"));
        return list.isEmpty() ? null : list.get(0);
    }

    private ExamQuestion requireQuestion(Integer questionId) {
        if (questionId == null) {
            throw new BusinessException(400, "题目ID不能为空");
        }
        ExamQuestion question = examQuestionMapper.selectById(questionId);
        if (question == null) {
            throw new BusinessException(404, "题目不存在");
        }
        return question;
    }

    private QuestionContent requireContent(Integer contentId) {
        QuestionContent content = contentId == null ? null : questionContentMapper.selectById(contentId);
        if (content == null) {
            throw new BusinessException(404, "题目内容不存在，请检查题库初始化脚本");
        }
        return content;
    }

    private void validatePage(int page, int size) {
        if (page < 1 || size < 1 || size > 100) {
            throw new BusinessException(400, "页码必须大于0，每页数量必须在1到100之间");
        }
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private String trim(String value) {
        return value == null ? null : value.trim();
    }

    private Map<String, List<String>> toListMap(Map<String, Set<String>> source) {
        Map<String, List<String>> result = new LinkedHashMap<>();
        source.forEach((key, value) -> {
            List<String> list = new ArrayList<>(value);
            list.sort(Comparator.naturalOrder());
            result.put(key, list);
        });
        return result;
    }
}
