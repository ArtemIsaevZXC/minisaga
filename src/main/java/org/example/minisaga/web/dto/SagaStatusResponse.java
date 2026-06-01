package org.example.minisaga.web.dto;

import lombok.Builder;
import lombok.Value;
import org.example.minisaga.model.CompensationLogEntry;
import org.example.minisaga.model.SagaState;
import org.example.minisaga.model.SagaStatus;
import org.example.minisaga.model.StepLogEntry;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Ответ {@code GET /api/saga/{sagaId}/status} — снимок состояния и журналов саги.
 */
@Value
@Builder
public class SagaStatusResponse {

    /** Идентификатор саги. */
    String sagaId;

    /** Текущий статус жизненного цикла. */
    SagaStatus status;

    /** Текст ошибки при {@link SagaStatus#FAILED}; иначе {@code null}. */
    String errorMessage;

    /** Время принятия саги в обработку. */
    Instant createdAt;

    /** Время завершения; {@code null}, пока сага не завершена. */
    Instant finishedAt;

    /** Журнал выполнения прямых действий шагов. */
    List<StepLogEntry> stepLog;

    /** Журнал компенсирующих вызовов. */
    List<CompensationLogEntry> compensationLog;

    /**
     * Плоский бизнес-payload: итоговые данные транзакции для следующих шагов и компенсаций.
     */
    Map<String, Object> payload;

    /**
     * Дельта по шагам: только поля, появившиеся или изменившиеся на этом шаге
     * (без повторения {@code orderId} из предыдущих этапов).
     */
    Map<String, Map<String, Object>> stepOutputs;

    /**
     * Строит DTO из доменного состояния саги.
     *
     * @param state in-memory состояние из хранилища
     * @return ответ для REST API
     */
    public static SagaStatusResponse from(SagaState state) {
        return SagaStatusResponse.builder()
                .sagaId(state.getSagaId())
                .status(state.getStatus())
                .errorMessage(state.getErrorMessage())
                .createdAt(state.getCreatedAt())
                .finishedAt(state.getFinishedAt())
                .stepLog(state.getStepLog())
                .compensationLog(state.getCompensationLog())
                .payload(state.getPayload())
                .stepOutputs(state.getStepOutputs())
                .build();
    }
}
