package com.demo.scaffoldbackend.schoolanalytics.config;

import com.demo.scaffoldbackend.schoolanalytics.kafka.SchoolBehaviorProducer;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.kafka.autoconfigure.KafkaProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.listener.ContainerProperties;

import java.util.Map;

/**
 * 第 5 组 Kafka 主题注册与消费端配置
 *
 * <p>单独建配置类，不修改公共的 KafkaTopicConfig，避免和组员冲突。
 * 主题 3 分区、1 副本，适配本地单机 Docker 环境。</p>
 *
 * <p>消费端关闭自动提交位点，改为 MANUAL_IMMEDIATE：事件先进入内存窗口，
 * 等 5 秒微批真正落库成功后再 acknowledge，避免「位点已提交、进程崩溃、事件丢失」。</p>
 */
@Configuration
public class SchoolAnalyticsKafkaConfig {

    @Bean
    public NewTopic schoolBehaviorEventsTopic() {
        return TopicBuilder.name("school-behavior-events")
                .partitions(3)
                .replicas(1)
                .build();
    }

    /** 死信主题：消费重试超过上限的事件转存，与主主题隔离，不阻塞主链路 */
    @Bean
    public NewTopic schoolBehaviorEventsDlqTopic() {
        return TopicBuilder.name(SchoolBehaviorProducer.DLQ_TOPIC)
                .partitions(3)
                .replicas(1)
                .build();
    }

    /**
     * 第 5 组专用监听容器工厂。
     *
     * <p>这里刻意不把 ConsumerFactory 暴露成 Bean：一旦应用里存在自定义 ConsumerFactory，
     * Boot 的 KafkaAutoConfiguration 就不会再创建默认 kafkaConsumerFactory，
     * StudyCheckinKafkaConsumer / SchoolHeatKafkaConsumer 会被动共用本组的
     * enable.auto.commit=false 配置。把 ConsumerFactory 只作为本工厂的内部对象，
     * 既保住本组的 MANUAL_IMMEDIATE，也让其它消费模块继续走 Boot 默认工厂。</p>
     */
    @Bean
    public ConcurrentKafkaListenerContainerFactory<String, String> schoolAnalyticsKafkaListenerContainerFactory(
            KafkaProperties kafkaProperties,
            @Value("${school-analytics.kafka.concurrency:3}") int concurrency,
            @Value("${school-analytics.kafka.max-poll-records:20}") int maxPollRecords) {
        Map<String, Object> props = kafkaProperties.buildConsumerProperties();
        props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
        // 限制单次 poll 拉取条数：堆积时单批窗口不至于过大，配合 5 秒微批控制落库节奏
        props.put(ConsumerConfig.MAX_POLL_RECORDS_CONFIG, maxPollRecords);

        ConcurrentKafkaListenerContainerFactory<String, String> factory =
                new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(new DefaultKafkaConsumerFactory<>(
                props, new StringDeserializer(), new StringDeserializer()));
        // 并发度与主题分区数对齐；分区扩容后只需调大并发度即可水平扩展消费能力
        factory.setConcurrency(Math.max(1, concurrency));
        factory.getContainerProperties().setAckMode(ContainerProperties.AckMode.MANUAL_IMMEDIATE);
        factory.getContainerProperties().setSyncCommits(true);
        return factory;
    }
}
