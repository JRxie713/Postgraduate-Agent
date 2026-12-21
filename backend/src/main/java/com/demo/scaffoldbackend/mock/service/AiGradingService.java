package com.demo.scaffoldbackend.mock.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 主观题 AI 评分与图片 OCR。
 *
 * <p>通过环境变量开启（不修改公共 application.yml）：</p>
 * <ul>
 *   <li>MOCK_AI_API_KEY：OpenAI 兼容接口密钥；为空时全部走规则评分兜底。</li>
 *   <li>MOCK_AI_BASE_URL：默认 https://api.openai.com/v1。</li>
 *   <li>MOCK_AI_MODEL：文本评分模型，默认 gpt-4o-mini。</li>
 *   <li>MOCK_AI_VISION_MODEL：图片 OCR 模型，默认与文本模型一致。</li>
 * </ul>
 */
@Service
public class AiGradingService {

    private static final Logger log = LoggerFactory.getLogger(AiGradingService.class);

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final String apiKey;
    private final String baseUrl;
    private final String model;
    private final String visionModel;

    public AiGradingService(ObjectMapper objectMapper,
                            @Value("${MOCK_AI_API_KEY:}") String apiKey,
                            @Value("${MOCK_AI_BASE_URL:https://api.openai.com/v1}") String baseUrl,
                            @Value("${MOCK_AI_MODEL:gpt-4o-mini}") String model,
                            @Value("${MOCK_AI_VISION_MODEL:gpt-4o-mini}") String visionModel) {
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        String base = baseUrl == null ? "" : baseUrl.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        this.baseUrl = base;
        this.model = (model == null || model.isBlank()) ? "gpt-4o-mini" : model.trim();
        this.visionModel = (visionModel == null || visionModel.isBlank()) ? this.model : visionModel.trim();
    }

    /** 是否配置了 AI Key。 */
    public boolean aiEnabled() {
        return !apiKey.isEmpty();
    }

    /**
     * 通用文本补全：供试题文本结构化等场景复用同一套模型配置，未配置 Key 或调用失败时返回 null。
     */
    public String complete(String systemPrompt, String userContent) {
        if (!aiEnabled() || userContent == null || userContent.isBlank()) {
            return null;
        }
        try {
            Map<String, Object> system = new LinkedHashMap<>();
            system.put("role", "system");
            system.put("content", systemPrompt);
            Map<String, Object> user = new LinkedHashMap<>();
            user.put("role", "user");
            user.put("content", userContent);
            return chat(model, List.of(system, user), 0.1, 120);
        } catch (Exception e) {
            log.warn("AI 文本补全失败：{}", e.getMessage());
            return null;
        }
    }

    /**
     * 主观题评分：AI 可用时调用大模型，否则使用关键词规则 + 预置评语兜底。
     */
    public GradeResult grade(String questionText, String referenceAnswer, String keywords,
                             String userAnswer, Double maxScore) {
        double fullScore = maxScore == null ? 0 : maxScore;
        if (aiEnabled()) {
            try {
                return aiGrade(questionText, referenceAnswer, keywords, userAnswer, fullScore);
            } catch (Exception e) {
                log.warn("AI 评分失败，自动降级为规则评分：{}", e.getMessage());
            }
        }
        return ruleGrade(referenceAnswer, keywords, userAnswer, fullScore);
    }

