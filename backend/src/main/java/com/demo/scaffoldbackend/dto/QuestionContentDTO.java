package com.demo.scaffoldbackend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 题目内容新增/更新请求体
 */
@Data
public class QuestionContentDTO {

    /** 题干 */
    @NotBlank(message = "题干不能为空")
    @Size(max = 5000, message = "题干不能超过 5000 个字符")
    private String questionText;

    /** 选项信息 */
    @Size(max = 10000, message = "选项信息过长")
    private String optionInfo;

    /** 参考答案 */
    @NotBlank(message = "参考答案不能为空")
    @Size(max = 2000, message = "参考答案不能超过 2000 个字符")
    private String refAnswer;

    /** 解析思路 */
    @Size(max = 5000, message = "解析不能超过 5000 个字符")
    private String analysis;
}
