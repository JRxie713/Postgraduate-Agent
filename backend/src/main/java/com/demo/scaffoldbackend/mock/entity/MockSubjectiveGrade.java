package com.demo.scaffoldbackend.mock.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 主观题评分结果：文本 / 图片 OCR 文本、AI 或规则评分、评语与改进建议。
 */
@Data
@TableName("mock_subjective_grade")
public class MockSubjectiveGrade {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Integer id;

    /** 模考记录ID */
    private Integer examId;

    /** 题目快照ID */
    private Integer questionId;

    /** 用户ID */
    private Integer userId;

    /** 学生作答文本（含 OCR 结果） */
    private String answerText;

    /** 上传图片地址 */
    private String imageUrl;

    /** 图片 OCR 提取文本 */
    private String ocrText;

    /** 本题得分 */
    private Double score;

    /** 本题满分 */
    private Double maxScore;

    /** AI / 规则评语 */
    private String aiComment;

    /** 改进建议 */
    private String improvement;

    /** 评分来源：AI / RULE */
    private String gradeSource;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 更新时间 */
    private LocalDateTime updateTime;
}
