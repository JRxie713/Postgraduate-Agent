package com.demo.scaffoldbackend.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 复试训练记录新增/更新请求体
 */
@Data
public class InterviewRecordDTO {

    /** 用户ID */
    @NotNull(message = "用户ID不能为空")
    private Integer userId;

    /** 复试专业 */
    @NotBlank(message = "复试专业不能为空")
    @Size(max = 100, message = "复试专业不能超过 100 个字符")
    private String major;

    /** 面试问题 */
    @NotBlank(message = "面试问题不能为空")
    @Size(max = 2000, message = "面试问题不能超过 2000 个字符")
    private String question;

    /** 音频地址 */
    @Size(max = 500, message = "音频地址不能超过 500 个字符")
    private String answerAudio;

    /** 面试得分 */
    @DecimalMin(value = "0", message = "面试得分不能为负数")
    private Double score;

    /** 压力测试评价 */
    @Size(max = 2000, message = "压力测试评价不能超过 2000 个字符")
    private String pressureTest;
}
