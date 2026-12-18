package com.demo.scaffoldbackend.schoolanalytics.kafka;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.ListOffsetsResult;
import org.apache.kafka.clients.admin.OffsetSpec;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.TopicPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.kafka.autoconfigure.KafkaProperties;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * 消费堆积（Consumer Lag）巡检器
 *
 * <p>每 30 秒用 AdminClient 对比消费组已提交位点与各分区最新位点，得到每个分区的
 * 未消费消息数；汇总后供「运行链路」页面展示，超过阈值打 WARN 告警，作为堆积治理的
 * 观测入口。堆积的处理手段：本主题 3 分区、消费并发度 3，分区/并发扩容即可水平扩展；
 * 反复失败的坏消息由聚合器转入死信主题，不会卡住整个消费组。</p>
 */
@Service
public class ConsumerLagMonitor {

    private static final Logger log = LoggerFactory.getLogger(ConsumerLagMonitor.class);

    /** 单组堆积超过该阈值打 WARN，仅用于演示观测，生产可接监控告警 */
    private static final long LAG_WARN_THRESHOLD = 1000L;

    private static final long ADMIN_TIMEOUT_SECONDS = 10L;

    /** 与主题分区数保持一致；固定分区集合，避免巡检时再调 describeTopics */
    private static final int PARTITION_COUNT = 3;

    private final KafkaProperties kafkaProperties;

    private AdminClient admin;

    /** 最近一次巡检到的未消费消息总数 */
    private volatile long totalLag;

    /** 最近一次巡检中存在积压的分区数 */
    private volatile int lagPartitions;

    /** 最近一次巡检时间（epoch 毫秒），0 表示还没巡检过 */
    private volatile long lastCheckAt;

    public ConsumerLagMonitor(KafkaProperties kafkaProperties) {
        this.kafkaProperties = kafkaProperties;
    }

    @PostConstruct
    void initAdminClient() {
        Map<String, Object> config = new HashMap<>();
        config.put(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG,
                String.join(",", kafkaProperties.getBootstrapServers()));
        config.put(AdminClientConfig.CLIENT_ID_CONFIG, "school-analytics-lag-monitor");
        this.admin = AdminClient.create(config);
    }

    /** 定时巡检消费组 lag；Broker 未启动时只记 debug，不阻断应用启动 */
    @Scheduled(fixedDelay = 30_000L, initialDelay = 15_000L)
    public void measure() {
        if (admin == null) {
            return;
        }
        try {
            Set<TopicPartition> partitions = IntStream.range(0, PARTITION_COUNT)
                    .mapToObj(p -> new TopicPartition(SchoolBehaviorProducer.TOPIC, p))
                    .collect(Collectors.toSet());

            Map<TopicPartition, OffsetAndMetadata> committed = admin
                    .listConsumerGroupOffsets(SchoolHeatStreamConsumer.GROUP_ID)
                    .partitionsToOffsetAndMetadata()
                    .get(ADMIN_TIMEOUT_SECONDS, TimeUnit.SECONDS);

            Map<TopicPartition, ListOffsetsResult.ListOffsetsResultInfo> ends = admin
                    .listOffsets(partitions.stream().collect(
                            Collectors.toMap(Function.identity(), tp -> OffsetSpec.latest())))
                    .all()
                    .get(ADMIN_TIMEOUT_SECONDS, TimeUnit.SECONDS);

            long lag = 0L;
            int backlogged = 0;
            for (TopicPartition tp : partitions) {
                ListOffsetsResult.ListOffsetsResultInfo endInfo = ends.get(tp);
                if (endInfo == null) {
                    continue;
                }
                long endOffset = endInfo.offset();
                OffsetAndMetadata metadata = committed == null ? null : committed.get(tp);
                long committedOffset = metadata == null ? 0L : metadata.offset();
                long partitionLag = Math.max(0L, endOffset - committedOffset);
                lag += partitionLag;
                if (partitionLag > 0) {
                    backlogged++;
                }
            }

            this.totalLag = lag;
            this.lagPartitions = backlogged;
            this.lastCheckAt = System.currentTimeMillis();

            if (lag >= LAG_WARN_THRESHOLD) {
                log.warn("Kafka 消费堆积告警：group={}, topic={}, totalLag={}, backloggedPartitions={}",
                        SchoolHeatStreamConsumer.GROUP_ID, SchoolBehaviorProducer.TOPIC, lag, backlogged);
            } else {
                log.debug("Kafka 消费 lag 巡检：group={}, totalLag={}, backloggedPartitions={}",
                        SchoolHeatStreamConsumer.GROUP_ID, lag, backlogged);
            }
        } catch (Exception e) {
            // Broker 暂时不可用或主题未创建时，巡检失败不影响业务消费
            log.debug("消费 lag 巡检失败（Broker 未启动时可忽略）：{}", e.getMessage());
        }
    }

    /** 最近一次巡检到的未消费消息总数 */
    public long totalLag() {
        return totalLag;
    }

    /** 最近一次巡检中存在积压的分区数 */
    public int lagPartitions() {
        return lagPartitions;
    }

    /** 最近一次巡检时间（epoch 毫秒），0 表示还没巡检过 */
    public long lastCheckAt() {
        return lastCheckAt;
    }

    @PreDestroy
    void closeAdminClient() {
        if (admin != null) {
            admin.close();
        }
    }
}
