package com.demo.scaffoldbackend.schoolanalytics.service;

import com.demo.scaffoldbackend.mapper.SchoolBehaviorEventMapper;
import com.demo.scaffoldbackend.mapper.SchoolHeatStatMapper;
import com.demo.scaffoldbackend.schoolanalytics.kafka.SchoolBehaviorEvent;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDate;
import java.time.ZoneId;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class BehaviorFeatureTest {
    @Test
    void committedBehaviorUpdatesIsolatedFeaturesAndReplayDoesNotDoubleInterest() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class, RETURNS_DEEP_STUBS);
        SchoolBehaviorEventMapper events = mock(SchoolBehaviorEventMapper.class);
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        when(events.insertIgnore(any())).thenReturn(1, 1, 0);
        HeatAggregatorService aggregator = new HeatAggregatorService(redis, mock(SchoolHeatStatMapper.class),
                events, new ObjectMapper(), mock(KafkaTemplate.class), transactions);
        SchoolBehaviorEvent favorite = event("event-1", 7, "B校", "FAVORITE", 5);
        SchoolBehaviorEvent view = event("event-2", 8, "A校", "VIEW", 1);
        Acknowledgment ack = mock(Acknowledgment.class);
        aggregator.accumulate(favorite, "{}", ack);
        aggregator.accumulate(view, "{}", ack);
        aggregator.flush();
        String day = LocalDate.now(ZoneId.of("Asia/Shanghai")).toString();
        verify(redis.opsForZSet()).incrementScore("school:analytics:user:schools:7:" + day, "B校", 5D);
        verify(redis.opsForZSet()).incrementScore("school:analytics:user:schools:8:" + day, "A校", 1D);
        verify(redis.opsForHash()).put(eq("school:analytics:user:counters:7:" + day), eq("UPDATED_AT"), anyString());
        verify(ack, times(2)).acknowledge();
        assertTrue(aggregator.lastFlushAt() > 0);
        aggregator.accumulate(favorite, "{}", ack);
        aggregator.flush();
        verify(redis.opsForZSet(), times(1)).incrementScore("school:analytics:user:schools:7:" + day, "B校", 5D);
        verify(ack, times(3)).acknowledge();
    }

    SchoolBehaviorEvent event(String id, int user, String school, String type, int weight) {
        SchoolBehaviorEvent event = new SchoolBehaviorEvent(); event.setEventId(id); event.setUserId(user);
        event.setSchoolName(school); event.setEventType(type); event.setWeight(weight);
        event.setEventTime(System.currentTimeMillis()); return event;
    }
}
