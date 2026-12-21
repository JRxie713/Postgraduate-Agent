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
import com.demo.scaffoldbackend.mock.dto.MockPaperQuestionDTO;
import com.demo.scaffoldbackend.mock.dto.MockPaperSaveDTO;
import com.demo.scaffoldbackend.mock.entity.MockAnswerRecord;
import com.demo.scaffoldbackend.mock.entity.MockExamRecord;
import com.demo.scaffoldbackend.mock.entity.MockPaper;
import com.demo.scaffoldbackend.mock.entity.MockQuestionSnapshot;
import com.demo.scaffoldbackend.mock.entity.MockSubjectiveGrade;
import com.demo.scaffoldbackend.mock.vo.MockOptionVO;
import com.demo.scaffoldbackend.mock.vo.MockPaperAdminVO;
import com.demo.scaffoldbackend.mock.vo.MockPaperDetailVO;
import com.demo.scaffoldbackend.mock.vo.MockQuestionAdminVO;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 教师端模考试卷管理：新建、编辑、组卷、发布、下架、删除。
 *
 * <p>题目直接写入 mock_question_snapshot，开考后答题记录按快照ID引用，
 * 因此已产生模考记录的试卷会锁定题目，避免历史成绩被改写。</p>
 */
@Service
public class MockPaperAdminService {

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final String STATUS_DRAFT = "DRAFT";
    private static final String STATUS_ENABLED = "ENABLED";
    private static final String STATUS_DISABLED = "DISABLED";
    private static final String TYPE_SUBJECTIVE = "SUBJECTIVE";
    private static final Set<String> Q_TYPES = Set.of("SINGLE", "MULTIPLE", "JUDGE", "SUBJECTIVE");
    private static final String JUDGE_OPTIONS = "[{\"key\":\"T\",\"text\":\"正确\"},{\"key\":\"F\",\"text\":\"错误\"}]";

    private final MockPaperMapper paperMapper;
    private final MockQuestionSnapshotMapper snapshotMapper;
    private final MockExamRecordMapper examMapper;
    private final MockAnswerRecordMapper answerMapper;
    private final MockSubjectiveGradeMapper gradeMapper;
    private final ObjectMapper objectMapper;

    public MockPaperAdminService(MockPaperMapper paperMapper,
                                 MockQuestionSnapshotMapper snapshotMapper,
                                 MockExamRecordMapper examMapper,
                                 MockAnswerRecordMapper answerMapper,
                                 MockSubjectiveGradeMapper gradeMapper,
                                 ObjectMapper objectMapper) {
        this.paperMapper = paperMapper;
        this.snapshotMapper = snapshotMapper;
        this.examMapper = examMapper;
        this.answerMapper = answerMapper;
        this.gradeMapper = gradeMapper;
        this.objectMapper = objectMapper;
    }

    // ===== 列表与详情 =====

    public List<MockPaperAdminVO> list() {
        List<MockPaper> papers = paperMapper.selectList(new LambdaQueryWrapper<MockPaper>()
                .orderByDesc(MockPaper::getId));
        Map<Integer, Integer> questionCounts = countQuestions();
        Map<Integer, Integer> examCounts = countExams();
        List<MockPaperAdminVO> result = new ArrayList<>();
        for (MockPaper paper : papers) {
            MockPaperAdminVO vo = new MockPaperAdminVO();
            vo.setId(paper.getId());
            vo.setPaperName(paper.getPaperName());
            vo.setExamSubject(paper.getExamSubject());
            vo.setDurationMinutes(durationMinutesOf(paper));
            vo.setDurationSeconds(paper.getDurationSeconds());
            vo.setTotalScore(paper.getTotalScore());
            vo.setDescription(paper.getDescription());
            vo.setStatus(statusOf(paper));
            vo.setQuestionCount(questionCounts.getOrDefault(paper.getId(), 0));
            vo.setExamCount(examCounts.getOrDefault(paper.getId(), 0));
            vo.setCreateTime(format(paper.getCreateTime()));
            vo.setUpdateTime(format(paper.getUpdateTime()));
            result.add(vo);
        }
        return result;
    }

