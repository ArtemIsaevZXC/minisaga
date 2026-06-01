package org.example.minisaga.web;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.minisaga.exception.QueueFullException;
import org.example.minisaga.model.ExecuteSagaRequest;
import org.example.minisaga.service.SagaOrchestratorService;
import org.example.minisaga.web.dto.SagaExecutionResponse;
import org.example.minisaga.web.dto.SagaStatsResponse;
import org.example.minisaga.web.dto.SagaStatusResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;

/**
 * REST API in-memory оркестратора Saga.
 * <p>
 * Эндпоинты запуска, мониторинга статуса и статистики, а также просмотра YAML-шаблонов.
 */
@RestController
@RequestMapping("/api/saga")
@RequiredArgsConstructor
public class SagaController {

    private final SagaOrchestratorService orchestratorService;

    /**
     * Запускает сагу с шагами из тела запроса.
     * <p>
     * Блокирует HTTP-поток до завершения саги (включая ожидание в очереди).
     *
     * @param request идентификатор и список шагов
     * @return {@code 200} при успехе, {@code 409} при ошибке шага,
     *         {@code 429} при переполнении очереди, {@code 400} при невалидных данных
     */
    @PostMapping("/execute")
    public ResponseEntity<SagaExecutionResponse> execute(@Valid @RequestBody ExecuteSagaRequest request) {
        return awaitExecution(orchestratorService.executeAsync(request));
    }

    /**
     * Запускает сагу по шаблону из {@code saga.templates.*} в {@code application.yml}.
     *
     * @param templateName имя шаблона (path)
     * @param sagaId       идентификатор саги; если не передан — генерируется UUID
     * @return тот же набор HTTP-кодов, что и у {@link #execute(ExecuteSagaRequest)}
     */
    @PostMapping("/template/{templateName}")
    public ResponseEntity<SagaExecutionResponse> executeTemplate(
            @PathVariable String templateName,
            @RequestParam(required = false) String sagaId,
            @RequestBody(required = false) Map<String, Object> payload
    ) {
        String id = sagaId != null ? sagaId : "tpl-" + UUID.randomUUID();
        return awaitExecution(orchestratorService.executeTemplateAsync(templateName, id, payload));
    }

    /**
     * Возвращает статус саги, журналы шагов и компенсаций.
     *
     * @param sagaId идентификатор саги
     * @return снимок состояния; {@code 404} обрабатывается {@link GlobalExceptionHandler}
     */
    @GetMapping("/{sagaId}/status")
    public SagaStatusResponse status(@PathVariable String sagaId) {
        return orchestratorService.getStatus(sagaId);
    }

    /**
     * Возвращает агрегированную статистику оркестратора.
     *
     * @return счётчики очереди, пула и завершённых саг
     */
    @GetMapping("/stats")
    public SagaStatsResponse stats() {
        return orchestratorService.getStats();
    }

    /**
     * Возвращает зарегистрированные YAML-шаблоны саг.
     *
     * @return карта имя шаблона → описание шагов
     */
    @GetMapping("/templates")
    public Map<String, ?> templates() {
        return orchestratorService.listTemplates();
    }

    private ResponseEntity<SagaExecutionResponse> awaitExecution(CompletableFuture<SagaExecutionResponse> future) {
        try {
            SagaExecutionResponse result = future.get();
            if (result.isSuccess()) {
                return ResponseEntity.ok(result);
            }
            return ResponseEntity.status(HttpStatus.CONFLICT).body(result);
        } catch (ExecutionException e) {
            return mapExecutionError(e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    private ResponseEntity<SagaExecutionResponse> mapExecutionError(Throwable cause) {
        if (cause instanceof QueueFullException) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(SagaExecutionResponse.failed("", cause.getMessage()));
        }
        if (cause instanceof IllegalArgumentException ex) {
            return ResponseEntity.badRequest()
                    .body(SagaExecutionResponse.failed("", ex.getMessage()));
        }
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(SagaExecutionResponse.failed("", cause != null ? cause.getMessage() : "error"));
    }
}
