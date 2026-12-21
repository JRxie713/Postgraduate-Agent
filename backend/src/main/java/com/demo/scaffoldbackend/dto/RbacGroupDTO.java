package com.demo.scaffoldbackend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 权限组新增/更新请求体：名称、说明、状态以及勾选的权限点
 */
@Data
public class RbacGroupDTO {

    @NotBlank(message = "权限组名称不能为空")
    @Size(max = 50, message = "权限组名称不能超过 50 个字符")
    private String name;

    @Size(max = 200, message = "说明不能超过 200 个字符")
    private String description;

    /** NORMAL / DISABLED，不传默认 NORMAL */
    @Pattern(regexp = "^$|^(NORMAL|DISABLED)$", message = "状态只能是 NORMAL 或 DISABLED")
    private String status;

    /** 权限点列表，元素形如 user:view */
    @Size(max = 500, message = "权限点数量不能超过 500 个")
    private List<String> privileges;
}
