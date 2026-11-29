package com.demo.scaffoldbackend.mock.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 模考题目快照：开考后题目内容固化，保证历史报告可追溯。
 */
@Data
@TableName("mock_question_snapshot")
public class MockQuestionSnapshot {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Integer id;

    /** 试卷ID */
    private Integer paperId;

    /** 题号（从 1 开始） */
    private Integer questionNo;

    /** 题型：SINGLE / MULTIPLE / JUDGE / SUBJECTIVE */
    private String qType;

    /** 题干 */
    private String questionText;

    /** 选项 JSON 数组 */
    private String optionsJson;

    /** 参考答案 */
    private String referenceAnswer;

    /** 主观题评分关键词，英文逗号分隔 */
    private String keywords;

    /** 本题分值 */
    private Double score;

    /** 解析 */
    private String analysis;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 更新时间 */
    private LocalDateTime updateTime;
}
