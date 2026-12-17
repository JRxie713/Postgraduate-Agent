package com.demo.scaffoldbackend.service;

import com.demo.scaffoldbackend.vo.ChatChunkCheckVO;
import com.demo.scaffoldbackend.vo.ChatFileVO;
import org.springframework.web.multipart.MultipartFile;

/**
 * 聊天附件分片上传 + 后台重组（大文件断点续传）
 */
public interface ChatChunkService {

    /** 上传前检查：返回服务端已收到的分片及各自哈希 */
    ChatChunkCheckVO check(Integer userId, Long sessionId, String fileId, Integer totalChunks);

    /**
     * 保存一个分片并校验内容
     *
     * @param chunkSha256 前端算出的分片 SHA-256，传空表示不校验
     * @return true 校验通过；false 表示内容对不上，坏片已删除，需要前端重传
     */
    boolean saveChunk(Integer userId, Long sessionId, String fileId, Integer chunkIndex,
                      MultipartFile chunk, String chunkSha256);

    /** 按序合并分片，写入附件存储并落库，返回附件元数据 */
    ChatFileVO merge(Integer userId, Long sessionId, String fileId, String fileName,
                     Integer totalChunks, String contentType);
}
