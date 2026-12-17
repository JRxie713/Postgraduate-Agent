package com.demo.scaffoldbackend.dashboard;

import com.demo.scaffoldbackend.config.JwtUtil;
import com.demo.scaffoldbackend.controller.DashboardController;
import com.demo.scaffoldbackend.learning.LearningStatisticsService;
import io.jsonwebtoken.Jwts;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.context.annotation.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.kafka.annotation.EnableKafka;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;

/** Opt-in transport test: real local Kafka -> production listener -> both HTTP SSE responses. */
@EnabledIfSystemProperty(named = "dashboard.live", matches = "true")
class DashboardKafkaLiveTest {
    @Configuration
    @EnableKafka
    @Import(DashboardEvents.class)
    static class KafkaConfig {
        @Bean
        KafkaAdmin admin() {
            return new KafkaAdmin(Map.of("bootstrap.servers", "127.0.0.1:9092"));
        }

        @Bean
        NewTopic topic() {
            return TopicBuilder.name(DashboardEvents.TOPIC).partitions(1).replicas(1).build();
        }

        @Bean
        KafkaTemplate<String, String> kafka() {
            return new KafkaTemplate<>(new DefaultKafkaProducerFactory<>(
                Map.of("bootstrap.servers", "127.0.0.1:9092", "max.block.ms", 10000),
                new StringSerializer(), new StringSerializer()
            ));
        }

        @Bean
        ConcurrentKafkaListenerContainerFactory<String, String> kafkaListenerContainerFactory() {
            var factory = new ConcurrentKafkaListenerContainerFactory<String, String>();
            factory.setConsumerFactory(new DefaultKafkaConsumerFactory<>(
                Map.of("bootstrap.servers", "127.0.0.1:9092", "auto.offset.reset", "latest"),
                new StringDeserializer(), new StringDeserializer()
            ));
            return factory;
        }
    }

    @Test
    @Timeout(45)
    @SuppressWarnings("unchecked")
    void kafkaEventPushesFreshSnapshotsToBothDashboardStreams() throws Exception {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.setAllowCircularReferences(false);
            context.register(KafkaConfig.class);
            context.refresh();
            var events = context.getBean(DashboardEvents.class);
            var registry = context.getBean(KafkaListenerEndpointRegistry.class);
            long deadline = System.currentTimeMillis() + 15000;
            while (registry.getListenerContainers().stream().anyMatch(container ->
                container.getAssignedPartitions() == null || container.getAssignedPartitions().isEmpty())) {
                assertTrue(System.currentTimeMillis() < deadline, "Kafka listener did not acquire a partition");
                Thread.sleep(50);
            }
            var dashboard = mock(DashboardController.class);
            var learning = mock(LearningStatisticsService.class);
            var jwt = mock(JwtUtil.class);
            var redis = mock(StringRedisTemplate.class);
            ValueOperations<String, String> values = mock(ValueOperations.class);
            when(redis.opsForValue()).thenReturn(values);
            when(values.get("auth:session:1")).thenReturn("admin-token");
            when(values.get("auth:session:2")).thenReturn("student-token");
            when(jwt.parse("admin-token")).thenReturn(Jwts.claims().subject("1").build());
            when(jwt.parse("student-token")).thenReturn(Jwts.claims().subject("2").build());
            AtomicInteger version = new AtomicInteger(1);
            when(dashboard.adminSummary()).thenAnswer(call -> Map.of("adminVersion", version.get()));
            when(learning.summary(2, 7, YearMonth.of(2026, 12)))
                .thenAnswer(call -> Map.of("studentVersion", version.get()));
            var mvc = MockMvcBuilders.standaloneSetup(
                new DashboardStreamController(events, dashboard, learning, jwt, redis)
            ).build();
            var admin = mvc.perform(get("/api/realtime/admin")
                .principal(new UsernamePasswordAuthenticationToken("1", null, List.of()))
                .header("Authorization", "Bearer admin-token"))
                .andExpect(request().asyncStarted()).andReturn();
            var student = mvc.perform(get("/api/realtime/learning?month=2026-12")
                .principal(new UsernamePasswordAuthenticationToken("2", null, List.of()))
                .header("Authorization", "Bearer student-token"))
                .andExpect(request().asyncStarted()).andReturn();
            events.flush();
            deadline = System.currentTimeMillis() + 5000;
            while (!admin.getResponse().getContentAsString().contains("\"adminVersion\":1")
                || !student.getResponse().getContentAsString().contains("\"studentVersion\":1")) {
                assertTrue(System.currentTimeMillis() < deadline, "Initial SSE snapshots were not delivered");
                Thread.sleep(20);
            }
            assertTrue(admin.getResponse().getContentAsString().contains("\"adminVersion\":1"));
            assertTrue(student.getResponse().getContentAsString().contains("\"studentVersion\":1"));

            version.set(2);
            events.changed();
            events.publish();
            deadline = System.currentTimeMillis() + 10000;
            while (!admin.getResponse().getContentAsString().contains("\"adminVersion\":2")
                || !student.getResponse().getContentAsString().contains("\"studentVersion\":2")) {
                assertTrue(System.currentTimeMillis() < deadline, "Kafka event did not update both SSE streams");
                events.flush();
                Thread.sleep(50);
            }
            assertFalse(student.getResponse().getContentAsString().contains("adminVersion"));
            assertFalse(admin.getResponse().getContentAsString().contains("studentVersion"));
            when(values.get(anyString())).thenReturn(null);
            events.consume("changed");
            events.flush();
        }
    }
}
