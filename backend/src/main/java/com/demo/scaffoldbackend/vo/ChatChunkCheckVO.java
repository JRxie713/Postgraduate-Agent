package com.demo.scaffoldbackend.vo;

import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 聊天附件分片上传：上传前检查的返回结果
 */
@Data
public class ChatChunkCheckVO {

    private String fileId;

    private Integer totalChunks;

    /** 服务端已经收到的分片序号（从 1 开始、升序），前端跳过这些即实现断点续传 */
    private List<Integer> uploadedChunks;

    /** 每个已收分片的 SHA-256，key 为分片序号；前端比对后可发现服务端上已损坏的分片 */
    private Map<Integer, String> chunkHashes;

    /** true 表示整文件哈希已命中，无需再上传分片 */
    private boolean instant;

    /** 秒传命中后返回当前会话可用的附件记录 */
    private ChatFileVO file;
}
