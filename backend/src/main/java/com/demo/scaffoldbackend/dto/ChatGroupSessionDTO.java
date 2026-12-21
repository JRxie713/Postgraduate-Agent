package com.demo.scaffoldbackend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 创建群聊/自习室
 */
@Data
public class ChatGroupSessionDTO {

    @NotBlank(message = "群聊名称不能为空")
    @Size(max = 30, message = "群聊名称不能超过 30 个字符")
    private String name;

    /** 初始成员（不含创建者） */
    @Size(max = 100, message = "初始成员不能超过 100 人")
    private List<Integer> memberIds;
}
