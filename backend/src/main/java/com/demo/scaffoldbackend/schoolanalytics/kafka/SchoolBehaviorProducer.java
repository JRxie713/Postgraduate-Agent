package com.demo.scaffoldbackend.schoolanalytics.kafka;

import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * 院校行为事件生产者
 *
 * <p>第 5 组独立 Topic：school-behavior-events，与打卡、热度两条旧链路互不干扰。</p>
 */
@Component
public class SchoolBehaviorProducer {

    /** 第 5 组独占主题 */
    public static final String TOPIC = "school-behavior-events";

    /** 死信主题：消费重试超过上限的坏消息转存这里，避免阻塞后续事件 */
    public static final String DLQ_TOPIC = "school-behavior-events-dlq";

    private static final org.slf4j.Logger log = LoggerFactory.getLogger(SchoolBehaviorProducer.class);

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;

    public SchoolBehaviorProducer(KafkaTemplate<String, String> kafkaTemplate,
                                  ObjectMapper objectMapper) {
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper;
    }

    /**
     * 投递一条行为事件
     *
     * <p>key 使用院校名，保证同一院校的事件落在同一分区，消费端聚合时顺序稳定。</p>
     */
    public void send(SchoolBehaviorEvent event) {
        String key = event.getSchoolName() == null || event.getSchoolName().isBlank()
                ? "user-" + event.getUserId()
                : event.getSchoolName();
        try {
            String payload = objectMapper.writeValueAsString(event);
            // send 回调：Broker 确认成功记录元数据，失败（含重试耗尽）记录错误，不阻断主业务
            kafkaTemplate.send(TOPIC, key, payload).whenComplete((result, ex) -> {
                if (ex != null) {
                    log.error("埋点事件投递 Kafka 最终失败：type={}, school={}, 原因={}",
                            event.getEventType(), event.getSchoolName(), ex.getMessage());
                } else {
                    log.debug("埋点事件已投递 Kafka：topic={}, partition={}, offset={}, key={}, type={}",
                            TOPIC, result.getRecordMetadata().partition(),
                            result.getRecordMetadata().offset(), key, event.getEventType());
                }
            });
        } catch (Exception e) {
            // 埋点属于旁路链路，投递失败只记录日志，不影响主业务
            log.error("埋点事件投递 Kafka 异常：type={}, school={}, 原因={}",
                    event.getEventType(), event.getSchoolName(), e.getMessage());
        }
    }
}
