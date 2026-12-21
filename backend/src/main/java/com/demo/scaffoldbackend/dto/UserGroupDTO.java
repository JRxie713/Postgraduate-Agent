package com.demo.scaffoldbackend.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 给用户分配权限组
 */
@Data
public class UserGroupDTO {

    @NotNull(message = "权限组列表不能为空")
    @Size(max = 100, message = "权限组数量不能超过 100 个")
    private List<Integer> groupIds;
}
