package com.demo.scaffoldbackend.mock.vo;

import lombok.Data;

/**
 * 选择题选项
 */
@Data
public class MockOptionVO {

    /** 选项标识，如 A / T */
    private String key;

    /** 选项内容 */
    private String text;
}
