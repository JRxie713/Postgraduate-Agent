package com.demo.scaffoldbackend.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 模考后能力诊断请求体
 */
@Data
public class ScoreDiagnoseDTO {

    /** 模考ID */
    @NotNull(message = "模考ID不能为空")
    private Integer mockExamId;

    /** 用户ID */
    @NotNull(message = "用户ID不能为空")
    private Integer userId;

    /** 是否回写备考画像 */
    private Boolean updateProfile;
}
