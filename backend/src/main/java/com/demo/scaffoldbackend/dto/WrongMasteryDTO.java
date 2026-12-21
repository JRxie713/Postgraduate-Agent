package com.demo.scaffoldbackend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/**
 * 错题掌握状态更新请求体
 */
@Data
public class WrongMasteryDTO {

    /** 掌握程度：MASTERED 已掌握 / UNMASTERED 仍不会 / REVIEWING 复习中 */
    @NotBlank(message = "掌握状态不能为空")
    @Pattern(regexp = "^(MASTERED|UNMASTERED|REVIEWING)$", message = "掌握状态不合法")
    private String masteryLevel;
}
