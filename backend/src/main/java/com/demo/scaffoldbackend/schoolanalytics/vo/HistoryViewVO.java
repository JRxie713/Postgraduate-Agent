package com.demo.scaffoldbackend.schoolanalytics.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 历史浏览记录一行：同一院校按最近一次浏览时间去重。
 */
@Data
public class HistoryViewVO {

    /** 院校名称 */
    private String schoolName;

    /** 最近一次浏览时间 */
    private LocalDateTime lastViewTime;

    /** 累计浏览次数 */
    private Long views;
}
