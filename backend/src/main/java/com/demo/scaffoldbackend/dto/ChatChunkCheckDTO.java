package com.demo.scaffoldbackend.dto;

import lombok.Data;

/**
 * 聊天附件分片上传：上传前检查的请求参数
 */
@Data
public class ChatChunkCheckDTO {

    /** 目标会话 */
    private Long sessionId;

    /** 文件唯一标识，由前端按「文件名+大小+修改时间」生成；同一文件刷新页面后仍是同一个值，续传才有效 */
    private String fileId;

    /** 原始文件名 */
    private String fileName;

    /** 这个文件一共切成多少片 */
    private Integer totalChunks;

    /** 整文件 SHA-256，用于秒传去重与合并后的完整性校验 */
    private String fileSha256;

    /** 文件总字节数，秒传命中时与已有记录交叉校验 */
    private Long fileSize;

    /** 原始 MIME 类型 */
    private String contentType;
}
