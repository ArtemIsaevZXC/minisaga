package org.example.minisaga.web.dto;

import lombok.Builder;
import lombok.Value;

/**
 * Ответ на запуск саги ({@code POST /api/saga/execute}, {@code POST /api/saga/template/...}).
 */
@Value
@Builder
public class SagaExecutionResponse {

    /** Идентификатор саги. */
    String sagaId;

    /** {@code true}, если все шаги выполнены без ошибки. */
    boolean success;

    /** Человекочитаемое сообщение об итоге или ошибке. */
    String message;

    /**
     * Формирует успешный ответ.
     *
     * @param sagaId  идентификатор саги
     * @param message описание успеха
     * @return DTO с {@code success = true}
     */
    public static SagaExecutionResponse ok(String sagaId, String message) {
        return SagaExecutionResponse.builder()
                .sagaId(sagaId)
                .success(true)
                .message(message)
                .build();
    }

    /**
     * Формирует ответ об ошибке выполнения саги.
     *
     * @param sagaId  идентификатор саги (может быть пустым при ошибке до старта)
     * @param message описание ошибки
     * @return DTO с {@code success = false}
     */
    public static SagaExecutionResponse failed(String sagaId, String message) {
        return SagaExecutionResponse.builder()
                .sagaId(sagaId)
                .success(false)
                .message(message)
                .build();
    }
}
