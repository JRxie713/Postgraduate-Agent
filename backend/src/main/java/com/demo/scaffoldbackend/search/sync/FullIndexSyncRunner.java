package com.demo.scaffoldbackend.search.sync;

import com.demo.scaffoldbackend.search.config.SearchIndexInitializer;
import com.demo.scaffoldbackend.search.document.SearchDocument;
import com.demo.scaffoldbackend.search.service.EmbeddingService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 启动全量同步：把 MySQL 业务库里的可搜索表全量灌入 ES。
 * <p>
 * - 幂等：按文档 id upsert，重复启动不会产生重复数据；
 * - 不阻断启动：ES 不可用时仅打错误日志，应用仍可正常启动（搜索接口临时不可用）；
 * - 增量变更由 Canal 消费者实时跟进，全量同步只负责初始建索引与补数据。
 */
@Component
@Order(1)
public class FullIndexSyncRunner implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(FullIndexSyncRunner.class);

    private static final String[] SEARCH_TABLES = {
            "question_content", "school_major", "policy_notice", "interview_question_bank"
    };

    private final ElasticsearchOperations esOps;
    private final SearchIndexInitializer indexInitializer;
    private final SearchDocumentConverter converter;
    private final EmbeddingService embeddingService;
    private final JdbcTemplate jdbcTemplate;

    @Value("${search.full-sync-on-startup:true}")
    private boolean fullSyncOnStartup;

    @Value("${search.full-sync-recreate:false}")
    private boolean fullSyncRecreate;

    public FullIndexSyncRunner(ElasticsearchOperations esOps,
                               SearchIndexInitializer indexInitializer,
                               SearchDocumentConverter converter,
                               EmbeddingService embeddingService,
                               DataSource dataSource) {
        this.esOps = esOps;
        this.indexInitializer = indexInitializer;
        this.converter = converter;
        this.embeddingService = embeddingService;
        this.jdbcTemplate = new JdbcTemplate(dataSource);
    }

    @Override
    public void run(String... args) {
        if (!fullSyncOnStartup) {
            log.info("[SEARCH] 已关闭启动全量同步（search.full-sync-on-startup=false）");
            return;
        }
        try {
            indexInitializer.ensureIndex();
            if (fullSyncRecreate) {
                log.warn("[SEARCH] full-sync-recreate=true，将重建索引并清空已有搜索数据");
                indexInitializer.recreate();
            }
            int total = 0;
            for (String table : SEARCH_TABLES) {
                total += syncTable(table);
            }
            log.info("[SEARCH] 全量同步完成，共写入 {} 条文档", total);
        } catch (Exception e) {
            // ES 不可用不阻断应用启动
            log.error("[SEARCH] 全量同步失败（ES 可能未启动）：{}，应用继续启动，搜索功能暂不可用", e.getMessage());
        }
    }

    /** 重建并全量同步（管理端触发）。 */
    public int rebuildAll() {
        indexInitializer.recreate();
        int total = 0;
        for (String table : SEARCH_TABLES) {
            total += syncTable(table);
        }
        return total;
    }

    private int syncTable(String table) {
        try {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList("SELECT * FROM " + table);
            if (rows.isEmpty()) {
                log.info("[SEARCH] 表 {} 无数据，跳过", table);
                return 0;
            }
            List<SearchDocument> docs = new ArrayList<>(rows.size());
            for (Map<String, Object> row : rows) {
                SearchDocument doc = converter.fromRow(table, row);
                if (doc != null) {
                    docs.add(doc);
                }
            }
            if (!docs.isEmpty()) {
                // 批量计算语义向量（Embedding 未开启 / 失败时为 null，不影响落库）
                embeddingService.fillVectors(docs);
                esOps.save(docs);
            }
            log.info("[SEARCH] 表 {} -> ES 同步 {} 条", table, docs.size());
            return docs.size();
        } catch (Exception e) {
            log.error("[SEARCH] 同步表 {} 失败：{}", table, e.getMessage());
            return 0;
        }
    }
}
