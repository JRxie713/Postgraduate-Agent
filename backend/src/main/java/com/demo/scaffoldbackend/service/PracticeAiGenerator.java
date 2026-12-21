package com.demo.scaffoldbackend.service;

import com.demo.scaffoldbackend.vo.QuestionOptionVO;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 错题变式题生成器：让大模型围绕“错题 + 同知识点”出新的客观题。
 *
 * <p>未配置 Key、网络异常或返回格式无效时返回空列表，由调用方回退题库同类题。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PracticeAiGenerator {

    private static final String SYSTEM_PROMPT =
            "你是考研命题老师，负责围绕学生做错的原题出同知识点的变式训练题。只输出 JSON，不要任何多余文字。";

    private final AiChatClient aiChatClient;

    /** AI 生成的单道题 */
    @Data
    public static class GeneratedQuestion {
        private String questionText;
        private String knowledgePoint;
        private String answer;
        private String analysis;
        private List<QuestionOptionVO> options = new ArrayList<>();
    }

    public boolean isEnabled() {
        return aiChatClient.isEnabled();
    }

    /**
     * 生成同知识点变式题
     *
     * @param examSubject    科目，可为空
     * @param chapter        章节，可为空
     * @param knowledgePoint 知识点，可为空（为空时由模型从原题推断）
     * @param originQuestion 原题题干
     * @param originAnswer   原题答案，可为空
     * @param count          需要生成的题量
     */
    public List<GeneratedQuestion> generate(String examSubject, String chapter, String knowledgePoint,
                                            String originQuestion, String originAnswer, int count) {
        if (!aiChatClient.isEnabled() || originQuestion == null || originQuestion.isBlank() || count <= 0) {
            return List.of();
        }
        int safeCount = Math.min(count, 5);
        StringBuilder user = new StringBuilder();
        user.append("科目：").append(blankToDefault(examSubject, "未指定")).append("\n")
                .append("章节：").append(blankToDefault(chapter, "未指定")).append("\n")
                .append("知识点：").append(blankToDefault(knowledgePoint, "请从原题中自行判断")).append("\n")
                .append("学生做错的原题：").append(originQuestion.trim()).append("\n");
        if (originAnswer != null && !originAnswer.isBlank()) {
            user.append("原题答案：").append(originAnswer.trim()).append("\n");
        }
        user.append("请围绕同一知识点出 ").append(safeCount).append(" 道单选题，难度与原题接近，")
                .append("题干和选项都必须完整、可直接作答，不要与原题重复。\n")
                .append("严格输出 JSON：{\"questions\":[{\"questionText\":\"题干\",")
                .append("\"knowledgePoint\":\"知识点\",\"options\":[{\"key\":\"A\",\"text\":\"选项\"},{\"key\":\"B\",\"text\":\"选项\"}],")
                .append("\"answer\":\"A\",\"analysis\":\"解析\"}]}");

        JsonNode node = aiChatClient.parseJson(aiChatClient.chat(SYSTEM_PROMPT, user.toString()));
        if (node == null || !node.path("questions").isArray()) {
            return List.of();
        }
        String fallbackPoint = knowledgePoint == null ? "" : knowledgePoint.trim();
        List<GeneratedQuestion> result = new ArrayList<>();
        for (JsonNode item : node.path("questions")) {
            GeneratedQuestion question = parseQuestion(item, fallbackPoint);
            if (question != null && result.size() < safeCount) {
                result.add(question);
            }
        }
        return result;
    }

    private GeneratedQuestion parseQuestion(JsonNode item, String fallbackPoint) {
        if (item == null || !item.isObject()) {
            return null;
        }
        String text = item.path("questionText").asText("").trim();
        if (text.isEmpty()) {
            return null;
        }
        List<QuestionOptionVO> options = new ArrayList<>();
        JsonNode optionNode = item.path("options");
        if (optionNode.isArray()) {
            int index = 0;
            for (JsonNode option : optionNode) {
                index++;
                String key = option.path("key").asText("").trim();
                String value = option.path("text").asText("").trim();
                if (value.isEmpty()) {
                    continue;
                }
                QuestionOptionVO vo = new QuestionOptionVO();
                vo.setKey(key.isEmpty() ? String.valueOf((char) ('A' + index - 1)) : key.toUpperCase(Locale.ROOT));
                vo.setText(value);
                options.add(vo);
            }
        }
        if (options.size() < 2) {
            return null;
        }
        String answer = item.path("answer").asText("").trim().toUpperCase(Locale.ROOT);
        if (answer.isEmpty()) {
            return null;
        }
        GeneratedQuestion question = new GeneratedQuestion();
        question.setQuestionText(text);
        question.setOptions(options);
        question.setAnswer(answer);
        question.setAnalysis(item.path("analysis").asText("").trim());
        String point = item.path("knowledgePoint").asText("").trim();
        question.setKnowledgePoint(point.isEmpty() ? fallbackPoint : point);
        return question;
    }

    private String blankToDefault(String value, String defaultValue) {
        return value == null || value.isBlank() ? defaultValue : value.trim();
    }
}
