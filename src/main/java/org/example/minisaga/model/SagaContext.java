package org.example.minisaga.model;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Контекст данных саги: плоский {@code payload} для передачи участникам
 * и отдельный аудит ответов по шагам.
 * <p>
 * В общий payload попадают только бизнес-поля (orderId, bookingId, …).
 * Ключи {@code steps.*} и вложенные конверты в payload не копируются — так избегаем
 * экспоненциального раздувания JSON.
 */
public class SagaContext {

    private static final Set<String> META_KEYS = Set.of("sagaId", "stepId", "payload", "error");

    private final String sagaId;
    private final ObjectMapper objectMapper;

    /** Плоские данные транзакции — уходят участникам в {@link SagaEnvelope#getPayload()}. */
    private final Map<String, Object> data = new ConcurrentHashMap<>();

    /**
     * Вклад шага: только поля, которых не было в {@link #data} до вызова (или значение изменилось).
     * Ключ — {@code stepId}.
     */
    private final Map<String, Map<String, Object>> stepOutputs = new ConcurrentHashMap<>();

    /**
     * @param sagaId       идентификатор саги
     * @param objectMapper JSON-маппер Spring
     * @param initial      начальный payload из запроса на запуск (может быть {@code null})
     */
    public SagaContext(String sagaId, ObjectMapper objectMapper, Map<String, Object> initial) {
        this.sagaId = sagaId;
        this.objectMapper = objectMapper;
        if (initial != null) {
            mergeBusinessFields(initial, null);
        }
    }

    /**
     * @return идентификатор саги
     */
    public String getSagaId() {
        return sagaId;
    }

    /**
     * @return плоский бизнес-payload (без {@code steps.*})
     */
    public Map<String, Object> getPayload() {
        return Map.copyOf(data);
    }

    /**
     * @return дельта по каждому шагу (только новые/изменённые поля, без повтора orderId и т.д.)
     */
    public Map<String, Map<String, Object>> getStepOutputs() {
        Map<String, Map<String, Object>> copy = new LinkedHashMap<>();
        stepOutputs.forEach((k, v) -> copy.put(k, Map.copyOf(v)));
        return Map.copyOf(copy);
    }

    /**
     * Снимок плоского payload на момент успешного завершения шага (для компенсации).
     *
     * @return копия карты данных
     */
    public Map<String, Object> snapshot() {
        return Map.copyOf(data);
    }

    /**
     * Формирует тело исходящего запроса к участнику (только плоский {@link #data}).
     *
     * @param stepId        текущий шаг
     * @param stepOverrides поля из {@link SagaStep#getStepPayload()}, могут быть {@code null}
     * @return конверт для POST
     */
    public SagaEnvelope toEnvelope(String stepId, Map<String, Object> stepOverrides) {
        Map<String, Object> merged = new LinkedHashMap<>(data);
        if (stepOverrides != null) {
            merged.putAll(filterBusinessFields(stepOverrides));
        }
        return SagaEnvelope.builder()
                .sagaId(sagaId)
                .stepId(stepId)
                .payload(merged)
                .build();
    }

    /**
     * Вливает в контекст успешный ответ участника (HTTP 2xx).
     *
     * @param stepId       шаг, вернувший ответ
     * @param responseBody тело ответа (JSON)
     * @return поля, добавленные этим шагом (для журнала)
     */
    public Map<String, Object> absorbSuccessResponse(String stepId, String responseBody) {
        if (responseBody == null || responseBody.isBlank()) {
            return Map.of();
        }
        try {
            Map<String, Object> parsed = objectMapper.readValue(responseBody, new TypeReference<>() {
            });
            Map<String, Object> fromParticipant = extractParticipantPayload(parsed);
            Map<String, Object> delta = mergeBusinessFields(fromParticipant, stepId);
            return delta;
        } catch (Exception e) {
            stepOutputs.put(stepId, Map.of("raw", responseBody));
            return Map.of("raw", responseBody);
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> extractParticipantPayload(Map<String, Object> parsed) {
        Object nested = parsed.get("payload");
        if (nested instanceof Map<?, ?> nestedMap) {
            return castToStringObjectMap(nestedMap);
        }
        return excludeMetaKeys(parsed);
    }

    /**
     * Мержит бизнес-поля в {@link #data}; в дельту шага попадают только новые или изменённые ключи.
     *
     * @param source поля из ответа или начального запроса
     * @param stepId если не {@code null} — сохраняет дельту в {@link #stepOutputs}
     * @return поля, реально добавленные/обновлённые на этом шаге
     */
    private Map<String, Object> mergeBusinessFields(Map<String, Object> source, String stepId) {
        Map<String, Object> delta = new LinkedHashMap<>();
        filterBusinessFields(source).forEach((k, v) -> {
            Object previous = data.get(k);
            if (!valuesEqual(previous, v)) {
                data.put(k, v);
                if (stepId != null) {
                    delta.put(k, v);
                }
            }
        });
        if (stepId != null && !delta.isEmpty()) {
            stepOutputs.put(stepId, Map.copyOf(delta));
        }
        return delta;
    }

    private static boolean valuesEqual(Object previous, Object value) {
        return Objects.equals(previous, value);
    }

    private static Map<String, Object> filterBusinessFields(Map<String, Object> source) {
        Map<String, Object> result = new LinkedHashMap<>();
        source.forEach((k, v) -> {
            if (!isInternalKey(k) && isBusinessValue(v)) {
                result.put(k, v);
            }
        });
        return result;
    }

    private static boolean isInternalKey(String key) {
        return META_KEYS.contains(key) || key.startsWith("steps.");
    }

    /** В плоский payload — только скаляры и простые типы, без вложенных объектов и {@code steps.*}. */
    private static boolean isBusinessValue(Object value) {
        return value == null
                || (!(value instanceof Map<?, ?>) && !(value instanceof Iterable<?>));
    }

    private static Map<String, Object> excludeMetaKeys(Map<String, Object> parsed) {
        return filterBusinessFields(parsed);
    }

    private static Map<String, Object> castToStringObjectMap(Map<?, ?> map) {
        Map<String, Object> result = new LinkedHashMap<>();
        map.forEach((k, v) -> result.put(String.valueOf(k), v));
        return filterBusinessFields(result);
    }
}
