package com.demo.scaffoldbackend.schoolanalytics.kafka;

import com.demo.scaffoldbackend.schoolanalytics.entity.SchoolDlqRecord;
import com.demo.scaffoldbackend.schoolanalytics.service.SchoolDlqService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 死信事件消费端（第 5 组）
 *
 * <p>独立消费组 {@code school-analytics-dlq}，只订阅死信主题。死信消息在这里持久化到
 * {@code school_dlq_event}，使坏消息在 Kafka 之外也有可查询、可追溯、可补偿的落点；
 * 原始载荷保留在记录里，问题修复后由 {@link SchoolDlqService#replay(Long)} 投回主主题。</p>
 */
@Component
public class DlqEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(DlqEventConsumer.class);

    /** 死信持久化使用独立消费组，位点与主链路、Flink 旁路互不影响 */
    public static final String GROUP_ID = "school-analytics-dlq";

    private final SchoolDlqService dlqService;
    private final ObjectMapper objectMapper;

    public DlqEventConsumer(SchoolDlqService dlqService, ObjectMapper objectMapper) {
        this.dlqService = dlqService;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = SchoolBehaviorProducer.DLQ_TOPIC, groupId = GROUP_ID,
            containerFactory = "schoolAnalyticsKafkaListenerContainerFactory")
    public void onDlqEvent(String payload, Acknowledgment acknowledgment) {
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> dead = objectMapper.readValue(payload, Map.class);
            SchoolDlqRecord record = new SchoolDlqRecord();
            record.setEventId(text(dead.get("eventId")));
            record.setUserId(intOf(dead.get("userId")));
            record.setEventType(text(dead.get("eventType")));
            record.setSchoolName(text(dead.get("schoolName")));
            record.setPayload(dead.get("payload") == null ? payload : String.valueOf(dead.get("payload")));
            record.setError(truncate(text(dead.get("error")), 500));
            record.setRetryCount(intOf(dead.get("retryCount")) == null ? 0 : intOf(dead.get("retryCount")));
            record.setReplayed(0);
            record.setFailedAt(LocalDateTime.now());
            Object failedAt = dead.get("failedAt");
            if (failedAt instanceof Number number) {
                record.setFailedAt(SchoolDlqService.toLocalTime(number.longValue()));
            }
            dlqService.save(record);
            log.debug("死信已落库：eventId={}, type={}, school={}",
                    record.getEventId(), record.getEventType(), record.getSchoolName());
        } catch (Exception e) {
            // 死信自身解析失败也不能阻塞后续死信消费，落日志后跳过并提交位点
            log.warn("死信消息持久化失败，已跳过：{}", e.getMessage());
        } finally {
            if (acknowledgment != null) {
                acknowledgment.acknowledge();
            }
        }
    }

    private static String text(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static Integer intOf(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String truncate(String value, int max) {
        if (value == null || value.length() <= max) {
            return value;
        }
        return value.substring(0, max);
    }
}
