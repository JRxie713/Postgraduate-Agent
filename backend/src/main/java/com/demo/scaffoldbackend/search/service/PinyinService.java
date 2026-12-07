package com.demo.scaffoldbackend.search.service;

import net.sourceforge.pinyin4j.PinyinHelper;
import net.sourceforge.pinyin4j.format.HanyuPinyinCaseType;
import net.sourceforge.pinyin4j.format.HanyuPinyinOutputFormat;
import net.sourceforge.pinyin4j.format.HanyuPinyinToneType;
import net.sourceforge.pinyin4j.format.HanyuPinyinVCharType;
import net.sourceforge.pinyin4j.format.exception.BadHanyuPinyinOutputFormatCombination;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 拼音转换服务：把中文文本转成「全拼小写、空格分词」的字符串。
 * <p>
 * 用于错别字 / 同音词容错检索：索引侧把 title/content 转拼音存入 titlePinyin/contentPinyin，
 * 查询侧把用户输入（含错别字）转拼音后匹配拼音字段，从而命中同音错词；
 * 并通过 {@link #findPinyinRanges} 把同音命中的原文区间找出来做高亮。
 * <ul>
 *   <li>汉字 → 取第一个读音（无声调、小写）；</li>
 *   <li>连续的字母 / 数字 → 原样小写保留为一个 token（如 "Java" → "java"）；</li>
 *   <li>标点、空格等 → 作为分隔符忽略。</li>
 * </ul>
 */
@Service
public class PinyinService {

    private static final HanyuPinyinOutputFormat FORMAT = new HanyuPinyinOutputFormat();

    static {
        FORMAT.setToneType(HanyuPinyinToneType.WITHOUT_TONE);
        FORMAT.setCaseType(HanyuPinyinCaseType.LOWERCASE);
        FORMAT.setVCharType(HanyuPinyinVCharType.WITH_V);
    }

    /** 拼音 token：值 + 在原文中的字符区间 [start, end)。 */
    public record Token(String value, int start, int end) {
    }

    /**
     * 转拼音；输入为空或没有可转换字符时返回 null。
     */
    public String toPinyin(String text) {
        List<Token> tokens = tokenize(text);
        if (tokens.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        for (Token t : tokens) {
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(t.value());
        }
        return sb.toString();
    }

    /**
     * 把文本切成拼音 token 序列（汉字逐字，字母/数字连续成词）。
     */
    public List<Token> tokenize(String text) {
        List<Token> tokens = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            return tokens;
        }
        int asciiStart = -1;
        StringBuilder ascii = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 0x4E00 && c <= 0x9FFF) {
                if (asciiStart >= 0) {
                    tokens.add(new Token(ascii.toString(), asciiStart, i));
                    ascii.setLength(0);
                    asciiStart = -1;
                }
                try {
                    String[] arr = PinyinHelper.toHanyuPinyinStringArray(c, FORMAT);
                    if (arr != null && arr.length > 0 && arr[0] != null && !arr[0].isEmpty()) {
                        tokens.add(new Token(arr[0], i, i + 1));
                    }
                } catch (BadHanyuPinyinOutputFormatCombination ignore) {
                    // 格式组合恒定合法，理论上不会进入
                }
            } else if (Character.isLetterOrDigit(c)) {
                if (asciiStart < 0) {
                    asciiStart = i;
                }
                ascii.append(Character.toLowerCase(c));
            } else {
                if (asciiStart >= 0) {
                    tokens.add(new Token(ascii.toString(), asciiStart, i));
                    ascii.setLength(0);
                    asciiStart = -1;
                }
            }
        }
        if (asciiStart >= 0) {
            tokens.add(new Token(ascii.toString(), asciiStart, text.length()));
        }
        return tokens;
    }

    /**
     * 在文本中查找与 query 拼音序列相同的字符区间（同音错别字高亮用）。
     * 例：query="记算机"（ji suan ji）能在「计算机技术」中命中前三个字「计算机」。
     *
     * @return 命中区间列表，每个元素为 [start, end)；无命中返回空列表
     */
    public List<int[]> findPinyinRanges(String text, String query) {
        List<Token> textTokens = tokenize(text);
        List<Token> queryTokens = tokenize(query);
        if (queryTokens.isEmpty() || textTokens.size() < queryTokens.size()) {
            return List.of();
        }
        List<String> queryValues = new ArrayList<>(queryTokens.size());
        for (Token t : queryTokens) {
            queryValues.add(t.value());
        }
        int win = queryValues.size();
        List<int[]> ranges = new ArrayList<>();
        for (int i = 0; i + win <= textTokens.size(); i++) {
            List<String> slice = new ArrayList<>(win);
            for (int k = 0; k < win; k++) {
                slice.add(textTokens.get(i + k).value());
            }
            if (slice.equals(queryValues)) {
                ranges.add(new int[]{textTokens.get(i).start(), textTokens.get(i + win - 1).end()});
                i += win - 1; // 跳过已匹配区间，避免重叠
            }
        }
        return ranges;
    }

    /** 调试/测试辅助：把区间列表转成可读字符串。 */
    public String describeRanges(List<int[]> ranges) {
        return Arrays.deepToString(ranges.toArray());
    }
}
