package com.demo.scaffoldbackend.schoolanalytics.service;

import com.demo.scaffoldbackend.common.exception.BusinessException;
import com.demo.scaffoldbackend.schoolanalytics.dto.SchoolBehaviorEventDTO;
import com.demo.scaffoldbackend.schoolanalytics.entity.EventLogConfig;
import com.demo.scaffoldbackend.schoolanalytics.kafka.SchoolBehaviorEvent;
import com.demo.scaffoldbackend.schoolanalytics.kafka.SchoolBehaviorProducer;
import com.demo.scaffoldbackend.schoolanalytics.support.BehaviorEventLogWriter;
import com.demo.scaffoldbackend.schoolanalytics.vo.EventIngestVO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 埋点接入服务
 *
 * <p>一条事件的完整路径：</p>
 * <pre>
 * 前端埋点上报
 *   → 校验事件类型
 *   → 读取动态配置（开关 / 采样率 / 日志级别）
 *   → 输出结构化日志（SLF4J + log4j2）
 *   → 投递 Kafka：school-behavior-events
 *   → 消费端 5 秒窗口聚合 → Redis 看板 + MySQL 明细
 * </pre>
 */
@Service
public class SchoolBehaviorService {

    private static final Logger log = LoggerFactory.getLogger(SchoolBehaviorService.class);

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** 支持的埋点类型，和前端埋点工具保持一一对应 */
    public static final List<String> EVENT_TYPES = Arrays.asList(
            "VIEW", "SEARCH", "FAVORITE", "UNFAVORITE", "COMPARE", "POLICY_CLICK", "STAY");

    /**
     * 事件热度权重：收藏最重、对比次之，取消收藏为负。
     * 停留事件按分钟数最多再加 3 分，避免单条长挂机把热度拉爆。
     */
    private static final Map<String, Integer> WEIGHTS = Map.of(
            "VIEW", 1,
            "SEARCH", 2,
            "FAVORITE", 5,
            "UNFAVORITE", -3,
            "COMPARE", 3,
            "POLICY_CLICK", 2,
            "STAY", 1);

    private final EventLogConfigService configService;
    private final SchoolBehaviorProducer producer;
    private final ObjectMapper objectMapper;

    public SchoolBehaviorService(EventLogConfigService configService,
                                 SchoolBehaviorProducer producer,
                                 ObjectMapper objectMapper) {
        this.configService = configService;
        this.producer = producer;
        this.objectMapper = objectMapper;
    }

    /**
     * 接收一条埋点事件
     *
     * @param dto 上报内容
     * @return 处理结果，区分入队、被采样、被关闭三种情况
     */
    public EventIngestVO ingest(SchoolBehaviorEventDTO dto) {
        String eventType = dto.getEventType().trim().toUpperCase();
        String eventId = UUID.randomUUID().toString().replace("-", "").substring(0, 16);

        if (!EVENT_TYPES.contains(eventType)) {
            throw new BusinessException(400, "不支持的事件类型：" + dto.getEventType());
        }

        EventLogConfig config = configService.effective(eventType);
        String logLevel = config.getLogLevel() == null ? "INFO" : config.getLogLevel();
        double sampleRate = config.getSampleRate() == null ? 1D : config.getSampleRate();

        EventIngestVO vo = new EventIngestVO();
        vo.setEventId(eventId);
        vo.setEventType(eventType);
        vo.setLogLevel(logLevel);

        // 1) 管理员关闭该类型：既不打日志、也不进 Kafka，因此不会被流式计算统计
        if (Boolean.FALSE.equals(config.getEnabled()) || sampleRate <= 0D) {
            vo.setAccepted(false);
            vo.setReason("disabled");
            return vo;
        }

        // 2) 采样：按配置命中才继续，未命中的事件直接丢弃
        if (sampleRate < 1D && ThreadLocalRandom.current().nextDouble() > sampleRate) {
            vo.setAccepted(false);
            vo.setReason("sampled_out");
            return vo;
        }

        // 3) 组装事件，计算权重
        SchoolBehaviorEvent event = new SchoolBehaviorEvent();
        event.setEventId(eventId);
        event.setUserId(dto.getUserId());
        event.setEventType(eventType);
        event.setSchoolName(trim(dto.getSchoolName()));
        event.setMajorName(trim(dto.getMajorName()));
        event.setRegion(trim(dto.getRegion()));
        event.setPage(trim(dto.getPage()));
        event.setSource(dto.getSource() == null ? "web" : dto.getSource());
        event.setDurationMs(dto.getDurationMs());
        event.setEventTime(System.currentTimeMillis());
        event.setWeight(weightOf(eventType, dto.getDurationMs()));

        // 4) 结构化日志：一行一个 JSON，字段稳定，方便采集和大屏调试
        writeStructuredLog(event, logLevel, sampleRate, dto.getExtra());

        // 5) 投递 Kafka，交给消费端做窗口聚合
        producer.send(event);

        vo.setAccepted(true);
        vo.setReason("queued");
        return vo;
    }

    private void writeStructuredLog(SchoolBehaviorEvent event, String logLevel,
                                    double sampleRate, String extra) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("logType", "SCHOOL_BEHAVIOR_EVENT");
        payload.put("eventId", event.getEventId());
        payload.put("userId", event.getUserId());
        payload.put("eventType", event.getEventType());
        payload.put("school", event.getSchoolName());
        payload.put("major", event.getMajorName());
        payload.put("region", event.getRegion());
        payload.put("page", event.getPage());
        payload.put("source", event.getSource());
        payload.put("durationMs", event.getDurationMs());
        payload.put("weight", event.getWeight());
        payload.put("sampleRate", sampleRate);
        payload.put("eventTime", LocalDateTime.ofInstant(
                Instant.ofEpochMilli(event.getEventTime()), ZONE).format(TS));
        payload.put("extra", extra);
        try {
            BehaviorEventLogWriter.write(event.getEventType(), logLevel, objectMapper.writeValueAsString(payload));
        } catch (Exception e) {
            log.warn("结构化埋点日志序列化失败：{}", e.getMessage());
        }
    }

    private int weightOf(String eventType, Integer durationMs) {
        int base = WEIGHTS.getOrDefault(eventType, 1);
        if ("STAY".equals(eventType) && durationMs != null) {
            int minutes = durationMs / 60000;
            base += Math.min(minutes, 3);
        }
        return base;
    }

    private String trim(String value) {
        return value == null ? null : value.trim();
    }
}
