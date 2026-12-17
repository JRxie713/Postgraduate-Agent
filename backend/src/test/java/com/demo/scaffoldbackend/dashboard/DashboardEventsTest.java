package com.demo.scaffoldbackend.dashboard;

import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.anyString;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class DashboardEventsTest {
    @SuppressWarnings("unchecked")
    KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);

    @Test
    void coalescesWritesAndRetriesFailedKafkaDelivery() {
        when(kafka.send(anyString(), anyString(), anyString()))
            .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("offline")))
            .thenReturn(CompletableFuture.<SendResult<String, String>>completedFuture(null));
        DashboardEvents events = new DashboardEvents(kafka);
        events.changed();
        events.changed();
        events.publish();
        events.publish();
        events.publish();
        verify(kafka, times(2)).send(DashboardEvents.TOPIC, "snapshot", "changed");
    }

    @Test
    @SuppressWarnings("unchecked")
    void snapshotsArePushedInitiallyAndOnKafkaEventsWithoutPolling() {
        Supplier<Object> snapshot = mock(Supplier.class);
        when(snapshot.get()).thenReturn(Map.of("totalUsers", 12));
        DashboardEvents events = new DashboardEvents(kafka);
        events.connect(snapshot, () -> true);
        events.flush();
        events.flush();
        verify(snapshot).get();
        events.consume("changed");
        events.consume("changed");
        events.flush();
        events.flush();
        verify(snapshot, times(2)).get();
    }

    @Test
    @SuppressWarnings("unchecked")
    void revokedSessionCannotReceiveSnapshots() {
        Supplier<Object> snapshot = mock(Supplier.class);
        DashboardEvents events = new DashboardEvents(kafka);
        events.connect(snapshot, () -> false);
        events.flush();
        events.consume("changed");
        events.flush();
        verify(snapshot, never()).get();
    }

    @Test
    @SuppressWarnings("unchecked")
    void disconnectedClientsAreRemovedAndNodesHaveIndependentConsumerGroups() {
        Supplier<Object> snapshot = mock(Supplier.class);
        when(snapshot.get()).thenThrow(new IllegalStateException("database offline"));
        DashboardEvents events = new DashboardEvents(kafka);
        events.connect(snapshot, () -> true);
        events.flush();
        events.consume("changed");
        events.flush();
        verify(snapshot).get();
        assertNotEquals(events.getNodeGroup(), new DashboardEvents(kafka).getNodeGroup());
    }
}
