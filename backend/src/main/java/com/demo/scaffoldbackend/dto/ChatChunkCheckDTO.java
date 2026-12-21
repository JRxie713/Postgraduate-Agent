package com.demo.scaffoldbackend.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 聊天附件分片上传：上传前检查的请求参数
 */
@Data
public class ChatChunkCheckDTO {

    /** 目标会话 */
    @NotNull(message = "会话ID不能为空")
    private Long sessionId;

    /** 文件唯一标识，由前端按「文件名+大小+修改时间」生成；同一文件刷新页面后仍是同一个值，续传才有效 */
    @NotBlank(message = "文件标识不能为空")
    @Size(max = 80, message = "文件标识过长")
    private String fileId;

    /** 原始文件名 */
    @Size(max = 255, message = "文件名不能超过 255 个字符")
    private String fileName;

    /** 这个文件一共切成多少片 */
    @NotNull(message = "分片总数不能为空")
    @Min(value = 1, message = "分片总数至少为 1")
    private Integer totalChunks;

    /** 整文件 SHA-256，用于秒传去重与合并后的完整性校验 */
    private String fileSha256;

    /** 文件总字节数，秒传命中时与已有记录交叉校验 */
    private Long fileSize;

    /** 原始 MIME 类型 */
    private String contentType;
}
