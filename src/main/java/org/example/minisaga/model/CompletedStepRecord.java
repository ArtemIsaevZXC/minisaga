package org.example.minisaga.model;

import lombok.Builder;
import lombok.Value;

import java.util.Map;

/**
 * Успешно выполненный шаг и снимок payload на момент завершения (для компенсации).
 */
@Value
@Builder
public class CompletedStepRecord {

    /** Описание шага из плана саги. */
    SagaStep step;

    /** Payload, передаваемый в compensationUrl. */
    Map<String, Object> payloadSnapshot;
}
