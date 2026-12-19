package com.demo.scaffoldbackend.mock.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 模考试卷：独立维护，不依赖日常练习题库。
 */
@Data
@TableName("mock_paper")
public class MockPaper {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Integer id;

    /** 试卷名称 */
    private String paperName;

    /** 考试科目 */
    private String examSubject;

    /** 考试时长（分钟） */
    private Integer durationMinutes;

    /** 可选考试时长（秒），设置后优先于分钟 */
    private Integer durationSeconds;

    /** 试卷总分 */
    private Double totalScore;

    /** 试卷说明 */
    private String description;

    /** 状态：ENABLED / DISABLED */
    private String status;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 更新时间 */
    private LocalDateTime updateTime;
}
