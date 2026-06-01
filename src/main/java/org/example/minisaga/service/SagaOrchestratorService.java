package org.example.minisaga.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.minisaga.config.SagaProperties;
import org.example.minisaga.exception.ParticipantHttpException;
import org.example.minisaga.exception.QueueFullException;
import org.example.minisaga.exception.SagaNotFoundException;
import org.example.minisaga.model.CompletedStepRecord;
import org.example.minisaga.model.ExecuteSagaRequest;
import org.example.minisaga.model.SagaState;
import org.example.minisaga.model.SagaStatus;
import org.example.minisaga.model.SagaStep;
import org.example.minisaga.model.StepLogEntry;
import org.example.minisaga.web.dto.SagaExecutionResponse;
import org.example.minisaga.web.dto.SagaStatsResponse;
import org.example.minisaga.web.dto.SagaStatusResponse;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Центральный сервис оркестрации Saga.
 * <p>
 * Отвечает за постановку саг в {@link QueueManager}, последовательное выполнение шагов,
 * накопление payload, обновление {@link SagaState}, запуск компенсаций и сбор статистики.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SagaOrchestratorService {

    private final ConcurrentHashMap<String, SagaState> sagaStore;
    private final QueueManager queueManager;
    private final SagaStepExecutor stepExecutor;
    private final CompensationService compensationService;
    private final SagaRetentionService retentionService;
    private final SagaProperties properties;
    private final ObjectMapper objectMapper;

    private final AtomicLong totalSubmitted = new AtomicLong();
    private final AtomicLong totalCompleted = new AtomicLong();
    private final AtomicLong totalFailed = new AtomicLong();

    /**
     * Принимает сагу к выполнению: создаёт состояние и ставит задачу в очередь/пул.
     *
     * @param request идентификатор, шаги и начальный payload
     * @return future с итогом выполнения
     */
    public CompletableFuture<SagaExecutionResponse> executeAsync(ExecuteSagaRequest request) {
        String sagaId = request.getSagaId();
        if (sagaStore.containsKey(sagaId)) {
            return CompletableFuture.failedFuture(
                    new IllegalArgumentException("Сага с id уже существует: " + sagaId)
            );
        }

        if (queueManager.isDisabled()) {
            return CompletableFuture.failedFuture(new QueueFullException());
        }

        SagaState state = new SagaState(sagaId, request.getSteps(), objectMapper, request.getPayload());
        sagaStore.put(sagaId, state);
        totalSubmitted.incrementAndGet();

        try {
            return queueManager.submit(() -> runSaga(state));
        } catch (QueueFullException e) {
            sagaStore.remove(sagaId);
            return CompletableFuture.failedFuture(e);
        }
    }

    /**
     * Запускает сагу по именованному шаблону из {@link SagaProperties#getTemplates()}.
     *
     * @param templateName ключ шаблона в YAML
     * @param sagaId       идентификатор новой саги
     * @param payload      начальный payload (может быть {@code null})
     * @return future с итогом выполнения
     */
    public CompletableFuture<SagaExecutionResponse> executeTemplateAsync(
            String templateName,
            String sagaId,
            Map<String, Object> payload
    ) {
        SagaProperties.Template template = properties.getTemplates().get(templateName);
        if (template == null || template.getSteps().isEmpty()) {
            return CompletableFuture.failedFuture(
                    new IllegalArgumentException("Шаблон не найден или пуст: " + templateName)
            );
        }
        ExecuteSagaRequest request = ExecuteSagaRequest.builder()
                .sagaId(sagaId)
                .steps(template.getSteps())
                .payload(payload)
                .build();
        return executeAsync(request);
    }

    /**
     * Возвращает текущее состояние и журналы саги.
     *
     * @param sagaId идентификатор саги
     * @return DTO для REST
     * @throws SagaNotFoundException если сага отсутствует в хранилище
     */
    public SagaStatusResponse getStatus(String sagaId) {
        SagaState state = sagaStore.get(sagaId);
        if (state == null) {
            throw new SagaNotFoundException(sagaId);
        }
        return SagaStatusResponse.from(state);
    }

    /**
     * Возвращает агрегированную статистику оркестратора и очереди.
     *
     * @return счётчики submitted/finished/queued/active и др.
     */
    public SagaStatsResponse getStats() {
        long completed = totalCompleted.get();
        long failed = totalFailed.get();
        return SagaStatsResponse.builder()
                .totalSubmitted(totalSubmitted.get())
                .totalFinished(completed + failed)
                .queued(queueManager.getQueuedCount())
                .active(queueManager.getActiveCount())
                .completed(completed)
                .failed(failed)
                .stored(sagaStore.size())
                .build();
    }

    /**
     * @return карта доступных YAML-шаблонов саг
     */
    public Map<String, SagaProperties.Template> listTemplates() {
        return properties.getTemplates();
    }

    private SagaExecutionResponse runSaga(SagaState state) {
        String sagaId = state.getSagaId();
        state.setStatus(SagaStatus.EXECUTING);
        log.info("Saga {} started, steps={}, payload={}", sagaId, state.getSteps().size(), state.getPayload());

        try {
            for (SagaStep step : state.getSteps()) {
                executeOneStep(state, step);
                state.addCompletedStep(CompletedStepRecord.builder()
                        .step(step)
                        .payloadSnapshot(state.getContext().snapshot())
                        .build());
            }
            state.setStatus(SagaStatus.COMPLETED);
            state.setFinishedAt(Instant.now());
            totalCompleted.incrementAndGet();
            retentionService.onSagaFinished(state);
            log.info("Saga {} completed, payload={}", sagaId, state.getPayload());
            return SagaExecutionResponse.ok(sagaId, "Все шаги выполнены успешно");
        } catch (Exception e) {
            state.setStatus(SagaStatus.FAILED);
            state.setErrorMessage(e.getMessage());
            state.setFinishedAt(Instant.now());
            totalFailed.incrementAndGet();
            log.warn("Saga {} failed: {}", sagaId, e.getMessage());

            compensationService.compensateAsync(sagaId);

            return SagaExecutionResponse.failed(sagaId, e.getMessage());
        }
    }

    private void executeOneStep(SagaState state, SagaStep step) {
        int maxAttempts = properties.getRetry().getMaxAttempts();
        try {
            StepHttpResult result = stepExecutor.executeAction(step, state.getContext());
            Map<String, Object> stepDelta = state.getContext().absorbSuccessResponse(step.getStepId(), result.body());
            state.addStepLog(StepLogEntry.builder()
                    .stepId(step.getStepId())
                    .success(true)
                    .message(formatStepMessage(stepDelta))
                    .httpStatus(result.httpStatus())
                    .attempt(maxAttempts)
                    .build());
        } catch (ParticipantHttpException e) {
            state.addStepLog(StepLogEntry.builder()
                    .stepId(step.getStepId())
                    .success(false)
                    .message(e.getMessage())
                    .httpStatus(e.getHttpStatus())
                    .attempt(maxAttempts)
                    .build());
            throw e;
        } catch (Exception e) {
            state.addStepLog(StepLogEntry.builder()
                    .stepId(step.getStepId())
                    .success(false)
                    .message(e.getMessage())
                    .httpStatus(0)
                    .attempt(maxAttempts)
                    .build());
            throw e;
        }
    }

    private String formatStepMessage(Map<String, Object> stepDelta) {
        if (stepDelta == null || stepDelta.isEmpty()) {
            return "OK";
        }
        try {
            return objectMapper.writeValueAsString(stepDelta);
        } catch (Exception e) {
            return stepDelta.toString();
        }
    }
}
