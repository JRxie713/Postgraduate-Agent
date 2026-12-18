package com.demo.scaffoldbackend.schoolanalytics.kafka;

import com.demo.scaffoldbackend.schoolanalytics.service.HeatAggregatorService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * 院校行为事件流式消费端
 *
 * <p>独立消费组 school-analytics-stream，只订阅第 5 组自己的 Topic。
 * 每条消息只做「反序列化 + 内存累加」，真正的 Redis / MySQL 写入交给
 * HeatAggregatorService 的 5 秒微批刷新，避免高频 IO。</p>
 */
@Component
public class SchoolHeatStreamConsumer {

    private static final Logger log = LoggerFactory.getLogger(SchoolHeatStreamConsumer.class);

    /** 第 5 组专属消费组，不和打卡 / 院校热度旧链路共享位点 */
    public static final String GROUP_ID = "school-analytics-stream";

    private final HeatAggregatorService aggregator;
    private final ObjectMapper objectMapper;

    public SchoolHeatStreamConsumer(HeatAggregatorService aggregator, ObjectMapper objectMapper) {
        this.aggregator = aggregator;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = SchoolBehaviorProducer.TOPIC, groupId = GROUP_ID,
            containerFactory = "schoolAnalyticsKafkaListenerContainerFactory")
    public void onBehaviorEvent(String payload, Acknowledgment acknowledgment) {
        try {
            SchoolBehaviorEvent event = objectMapper.readValue(payload, SchoolBehaviorEvent.class);
            // 位点延迟到 5 秒微批落库成功后再提交；这里只把消息与 ack 一起进内存窗口
            aggregator.accumulate(event, payload, acknowledgment);
            log.debug("流式计算收到事件：type={}, school={}, user={}",
                    event.getEventType(), event.getSchoolName(), event.getUserId());
        } catch (Exception e) {
            // 单条脏消息不应阻塞后续消费，记录下来后跳过并提交位点
            log.warn("埋点消息解析失败，已跳过：{}", e.getMessage());
            acknowledgment.acknowledge();
        }
    }
}
