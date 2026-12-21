package com.demo.scaffoldbackend.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 答疑新增/更新请求体
 */
@Data
public class ConsultationDTO {

    /** 用户ID */
    private Integer userId;

    /** 一轮对话唯一 ID */
    @Size(max = 64, message = "会话ID不能超过 64 个字符")
    private String sessionId;

    /** 用户提问 */
    @Size(max = 5000, message = "提问内容不能超过 5000 个字符")
    private String question;

    /** 回复内容 */
    @Size(max = 20000, message = "回复内容不能超过 20000 个字符")
    private String answer;

    /** 答疑来源 */
    @Size(max = 50, message = "答疑来源不能超过 50 个字符")
    private String consultSource;

    /** 引用资源id */
    private Integer refId;

    /** 追问轮次 */
    private Integer round;
}
