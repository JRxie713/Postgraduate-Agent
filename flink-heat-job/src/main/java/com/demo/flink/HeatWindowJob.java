package com.demo.flink;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.flink.api.common.eventtime.WatermarkStrategy;
import org.apache.flink.api.common.functions.RichMapFunction;
import org.apache.flink.api.common.serialization.SimpleStringSchema;
import org.apache.flink.connector.kafka.source.KafkaSource;
import org.apache.flink.connector.kafka.source.enumerator.initializer.OffsetsInitializer;
import org.apache.flink.streaming.api.datastream.DataStream;
import org.apache.flink.streaming.api.environment.StreamExecutionEnvironment;
import org.apache.flink.streaming.api.functions.windowing.ProcessAllWindowFunction;
import org.apache.flink.streaming.api.windowing.assigners.TumblingProcessingTimeWindows;
import org.apache.flink.streaming.api.windowing.time.Time;
import org.apache.flink.streaming.api.windowing.windows.TimeWindow;
import org.apache.flink.util.Collector;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.Serializable;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 院校热度 Flink 旁路作业
 *
 * <p>为什么叫「旁路」：原有链路（Spring 的 HeatAggregatorService 5 秒微批）完全不动，
 * 本作业用独立消费组 school-analytics-flink 再消费一遍 school-behavior-events，
 * 把结果写到独立前缀 flink:heat:*。两条链路互不影响，还能在同一张表里对比结果，
 * 答辩时可以直接指着两列数字说「同一批事件，两种引擎，口径一致」。</p>
 *
 * <p>窗口语义：processing time 5 秒滚动窗口，全局窗口（windowAll）。
 * 选全局窗口是因为数据量很小，单并行度足够，而且窗口结果本身就是「这一批里各校多少分」，
 * 全局窗口能一次拿到整批数据，写 Redis 时只发一次网络请求。</p>
 */
public class HeatWindowJob {

    private static final Logger LOG = LoggerFactory.getLogger(HeatWindowJob.class);

