package com.demo.scaffoldbackend.mock.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 模考记录（复用基础脚本中的 mock_exam 表）。
 */
@Data
@TableName("mock_exam")
public class MockExamRecord {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Integer id;

    /** 用户ID */
    private Integer userId;

    /** 试卷ID */
    private Integer paperId;

    /** 开考时间 */
    private LocalDateTime startTime;

    /** 交卷时间 */
    private LocalDateTime submitTime;

    /** 本次得分 */
    private Double score;

    /** 排名 */
    private Integer examRank;

    /** 估分区间 / 结果摘要 */
    private String estimateRange;

    /** 考试状态：ONGOING / SUBMITTED */
    private String examStatus;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 更新时间 */
    private LocalDateTime updateTime;
}
