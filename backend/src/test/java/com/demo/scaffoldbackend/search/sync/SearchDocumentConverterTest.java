package com.demo.scaffoldbackend.search.sync;

import com.demo.scaffoldbackend.search.document.SearchDocument;
import com.demo.scaffoldbackend.search.service.PinyinService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

/**
 * 人工单测：SearchDocumentConverter（MySQL 行 → ES 文档）。
 * <p>
 * 纯内存测试，不启动 Spring 容器、不连 MySQL / ES：
 * PinyinService 是纯函数，直接用真实对象；只有验证「异常降级」时才 mock 出异常。
 * <p>
 * 用例设计遵循四条路径：正常映射、边界（null / 空串 / 缺主键）、异常（脏数字 / 转换抛错）、副作用（拼音字段回填）。
 */
@DisplayName("SearchDocumentConverter（行 → ES 文档）")
class SearchDocumentConverterTest {

    private PinyinService pinyinService;
    private SearchDocumentConverter converter;

    @BeforeEach
    void setUp() {
        pinyinService = new PinyinService();
        converter = new SearchDocumentConverter(pinyinService);
    }

    /** 构造一行 MySQL 数据（键为下划线列名）。 */
    private static Map<String, Object> row(Object... kv) {
        Map<String, Object> map = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            map.put((String) kv[i], kv[i + 1]);
        }
        return map;
    }

    // ===== 1. 表名 → 文档类型 =====

    @Test
    @DisplayName("四张搜索表分别映射为 question / school_major / policy / interview")
    void docTypeOfMapsFourSearchTables() {
        assertThat(SearchDocumentConverter.docTypeOf("question_content")).isEqualTo("question");
        assertThat(SearchDocumentConverter.docTypeOf("school_major")).isEqualTo("school_major");
        assertThat(SearchDocumentConverter.docTypeOf("policy_notice")).isEqualTo("policy");
        assertThat(SearchDocumentConverter.docTypeOf("interview_question_bank")).isEqualTo("interview");
    }

    @Test
    @DisplayName("非搜索表返回 null，不会被写进索引")
    void docTypeOfReturnsNullForUnknownTable() {
        assertThat(SearchDocumentConverter.docTypeOf("t_order")).isNull();
        assertThat(SearchDocumentConverter.docTypeOf("chat_message")).isNull();
    }

    @Test
    @DisplayName("isSearchTable 只对四张搜索表返回 true")
    void isSearchTableOnlyAcceptsSearchTables() {
        assertThat(SearchDocumentConverter.isSearchTable("question_content")).isTrue();
        assertThat(SearchDocumentConverter.isSearchTable("interview_question_bank")).isTrue();
        assertThat(SearchDocumentConverter.isSearchTable("user")).isFalse();
    }

    // ===== 2. 四类业务表字段映射 =====

    @Test
    @DisplayName("题目行：id 加类型前缀，正文按题干/选项/答案/解析拼接")
    void convertsQuestionRow() {
        SearchDocument doc = converter.fromRow("question_content", row(
                "id", 37,
                "question_text", "计算机组成原理是什么",
                "option_info", "A. 硬件 B. 软件",
                "ref_answer", "A",
                "analysis", "解析文本",
                "create_time", "2026-01-01 10:00:00",
                "update_time", "2026-01-02 10:00:00"));

        assertThat(doc).isNotNull();
        assertThat(doc.getId()).isEqualTo("question:37");
        assertThat(doc.getDocType()).isEqualTo("question");
        assertThat(doc.getBizId()).isEqualTo("37");
        assertThat(doc.getTitle()).isEqualTo("计算机组成原理是什么");
        assertThat(doc.getContent())
                .isEqualTo("计算机组成原理是什么 A. 硬件 B. 软件 A 解析文本");
        assertThat(doc.getOptionInfo()).isEqualTo("A. 硬件 B. 软件");
        assertThat(doc.getRefAnswer()).isEqualTo("A");
        assertThat(doc.getAnalysis()).isEqualTo("解析文本");
        assertThat(doc.getCreateTime()).isEqualTo("2026-01-01 10:00:00");
    }

    @Test
    @DisplayName("院校专业行：标题为「院校 - 专业」，招生人数与分数线按数值解析")
    void convertsSchoolMajorRow() {
        SearchDocument doc = converter.fromRow("school_major", row(
                "id", 8,
                "school", "清华大学",
                "major", "计算机科学与技术",
                "enroll_num", "12",
                "ratio", "1.5",
                "score_line", 380.5,
                "exam_subjects", "408 计算机学科专业基础",
                "ref_books", "《数据结构》"));

        assertThat(doc.getId()).isEqualTo("school_major:8");
        assertThat(doc.getTitle()).isEqualTo("清华大学 - 计算机科学与技术");
        assertThat(doc.getEnrollNum()).isEqualTo(12);
        assertThat(doc.getRatio()).isEqualTo(1.5);
        assertThat(doc.getScoreLine()).isEqualTo(380.5);
        assertThat(doc.getContent())
                .isEqualTo("清华大学 计算机科学与技术 408 计算机学科专业基础 《数据结构》");
    }

    @Test
    @DisplayName("政策行：标题取政策标题，正文拼接类型/来源/标签")
    void convertsPolicyRow() {
        SearchDocument doc = converter.fromRow("policy_notice", row(
                "id", 5,
                "title", "2026 年硕士研究生招生公告",
                "notice_type", "招生",
                "notice_source", "教育部",
                "effect_time", "2025-09-01",
                "sub_tags", "统考 报名"));

        assertThat(doc.getId()).isEqualTo("policy:5");
        assertThat(doc.getTitle()).isEqualTo("2026 年硕士研究生招生公告");
        assertThat(doc.getNoticeType()).isEqualTo("招生");
        assertThat(doc.getNoticeSource()).isEqualTo("教育部");
        assertThat(doc.getEffectTime()).isEqualTo("2025-09-01");
        assertThat(doc.getContent()).isEqualTo("2026 年硕士研究生招生公告 招生 教育部 统考 报名");
    }

    @Test
    @DisplayName("面试题行：标记位按整数解析，正文拼接题干/专业/要点/参考答案")
    void convertsInterviewRow() {
        SearchDocument doc = converter.fromRow("interview_question_bank", row(
                "id", 37,
                "question", "谈谈你对 JVM 内存模型的理解",
                "major", "计算机",
                "key_points", "堆 栈 方法区",
                "reference", "参考答案文本",
                "category", "专业面",
                "difficulty", "中等",
                "is_pressure", "1",
                "is_followup", 0,
                "enabled", "1"));

        assertThat(doc.getId()).isEqualTo("interview:37");
        assertThat(doc.getCategory()).isEqualTo("专业面");
        assertThat(doc.getDifficulty()).isEqualTo("中等");
        assertThat(doc.getIsPressure()).isEqualTo(1);
        assertThat(doc.getIsFollowup()).isZero();
        assertThat(doc.getEnabled()).isEqualTo(1);
        assertThat(doc.getContent())
                .isEqualTo("谈谈你对 JVM 内存模型的理解 计算机 堆 栈 方法区 参考答案文本");
    }

    // ===== 3. 边界：null / 非搜索表 / 缺主键 =====

    @Test
    @DisplayName("整行为 null 时返回 null，不抛空指针")
    void returnsNullWhenRowIsNull() {
        assertThat(converter.fromRow("question_content", null)).isNull();
    }

    @Test
    @DisplayName("非搜索表即使有数据也返回 null")
    void returnsNullForNonSearchTable() {
        assertThat(converter.fromRow("chat_message", row("id", 1, "content", "你好"))).isNull();
    }

    @Test
    @DisplayName("缺少主键或主键为空串时丢弃该行")
    void returnsNullWhenBizIdMissing() {
        assertThat(converter.fromRow("question_content", row("question_text", "没有 id"))).isNull();
        assertThat(converter.fromRow("question_content", row("id", "", "question_text", "空 id"))).isNull();
    }

    @Test
    @DisplayName("空串字段归一为 null，拼接时被跳过，不产生多余空格")
    void blankColumnsBecomeNullAndAreSkipped() {
        SearchDocument doc = converter.fromRow("question_content", row(
                "id", 1,
                "question_text", "只有题干",
                "option_info", "",
                "ref_answer", "",
                "analysis", ""));

        assertThat(doc.getOptionInfo()).isNull();
        assertThat(doc.getRefAnswer()).isNull();
        assertThat(doc.getAnalysis()).isNull();
        assertThat(doc.getContent()).isEqualTo("只有题干");
    }

    @Test
    @DisplayName("脏数字（含非数字字符/空串）解析失败置 null，不中断同步")
    void dirtyNumbersBecomeNullInsteadOfThrowing() {
        SearchDocument doc = converter.fromRow("school_major", row(
                "id", 9,
                "school", "北京大学",
                "major", "软件工程",
                "enroll_num", "12人",
                "ratio", "N/A",
                "score_line", ""));

        assertThat(doc.getEnrollNum()).isNull();
        assertThat(doc.getRatio()).isNull();
        assertThat(doc.getScoreLine()).isNull();
        assertThat(doc.getTitle()).isEqualTo("北京大学 - 软件工程");
    }

    @Test
    @DisplayName("可选字段整体缺失时全部为 null，只保留必填的标题")
    void missingOptionalColumnsStayNull() {
        SearchDocument doc = converter.fromRow("school_major", row(
                "id", 10,
                "school", "复旦大学",
                "major", "数学"));

        assertThat(doc.getEnrollNum()).isNull();
        assertThat(doc.getRatio()).isNull();
        assertThat(doc.getScoreLine()).isNull();
        assertThat(doc.getExamSubjects()).isNull();
        assertThat(doc.getRefBooks()).isNull();
        assertThat(doc.getTitle()).isEqualTo("复旦大学 - 数学");
        assertThat(doc.getContent()).isEqualTo("复旦大学 数学");
    }

    // ===== 4. 副作用：拼音字段回填（错别字容错的前提） =====
    @Test
    @DisplayName("转换后回填标题/正文拼音，供错别字同音检索使用")
    void fillsPinyinFields() {
        SearchDocument doc = converter.fromRow("question_content", row(
                "id", 2,
                "question_text", "计算机",
                "ref_answer", "A"));

        assertThat(doc.getTitlePinyin()).isEqualTo("ji suan ji");
        assertThat(doc.getContentPinyin()).isEqualTo("ji suan ji a");
    }

    @Test
    @DisplayName("拼音转换抛异常时降级：文档照常生成，拼音字段为空")
    void pinyinFailureDoesNotBreakConversion() {
        PinyinService broken = mock(PinyinService.class);
        doThrow(new IllegalStateException("pinyin boom")).when(broken).toPinyin(any());
        SearchDocumentConverter tolerant = new SearchDocumentConverter(broken);

        SearchDocument doc = tolerant.fromRow("question_content", row(
                "id", 3,
                "question_text", "数据结构",
                "ref_answer", "B"));

        assertThat(doc).isNotNull();
        assertThat(doc.getId()).isEqualTo("question:3");
        assertThat(doc.getTitle()).isEqualTo("数据结构");
        assertThat(doc.getTitlePinyin()).isNull();
        assertThat(doc.getContentPinyin()).isNull();
    }
}
