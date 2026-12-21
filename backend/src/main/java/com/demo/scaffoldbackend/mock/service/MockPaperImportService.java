package com.demo.scaffoldbackend.mock.service;

import com.demo.scaffoldbackend.common.exception.BusinessException;
import com.demo.scaffoldbackend.mock.vo.MockOptionVO;
import com.demo.scaffoldbackend.mock.vo.MockPaperImportVO;
import com.demo.scaffoldbackend.mock.vo.MockQuestionAdminVO;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.ObjectMapper;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 试卷文件导入：上传 Word(docx)/PDF/txt，抽取文字后拆成题目草稿。
 *
 * <p>已配置 MOCK_AI_API_KEY 时交给大模型结构化；未配置或调用失败时退回本地规则解析，
 * 保证没有 AI Key 也能用。结果只回填到编辑器，必须由教师校对后保存。</p>
 */
@Service
public class MockPaperImportService {

    private static final Logger log = LoggerFactory.getLogger(MockPaperImportService.class);

    private static final Set<String> Q_TYPES = Set.of("SINGLE", "MULTIPLE", "JUDGE", "SUBJECTIVE");
    private static final int MAX_TEXT_FOR_AI = 24000;

    private static final Pattern QUESTION_START =
            Pattern.compile("^\\s*(?:第\\s*)?(\\d{1,3})\\s*[.、．，)）]\\s*(.*)$");
    private static final Pattern OPTION =
            Pattern.compile("^\\s*[（(]?\\s*([A-Ha-h])\\s*[.、．)）]\\s*(.+)$");
    private static final Pattern ANSWER =
            Pattern.compile("^\\s*[【\\[]?\\s*(?:参考)?答案\\s*[】\\]]?\\s*[:：]?\\s*(.*)$");
    private static final Pattern ANALYSIS =
            Pattern.compile("^\\s*[【\\[]?\\s*解析\\s*[】\\]]?\\s*[:：]?\\s*(.*)$");
    private static final Pattern KEYWORDS =
            Pattern.compile("^\\s*[【\\[]?\\s*(?:评分)?关键词\\s*[】\\]]?\\s*[:：]?\\s*(.*)$");
    private static final Pattern SCORE_IN_TEXT = Pattern.compile("[（(]\\s*(\\d+(?:\\.\\d+)?)\\s*分\\s*[）)]");
    private static final Pattern SUBJECT = Pattern.compile("(?:考试)?科目\\s*[:：]\\s*(.+)");
    private static final Pattern DURATION =
            Pattern.compile("(?:考试)?(?:时间|时长)\\s*[:：]\\s*(\\d{1,3})\\s*分钟?");
    private static final Pattern TOTAL_SCORE = Pattern.compile("总分\\s*[:：]\\s*(\\d{1,3})");

    private final AiGradingService aiGradingService;
    private final ObjectMapper objectMapper;

    public MockPaperImportService(AiGradingService aiGradingService, ObjectMapper objectMapper) {
        this.aiGradingService = aiGradingService;
        this.objectMapper = objectMapper;
    }

    /**
     * 解析上传的试卷文件，返回可编辑的试卷草稿。
     */
    public MockPaperImportVO parse(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(400, "请选择要上传的试卷文件");
        }
        if (file.getSize() > 20L * 1024 * 1024) {
            throw new BusinessException(400, "文件不能超过 20MB");
        }
        String fileName = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        String text = extractText(file, fileName);
        if (text.replaceAll("\\s+", "").length() < 20) {
            throw new BusinessException(400, "没有从文件中提取到文字：如果是扫描版 PDF，请改用 Word(docx) 或 txt");
        }

