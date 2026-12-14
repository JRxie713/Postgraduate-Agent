package com.demo.scaffoldbackend.search.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 人工单测：PinyinService（错别字 / 同音词容错检索的底座）。
 * <p>
 * 纯函数，无外部依赖，直接 new 出来测；重点覆盖三件事：
 * 中文转全拼、中英数字混排分词、同音错别字在原文中的区间定位（高亮用）。
 */
@DisplayName("PinyinService（拼音转换与同音区间定位）")
class PinyinServiceTest {

    private final PinyinService service = new PinyinService();

    @Test
    @DisplayName("空输入 / 无汉字无字母 / 纯标点 均返回 null")
    void blankInputReturnsNull() {
        assertThat(service.toPinyin(null)).isNull();
        assertThat(service.toPinyin("")).isNull();
        assertThat(service.toPinyin("   ")).isNull();
        assertThat(service.toPinyin("，。！？")).isNull();
    }

    @Test
    @DisplayName("汉字逐字转全拼，小写、无声调、空格分隔")
    void convertsChineseToSpaceSeparatedPinyin() {
        assertThat(service.toPinyin("计算机")).isEqualTo("ji suan ji");
        assertThat(service.toPinyin("数据结构")).isEqualTo("shu ju jie gou");
    }

    @Test
    @DisplayName("连续的字母数字保留为一个 token 并转小写")
    void keepsAlphanumericRunAsOneToken() {
        assertThat(service.toPinyin("Java SE 21")).isEqualTo("java se 21");
        assertThat(service.toPinyin("JVM")).isEqualTo("jvm");
    }

    @Test
    @DisplayName("中英混排：英文 token 与汉字拼音按原顺序拼接")
    void handlesMixedChineseAndEnglish() {
        assertThat(service.toPinyin("Java计算机")).isEqualTo("java ji suan ji");
    }

    @Test
    @DisplayName("分词保留 token 在原文中的字符区间，供高亮定位")
    void tokenizeKeepsOriginalOffsets() {
        List<PinyinService.Token> tokens = service.tokenize("计算机A");

        assertThat(tokens).hasSize(4);
        assertThat(tokens.get(0).value()).isEqualTo("ji");
        assertThat(tokens.get(0).start()).isZero();
        assertThat(tokens.get(0).end()).isEqualTo(1);
        assertThat(tokens.get(3).value()).isEqualTo("a");
        assertThat(tokens.get(3).start()).isEqualTo(3);
        assertThat(tokens.get(3).end()).isEqualTo(4);
    }

    @Test
    @DisplayName("错别字「记算机」能同音命中原文「计算机」，返回原文区间")
    void homophoneTypoMatchesOriginalCharacters() {
        List<int[]> ranges = service.findPinyinRanges("计算机技术", "记算机");

        assertThat(ranges).hasSize(1);
        assertThat(ranges.get(0)).containsExactly(0, 3);
    }

    @Test
    @DisplayName("同一词出现多次时返回全部区间，不遗漏也不重叠")
    void findsEveryOccurrence() {
        List<int[]> ranges = service.findPinyinRanges("数据结构与数据结构", "数据结构");

        assertThat(ranges).hasSize(2);
        assertThat(ranges.get(0)).containsExactly(0, 4);
        assertThat(ranges.get(1)).containsExactly(5, 9);
    }

    @Test
    @DisplayName("查询词比原文长、或查询为空时返回空列表")
    void queryLongerThanTextReturnsEmpty() {
        assertThat(service.findPinyinRanges("计算机", "计算机组成原理")).isEmpty();
        assertThat(service.findPinyinRanges("计算机", "")).isEmpty();
        assertThat(service.findPinyinRanges(null, "计算机")).isEmpty();
    }

    @Test
    @DisplayName("顺序不同不算命中：拼音序列必须完全一致")
    void outOfOrderTokensDoNotMatch() {
        assertThat(service.findPinyinRanges("计算机", "算机计")).isEmpty();
    }

    @Test
    @DisplayName("区间列表可转成可读字符串，便于日志排查")
    void describeRangesIsReadable() {
        assertThat(service.describeRanges(List.of(new int[]{0, 3}))).isEqualTo("[[0, 3]]");
    }
}
