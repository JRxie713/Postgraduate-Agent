package com.demo.scaffoldbackend.schoolanalytics.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.kafka.autoconfigure.KafkaProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.ConsumerFactory;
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

    /** 第 5 组专用消费者工厂：显式关闭 enable.auto.commit */
    @Bean
    public ConsumerFactory<String, String> schoolAnalyticsConsumerFactory(KafkaProperties kafkaProperties) {
        Map<String, Object> props = kafkaProperties.buildConsumerProperties();
        props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
        return new DefaultKafkaConsumerFactory<>(props, new StringDeserializer(), new StringDeserializer());
    }

    /** 手动提交位点的监听容器工厂，供 SchoolHeatStreamConsumer 使用 */
    @Bean
    public ConcurrentKafkaListenerContainerFactory<String, String> schoolAnalyticsKafkaListenerContainerFactory(
            @Qualifier("schoolAnalyticsConsumerFactory") ConsumerFactory<String, String> consumerFactory) {
        ConcurrentKafkaListenerContainerFactory<String, String> factory =
                new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(consumerFactory);
        factory.getContainerProperties().setAckMode(ContainerProperties.AckMode.MANUAL_IMMEDIATE);
        factory.getContainerProperties().setSyncCommits(true);
        return factory;
    }
}