        MockPaperImportVO vo = null;
        if (aiGradingService.aiEnabled()) {
            try {
                vo = parseByAi(text);
            } catch (Exception e) {
                log.warn("AI 拆题失败，改用本地规则解析：{}", e.getMessage());
            }
        }
        boolean aiUsed = vo != null;
        if (!aiUsed) {
            vo = parseByRule(text);
        }
        if (vo.getQuestions() == null) {
            vo.setQuestions(new ArrayList<>());
        }
        if (vo.getQuestions().isEmpty()) {
            throw new BusinessException(409, "未能识别出题目，请确认文件是完整试卷，或改用编辑器手工录入");
        }
        if (vo.getPaperName() == null || vo.getPaperName().isBlank()) {
            vo.setPaperName(trimName(fileName));
        }
        if (vo.getDescription() == null || vo.getDescription().isBlank()) {
            vo.setDescription("由「" + fileName + "」自动识别，请逐题核对后再保存");
        }
        if (vo.getDurationMinutes() == null || vo.getDurationMinutes() <= 0) {
            vo.setDurationMinutes(60);
        }
        vo.setSource(aiUsed ? "AI" : "RULE");
        if (vo.getWarnings() == null) {
            vo.setWarnings(new ArrayList<>());
        }
        if (!aiUsed) {
            vo.getWarnings().add(0, "当前未配置 AI Key，已使用本地规则解析，建议逐题核对题号、选项与答案");
        }
        return vo;
    }

    // ===== 文本抽取 =====

    private String extractText(MultipartFile file, String fileName) {
        String name = fileName.toLowerCase(Locale.ROOT);
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new BusinessException(500, "读取上传文件失败，请重试");
        }
        if (name.endsWith(".docx")) {
            return normalize(docxText(bytes));
        }
        if (name.endsWith(".pdf")) {
            return normalize(pdfText(bytes));
        }
        if (name.endsWith(".doc")) {
            throw new BusinessException(400, "不支持 .doc 旧格式，请在 Word 中另存为 .docx 后再上传");
        }
        if (name.endsWith(".txt") || name.endsWith(".md")) {
            return normalize(new String(bytes, StandardCharsets.UTF_8));
        }
        throw new BusinessException(400, "仅支持 .docx / .pdf / .txt / .md 文件");
    }

    /** docx 是 zip 包，直接读 word/document.xml 并去标签，避免引入 POI。 */
    private String docxText(byte[] bytes) {
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if ("word/document.xml".equals(entry.getName())) {
                    String xml = new String(zip.readAllBytes(), StandardCharsets.UTF_8);
                    return cleanWordXml(xml);
                }
            }
        } catch (IOException e) {
            throw new BusinessException(400, "无法解析该 Word 文件，请确认是 .docx 格式");
        }
        throw new BusinessException(400, "Word 文件中没有正文内容");
    }

    private String cleanWordXml(String xml) {
        String text = xml
                .replaceAll("(?i)<w:tab[^>]*/>", "\t")
                .replaceAll("(?i)<w:br[^>]*/>", "\n")
                .replaceAll("(?i)</w:p>", "\n")
                .replaceAll("<[^>]+>", "");
        return text.replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&apos;", "'")
                .replace("&amp;", "&");
    }

    private String pdfText(byte[] bytes) {
        try (PDDocument document = PDDocument.load(bytes)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            return stripper.getText(document);
        } catch (Exception e) {
            throw new BusinessException(400, "无法解析该 PDF，请确认文件未加密或改用 Word 上传");
        }
    }

    private String normalize(String text) {
        String value = text == null ? "" : text.replace("\r\n", "\n").replace('\r', '\n');
        value = value.replace('\u00A0', ' ').replace("\uFFFD", "");
        value = value.replaceAll("[ \\t]+\\n", "\n");
        value = value.replaceAll("\\n{3,}", "\n\n");
        return value.trim();
    }

    // ===== AI 解析 =====

    private MockPaperImportVO parseByAi(String text) throws Exception {
        String system = "你是考研试卷结构化助手。把用户给出的整份试卷拆成 JSON，只返回 JSON 对象，不要 Markdown 代码块或解释。"
                + "格式：{\"paperName\":\"\",\"examSubject\":\"\",\"durationMinutes\":90,\"description\":\"\","
                + "\"questions\":[{\"qType\":\"SINGLE|MULTIPLE|JUDGE|SUBJECTIVE\",\"questionText\":\"\","
                + "\"options\":[{\"key\":\"A\",\"text\":\"\"}],\"referenceAnswer\":\"\",\"keywords\":\"\","
                + "\"score\":10,\"analysis\":\"\"}]}。"
                + "规则：单选题 referenceAnswer 只写选项字母；多选题写成字母连写如 \"BD\"；判断题写 \"T\" 或 \"F\"；"
                + "主观题 referenceAnswer 写参考答案、keywords 写英文逗号分隔的得分关键词；没有标注分值就按 10 分；"
                + "options 用 {\"key\",\"text\"} 表示；不要编造原文没有的题目。";
        String content = aiGradingService.complete(system, "试卷原文：\n" + limit(text, MAX_TEXT_FOR_AI));
        if (content == null || content.isBlank()) {
            return null;
        }
        Map<?, ?> root = objectMapper.readValue(extractJsonObject(content), Map.class);
        Object questionsValue = root.get("questions");
        if (!(questionsValue instanceof List<?> rawQuestions) || rawQuestions.isEmpty()) {
            return null;
        }

        MockPaperImportVO vo = new MockPaperImportVO();
        vo.setPaperName(stringValue(root.get("paperName"), null));
        vo.setExamSubject(stringValue(root.get("examSubject"), null));
        vo.setDurationMinutes(intValue(root.get("durationMinutes")));
        vo.setDescription(stringValue(root.get("description"), null));
        List<String> warnings = new ArrayList<>();
        List<MockQuestionAdminVO> questions = new ArrayList<>();

        int index = 0;
        for (Object item : rawQuestions) {
            index++;
            if (!(item instanceof Map<?, ?> raw)) {
                continue;
            }
            MockQuestionAdminVO question = new MockQuestionAdminVO();
            question.setQuestionNo(index);
            String type = stringValue(raw.get("qType"), "SINGLE").toUpperCase(Locale.ROOT);
            question.setQType(Q_TYPES.contains(type) ? type : "SINGLE");
            question.setQuestionText(stringValue(raw.get("questionText"), ""));
            question.setReferenceAnswer(stringValue(raw.get("referenceAnswer"), ""));
            question.setKeywords(stringValue(raw.get("keywords"), null));
            question.setAnalysis(stringValue(raw.get("analysis"), null));
            Double score = doubleValue(raw.get("score"));
            question.setScore(score == null || score <= 0 ? 10 : score);

            List<MockOptionVO> options = new ArrayList<>();
            Object optionsValue = raw.get("options");
            if (optionsValue instanceof List<?> rawOptions) {
                for (Object optionItem : rawOptions) {
                    if (!(optionItem instanceof Map<?, ?> rawOption)) {
                        continue;
                    }
                    MockOptionVO option = new MockOptionVO();
                    option.setKey(stringValue(rawOption.get("key"), ""));
                    option.setText(stringValue(rawOption.get("text"), ""));
                    if (!option.getText().isBlank()) {
                        options.add(option);
                    }
                }
            }
            question.setOptions(options);
            normalizeQuestion(question, warnings);
            if (!question.getQuestionText().isBlank()) {
                questions.add(question);
            }
        }
        vo.setQuestions(questions);
        vo.setWarnings(warnings);
        return questions.isEmpty() ? null : vo;
    }

    // ===== 本地规则解析 =====

    private MockPaperImportVO parseByRule(String text) {
        MockPaperImportVO vo = new MockPaperImportVO();
        List<String> warnings = new ArrayList<>();

        List<String> header = new ArrayList<>();
        List<List<String>> blocks = new ArrayList<>();
        List<String> current = null;
        for (String rawLine : text.split("\n")) {
            String line = rawLine.trim();
            if (line.isEmpty()) {
                continue;
            }
            Matcher matcher = QUESTION_START.matcher(line);
            if (matcher.matches()) {
                current = new ArrayList<>();
                current.add(line);
                blocks.add(current);
            } else if (current == null) {
                header.add(line);
            } else {
                current.add(line);
            }
        }

        String subject = null;
        Integer duration = null;
        String paperName = null;
        for (String line : header) {
            Matcher matcher = SUBJECT.matcher(line);
            if (matcher.find()) {
                subject = matcher.group(1).trim();
                continue;
            }
            matcher = DURATION.matcher(line);
            if (matcher.find()) {
                duration = Integer.valueOf(matcher.group(1));
                continue;
            }
            if (TOTAL_SCORE.matcher(line).find()) {
                continue;
            }
            if (paperName == null && line.length() >= 2) {
                paperName = line.replaceAll("^#+\\s*", "").trim();
            }
        }

        List<MockQuestionAdminVO> questions = new ArrayList<>();
        int index = 0;
        for (List<String> block : blocks) {
            index++;
            MockQuestionAdminVO question = parseBlock(block, index, warnings);
            if (question != null) {
                questions.add(question);
            }
        }

        vo.setPaperName(paperName);
        vo.setExamSubject(subject);
        vo.setDurationMinutes(duration);
        vo.setQuestions(questions);
        vo.setWarnings(warnings);
        return vo;
    }

    private MockQuestionAdminVO parseBlock(List<String> lines, int index, List<String> warnings) {
        Matcher head = QUESTION_START.matcher(lines.get(0));
        StringBuilder textBuffer = new StringBuilder();
        if (head.matches()) {
            textBuffer.append(head.group(2).trim());
        }
        List<MockOptionVO> options = new ArrayList<>();
        StringBuilder answer = new StringBuilder();
        StringBuilder analysis = new StringBuilder();
        StringBuilder keywords = new StringBuilder();

        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i).trim();
            Matcher matcher = ANSWER.matcher(line);
            if (matcher.matches()) {
                append(answer, matcher.group(1));
                continue;
            }
            matcher = ANALYSIS.matcher(line);
            if (matcher.matches()) {
                append(analysis, matcher.group(1));
                continue;
            }
            matcher = KEYWORDS.matcher(line);
            if (matcher.matches()) {
                append(keywords, matcher.group(1));
                continue;
            }
            matcher = OPTION.matcher(line);
            if (matcher.matches()) {
                MockOptionVO option = new MockOptionVO();
                option.setKey(matcher.group(1).toUpperCase(Locale.ROOT));
                option.setText(matcher.group(2).trim());
                options.add(option);
                continue;
            }
            if (options.isEmpty()) {
                if (textBuffer.length() > 0) {
                    textBuffer.append('\n');
                }
                textBuffer.append(line);
            } else {
                MockOptionVO last = options.get(options.size() - 1);
                last.setText(last.getText() + " " + line);
            }
        }

        String questionText = textBuffer.toString().trim();
        if (questionText.isEmpty()) {
            return null;
        }
        double score = 10;
        Matcher scoreMatcher = SCORE_IN_TEXT.matcher(questionText);
        if (scoreMatcher.find()) {
            try {
                score = Double.parseDouble(scoreMatcher.group(1));
            } catch (NumberFormatException ignored) {
                score = 10;
            }
            questionText = (questionText.substring(0, scoreMatcher.start())
                    + questionText.substring(scoreMatcher.end())).trim();
        }

        MockQuestionAdminVO question = new MockQuestionAdminVO();
        question.setQuestionNo(index);
        question.setQuestionText(questionText);
        question.setOptions(options);
        question.setReferenceAnswer(answer.toString().trim());
        question.setKeywords(keywords.toString().trim());
        question.setAnalysis(analysis.toString().trim());
        question.setScore(score);

        String answerText = question.getReferenceAnswer();
        String qType;
        if (!options.isEmpty()) {
            qType = lettersOf(answerText).length() >= 2 ? "MULTIPLE" : "SINGLE";
        } else if (question.getQuestionText().contains("判断") || isJudgeAnswer(answerText)) {
            qType = "JUDGE";
        } else {
            qType = "SUBJECTIVE";
        }
        question.setQType(qType);

        normalizeQuestion(question, warnings);
        return question;
    }

    /** 统一归一化题型与答案，并收集需要人工补充的提示。 */
    private void normalizeQuestion(MockQuestionAdminVO question, List<String> warnings) {
        String label = "第 " + question.getQuestionNo() + " 题";
        String type = question.getQType();
        String answer = question.getReferenceAnswer() == null ? "" : question.getReferenceAnswer().trim();

        if ("JUDGE".equals(type)) {
            question.setOptions(new ArrayList<>());
            if (isTrueAnswer(answer)) {
                question.setReferenceAnswer("T");
            } else if (isFalseAnswer(answer)) {
                question.setReferenceAnswer("F");
            } else {
                question.setReferenceAnswer("T");
                warnings.add(label + "：判断题未识别到明确答案，已默认「正确」，请核对");
            }
            return;
        }
        question.setOptions(question.getOptions() == null ? new ArrayList<>() : question.getOptions());
        while (question.getOptions().size() > 1
                && question.getOptions().get(question.getOptions().size() - 1).getText().isBlank()) {
            question.getOptions().remove(question.getOptions().size() - 1);
        }
        for (int i = 0; i < question.getOptions().size(); i++) {
            if (question.getOptions().get(i).getKey() == null || question.getOptions().get(i).getKey().isBlank()) {
                question.getOptions().get(i).setKey(String.valueOf((char) ('A' + i)));
            }
        }

        if ("SUBJECTIVE".equals(type)) {
            if (answer.isEmpty() && (question.getKeywords() == null || question.getKeywords().isBlank())) {
                warnings.add(label + "：主观题缺少参考答案与关键词，保存前请补充");
            }
            return;
        }

        if (answer.isEmpty()) {
            question.setReferenceAnswer("");
            warnings.add(label + "：选择题未识别到答案，保存前请补充");
            return;
        }

        String letters = lettersOf(answer);
        if (letters.isEmpty()) {
            warnings.add(label + "：选项答案「" + answer + "」不是选项字母，保存前请改为 A/B/C/D");
            question.setReferenceAnswer("");
            return;
        }
        if ("MULTIPLE".equals(type)) {
            StringBuilder builder = new StringBuilder();
            for (char c : letters.toCharArray()) {
                if (builder.indexOf(String.valueOf(c)) < 0) {
                    builder.append(c);
                }
            }
            char[] chars = builder.toString().toCharArray();
            Arrays.sort(chars);
            question.setReferenceAnswer(new String(chars));
        } else {
            question.setReferenceAnswer(String.valueOf(letters.charAt(0)));
        }
    }

    private String lettersOf(String answer) {
        if (answer == null) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        for (char c : answer.toUpperCase(Locale.ROOT).toCharArray()) {
            if (c >= 'A' && c <= 'H') {
                builder.append(c);
            }
        }
        return builder.toString();
    }

    private boolean isJudgeAnswer(String answer) {
        return isTrueAnswer(answer) || isFalseAnswer(answer);
    }

    private boolean isTrueAnswer(String answer) {
        String text = answer == null ? "" : answer.trim().toUpperCase(Locale.ROOT);
        return "T".equals(text) || "TRUE".equals(text) || "正确".equals(answer) || "对".equals(answer)
                || "√".equals(text) || "Y".equals(text) || "YES".equals(text);
    }

    private boolean isFalseAnswer(String answer) {
        String text = answer == null ? "" : answer.trim().toUpperCase(Locale.ROOT);
        return "F".equals(text) || "FALSE".equals(text) || "错误".equals(answer) || "错".equals(answer)
                || "×".equals(text) || "X".equals(text) || "N".equals(text) || "NO".equals(text);
    }

    private void append(StringBuilder builder, String value) {
        String text = value == null ? "" : value.trim();
        if (text.isEmpty()) {
            return;
        }
        if (builder.length() > 0) {
            builder.append('\n');
        }
        builder.append(text);
    }

    // ===== 通用工具 =====

    private String extractJsonObject(String content) {
        int start = content.indexOf('{');
        int end = content.lastIndexOf('}');
        if (start >= 0 && end > start) {
            return content.substring(start, end + 1);
        }
        return content;
    }

    private String limit(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max);
    }

    private String trimName(String fileName) {
        String name = fileName == null ? "" : fileName.trim();
        int dot = name.lastIndexOf('.');
        if (dot > 0) {
            name = name.substring(0, dot);
        }
        return name.isEmpty() ? "导入试卷" : name;
    }

    private String stringValue(Object value, String fallback) {
        if (value == null) {
            return fallback;
        }
        String text = value.toString().trim();
        return text.isEmpty() ? fallback : text;
    }

    private Integer intValue(Object value) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        if (value != null) {
            try {
                return (int) Double.parseDouble(value.toString().trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private Double doubleValue(Object value) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        if (value != null) {
            try {
                return Double.parseDouble(value.toString().trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }
}
