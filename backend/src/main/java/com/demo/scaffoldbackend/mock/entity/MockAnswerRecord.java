package com.demo.scaffoldbackend.mock.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 用户答题记录（复用基础脚本中的 user_answer_record 表）。
 * 其中 question_id 指向本模块的 mock_question_snapshot.id。
 */
@Data
@TableName("user_answer_record")
public class MockAnswerRecord {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Integer id;

    /** 模考ID */
    private Integer mockExamId;

    /** 用户ID */
    private Integer userId;

    /** 试卷ID */
    private Integer paperId;

    /** 题目ID（mock_question_snapshot.id） */
    private Integer questionId;

    /** 用户答案 */
    private String userAnswer;

    /** 是否正确（客观题） */
    private Boolean isCorrect;

    /** 本题得分 */
    private Double scoreObtain;

    /** 答题时间 */
    private LocalDateTime answerTime;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 更新时间 */
    private LocalDateTime updateTime;
}