    /**
     * 图片 OCR：未配置 AI 时返回 null，由业务层使用预置提示兜底。
     */
    public String ocr(byte[] imageBytes, String contentType) {
        if (!aiEnabled() || imageBytes == null || imageBytes.length == 0) {
            return null;
        }
        try {
            String mime = (contentType == null || contentType.isBlank()) ? "image/png" : contentType;
            String dataUrl = "data:" + mime + ";base64," + Base64.getEncoder().encodeToString(imageBytes);

            Map<String, Object> textPart = new LinkedHashMap<>();
            textPart.put("type", "text");
            textPart.put("text", "请提取图片中手写或印刷的全部文字，按原顺序返回纯文本，不要添加解释。");

            Map<String, Object> imageUrl = new LinkedHashMap<>();
            imageUrl.put("url", dataUrl);
            Map<String, Object> imagePart = new LinkedHashMap<>();
            imagePart.put("type", "image_url");
            imagePart.put("image_url", imageUrl);

            Map<String, Object> userMessage = new LinkedHashMap<>();
            userMessage.put("role", "user");
            userMessage.put("content", List.of(textPart, imagePart));

            String content = chat(visionModel, List.of(userMessage), 0.1);
            if (content == null || content.isBlank()) {
                return null;
            }
            return content.trim();
        } catch (Exception e) {
            log.warn("图片 OCR 失败：{}", e.getMessage());
            return null;
        }
    }

    // ===== AI 评分 =====

    private GradeResult aiGrade(String questionText, String referenceAnswer, String keywords,
                                String userAnswer, double maxScore) throws Exception {
        String system = "你是一名严谨的考研阅卷老师，请依据参考答案与评分关键词给主观题打分。"
                + "只返回 JSON 对象，格式为 {\"score\": 数字, \"comment\": \"评语\", \"improvement\": \"改进建议\"}，"
                + "不要输出 Markdown 代码块或其他解释。";
        StringBuilder user = new StringBuilder();
        user.append("题目：").append(nullToEmpty(questionText)).append('\n');
        user.append("参考答案：").append(nullToEmpty(referenceAnswer)).append('\n');
        user.append("评分关键词：").append(nullToEmpty(keywords)).append('\n');
        user.append("学生答案：").append(nullToEmpty(userAnswer)).append('\n');
        user.append("本题满分：").append(maxScore).append('\n');
        user.append("评分要求：score 必须在 0 到满分之间；评语不超过 120 字；改进建议不超过 120 字。");

        Map<String, Object> systemMessage = new LinkedHashMap<>();
        systemMessage.put("role", "system");
        systemMessage.put("content", system);
        Map<String, Object> userMessage = new LinkedHashMap<>();
        userMessage.put("role", "user");
        userMessage.put("content", user.toString());

        String content = chat(model, List.of(systemMessage, userMessage), 0.2);
        if (content == null || content.isBlank()) {
            throw new IllegalStateException("AI 返回内容为空");
        }
        String json = extractJsonObject(content);
        Map<?, ?> parsed = objectMapper.readValue(json, Map.class);
        Double score = toDouble(parsed.get("score"));
        if (score == null) {
            throw new IllegalStateException("AI 返回的 score 非法");
        }
        double bounded = Math.max(0, Math.min(maxScore, score));
        return new GradeResult(roundHalf(bounded),
                stringValue(parsed.get("comment"), "AI 已完成评分。"),
                stringValue(parsed.get("improvement"), "建议结合参考答案补齐关键步骤。"),
                "AI");
    }

    // ===== 规则兜底评分 =====

    private GradeResult ruleGrade(String referenceAnswer, String keywords, String userAnswer, double maxScore) {
        String answer = nullToEmpty(userAnswer).trim();
        if (answer.isEmpty()) {
            return new GradeResult(0,
                    "未作答或未识别到有效文字，本题按 0 分计。",
                    "请填写文字答案，或上传清晰的作答图片后重新提交。",
                    "RULE");
        }
        List<String> points = keywordList(referenceAnswer, keywords);
        int matched = 0;
        List<String> missing = new ArrayList<>();
        for (String point : points) {
            if (answer.toLowerCase().contains(point.toLowerCase())) {
                matched++;
            } else {
                missing.add(point);
            }
        }
        double ratio = points.isEmpty() ? 0.5 : (double) matched / points.size();
        double lengthFactor = Math.min(1.0, Math.max(0.3, answer.length() / 30.0));
        double raw = maxScore * (0.6 * ratio + 0.4 * lengthFactor);
        double score = roundHalf(Math.max(0, Math.min(maxScore, raw)));

        StringBuilder comment = new StringBuilder();
        comment.append("本题按关键词覆盖度自动评分：命中 ").append(matched).append('/').append(points.size())
                .append(" 个要点，作答长度 ").append(answer.length()).append(" 字。");
        if (ratio >= 0.8) {
            comment.append("要点覆盖较完整，整体思路正确。");
        } else if (ratio >= 0.5) {
            comment.append("主干思路基本正确，但部分关键步骤不够完整。");
        } else {
            comment.append("关键要点覆盖不足，建议对照参考答案梳理解题步骤。");
        }

        String improvement;
        if (missing.isEmpty()) {
            improvement = "要点已基本覆盖，可继续规范书写步骤，并尝试同类变式题巩固。";
        } else {
            improvement = "建议补充以下要点：" + String.join("、", missing.subList(0, Math.min(missing.size(), 5)))
                    + "；作答时先写关键公式或结论，再展开推导。";
        }
        return new GradeResult(score, comment.toString(), improvement, "RULE");
    }

