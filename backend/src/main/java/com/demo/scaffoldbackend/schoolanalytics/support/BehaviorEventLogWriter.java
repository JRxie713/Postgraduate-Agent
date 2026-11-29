package com.demo.scaffoldbackend.schoolanalytics.support;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 结构化埋点日志输出
 *
 * <p>日志体是一行 JSON，字段固定，便于后续用 Filebeat / Flume 采集，
 * 也便于在 IDEA 控制台直接看清「埋点 → 日志」这一环是否打通。</p>
 *
 * <p>logger 名固定为 SCHOOL_BEHAVIOR_EVENT，EventLogConfigService 会在配置变更时
 * 通过 log4j2 的 Configurator 动态调整它的级别。</p>
 */
public final class BehaviorEventLogWriter {

    /** 独立 logger，和业务日志分开，方便单独调级别、单独采集 */
    public static final String LOGGER_NAME = "SCHOOL_BEHAVIOR_EVENT";

    private static final Logger log = LoggerFactory.getLogger(LOGGER_NAME);

    private BehaviorEventLogWriter() {
    }

    /**
     * 按配置的级别输出一条结构化日志
     *
     * @param level   TRACE / DEBUG / INFO / WARN / ERROR / OFF
     * @param json    已经序列化好的 JSON 字符串
     */
    public static void write(String level, String json) {
        if (level == null) {
            level = "INFO";
        }
        switch (level.toUpperCase()) {
            case "TRACE" -> log.trace(json);
            case "DEBUG" -> log.debug(json);
            case "WARN" -> log.warn(json);
            case "ERROR" -> log.error(json);
            case "OFF" -> {
                // 关闭时不产生任何日志输出
            }
            default -> log.info(json);
        }
    }
}
