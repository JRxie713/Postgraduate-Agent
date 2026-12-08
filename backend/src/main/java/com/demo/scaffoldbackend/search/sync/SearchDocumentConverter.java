package com.demo.scaffoldbackend.search.sync;

import com.demo.scaffoldbackend.search.document.SearchDocument;
import com.demo.scaffoldbackend.search.service.PinyinService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 数据库行 → ES 文档转换器。
 * <p>
 * 全量同步（JdbcTemplate 查 List&lt;Map&gt;）与 Canal 增量（binlog 列）都走这里，
 * 保证两种来源的字段映射完全一致。row 的键为下划线列名。
 * <p>
 * 本转换器负责业务字段 + 拼音字段；语义向量由 {@code EmbeddingService.fillVectors}
 * 在同步链路中批量计算（避免单条调用拖慢全量同步）。
 */
@Component
public class SearchDocumentConverter {

    private static final Logger log = LoggerFactory.getLogger(SearchDocumentConverter.class);

    private final PinyinService pinyinService;

    public SearchDocumentConverter(PinyinService pinyinService) {
        this.pinyinService = pinyinService;
    }

    /** 表名 → 文档类型 */
    public static String docTypeOf(String table) {
        return switch (table) {
            case "question_content" -> "question";
            case "school_major" -> "school_major";
            case "policy_notice" -> "policy";
            case "interview_question_bank" -> "interview";
            default -> null;
        };
    }

    /** 是否为需要同步的搜索表 */
    public static boolean isSearchTable(String table) {
        return docTypeOf(table) != null;
    }

    public SearchDocument fromRow(String table, Map<String, Object> row) {
        if (row == null) {
            return null;
        }
        String docType = docTypeOf(table);
        if (docType == null) {
            return null;
        }
        String bizId = str(row.get("id"));
        if (bizId == null || bizId.isEmpty()) {
            return null;
        }
        SearchDocument doc = new SearchDocument();
        doc.setId(docType + ":" + bizId);
        doc.setDocType(docType);
        doc.setBizId(bizId);
        doc.setCreateTime(str(row.get("create_time")));
        doc.setUpdateTime(str(row.get("update_time")));

        switch (docType) {
            case "question" -> fillQuestion(doc, row);
            case "school_major" -> fillSchool(doc, row);
            case "policy" -> fillPolicy(doc, row);
            case "interview" -> fillInterview(doc, row);
            default -> { /* 已过滤 */ }
        }
        enrichPinyin(doc);
        return doc;
    }

    /** 回填 title/content 的拼音字段，失败不影响主流程。 */
    private void enrichPinyin(SearchDocument doc) {
        try {
            doc.setTitlePinyin(pinyinService.toPinyin(doc.getTitle()));
            doc.setContentPinyin(pinyinService.toPinyin(doc.getContent()));
        } catch (Exception e) {
            log.warn("[SEARCH] 文档 {} 拼音转换失败：{}", doc.getId(), e.getMessage());
        }
    }

    private void fillQuestion(SearchDocument doc, Map<String, Object> row) {
        String q = str(row.get("question_text"));
        String opt = str(row.get("option_info"));
        String ans = str(row.get("ref_answer"));
        String ana = str(row.get("analysis"));
        doc.setTitle(q);
        doc.setOptionInfo(opt);
        doc.setRefAnswer(ans);
        doc.setAnalysis(ana);
        doc.setContent(join(q, opt, ans, ana));
    }

    private void fillSchool(SearchDocument doc, Map<String, Object> row) {
        String school = str(row.get("school"));
        String major = str(row.get("major"));
        String subjects = str(row.get("exam_subjects"));
        String books = str(row.get("ref_books"));
        doc.setSchool(school);
        doc.setMajor(major);
        doc.setEnrollNum(toInt(row.get("enroll_num")));
        doc.setRatio(toDouble(row.get("ratio")));
        doc.setScoreLine(toDouble(row.get("score_line")));
        doc.setExamSubjects(subjects);
        doc.setRefBooks(books);
        doc.setTitle(join(school, " - ", major));
        doc.setContent(join(school, major, subjects, books));
    }

    private void fillPolicy(SearchDocument doc, Map<String, Object> row) {
        String title = str(row.get("title"));
        String type = str(row.get("notice_type"));
        String source = str(row.get("notice_source"));
        String tags = str(row.get("sub_tags"));
        doc.setTitle(title);
        doc.setNoticeType(type);
        doc.setNoticeSource(source);
        doc.setEffectTime(str(row.get("effect_time")));
        doc.setSubTags(tags);
        doc.setContent(join(title, type, source, tags));
    }

    private void fillInterview(SearchDocument doc, Map<String, Object> row) {
        String q = str(row.get("question"));
        String major = str(row.get("major"));
        String kp = str(row.get("key_points"));
        String ref = str(row.get("reference"));
        doc.setMajor(major);
        doc.setCategory(str(row.get("category")));
        doc.setDifficulty(str(row.get("difficulty")));
        doc.setKeyPoints(kp);
        doc.setReference(ref);
        doc.setIsPressure(toInt(row.get("is_pressure")));
        doc.setIsFollowup(toInt(row.get("is_followup")));
        doc.setEnabled(toInt(row.get("enabled")));
        doc.setTitle(q);
        doc.setContent(join(q, major, kp, ref));
    }

    private static String str(Object o) {
        if (o == null) {
            return null;
        }
        String s = o.toString();
        return s.isEmpty() ? null : s;
    }

    private static Integer toInt(Object o) {
        if (o == null) {
            return null;
        }
        try {
            return Integer.valueOf(o.toString().trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Double toDouble(Object o) {
        if (o == null) {
            return null;
        }
        try {
            return Double.valueOf(o.toString().trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String join(Object... parts) {
        StringBuilder sb = new StringBuilder();
        for (Object p : parts) {
            if (p == null) {
                continue;
            }
            String s = p.toString();
            if (s.isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(s);
        }
        return sb.length() == 0 ? null : sb.toString();
    }
}
