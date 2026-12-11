package com.demo.scaffoldbackend.schoolanalytics.pipeline;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 链路日志环形缓冲
 *
 * <p>为什么需要它：结构化埋点日志原本只落到 log4j2 的 Console，前端看不到。
 * 这里把 log4j2 的日志事件复制一份进内存环形队列（固定 2000 条，满了挤掉最旧的），
 * 由 {@code /api/school/pipeline/logs} 读出去给「链路观测」页面。</p>
 *
 * <p>每条日志保留两份文本：{@code message} 是列表用的 600 字符预览，
 * {@code detail} 是点开后才渲染的完整原文（上限 4000 字符，防止单条超大 JSON 撑爆内存）。
 * 列表只用预览，详情按需读取，避免把 2000 条全文一次性塞给浏览器。</p>
 *
 * <p>刻意不做持久化：它只是运行时观测窗口，真正的日志仍然由 log4j2 输出，
 * 缓冲丢不丢都不影响业务数据（埋点事件已经进 Kafka 和 MySQL）。</p>
 *
 * <p>userId 在这里统一脱敏成 u***，因为接口对普通学生也开放，
 * 不能让 A 同学看到 B 同学的行为明细。</p>
 */
public final class PipelineLogBuffer {

    /** 环形容量：2000 条够翻十几分钟的正常操作，占用内存也只有几 MB */
    public static final int CAPACITY = 2000;

    /** 列表里一行的预览长度，超过就省略 */
    private static final int PREVIEW_LIMIT = 600;

    /** 展开详情保留的原文上限，防止单条超大 JSON 撑爆内存 */
    private static final int DETAIL_LIMIT = 4000;

    private static final Deque<Entry> ENTRIES = new ArrayDeque<>(CAPACITY);

    private static final AtomicLong SEQ = new AtomicLong();

    private PipelineLogBuffer() {
    }

    /** 写日志的线程直接调用，锁粒度极小（ArrayDeque 首尾操作 O(1)） */
    public static void add(String level, String loggerName, String message, long timeMillis) {
        if (message == null || message.isBlank()) {
            return;
        }
        Entry entry = new Entry(
                SEQ.incrementAndGet(),
                timeMillis,
                level == null ? "INFO" : level,
                shorten(loggerName),
                extract(message, "\"eventType\"\\s*:\\s*\"([^\"]*)\""),
                extract(message, "\"eventId\"\\s*:\\s*\"([^\"]*)\""),
                extract(message, "\"school\"\\s*:\\s*\"([^\"]*)\""),
                maskUserId(extract(message, "\"userId\"\\s*:\\s*(\\d+)")),
                message.length() > PREVIEW_LIMIT ? message.substring(0, PREVIEW_LIMIT) + "…" : message,
                message.length() > DETAIL_LIMIT
                        ? message.substring(0, DETAIL_LIMIT) + "…（原文共 " + message.length() + " 字符，已截断）"
                        : message,
                message.length() > PREVIEW_LIMIT
        );
        synchronized (ENTRIES) {
            if (ENTRIES.size() >= CAPACITY) {
                ENTRIES.pollFirst();
            }
            ENTRIES.addLast(entry);
        }
    }

    /**
     * 取最近的日志
     *
     * @param limit     最多返回多少条，按时间正序（老的在前）便于前端往下追加
     * @param eventType 只看某一类埋点，空则不过滤
     * @param level     只看某个级别，空则不过滤
     */
    public static List<Entry> recent(int limit, String eventType, String level) {
        int size = Math.max(1, Math.min(limit, CAPACITY));
        List<Entry> all = new ArrayList<>(size);
        synchronized (ENTRIES) {
            for (Entry entry : ENTRIES) {
                if (eventType != null && !eventType.isBlank()
                        && !eventType.equalsIgnoreCase(entry.eventType())) {
                    continue;
                }
                if (level != null && !level.isBlank()
                        && !level.equalsIgnoreCase(entry.level())) {
                    continue;
                }
                all.add(entry);
            }
        }
        int from = Math.max(0, all.size() - size);
        return new ArrayList<>(all.subList(from, all.size()));
    }

    public static int size() {
        synchronized (ENTRIES) {
            return ENTRIES.size();
        }
    }

    /** 子 logger 名形如 SCHOOL_BEHAVIOR_EVENT.VIEW，前端只关心后半段 */
    private static String shorten(String loggerName) {
        if (loggerName == null) {
            return "";
        }
        int dot = loggerName.lastIndexOf('.');
        return dot < 0 ? loggerName : loggerName.substring(dot + 1);
    }

    private static String extract(String json, String regex) {
        if (json.isEmpty() || json.charAt(0) != '{') {
            return "";
        }
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile(regex).matcher(json);
        return matcher.find() ? matcher.group(1) : "";
    }

    private static String maskUserId(String userId) {
        if (userId == null || userId.isBlank()) {
            return "";
        }
        if (userId.length() <= 2) {
            return "*";
        }
        return userId.charAt(0) + "***";
    }

    /** 一条日志的前端视图，字段都做了裁剪，不含任何内部对象 */
    public record Entry(long seq,
                        long timestamp,
                        String level,
                        String logger,
                        String eventType,
                        String eventId,
                        String school,
                        String userId,
                        String message,
                        String detail,
                        boolean truncated) {
    }
}