    public MockPaperDetailVO detail(Integer id) {
        MockPaper paper = requirePaper(id);
        MockPaperDetailVO vo = new MockPaperDetailVO();
        vo.setId(paper.getId());
        vo.setPaperName(paper.getPaperName());
        vo.setExamSubject(paper.getExamSubject());
        vo.setDurationMinutes(durationMinutesOf(paper));
        vo.setDurationSeconds(paper.getDurationSeconds());
        vo.setTotalScore(paper.getTotalScore());
        vo.setDescription(paper.getDescription());
        vo.setStatus(statusOf(paper));
        List<MockQuestionAdminVO> questions = new ArrayList<>();
        for (MockQuestionSnapshot snapshot : snapshotsOf(paper.getId())) {
            questions.add(toQuestionVO(snapshot));
        }
        vo.setQuestionCount(questions.size());
        vo.setExamCount(examCountOf(paper.getId()));
        vo.setCreateTime(format(paper.getCreateTime()));
        vo.setUpdateTime(format(paper.getUpdateTime()));
        vo.setQuestions(questions);
        return vo;
    }

    // ===== 新建 / 编辑 =====

    @Transactional
    public MockPaperDetailVO create(MockPaperSaveDTO dto) {
        if (dto == null) {
            throw new BusinessException(400, "试卷内容不能为空");
        }
        LocalDateTime now = LocalDateTime.now();
        MockPaper paper = new MockPaper();
        applyBase(paper, dto);
        paper.setStatus(STATUS_DRAFT);
        paper.setTotalScore(0.0);
        paper.setCreateTime(now);
        paper.setUpdateTime(now);
        paperMapper.insert(paper);

        if (dto.getQuestions() != null) {
            replaceQuestions(paper, dto.getQuestions(), now);
        }
        return detail(paper.getId());
    }

    @Transactional
    public MockPaperDetailVO update(Integer id, MockPaperSaveDTO dto) {
        if (dto == null) {
            throw new BusinessException(400, "试卷内容不能为空");
        }
        MockPaper paper = requirePaper(id);
        LocalDateTime now = LocalDateTime.now();
        applyBase(paper, dto);
        // 用 UpdateWrapper 显式 set，允许把科目/说明清空为 NULL
        paperMapper.update(null, new UpdateWrapper<MockPaper>()
                .set("paper_name", paper.getPaperName())
                .set("exam_subject", paper.getExamSubject())
                .set("duration_minutes", paper.getDurationMinutes())
                .set("duration_seconds", paper.getDurationSeconds())
                .set("description", paper.getDescription())
                .set("update_time", now)
                .eq("id", paper.getId()));

        if (dto.getQuestions() != null) {
            if (examCountOf(paper.getId()) > 0) {
                throw new BusinessException(409, "该试卷已有模考记录，为保护历史成绩，题目不可修改；可下架后新建试卷");
            }
            replaceQuestions(paper, dto.getQuestions(), now);
        }
        return detail(paper.getId());
    }

    // ===== 发布 / 下架 / 删除 =====

    public MockPaperDetailVO publish(Integer id) {
        MockPaper paper = requirePaper(id);
        int questionCount = snapshotsOf(paper.getId()).size();
        if (questionCount == 0) {
            throw new BusinessException(409, "试卷还没有题目，请先组卷再发布");
        }
        Double totalScore = paper.getTotalScore();
        if (totalScore == null || totalScore <= 0) {
            throw new BusinessException(409, "试卷总分必须大于 0 才能发布");
        }
        paper.setStatus(STATUS_ENABLED);
        paper.setUpdateTime(LocalDateTime.now());
        paperMapper.updateById(paper);
        return detail(paper.getId());
    }

    public MockPaperDetailVO unpublish(Integer id) {
        MockPaper paper = requirePaper(id);
        paper.setStatus(STATUS_DISABLED);
        paper.setUpdateTime(LocalDateTime.now());
        paperMapper.updateById(paper);
        return detail(paper.getId());
    }

