package org.example.minisaga.model;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * Описание одного шага распределённой транзакции Saga.
 * <p>
 * Для каждого шага задаётся URL прямого действия и URL компенсации (отката).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SagaStep {

    /**
     * Уникальный идентификатор шага в рамках саги (например, {@code booking}, {@code payment}).
     */
    @NotBlank
    private String stepId;

    /**
     * HTTP endpoint для выполнения прямого действия (обычно POST).
     */
    @NotBlank
    private String actionUrl;

    /**
     * HTTP endpoint для компенсации при откате саги (обычно POST).
     */
    @NotBlank
    private String compensationUrl;

    /**
     * Таймаут connect/read для HTTP-вызова шага, секунды.
     */
    @Min(1)
    @Builder.Default
    private int timeoutSeconds = 5;

    /**
     * Дополнительные поля payload только для этого шага (мержатся поверх общего контекста).
     */
    private Map<String, Object> stepPayload;
}
