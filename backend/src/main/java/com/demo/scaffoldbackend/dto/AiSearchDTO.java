package com.demo.scaffoldbackend.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 全局语义检索请求体
 */
@Data
public class AiSearchDTO {

    /** 用户ID */
    private Integer userId;

    /** 检索关键词 */
    @NotBlank(message = "检索关键词不能为空")
    @Size(max = 100, message = "检索关键词不能超过 100 个字符")
    private String keyword;

    /** 检索范围 */
    @Size(max = 20, message = "检索范围不能超过 20 个")
    private List<String> scopes;

    /** 考试科目 */
    @Size(max = 50, message = "考试科目不能超过 50 个字符")
    private String examSubject;

    /** 页码 */
    @Min(value = 1, message = "页码必须从 1 开始")
    private Integer page;

    /** 每页大小 */
    @Min(value = 1, message = "每页大小至少为 1")
    @Max(value = 100, message = "每页大小不能超过 100")
    private Integer size;
}