    @Transactional
    public boolean delete(Integer id, boolean force) {
        MockPaper paper = requirePaper(id);
        List<MockExamRecord> exams = examMapper.selectList(new LambdaQueryWrapper<MockExamRecord>()
                .eq(MockExamRecord::getPaperId, paper.getId()));
        if (!exams.isEmpty() && !force) {
            throw new BusinessException(409, "该试卷已有 " + exams.size()
                    + " 条模考记录，删除会一并清除这些成绩；确认清除请带上 force=true 重试");
        }
        if (!exams.isEmpty()) {
            List<Integer> examIds = new ArrayList<>();
            for (MockExamRecord exam : exams) {
                examIds.add(exam.getId());
            }
            answerMapper.delete(new LambdaQueryWrapper<MockAnswerRecord>()
                    .eq(MockAnswerRecord::getPaperId, paper.getId()));
            gradeMapper.delete(new LambdaQueryWrapper<MockSubjectiveGrade>()
                    .in(MockSubjectiveGrade::getExamId, examIds));
            examMapper.delete(new LambdaQueryWrapper<MockExamRecord>()
                    .eq(MockExamRecord::getPaperId, paper.getId()));
        }
        snapshotMapper.delete(new LambdaQueryWrapper<MockQuestionSnapshot>()
                .eq(MockQuestionSnapshot::getPaperId, paper.getId()));
        paperMapper.deleteById(paper.getId());
        return true;
    }

    // ===== 内部工具 =====

    private void applyBase(MockPaper paper, MockPaperSaveDTO dto) {
        if (dto.getPaperName() == null || dto.getPaperName().isBlank()) {
            throw new BusinessException(400, "试卷名称不能为空");
        }
        String name = dto.getPaperName().trim();
        if (name.length() > 200) {
            throw new BusinessException(400, "试卷名称不能超过 200 个字符");
        }
        paper.setPaperName(name);

        String subject = dto.getExamSubject() == null ? null : dto.getExamSubject().trim();
        paper.setExamSubject(subject == null || subject.isEmpty() ? null : subject);

        Integer seconds = dto.getDurationSeconds();
        if (seconds != null && seconds <= 0) {
            seconds = null;
        }
        Integer minutes = dto.getDurationMinutes();
        if (minutes == null || minutes <= 0) {
            minutes = seconds == null ? 60 : (int) Math.ceil(seconds / 60.0);
        }
        paper.setDurationMinutes(minutes);
        paper.setDurationSeconds(seconds);

        String description = dto.getDescription() == null ? null : dto.getDescription().trim();
        paper.setDescription(description == null || description.isEmpty() ? null : description);
    }

    private void replaceQuestions(MockPaper paper, List<MockPaperQuestionDTO> questions, LocalDateTime now) {
        List<MockQuestionSnapshot> snapshots = new ArrayList<>();
        double totalScore = 0;
        int index = 0;
        for (MockPaperQuestionDTO item : questions) {
            index++;
            MockQuestionSnapshot snapshot = toSnapshot(paper.getId(), index, item, now);
            snapshots.add(snapshot);
            totalScore += snapshot.getScore();
        }
        if (snapshots.isEmpty()) {
            throw new BusinessException(400, "试卷至少需要 1 道题目");
        }

        snapshotMapper.delete(new LambdaQueryWrapper<MockQuestionSnapshot>()
                .eq(MockQuestionSnapshot::getPaperId, paper.getId()));
        for (MockQuestionSnapshot snapshot : snapshots) {
            snapshotMapper.insert(snapshot);
        }

        paper.setTotalScore(Math.round(totalScore * 10) / 10.0);
        paper.setUpdateTime(now);
        paperMapper.updateById(paper);
    }

