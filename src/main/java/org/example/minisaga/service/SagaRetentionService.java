package org.example.minisaga.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.minisaga.config.SagaProperties;
import org.example.minisaga.config.SagaRetentionPolicy;
import org.example.minisaga.model.SagaState;
import org.example.minisaga.model.SagaStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Удаление завершённых саг из in-memory хранилища по политике {@link SagaProperties#getStorage()}.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SagaRetentionService {

    private final ConcurrentHashMap<String, SagaState> sagaStore;
    private final SagaProperties properties;

    /**
     * Вызывается после перехода саги в финальный статус ({@link SagaStatus#COMPLETED} или {@link SagaStatus#COMPENSATED}).
     *
     * @param state состояние саги с установленным {@link SagaState#getFinishedAt()}
     */
    public void onSagaFinished(SagaState state) {
        if (properties.getStorage().getRetention() == SagaRetentionPolicy.IMMEDIATE) {
            if (sagaStore.remove(state.getSagaId()) != null) {
                log.debug("Saga {} removed from store (immediate retention)", state.getSagaId());
            }
        }
    }

    /**
     * Периодически удаляет саги в финальном статусе, у которых истёк TTL после {@code finishedAt}.
     */
    @Scheduled(fixedDelayString = "${saga.storage.cleanup-interval-ms:60000}")
    public void cleanupExpired() {
        if (properties.getStorage().getRetention() != SagaRetentionPolicy.TTL) {
            return;
        }
        Duration ttl = properties.getStorage().getTtlAfterFinal();
        if (ttl.isZero() || ttl.isNegative()) {
            return;
        }
        Instant now = Instant.now();
        int removed = 0;
        for (var entry : sagaStore.entrySet()) {
            SagaState state = entry.getValue();
            if (!state.getStatus().isFinal()) {
                continue;
            }
            Instant finishedAt = state.getFinishedAt();
            if (finishedAt == null) {
                continue;
            }
            if (finishedAt.plus(ttl).isBefore(now)) {
                if (sagaStore.remove(entry.getKey(), state)) {
                    removed++;
                }
            }
        }
        if (removed > 0) {
            log.info("TTL cleanup: removed {} finished saga(s), store size={}", removed, sagaStore.size());
        }
    }
}
