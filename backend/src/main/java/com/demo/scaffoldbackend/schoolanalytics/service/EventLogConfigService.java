package com.demo.scaffoldbackend.schoolanalytics.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.demo.scaffoldbackend.mapper.EventLogConfigMapper;
import com.demo.scaffoldbackend.schoolanalytics.dto.EventLogConfigDTO;
import com.demo.scaffoldbackend.schoolanalytics.entity.EventLogConfig;
import com.demo.scaffoldbackend.schoolanalytics.support.BehaviorEventLogWriter;
import com.demo.scaffoldbackend.schoolanalytics.vo.EventLogConfigVO;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.core.config.Configurator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 埋点日志动态配置服务
 *
 * <p>三件事：</p>
 * <ol>
 *   <li>维护每种事件的开关、采样率、日志级别（落库 event_log_config）；</li>
 *   <li>把配置缓存到内存，埋点接入层每来一条事件只做一次内存判断；</li>
 *   <li>配置变更时通过 log4j2 Configurator 热更新「每类事件各自的子 logger」级别，
 *       不需要重启服务，也不会互相覆盖。</li>
 * </ol>
 */
@Service
public class EventLogConfigService {

    private static final Logger log = LoggerFactory.getLogger(EventLogConfigService.class);

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    /** 支持的日志级别，非法值回落到 INFO */
    private static final List<String> LEVELS = Arrays.asList("TRACE", "DEBUG", "INFO", "WARN", "ERROR", "OFF");

    private final EventLogConfigMapper mapper;

    /** eventType -> 配置，60 秒刷新一次兜底 */
    private final Map<String, EventLogConfig> cache = new ConcurrentHashMap<>();

    private volatile long loadedAt = 0L;

    public EventLogConfigService(EventLogConfigMapper mapper) {
        this.mapper = mapper;
    }

    /** 查询全部配置，附带默认事件清单，方便前端直接渲染 */
    public List<EventLogConfigVO> list() {
        ensureLoaded();
        List<EventLogConfigVO> list = new ArrayList<>();
        for (EventLogConfig config : cache.values()) {
            list.add(toVO(config));
        }
        return list;
    }

    /** 取某类事件的有效配置，库里没有则给一套安全默认值 */
    public EventLogConfig effective(String eventType) {
        ensureLoaded();
        EventLogConfig config = cache.get(eventType);
        if (config == null) {
            config = defaultConfig(eventType);
        }
        return config;
    }

    /** 修改配置：落库 + 刷缓存 + 热更新日志级别 */
    public EventLogConfigVO update(EventLogConfigDTO dto) {
        String eventType = dto.getEventType().trim().toUpperCase();
        EventLogConfig config = mapper.selectOne(new LambdaQueryWrapper<EventLogConfig>()
                .eq(EventLogConfig::getEventType, eventType));
        if (config == null) {
            config = defaultConfig(eventType);
            config.setId(null);
        }
        if (dto.getEnabled() != null) {
            config.setEnabled(dto.getEnabled());
        }
        if (dto.getSampleRate() != null) {
            double rate = Math.max(0D, Math.min(1D, dto.getSampleRate()));
            config.setSampleRate(rate);
        }
        if (dto.getLogLevel() != null) {
            config.setLogLevel(normalizeLevel(dto.getLogLevel()));
        }
        if (dto.getDescription() != null) {
            config.setDescription(dto.getDescription());
        }
        if (dto.getUpdateBy() != null) {
            config.setUpdateBy(dto.getUpdateBy());
        }
        config.setEventType(eventType);
        config.setUpdateTime(LocalDateTime.now(ZONE));

        if (config.getId() == null) {
            mapper.insert(config);
        } else {
            mapper.updateById(config);
        }
        cache.put(eventType, config);
        applyLogLevel(config);
        EventLogConfig logConfig = config;
        log.info("埋点配置已更新：type={}, enabled={}, sampleRate={}, level={}",
                eventType, logConfig.getEnabled(), logConfig.getSampleRate(), logConfig.getLogLevel());
        return toVO(config);
    }

    /** 定时兜底刷新，保证多实例或直接改库后也能在 1 分钟内生效 */
    @Scheduled(initialDelay = 60000, fixedDelay = 60000)
    public void refresh() {
        load();
    }

    private void ensureLoaded() {
        if (loadedAt == 0L || System.currentTimeMillis() - loadedAt > 60_000L) {
            load();
        }
    }

    private synchronized void load() {
        List<EventLogConfig> configs = mapper.selectList(new LambdaQueryWrapper<EventLogConfig>()
                .orderByAsc(EventLogConfig::getId));
        if (configs.isEmpty()) {
            // 表还没初始化时，至少保证 7 类事件都有默认配置
            for (String type : SchoolBehaviorService.EVENT_TYPES) {
                cache.put(type, defaultConfig(type));
            }
            loadedAt = System.currentTimeMillis();
            applyAllLogLevels();
            return;
        }
        cache.clear();
        for (EventLogConfig config : configs) {
            String type = config.getEventType() == null ? "" : config.getEventType().toUpperCase();
            if (type.isEmpty()) {
                continue;
            }
            config.setLogLevel(normalizeLevel(config.getLogLevel()));
            if (config.getEnabled() == null) {
                config.setEnabled(true);
            }
            if (config.getSampleRate() == null) {
                config.setSampleRate(1D);
            }
            cache.put(type, config);
        }
        for (String type : SchoolBehaviorService.EVENT_TYPES) {
            cache.putIfAbsent(type, defaultConfig(type));
        }
        loadedAt = System.currentTimeMillis();
        applyAllLogLevels();
    }

    private void applyAllLogLevels() {
        for (EventLogConfig config : cache.values()) {
            applyLogLevel(config);
        }
    }

    private void applyLogLevel(EventLogConfig config) {
        try {
            Level level = Level.valueOf(normalizeLevel(config.getLogLevel()));
            // 每类事件一个独立子 logger，避免 7 类事件互相覆盖级别
            Configurator.setLevel(BehaviorEventLogWriter.loggerName(config.getEventType()), level);
        } catch (Exception e) {
            log.warn("日志级别热更新失败：type={}, level={}, 原因={}",
                    config.getEventType(), config.getLogLevel(), e.getMessage());
        }
    }

    private String normalizeLevel(String level) {
        if (level == null) {
            return "INFO";
        }
        String upper = level.trim().toUpperCase();
        return LEVELS.contains(upper) ? upper : "INFO";
    }

    private EventLogConfig defaultConfig(String eventType) {
        EventLogConfig config = new EventLogConfig();
        config.setEventType(eventType);
        config.setEnabled(true);
        config.setSampleRate(1D);
        config.setLogLevel("INFO");
        config.setDescription("默认配置：全量采集，INFO 日志");
        config.setUpdateBy("system");
        config.setUpdateTime(LocalDateTime.now(ZONE));
        return config;
    }

    private EventLogConfigVO toVO(EventLogConfig config) {
        EventLogConfigVO vo = new EventLogConfigVO();
        vo.setId(config.getId());
        vo.setEventType(config.getEventType());
        vo.setEnabled(config.getEnabled());
        vo.setSampleRate(config.getSampleRate());
        vo.setLogLevel(config.getLogLevel());
        vo.setDescription(config.getDescription());
        vo.setUpdateBy(config.getUpdateBy());
        vo.setUpdateTime(config.getUpdateTime());
        return vo;
    }
}