    private MockQuestionSnapshot toSnapshot(Integer paperId, int questionNo, MockPaperQuestionDTO item,
                                            LocalDateTime now) {
        String prefix = "第 " + questionNo + " 题：";
        if (item == null) {
            throw new BusinessException(400, prefix + "题目内容不能为空");
        }
        String type = item.getQType() == null ? "" : item.getQType().trim().toUpperCase();
        if (!Q_TYPES.contains(type)) {
            throw new BusinessException(400, prefix + "题型只能是 SINGLE / MULTIPLE / JUDGE / SUBJECTIVE");
        }
        if (item.getQuestionText() == null || item.getQuestionText().isBlank()) {
            throw new BusinessException(400, prefix + "题干不能为空");
        }
        double score = item.getScore() == null ? 0 : item.getScore();
        if (score <= 0) {
            throw new BusinessException(400, prefix + "分值必须大于 0");
        }

        List<MockOptionVO> options = new ArrayList<>();
        if (item.getOptions() != null) {
            for (MockOptionVO option : item.getOptions()) {
                if (option == null || option.getText() == null || option.getText().isBlank()) {
                    continue;
                }
                MockOptionVO cleaned = new MockOptionVO();
                cleaned.setKey(option.getKey() == null ? "" : option.getKey().trim().toUpperCase());
                cleaned.setText(option.getText().trim());
                options.add(cleaned);
            }
        }

        String referenceAnswer = item.getReferenceAnswer() == null ? null : item.getReferenceAnswer().trim();
        if (TYPE_SUBJECTIVE.equals(type)) {
            String keywords = item.getKeywords() == null ? null : item.getKeywords().trim();
            if ((referenceAnswer == null || referenceAnswer.isEmpty())
                    && (keywords == null || keywords.isEmpty())) {
                throw new BusinessException(400, prefix + "主观题需要填写参考答案或评分关键词");
            }
        } else {
            if (referenceAnswer == null || referenceAnswer.isEmpty()) {
                throw new BusinessException(400, prefix + "客观题需要填写参考答案");
            }
            if ("JUDGE".equals(type)) {
                options.clear();
                referenceAnswer = normalizeJudge(referenceAnswer, prefix);
            } else {
                if (options.size() < 2) {
                    throw new BusinessException(400, prefix + "选择题至少需要 2 个选项");
                }
                for (int i = 0; i < options.size(); i++) {
                    MockOptionVO option = options.get(i);
                    if (option.getKey().isEmpty()) {
                        option.setKey(String.valueOf((char) ('A' + i)));
                    }
                }
                referenceAnswer = checkChoiceAnswer(type, referenceAnswer, options, prefix);
            }
        }

        MockQuestionSnapshot snapshot = new MockQuestionSnapshot();
        snapshot.setPaperId(paperId);
        snapshot.setQuestionNo(questionNo);
        snapshot.setQType(type);
        snapshot.setQuestionText(item.getQuestionText().trim());
        snapshot.setOptionsJson("JUDGE".equals(type) ? JUDGE_OPTIONS
                : options.isEmpty() ? null : writeOptions(options));
        snapshot.setReferenceAnswer(referenceAnswer);
        snapshot.setKeywords(TYPE_SUBJECTIVE.equals(type) && item.getKeywords() != null
                ? item.getKeywords().trim() : null);
        snapshot.setScore(score);
        snapshot.setAnalysis(item.getAnalysis() == null || item.getAnalysis().isBlank()
                ? null : item.getAnalysis().trim());
        snapshot.setCreateTime(now);
        snapshot.setUpdateTime(now);
        return snapshot;
    }

    private String normalizeJudge(String answer, String prefix) {
        String text = answer.trim().toUpperCase();
        if ("T".equals(text) || "TRUE".equals(text) || "正确".equals(answer.trim()) || "对".equals(answer.trim())) {
            return "T";
        }
        if ("F".equals(text) || "FALSE".equals(text) || "错误".equals(answer.trim()) || "错".equals(answer.trim())) {
            return "F";
        }
        throw new BusinessException(400, prefix + "判断题答案只能是正确（T）或错误（F）");
    }

    private String checkChoiceAnswer(String type, String answer, List<MockOptionVO> options, String prefix) {
        StringBuilder keys = new StringBuilder();
        for (MockOptionVO option : options) {
            keys.append(option.getKey());
        }
        String normalized = answer.toUpperCase().replaceAll("\\s+", "").replace(",", "").replace("，", "");
        if ("MULTIPLE".equals(type)) {
            StringBuilder sorted = new StringBuilder();
            List<Character> chars = new ArrayList<>();
            for (char c : normalized.toCharArray()) {
                if (keys.indexOf(String.valueOf(c)) >= 0 && !chars.contains(c)) {
                    chars.add(c);
                }
            }
            java.util.Collections.sort(chars);
            for (char c : chars) {
                sorted.append(c);
            }
            if (sorted.length() < 2) {
                throw new BusinessException(400, prefix + "多选题答案至少包含 2 个正确选项");
            }
            return sorted.toString();
        }
        if (normalized.length() != 1 || keys.indexOf(normalized) < 0) {
            throw new BusinessException(400, prefix + "单选题答案必须是选项标识之一：" + keys);
        }
        return normalized;
    }

    private String writeOptions(List<MockOptionVO> options) {
        List<Map<String, String>> raw = new ArrayList<>();
        for (MockOptionVO option : options) {
            Map<String, String> item = new HashMap<>();
            item.put("key", option.getKey());
            item.put("text", option.getText());
            raw.add(item);
        }
        return objectMapper.writeValueAsString(raw);
    }