    private static final DateTimeFormatter WINDOW_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.of("Asia/Shanghai"));

    public static void main(String[] args) throws Exception {
        Map<String, String> params = parseArgs(args);

        String bootstrap = params.getOrDefault("bootstrap", "127.0.0.1:9092");
        String topic = params.getOrDefault("topic", "school-behavior-events");
        String group = params.getOrDefault("group", "school-analytics-flink");
        String redisHost = params.getOrDefault("redisHost", "127.0.0.1");
        int redisPort = Integer.parseInt(params.getOrDefault("redisPort", "6379"));
        int windowSeconds = Integer.parseInt(params.getOrDefault("window", "5"));

        LOG.info("启动热度旁路作业：bootstrap={} topic={} group={} redis={}:{} 窗口={}s",
                bootstrap, topic, group, redisHost, redisPort, windowSeconds);

        StreamExecutionEnvironment env = StreamExecutionEnvironment.getExecutionEnvironment();
        // 单并行度：窗口是全局窗口，且数据量小，避免多并行度各自维护一份榜单
        env.setParallelism(1);
        // 打开 checkpoint，作业重启后能从上次位点继续消费；旁路作业不要求精确一次
        env.enableCheckpointing(10_000L);

        KafkaSource<String> source = KafkaSource.<String>builder()
                .setBootstrapServers(bootstrap)
                .setTopics(topic)
                .setGroupId(group)
                // 旁路只统计上线之后产生的事件，不回放历史，避免把昨天的数据算进来
                .setStartingOffsets(OffsetsInitializer.latest())
                .setValueOnlyDeserializer(new SimpleStringSchema())
                .build();

        DataStream<String> raw = env.fromSource(source, WatermarkStrategy.noWatermarks(), "school-behavior-events");

        DataStream<WindowResult> result = raw
                .map(new ParseEvent())
                .filter(event -> event != null && event.school != null && !event.school.isBlank())
                .windowAll(TumblingProcessingTimeWindows.of(Time.seconds(windowSeconds)))
                .process(new HeatWindowFunction())
                .name("heat-" + windowSeconds + "s-window");

        result.addSink(new RedisWindowSink(redisHost, redisPort))
                .name("redis-heat-sink");

        env.execute("school-heat-flink");
    }

    /** 命令行参数解析，写成 --key value 形式，方便 docker run 时覆盖 */
    private static Map<String, String> parseArgs(String[] args) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if (!arg.startsWith("--")) {
                continue;
            }
            String key = arg.substring(2);
            if (i + 1 < args.length && !args[i + 1].startsWith("--")) {
                map.put(key, args[++i]);
            } else {
                map.put(key, "true");
            }
        }
        return map;
    }

    /**
     * 事件体：只保留聚合需要的字段
     *
     * <p>必须实现 Serializable，Flink 在窗口里会把它序列化到状态后端。</p>
     */
    public static class HeatEvent implements Serializable {
        private static final long serialVersionUID = 1L;

        public String eventId;
        public String eventType;
        public String school;
        public String region;
        public int weight = 1;
    }

    /** 一个窗口的聚合结果，sink 直接照着写 Redis */
    public static class WindowResult implements Serializable {
        private static final long serialVersionUID = 1L;

        public String windowKey;
        public long totalScore;
        public long eventCount;
        public long schoolCount;
        public List<SchoolScore> schools = new ArrayList<>();
    }

    public static class SchoolScore implements Serializable {
        private static final long serialVersionUID = 1L;

        public String school;
        public long score;
        public long events;

        public SchoolScore() {
        }

        public SchoolScore(String school, long score, long events) {
            this.school = school;
            this.score = score;
            this.events = events;
        }
    }

    /**
     * 解析 JSON
     *
     * <p>脏消息直接返回 null 被 filter 掉，不抛异常中断作业——
     * 埋点接口偶发字段缺失不应该让整个流停摆。</p>
     */
    public static class ParseEvent extends RichMapFunction<String, HeatEvent> {
        private static final long serialVersionUID = 1L;

        private transient ObjectMapper mapper;

        @Override
        public void open(org.apache.flink.configuration.Configuration parameters) {
            mapper = new ObjectMapper();
        }

        @Override
        public HeatEvent map(String json) {
            try {
                JsonNode node = mapper.readTree(json);
                HeatEvent event = new HeatEvent();
                event.eventId = text(node, "eventId");
                event.eventType = text(node, "eventType");
                event.school = text(node, "schoolName");
                if (event.school == null || event.school.isBlank()) {
                    event.school = text(node, "school");
                }
                event.region = text(node, "region");
                event.weight = node.hasNonNull("weight") ? node.get("weight").asInt(1) : 1;
                return event;
            } catch (Exception e) {
                LOG.warn("跳过无法解析的事件：{}", e.getMessage());
                return null;
            }
        }

        private String text(JsonNode node, String field) {
            return node.hasNonNull(field) ? node.get(field).asText("") : "";
        }
    }

    /**
     * 全局窗口聚合：5 秒内所有事件按院校合并分数与条数
     *
     * <p>选择 ProcessAllWindowFunction 而不是增量 AggregateFunction，
     * 是因为要在窗口结束时一次性拿到全量分布（含院校数量、总分数），
     * 增量聚合拿不到「有多少所院校」这个跨 key 的指标。数据量小，全量遍历没有性能问题。</p>
     */
    public static class HeatWindowFunction
            extends ProcessAllWindowFunction<HeatEvent, WindowResult, TimeWindow> {

        private static final long serialVersionUID = 1L;

        @Override
        public void process(Context context, Iterable<HeatEvent> elements, Collector<WindowResult> out) {
            Map<String, long[]> bySchool = new LinkedHashMap<>();
            long total = 0;
            long count = 0;
            for (HeatEvent event : elements) {
                long[] pair = bySchool.computeIfAbsent(event.school, k -> new long[]{0, 0});
                pair[0] += Math.max(1, event.weight);
                pair[1] += 1;
                total += Math.max(1, event.weight);
                count++;
            }
            if (count == 0) {
                return;
            }
            WindowResult result = new WindowResult();
            result.windowKey = WINDOW_FMT.format(Instant.ofEpochMilli(context.window().getEnd()));
            result.totalScore = total;
            result.eventCount = count;
            result.schoolCount = bySchool.size();
            bySchool.forEach((school, pair) -> result.schools.add(new SchoolScore(school, pair[0], pair[1])));
            result.schools.sort((a, b) -> Long.compare(b.score, a.score));
            out.collect(result);
        }
    }
}
