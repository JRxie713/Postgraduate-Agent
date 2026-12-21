package com.demo.scaffoldbackend.mock.vo;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 选择题选项
 */
@Data
public class MockOptionVO {

    /** 选项标识，如 A / T */
    @NotBlank(message = "选项标识不能为空")
    @Size(max = 10, message = "选项标识过长")
    private String key;

    /** 选项内容 */
    @NotBlank(message = "选项内容不能为空")
    @Size(max = 1000, message = "选项内容不能超过 1000 个字符")
    private String text;
}
