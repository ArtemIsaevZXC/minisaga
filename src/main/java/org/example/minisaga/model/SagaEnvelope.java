package org.example.minisaga.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Стандартное тело HTTP-запроса от оркестратора к участнику Saga.
 * <p>
 * Участник обязан отвечать HTTP {@code 2xx} при успехе и {@code 4xx}/{@code 5xx} при ошибке.
 * В теле ответа рекомендуется возвращать обновлённый {@code payload} для следующих шагов.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SagaEnvelope {

    /** Идентификатор саги. */
    private String sagaId;

    /** Идентификатор текущего шага. */
    private String stepId;

    /**
     * Накопленные данные транзакции (входные + результаты предыдущих шагов).
     */
    @Builder.Default
    private Map<String, Object> payload = new LinkedHashMap<>();
}
