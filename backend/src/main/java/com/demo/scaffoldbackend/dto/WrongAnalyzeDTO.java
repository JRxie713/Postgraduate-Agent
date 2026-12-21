package com.demo.scaffoldbackend.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 错题归因分析请求体
 */
@Data
public class WrongAnalyzeDTO {

    /** 错题ID */
    @NotNull(message = "错题ID不能为空")
    private Integer wrongQuestionId;

    /** 用户ID */
    @NotNull(message = "用户ID不能为空")
    private Integer userId;

    /** 用户答案 */
    @Size(max = 5000, message = "用户答案不能超过 5000 个字符")
    private String userAnswer;

    /** 自述错因 */
    @Size(max = 2000, message = "自述错因不能超过 2000 个字符")
    private String selfReason;
}
