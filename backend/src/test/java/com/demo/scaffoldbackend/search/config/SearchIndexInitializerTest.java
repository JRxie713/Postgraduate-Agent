package com.demo.scaffoldbackend.search.config;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/** 固定搜索 mapping 契约，避免检索字段与排序、聚合字段类型混用。 */
class SearchIndexInitializerTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private SearchIndexInitializer initializer;

    @BeforeEach
    void setUp() {
        initializer = new SearchIndexInitializer(mock(ElasticsearchClient.class));
        ReflectionTestUtils.setField(initializer, "embeddingDims", 1024);
    }

    @Test
    void searchableFieldsUseTextAndSelectedAnalyzer() throws Exception {
        JsonNode properties = properties();
        for (String field : new String[]{"title", "content", "optionInfo", "refAnswer", "analysis",
                "examSubjects", "refBooks", "subTags", "keyPoints", "reference"}) {
            assertThat(properties.at("/" + field + "/type").asText()).isEqualTo("text");
            assertThat(properties.at("/" + field + "/analyzer").asText()).isEqualTo("ik_max_word");
            assertThat(properties.at("/" + field + "/search_analyzer").asText()).isEqualTo("ik_smart");
        }
    }

    @Test
    void exactSortAndAggregationFieldsUseKeywordOrNumericTypes() throws Exception {
        JsonNode properties = properties();
        for (String field : new String[]{"docType", "bizId", "school", "major", "noticeType",
                "noticeSource", "effectTime", "category", "difficulty", "createTime", "updateTime"}) {
            assertThat(properties.at("/" + field + "/type").asText()).isEqualTo("keyword");
        }
        assertThat(properties.at("/enrollNum/type").asText()).isEqualTo("integer");
        assertThat(properties.at("/ratio/type").asText()).isEqualTo("double");
        assertThat(properties.at("/scoreLine/type").asText()).isEqualTo("double");
        assertThat(properties.at("/enabled/type").asText()).isEqualTo("integer");
    }

    @Test
    void vectorFieldSupportsCosineSimilarity() throws Exception {
        JsonNode vector = properties().get("vector");
        assertThat(vector.get("type").asText()).isEqualTo("dense_vector");
        assertThat(vector.get("dims").asInt()).isEqualTo(1024);
        assertThat(vector.get("index").asBoolean()).isTrue();
        assertThat(vector.get("similarity").asText()).isEqualTo("cosine");
    }

    private JsonNode properties() throws Exception {
        String mapping = initializer.buildMapping("ik_max_word", "ik_smart");
        return objectMapper.readTree(mapping).get("properties");
    }
}
