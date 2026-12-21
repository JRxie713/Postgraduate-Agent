package com.demo.scaffoldbackend.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 群聊添加成员
 */
@Data
public class ChatAddMembersDTO {

    @NotEmpty(message = "请选择要添加的成员")
    @Size(max = 100, message = "单次最多添加 100 人")
    private List<Integer> memberIds;
}
