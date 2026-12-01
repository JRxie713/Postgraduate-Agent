package com.demo.scaffoldbackend.mock.vo;

import lombok.Data;

/**
 * 主观题图片上传 / OCR 结果
 */
@Data
public class MockSubjectiveUploadVO {

    /** 题目ID */
    private Integer questionId;

    /** 最终保存的作答文本 */
    private String answerText;

    /** OCR 提取文本（未启用 OCR 时为空） */
    private String ocrText;

    /** 图片访问路径 */
    private String imageUrl;

    /** 是否真正执行了 OCR */
    private Boolean ocrApplied;
}
