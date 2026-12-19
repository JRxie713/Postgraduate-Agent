package com.demo.scaffoldbackend.search.config;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.io.StringReader;

/**
 * 搜索索引初始化：启动时确保 kaoyan_search 索引存在，并写入正确 mapping。
 * <p>
 * 策略：
 * 1. 索引已存在则跳过（绝不删除重建，避免破坏已同步数据）；
 * 2. 优先使用 IK 中文分词器创建 mapping；
 * 3. 若 IK 插件未安装导致创建失败，自动降级为 standard 分词器重建，保证功能可用。
 */
@Component
@Order(0)
public class SearchIndexInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SearchIndexInitializer.class);

    private final ElasticsearchClient esClient;

    @Value("${search.index-name:kaoyan_search}")
    private String indexName;

    /** 语义向量维度，须与所选 embedding 模型一致（默认 1536，对应 text-embedding-3-small） */
    @Value("${search.embedding.dims:1536}")
    private int embeddingDims;

    public SearchIndexInitializer(ElasticsearchClient esClient) {
        this.esClient = esClient;
    }

    @Override
    public void run(ApplicationArguments args) {
        ensureIndex();
    }

    /** 确保索引存在（幂等，可被全量同步等流程重复调用）。 */
    public void ensureIndex() {
        try {
            boolean exists = esClient.indices().exists(b -> b.index(indexName)).value();
            if (exists) {
                log.info("[SEARCH] 索引 {} 已存在，跳过创建", indexName);
                return;
            }
            createWithIk();
        } catch (Exception e) {
            log.error("[SEARCH] 索引初始化失败，ES 可能未启动：{}", e.getMessage());
        }
    }

    private void createWithIk() {
        try {
            doCreate(buildSettings(), buildMapping("ik_max_word", "ik_smart"));
            log.info("[SEARCH] 索引 {} 创建成功（IK 分词器）", indexName);
        } catch (Exception e) {
            log.warn("[SEARCH] 使用 IK 创建索引失败，降级为 standard 分词器：{}", e.getMessage());
            // 清理可能创建了一半的索引
            deleteQuietly();
            try {
                doCreate(buildSettings(), buildMapping("standard", "standard"));
                log.info("[SEARCH] 索引 {} 创建成功（standard 降级分词器，中文检索效果会下降，请安装 IK 插件）", indexName);
            } catch (Exception ex) {
                log.error("[SEARCH] 降级创建索引仍失败：{}", ex.getMessage());
            }
        }
    }

    private void doCreate(String settings, String mapping) throws Exception {
        String body = "{\"settings\":" + settings + ",\"mappings\":" + mapping + "}";
        esClient.indices().create(b -> b.index(indexName).withJson(new StringReader(body)));
    }

    private void deleteQuietly() {
        try {
            esClient.indices().delete(b -> b.index(indexName));
        } catch (Exception ignore) {
            // 索引可能本就不存在
        }
    }

    /** 重建索引（管理端调用）：先删后建，会清空所有搜索数据。 */
    public void recreate() {
        deleteQuietly();
        createWithIk();
    }

    private String buildSettings() {
        // 单节点：1 分片 0 副本，避免 yellow
        return "{\"number_of_shards\":1,\"number_of_replicas\":0}";
    }

    String buildMapping(String analyzer, String searchAnalyzer) {
        // 分词检索字段用 text；精确筛选、排序、聚合字段用 keyword / 数值，二者不能混用
        return "{"
                + "\"properties\":{"
                + "\"docType\":{\"type\":\"keyword\"},"
                + "\"bizId\":{\"type\":\"keyword\"},"
                + "\"title\":{\"type\":\"text\",\"analyzer\":\"" + analyzer + "\",\"search_analyzer\":\"" + searchAnalyzer + "\"},"
                + "\"content\":{\"type\":\"text\",\"analyzer\":\"" + analyzer + "\",\"search_analyzer\":\"" + searchAnalyzer + "\"},"
                + "\"optionInfo\":{\"type\":\"text\",\"analyzer\":\"" + analyzer + "\",\"search_analyzer\":\"" + searchAnalyzer + "\"},"
                + "\"refAnswer\":{\"type\":\"text\",\"analyzer\":\"" + analyzer + "\",\"search_analyzer\":\"" + searchAnalyzer + "\"},"
                + "\"analysis\":{\"type\":\"text\",\"analyzer\":\"" + analyzer + "\",\"search_analyzer\":\"" + searchAnalyzer + "\"},"
                + "\"school\":{\"type\":\"keyword\"},"
                + "\"major\":{\"type\":\"keyword\"},"
                + "\"enrollNum\":{\"type\":\"integer\"},"
                + "\"ratio\":{\"type\":\"double\"},"
                + "\"scoreLine\":{\"type\":\"double\"},"
                + "\"examSubjects\":{\"type\":\"text\",\"analyzer\":\"" + analyzer + "\",\"search_analyzer\":\"" + searchAnalyzer + "\"},"
                + "\"refBooks\":{\"type\":\"text\",\"analyzer\":\"" + analyzer + "\",\"search_analyzer\":\"" + searchAnalyzer + "\"},"
                + "\"noticeType\":{\"type\":\"keyword\"},"
                + "\"noticeSource\":{\"type\":\"keyword\"},"
                + "\"effectTime\":{\"type\":\"keyword\"},"
                + "\"subTags\":{\"type\":\"text\",\"analyzer\":\"" + analyzer + "\",\"search_analyzer\":\"" + searchAnalyzer + "\"},"
                + "\"category\":{\"type\":\"keyword\"},"
                + "\"difficulty\":{\"type\":\"keyword\"},"
                + "\"keyPoints\":{\"type\":\"text\",\"analyzer\":\"" + analyzer + "\",\"search_analyzer\":\"" + searchAnalyzer + "\"},"
                + "\"reference\":{\"type\":\"text\",\"analyzer\":\"" + analyzer + "\",\"search_analyzer\":\"" + searchAnalyzer + "\"},"
                + "\"isPressure\":{\"type\":\"integer\"},"
                + "\"isFollowup\":{\"type\":\"integer\"},"
                + "\"enabled\":{\"type\":\"integer\"},"
                + "\"createTime\":{\"type\":\"keyword\"},"
                + "\"updateTime\":{\"type\":\"keyword\"},"
                // 拼音子字段：standard 分词，供错别字 / 同音词容错检索
                + "\"titlePinyin\":{\"type\":\"text\",\"analyzer\":\"standard\",\"search_analyzer\":\"standard\"},"
                + "\"contentPinyin\":{\"type\":\"text\",\"analyzer\":\"standard\",\"search_analyzer\":\"standard\"},"
                // 语义向量：index=true 才支持 knn 检索，similarity 用 cosine
                + "\"vector\":{\"type\":\"dense_vector\",\"dims\":" + embeddingDims + ",\"index\":true,\"similarity\":\"cosine\"}"
                + "}}";
    }
}
