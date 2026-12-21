package com.demo.scaffoldbackend.mock.dto;

import com.demo.scaffoldbackend.mock.vo.MockOptionVO;
import lombok.Data;

import java.util.List;

/**
 * 教师组卷时的单题入参
 */
@Data
public class MockPaperQuestionDTO {

    /** 题目ID：仅用于前端回显，保存时按题号重建 */
    private Integer id;

    /** 题号（从 1 开始） */
    private Integer questionNo;

    /** 题型：SINGLE / MULTIPLE / JUDGE / SUBJECTIVE */
    private String qType;

    /** 题干 */
    private String questionText;

    /** 选项 */
    private List<MockOptionVO> options;

    /** 参考答案 */
    private String referenceAnswer;

    /** 主观题评分关键词，英文逗号分隔 */
    private String keywords;

    /** 本题分值 */
    private Double score;

    /** 解析 */
    private String analysis;
}
