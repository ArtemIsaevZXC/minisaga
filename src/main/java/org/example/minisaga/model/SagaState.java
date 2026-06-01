package org.example.minisaga.model;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * In-memory снимок состояния одной саги.
 * <p>
 * Хранится в {@link java.util.concurrent.ConcurrentHashMap} по ключу {@link #sagaId}.
 * Журналы шагов и компенсаций потокобезопасны для чтения из API мониторинга.
 */
@Getter
public class SagaState {

    /** Идентификатор саги. */
    private final String sagaId;

    /** Неизменяемый план шагов на момент старта. */
    private final List<SagaStep> steps;

    /** Накопленный контекст данных между шагами. */
    private final SagaContext context;

    /** Текущий статус жизненного цикла. */
    @Setter
    private volatile SagaStatus status = SagaStatus.PENDING;

    /** Сообщение об ошибке при статусе {@link SagaStatus#FAILED}; иначе {@code null}. */
    @Setter
    private volatile String errorMessage;

    /** Время создания записи состояния. */
    private final Instant createdAt = Instant.now();

    /** Время завершения выполнения или компенсации; {@code null} до финала. */
    @Setter
    private volatile Instant finishedAt;

    /** Успешно выполненные шаги со снимком payload для компенсации. */
    private final List<CompletedStepRecord> completedSteps = new CopyOnWriteArrayList<>();

    /** Журнал выполнения прямых действий. */
    private final List<StepLogEntry> stepLog = new CopyOnWriteArrayList<>();

    /** Журнал компенсирующих вызовов. */
    private final List<CompensationLogEntry> compensationLog = new CopyOnWriteArrayList<>();

    /**
     * Создаёт новое состояние саги в статусе {@link SagaStatus#PENDING}.
     *
     * @param sagaId       идентификатор саги
     * @param steps        план шагов (копируется в неизменяемый список)
     * @param objectMapper JSON-маппер
     * @param initialPayload начальный payload (может быть {@code null})
     */
    public SagaState(String sagaId, List<SagaStep> steps, ObjectMapper objectMapper, Map<String, Object> initialPayload) {
        this.sagaId = sagaId;
        this.steps = List.copyOf(steps);
        this.context = new SagaContext(sagaId, objectMapper, initialPayload);
    }

    /**
     * @return плоский бизнес-payload саги (без служебных {@code steps.*})
     */
    public Map<String, Object> getPayload() {
        return context.getPayload();
    }

    /**
     * @return вклад каждого шага — только поля, добавленные его ответом
     */
    public Map<String, Map<String, Object>> getStepOutputs() {
        return context.getStepOutputs();
    }

    /**
     * Возвращает копию списка успешно выполненных шагов.
     *
     * @return неизменяемый список записей для компенсации
     */
    public List<CompletedStepRecord> getCompletedSteps() {
        return Collections.unmodifiableList(new ArrayList<>(completedSteps));
    }

    /**
     * Возвращает копию журнала выполнения шагов.
     *
     * @return неизменяемый список записей журнала
     */
    public List<StepLogEntry> getStepLog() {
        return List.copyOf(stepLog);
    }

    /**
     * Возвращает копию журнала компенсаций.
     *
     * @return неизменяемый список записей журнала
     */
    public List<CompensationLogEntry> getCompensationLog() {
        return List.copyOf(compensationLog);
    }

    /**
     * Регистрирует шаг как успешно выполненный.
     *
     * @param record шаг и снимок payload
     */
    public void addCompletedStep(CompletedStepRecord record) {
        completedSteps.add(record);
    }

    /**
     * Добавляет запись в журнал выполнения шага.
     *
     * @param entry запись журнала
     */
    public void addStepLog(StepLogEntry entry) {
        stepLog.add(entry);
    }

    /**
     * Добавляет запись в журнал компенсации.
     *
     * @param entry запись журнала
     */
    public void addCompensationLog(CompensationLogEntry entry) {
        compensationLog.add(entry);
    }
}
