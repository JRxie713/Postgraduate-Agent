package com.demo.scaffoldbackend.mock.dto;

import com.demo.scaffoldbackend.mock.vo.MockOptionVO;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 教师组卷时的单题入参
 */
@Data
public class MockPaperQuestionDTO {

    /** 题目ID：仅用于前端回显，保存时按题号重建 */
    private Integer id;

    /** 题号（从 1 开始） */
    @NotNull(message = "题号不能为空")
    @Min(value = 1, message = "题号必须从 1 开始")
    private Integer questionNo;

    /** 题型：SINGLE / MULTIPLE / JUDGE / SUBJECTIVE */
    @NotBlank(message = "题型不能为空")
    private String qType;

    /** 题干 */
    @NotBlank(message = "题干不能为空")
    @Size(max = 5000, message = "题干不能超过 5000 个字符")
    private String questionText;

    /** 选项 */
    @Valid
    @Size(max = 10, message = "选项不能超过 10 个")
    private List<MockOptionVO> options;

    /** 参考答案 */
    @Size(max = 2000, message = "参考答案不能超过 2000 个字符")
    private String referenceAnswer;

    /** 主观题评分关键词，英文逗号分隔 */
    @Size(max = 500, message = "评分关键词不能超过 500 个字符")
    private String keywords;

    /** 本题分值 */
    @NotNull(message = "题目分值不能为空")
    @DecimalMin(value = "0", message = "题目分值不能为负数")
    private Double score;

    /** 解析 */
    @Size(max = 5000, message = "解析不能超过 5000 个字符")
    private String analysis;
}