    private List<MockOptionVO> parseOptions(String optionsJson) {
        List<MockOptionVO> options = new ArrayList<>();
        if (optionsJson == null || optionsJson.isBlank()) {
            return options;
        }
        try {
            List<Map<String, Object>> raw = objectMapper.readValue(optionsJson, List.class);
            for (Map<String, Object> item : raw) {
                MockOptionVO option = new MockOptionVO();
                option.setKey(String.valueOf(item.get("key")));
                option.setText(String.valueOf(item.get("text")));
                options.add(option);
            }
        } catch (Exception e) {
            return new ArrayList<>();
        }
        return options;
    }

    private MockQuestionAdminVO toQuestionVO(MockQuestionSnapshot snapshot) {
        MockQuestionAdminVO vo = new MockQuestionAdminVO();
        vo.setId(snapshot.getId());
        vo.setQuestionNo(snapshot.getQuestionNo());
        vo.setQType(snapshot.getQType());
        vo.setQuestionText(snapshot.getQuestionText());
        vo.setOptions(parseOptions(snapshot.getOptionsJson()));
        vo.setReferenceAnswer(snapshot.getReferenceAnswer());
        vo.setKeywords(snapshot.getKeywords());
        vo.setScore(snapshot.getScore());
        vo.setAnalysis(snapshot.getAnalysis());
        return vo;
    }

    private Map<Integer, Integer> countQuestions() {
        Map<Integer, Integer> counts = new HashMap<>();
        List<Map<String, Object>> rows = snapshotMapper.selectMaps(new QueryWrapper<MockQuestionSnapshot>()
                .select("paper_id", "COUNT(*) AS total")
                .groupBy("paper_id"));
        for (Map<String, Object> row : rows) {
            Integer paperId = toInt(row.get("paper_id"));
            if (paperId != null) {
                counts.put(paperId, toInt(row.get("total")) == null ? 0 : toInt(row.get("total")));
            }
        }
        return counts;
    }

    private Map<Integer, Integer> countExams() {
        Map<Integer, Integer> counts = new HashMap<>();
        List<Map<String, Object>> rows = examMapper.selectMaps(new QueryWrapper<MockExamRecord>()
                .select("paper_id", "COUNT(*) AS total")
                .groupBy("paper_id"));
        for (Map<String, Object> row : rows) {
            Integer paperId = toInt(row.get("paper_id"));
            if (paperId != null) {
                counts.put(paperId, toInt(row.get("total")) == null ? 0 : toInt(row.get("total")));
            }
        }
        return counts;
    }

    private int examCountOf(Integer paperId) {
        Long count = examMapper.selectCount(new LambdaQueryWrapper<MockExamRecord>()
                .eq(MockExamRecord::getPaperId, paperId));
        return count == null ? 0 : count.intValue();
    }

    private Integer toInt(Object value) {
        return value instanceof Number ? ((Number) value).intValue() : null;
    }

    private MockPaper requirePaper(Integer id) {
        if (id == null) {
            throw new BusinessException(400, "试卷ID不能为空");
        }
        MockPaper paper = paperMapper.selectById(id);
        if (paper == null) {
            throw new BusinessException(404, "试卷不存在");
        }
        return paper;
    }

    private String statusOf(MockPaper paper) {
        String status = paper.getStatus() == null ? "" : paper.getStatus().trim().toUpperCase();
        if (STATUS_ENABLED.equals(status) || STATUS_DISABLED.equals(status)) {
            return status;
        }
        return STATUS_DRAFT;
    }

    private int durationMinutesOf(MockPaper paper) {
        return paper.getDurationMinutes() == null || paper.getDurationMinutes() <= 0
                ? 60 : paper.getDurationMinutes();
    }

    private List<MockQuestionSnapshot> snapshotsOf(Integer paperId) {
        return snapshotMapper.selectList(new LambdaQueryWrapper<MockQuestionSnapshot>()
                .eq(MockQuestionSnapshot::getPaperId, paperId)
                .orderByAsc(MockQuestionSnapshot::getQuestionNo)
                .orderByAsc(MockQuestionSnapshot::getId));
    }

    private String format(LocalDateTime time) {
        return time == null ? null : TIME_FORMAT.format(time);
    }
}
