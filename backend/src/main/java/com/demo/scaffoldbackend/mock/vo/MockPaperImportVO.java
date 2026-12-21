package com.demo.scaffoldbackend.mock.vo;

import lombok.Data;

import java.util.List;

/**
 * 试卷文件导入结果：上传 Word/PDF 后返回的试卷草稿
 *
 * <p>只作为编辑器的预填数据，不会直接入库，教师校对后再保存。</p>
 */
@Data
public class MockPaperImportVO {

    /** 试卷名称 */
    private String paperName;

    /** 考试科目 */
    private String examSubject;

    /** 考试时长（分钟） */
    private Integer durationMinutes;

    /** 试卷说明 */
    private String description;

    /** 识别来源：AI（大模型） / RULE（本地规则） */
    private String source;

    /** 识别提示：需要人工补充的题目 */
    private List<String> warnings;

    /** 题目草稿 */
    private List<MockQuestionAdminVO> questions;
}
