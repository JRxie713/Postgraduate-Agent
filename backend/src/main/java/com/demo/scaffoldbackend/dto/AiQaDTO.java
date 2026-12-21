package com.demo.scaffoldbackend.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * AI 答疑请求体（提问 / 追问 / 会话总结 / 拍照答疑共用）
 */
@Data
public class AiQaDTO {

    /** 用户ID */
    @NotNull(message = "用户ID不能为空")
    private Integer userId;

    /** 会话ID */
    @Size(max = 64, message = "会话ID不能超过 64 个字符")
    private String sessionId;

    /** 提问内容 */
    @Size(max = 5000, message = "提问内容不能超过 5000 个字符")
    private String question;

    /** 考试科目 */
    @Size(max = 50, message = "考试科目不能超过 50 个字符")
    private String examSubject;

    /** 关联题目ID */
    private Integer questionId;

    /** 上下文来源 */
    @Size(max = 50, message = "上下文来源不能超过 50 个字符")
    private String contextFrom;

    /** 图片地址（拍照答疑） */
    @Size(max = 500, message = "图片地址不能超过 500 个字符")
    private String imageUrl;
}
