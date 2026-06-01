package org.example.minisaga.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.minisaga.config.SagaProperties;
import org.example.minisaga.config.SagaRetentionPolicy;
import org.example.minisaga.model.SagaState;
import org.example.minisaga.model.SagaStatus;
import org.example.minisaga.model.SagaStep;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;

class SagaRetentionServiceTest {

    @Test
    @DisplayName("IMMEDIATE: сага удаляется сразу после финального статуса")
    void onSagaFinished_immediate_removesFromStore() {
        ConcurrentHashMap<String, SagaState> store = new ConcurrentHashMap<>();
        SagaProperties properties = new SagaProperties();
        properties.getStorage().setRetention(SagaRetentionPolicy.IMMEDIATE);

        SagaRetentionService retention = new SagaRetentionService(store, properties);
        SagaState state = new SagaState("s-1", List.of(step()), new ObjectMapper(), null);
        state.setStatus(SagaStatus.COMPLETED);
        state.setFinishedAt(Instant.now());
        store.put("s-1", state);

        retention.onSagaFinished(state);

        assertThat(store).doesNotContainKey("s-1");
    }

    @Test
    @DisplayName("TTL: шедулер удаляет сагу после истечения ttl-after-final")
    void cleanupExpired_ttl_removesOldFinalSagas() {
        ConcurrentHashMap<String, SagaState> store = new ConcurrentHashMap<>();
        SagaProperties properties = new SagaProperties();
        properties.getStorage().setRetention(SagaRetentionPolicy.TTL);
        properties.getStorage().setTtlAfterFinal(Duration.ofSeconds(1));

        SagaRetentionService retention = new SagaRetentionService(store, properties);

        SagaState old = new SagaState("old", List.of(step()), new ObjectMapper(), null);
        old.setStatus(SagaStatus.COMPLETED);
        old.setFinishedAt(Instant.now().minus(Duration.ofMinutes(5)));
        store.put("old", old);

        SagaState fresh = new SagaState("fresh", List.of(step()), new ObjectMapper(), null);
        fresh.setStatus(SagaStatus.COMPLETED);
        fresh.setFinishedAt(Instant.now());
        store.put("fresh", fresh);

        retention.cleanupExpired();

        assertThat(store).doesNotContainKey("old");
        assertThat(store).containsKey("fresh");
    }

    private static SagaStep step() {
        return SagaStep.builder()
                .stepId("a")
                .actionUrl("http://localhost/a")
                .compensationUrl("http://localhost/c")
                .timeoutSeconds(5)
                .build();
    }
}
