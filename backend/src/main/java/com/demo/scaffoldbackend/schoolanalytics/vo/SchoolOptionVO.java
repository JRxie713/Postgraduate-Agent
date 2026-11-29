package com.demo.scaffoldbackend.schoolanalytics.vo;

import lombok.Data;

/**
 * 院校下拉选项，供择校表单与对比选择使用
 */
@Data
public class SchoolOptionVO {

    private Integer id;

    private String school;

    private String major;

    private String schoolLevel;

    private String region;

    private Double scoreLine;

    private Double ratio;

    private Integer enrollNum;
}
