package org.example.minisaga.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.minisaga.config.SagaProperties;
import org.example.minisaga.exception.ParticipantHttpException;
import org.example.minisaga.model.CompensationLogEntry;
import org.example.minisaga.model.CompletedStepRecord;
import org.example.minisaga.model.SagaState;
import org.example.minisaga.model.SagaStatus;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Сервис асинхронных компенсаций (откатов) Saga.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CompensationService {

    private final SagaStepExecutor stepExecutor;
    private final SagaProperties properties;
    private final ConcurrentHashMap<String, SagaState> sagaStore;
    private final SagaRetentionService retentionService;

    /**
     * Запускает компенсации для успешно выполненных шагов в обратном порядке.
     *
     * @param sagaId идентификатор саги
     * @return завершённый future
     */
    @Async("compensationExecutor")
    public CompletableFuture<Void> compensateAsync(String sagaId) {
        SagaState state = sagaStore.get(sagaId);
        if (state == null) {
            return CompletableFuture.completedFuture(null);
        }
        state.setStatus(SagaStatus.COMPENSATING);

        List<CompletedStepRecord> toCompensate = new ArrayList<>(state.getCompletedSteps());
        Collections.reverse(toCompensate);

        SagaProperties.Compensation compSettings = properties.getCompensation();

        for (CompletedStepRecord record : toCompensate) {
            boolean ok = false;
            String message = "";
            int httpStatus = 0;
            int attemptsUsed = compSettings.getMaxAttempts();
            try {
                StepHttpResult result = stepExecutor.executeCompensationWithSettings(
                        sagaId,
                        record.getStep(),
                        record.getPayloadSnapshot(),
                        compSettings
                );
                ok = true;
                message = result.body() != null ? result.body() : "OK";
                httpStatus = result.httpStatus();
                attemptsUsed = 1;
            } catch (ParticipantHttpException e) {
                message = e.getMessage();
                httpStatus = e.getHttpStatus();
            } catch (Exception e) {
                message = e.getMessage();
            }
            state.addCompensationLog(CompensationLogEntry.builder()
                    .stepId(record.getStep().getStepId())
                    .success(ok)
                    .message(message)
                    .httpStatus(httpStatus)
                    .attempt(attemptsUsed)
                    .build());
            log.info("Compensation saga={} step={} success={} httpStatus={}",
                    sagaId, record.getStep().getStepId(), ok, httpStatus);
        }

        state.setStatus(SagaStatus.COMPENSATED);
        state.setFinishedAt(Instant.now());
        retentionService.onSagaFinished(state);
        return CompletableFuture.completedFuture(null);
    }
}
