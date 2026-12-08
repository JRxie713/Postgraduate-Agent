package com.demo.scaffoldbackend.assistant.ai;

import com.demo.scaffoldbackend.assistant.entity.AssistantMessage;
import java.util.List;
import org.springframework.stereotype.Service;

/** 离线可运行的引导式答疑实现；未来接入真实模型时保留此服务作为降级。 */
@Service
public class MockAssistantAiService implements AssistantAiService {

    @Override
    public AssistantAiResponse reply(String mode, List<AssistantMessage> history) {
        String question = history.isEmpty()
            ? "当前学习问题"
            : history.get(history.size() - 1).getContent();
        String tone = switch (mode) {
            case "GENTLE" -> "我能理解你现在会有压力，愿意继续提问已经是在向前走了。我们只做一个很小的开始，不用一次完成所有事。";
            case "STRICT" -> "先停止模糊描述，直接定位问题。下面的步骤必须逐项完成，并在完成后带着结果回来检查。";
            default -> "先对问题分类，再用可复用的知识框架推导，最后通过反例或自测验证结论。";
        };
        String content =
            "思路\n" +
            tone +
            " 先识别题目中的核心概念、已知条件与要达成的目标：\"" +
            question.trim() +
            "\"。\n\n" +
            "步骤\n1. 用自己的话重述问题，圈出关键词。\n2. 回忆与关键词对应的定义、公式或知识框架。\n3. 从已知条件出发逐项推导，并在每一步检查依据。\n4. 回到问题，验证结论是否回答了最初目标。\n\n" +
            "提示\n" +
            switch (mode) {
                case "GENTLE" -> "卡住也没关系，先告诉我哪一步最难，我们可以把它再拆小一点。";
                case "STRICT" -> "现在计时 15 分钟完成第一步；不要只回复‘不会’，必须写出已知条件和一次尝试。";
                default -> "尝试不用看答案复述核心依据，再用一个反例检查自己的理解。";
            } +
            "\n\n总结\n本题关键是先搭建框架，再分步验证；掌握过程比只记最终答案更重要。";
        return new AssistantAiResponse(content, "MOCK");
    }
}
