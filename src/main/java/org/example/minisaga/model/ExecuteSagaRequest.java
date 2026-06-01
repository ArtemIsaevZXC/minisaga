package org.example.minisaga.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * Тело HTTP-запроса {@code POST /api/saga/execute}.
 * <p>
 * Описывает идентификатор саги и упорядоченный список шагов для оркестрации.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ExecuteSagaRequest {

    /**
     * Глобальный идентификатор транзакции Saga; должен быть уникален в хранилище.
     */
    @NotBlank
    private String sagaId;

    /**
     * Шаги саги в порядке выполнения; непустой список.
     */
    @NotEmpty
    @Valid
    private List<SagaStep> steps;

    /**
     * Начальный payload транзакции; передаётся первому шагу и обогащается ответами участников.
     */
    private Map<String, Object> payload;
}