    private List<String> keywordList(String referenceAnswer, String keywords) {
        Set<String> points = new LinkedHashSet<>();
        if (keywords != null && !keywords.isBlank()) {
            for (String item : keywords.split("[,，、;；]")) {
                String trimmed = item.trim();
                if (!trimmed.isEmpty()) {
                    points.add(trimmed);
                }
            }
        }
        if (points.isEmpty() && referenceAnswer != null && !referenceAnswer.isBlank()) {
            for (String item : referenceAnswer.split("[,，、;；。\\s]+")) {
                String trimmed = item.trim();
                if (trimmed.length() >= 2) {
                    points.add(trimmed);
                }
                if (points.size() >= 6) {
                    break;
                }
            }
        }
        return new ArrayList<>(points);
    }

    // ===== HTTP 调用 =====

    private String chat(String modelName, List<Map<String, Object>> messages, double temperature) throws Exception {
        return chat(modelName, messages, temperature, 30);
    }

    private String chat(String modelName, List<Map<String, Object>> messages, double temperature,
                        int timeoutSeconds) throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("model", modelName);
        payload.put("temperature", temperature);
        payload.put("messages", messages);

        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/chat/completions"))
                .timeout(Duration.ofSeconds(timeoutSeconds))
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(
                        objectMapper.writeValueAsString(payload), StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IllegalStateException("AI 接口返回 HTTP " + response.statusCode());
        }
        Map<?, ?> root = objectMapper.readValue(response.body(), Map.class);
        Object choicesValue = root.get("choices");
        if (!(choicesValue instanceof List<?> choices) || choices.isEmpty()) {
            throw new IllegalStateException("AI 响应缺少 choices");
        }
        Object first = choices.get(0);
        if (!(first instanceof Map<?, ?> firstMap)) {
            throw new IllegalStateException("AI 响应格式异常");
        }
        Object message = firstMap.get("message");
        if (!(message instanceof Map<?, ?> messageMap)) {
            throw new IllegalStateException("AI 响应缺少 message");
        }
        Object content = messageMap.get("content");
        return content == null ? null : content.toString();
    }

    private String extractJsonObject(String content) {
        int start = content.indexOf('{');
        int end = content.lastIndexOf('}');
        if (start >= 0 && end > start) {
            return content.substring(start, end + 1);
        }
        return content;
    }

    private Double toDouble(Object value) {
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

    private String stringValue(Object value, String fallback) {
        if (value == null) {
            return fallback;
        }
        String text = value.toString().trim();
        return text.isEmpty() ? fallback : text;
    }

    private double roundHalf(double value) {
        return Math.round(value * 2) / 2.0;
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    /**
     * 评分结果
     */
    public static class GradeResult {

        private final double score;
        private final String comment;
        private final String improvement;
        private final String source;

        public GradeResult(double score, String comment, String improvement, String source) {
            this.score = score;
            this.comment = comment;
            this.improvement = improvement;
            this.source = source;
        }

        public double getScore() {
            return score;
        }

        public String getComment() {
            return comment;
        }

        public String getImprovement() {
            return improvement;
        }

        public String getSource() {
            return source;
        }
    }
}
