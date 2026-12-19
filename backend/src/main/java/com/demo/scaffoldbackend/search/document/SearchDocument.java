package com.demo.scaffoldbackend.search.document;

import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.elasticsearch.annotations.Document;
import org.springframework.data.elasticsearch.annotations.Field;
import org.springframework.data.elasticsearch.annotations.FieldType;

/**
 * 统一搜索文档：所有可搜索业务数据归一到 kaoyan_search 索引，用 docType 区分来源。
 * <p>
 * createIndex = false：索引由 {@code SearchIndexInitializer} 手动创建，以便注入 IK 分词器与自定义 mapping。
 */
@Data
@Document(indexName = "kaoyan_search", createIndex = false)
public class SearchDocument {

    /** 文档唯一 id = docType + ":" + bizId，避免不同表主键冲突覆盖 */
    @Id
    private String id;

    /** 文档类型：question / school_major / policy / interview */
    @Field(type = FieldType.Keyword)
    private String docType;

    /** 业务表主键 */
    @Field(type = FieldType.Keyword)
    private String bizId;

    /** 标题（题干 / 院校+专业 / 政策标题 / 面试题） */
    @Field(type = FieldType.Text, analyzer = "ik_max_word", searchAnalyzer = "ik_smart")
    private String title;

    /** 正文（拼接所有可搜索文本，统一检索入口） */
    @Field(type = FieldType.Text, analyzer = "ik_max_word", searchAnalyzer = "ik_smart")
    private String content;

    /** 标题拼音（全拼小写、空格分词），用于错别字 / 同音词容错检索 */
    @Field(type = FieldType.Text, analyzer = "standard", searchAnalyzer = "standard")
    private String titlePinyin;

    /** 正文拼音（全拼小写、空格分词），用于错别字 / 同音词容错检索 */
    @Field(type = FieldType.Text, analyzer = "standard", searchAnalyzer = "standard")
    private String contentPinyin;

    // ===== 题目（question_content）专属字段 =====
    @Field(type = FieldType.Text, analyzer = "ik_max_word", searchAnalyzer = "ik_smart")
    private String optionInfo;

    @Field(type = FieldType.Text, analyzer = "ik_max_word", searchAnalyzer = "ik_smart")
    private String refAnswer;

    @Field(type = FieldType.Text, analyzer = "ik_max_word", searchAnalyzer = "ik_smart")
    private String analysis;

    // ===== 院校专业（school_major）专属字段 =====
    @Field(type = FieldType.Keyword)
    private String school;

    @Field(type = FieldType.Keyword)
    private String major;

    @Field(type = FieldType.Integer)
    private Integer enrollNum;

    @Field(type = FieldType.Double)
    private Double ratio;

    @Field(type = FieldType.Double)
    private Double scoreLine;

    @Field(type = FieldType.Text, analyzer = "ik_max_word", searchAnalyzer = "ik_smart")
    private String examSubjects;

    @Field(type = FieldType.Text, analyzer = "ik_max_word", searchAnalyzer = "ik_smart")
    private String refBooks;

    // ===== 政策（policy_notice）专属字段 =====
    @Field(type = FieldType.Keyword)
    private String noticeType;

    @Field(type = FieldType.Keyword)
    private String noticeSource;

    @Field(type = FieldType.Keyword)
    private String effectTime;

    @Field(type = FieldType.Text, analyzer = "ik_max_word", searchAnalyzer = "ik_smart")
    private String subTags;

    // ===== 面试题（interview_question_bank）专属字段 =====
    @Field(type = FieldType.Keyword)
    private String category;

    @Field(type = FieldType.Keyword)
    private String difficulty;

    @Field(type = FieldType.Text, analyzer = "ik_max_word", searchAnalyzer = "ik_smart")
    private String keyPoints;

    @Field(type = FieldType.Text, analyzer = "ik_max_word", searchAnalyzer = "ik_smart")
    private String reference;

    @Field(type = FieldType.Integer)
    private Integer isPressure;

    @Field(type = FieldType.Integer)
    private Integer isFollowup;

    @Field(type = FieldType.Integer)
    private Integer enabled;

    // ===== 公共时间（存字符串，避免时区/格式序列化问题） =====
    @Field(type = FieldType.Keyword)
    private String createTime;

    @Field(type = FieldType.Keyword)
    private String updateTime;

    /**
     * 语义向量：embedding 模型输出，dims 由 search.embedding.dims 控制（默认 1536）。
     * 为空（未算出 / 未开启）的文档向量相似度按 0 处理，仍可被关键词检索与混合排序命中。
     */
    @Field(type = FieldType.Dense_Vector, dims = 1536)
    private float[] vector;
}
