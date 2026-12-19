package com.demo.scaffoldbackend.search.service;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch.core.SearchRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.StringReader;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/** 验证全文与混合检索 DSL 的字段权重、评分公式和确定性排序。 */
class SearchServiceTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private SearchService service;

    @BeforeEach
    void setUp() {
        service = new SearchService(mock(ElasticsearchClient.class), objectMapper,
                new PinyinService(), mock(EmbeddingService.class));
        ReflectionTestUtils.setField(service, "keywordWeight", 0.65D);
        ReflectionTestUtils.setField(service, "vectorWeight", 0.35D);
    }

    @Test
    void fulltextUsesBm25FieldWeightsAndTypeFilter() throws Exception {
        String query = service.buildFulltextQuery("数据结构", null, "question", 20, 10);
        JsonNode root = objectMapper.readTree(query);
        SearchRequest request = SearchRequest.of(builder -> builder.withJson(new StringReader(query)));

        assertThat(request.sort()).hasSize(3);
        assertThat(root.get("from").asInt()).isEqualTo(20);
        JsonNode bool = root.at("/query/bool");
        assertThat(bool.get("minimum_should_match").asInt()).isEqualTo(1);
        assertThat(bool.at("/filter/term/docType").asText()).isEqualTo("question");
        assertThat(bool.at("/should/0/multi_match/fields").toString())
                .contains("title^3.0", "optionInfo^1.5", "refAnswer^1.5", "analysis^1.2");
        assertThat(root.at("/sort/0/_score/order").asText()).isEqualTo("desc");
        assertThat(root.at("/sort/1/docType/order").asText()).isEqualTo("asc");
    }

    @Test
    void hybridCombinesNormalizedBm25AndCosineWithConfiguredWeights() throws Exception {
        String query = service.buildHybridQuery("计算机", null, new float[]{0.25F, 0.75F}, 20, 10);
        JsonNode root = objectMapper.readTree(query);
        SearchRequest request = SearchRequest.of(builder -> builder.withJson(new StringReader(query)));

        assertThat(request.sort()).hasSize(3);
        assertThat(root.get("from").asInt()).isEqualTo(20);
        assertThat(root.get("size").asInt()).isEqualTo(10);
        JsonNode scriptScore = root.at("/query/script_score");
        assertThat(scriptScore.at("/query/bool/minimum_should_match").asInt()).isZero();
        assertThat(scriptScore.at("/query/bool/filter/match_all").isObject()).isTrue();
        assertThat(scriptScore.at("/script/params/keyword_weight").asDouble()).isEqualTo(0.65D);
        assertThat(scriptScore.at("/script/params/vector_weight").asDouble()).isEqualTo(0.35D);
        assertThat(scriptScore.at("/script/params/query_vector").size()).isEqualTo(2);
        assertThat(scriptScore.at("/script/source").asText())
                .contains("Math.max(_score, 0.0)")
                .contains("bm25 / (bm25 + 1.0)")
                .contains("cosineSimilarity(params.query_vector, 'vector')")
                .contains("params.keyword_weight * keywordScore")
                .contains("params.vector_weight * vectorScore");
        assertThat(root.at("/sort/0/_score/order").asText()).isEqualTo("desc");
    }
}
