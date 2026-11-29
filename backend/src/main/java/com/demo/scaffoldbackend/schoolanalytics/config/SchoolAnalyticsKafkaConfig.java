package com.demo.scaffoldbackend.schoolanalytics.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/**
 * 第 5 组 Kafka 主题注册
 *
 * <p>单独建配置类，不修改公共的 KafkaTopicConfig，避免和组员冲突。
 * 主题 3 分区、1 副本，适配本地单机 Docker 环境。</p>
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
}
