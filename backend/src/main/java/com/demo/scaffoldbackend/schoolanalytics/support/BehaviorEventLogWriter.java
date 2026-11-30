package com.demo.scaffoldbackend.schoolanalytics.support;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 结构化埋点日志输出
 *
 * <p>日志体是一行 JSON，字段固定，便于后续用 Filebeat / Flume 采集，
 * 也便于在 IDEA 控制台直接看清「埋点 → 日志」这一环是否打通。</p>
 *
 * <p>每类事件使用独立子 logger：SCHOOL_BEHAVIOR_EVENT.VIEW、
 * SCHOOL_BEHAVIOR_EVENT.SEARCH …… 这样管理员把某一类调到 DEBUG / OFF 时，
 * 只影响这一类事件，不会把其他事件的日志一起改掉。</p>
 */
public final class BehaviorEventLogWriter {

    /** 埋点日志根 logger，子 logger 以「根.事件类型」命名 */
    public static final String LOGGER_NAME = "SCHOOL_BEHAVIOR_EVENT";

    private static final Map<String, Logger> LOGGERS = new ConcurrentHashMap<>();

    private BehaviorEventLogWriter() {
    }

    /** 某类事件对应的独立 logger 名，供 log4j2 热更新使用 */
    public static String loggerName(String eventType) {
        if (eventType == null || eventType.isBlank()) {
            return LOGGER_NAME;
        }
        return LOGGER_NAME + "." + eventType.trim().toUpperCase();
    }

    /**
     * 按该类事件配置的级别输出一条结构化日志
     *
     * @param eventType VIEW / SEARCH / FAVORITE / ...
     * @param level     TRACE / DEBUG / INFO / WARN / ERROR / OFF
     * @param json      已经序列化好的 JSON 字符串
     */
    public static void write(String eventType, String level, String json) {
        String normalized = level == null ? "INFO" : level.trim().toUpperCase();
        if ("OFF".equals(normalized)) {
            // 该类事件被关闭日志：不产生任何输出
            return;
        }
        Logger log = LOGGERS.computeIfAbsent(loggerName(eventType), LoggerFactory::getLogger);
        switch (normalized) {
            case "TRACE" -> log.trace(json);
            case "DEBUG" -> log.debug(json);
            case "WARN" -> log.warn(json);
            case "ERROR" -> log.error(json);
            default -> log.info(json);
        }
    }
}
