package com.demo.scaffoldbackend.mock.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

/**
 * 开始模考入参
 */
@Data
public class MockStartDTO {

    /** 试卷ID */
    @NotNull(message = "试卷ID不能为空")
    @Positive(message = "试卷ID必须为正数")
    private Integer paperId;
}
