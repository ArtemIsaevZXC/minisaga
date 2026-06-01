package org.example.minisaga.service;

import lombok.RequiredArgsConstructor;
import org.example.minisaga.config.SagaProperties;
import org.example.minisaga.exception.ParticipantHttpException;
import org.example.minisaga.model.SagaContext;
import org.example.minisaga.model.SagaEnvelope;
import org.example.minisaga.model.SagaStep;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

/**
 * Исполнитель HTTP-вызовов для шагов и компенсаций Saga.
 * <p>
 * Отправляет {@link SagaEnvelope} с JSON-телом; успех — только HTTP 2xx,
 * иначе {@link ParticipantHttpException} и откат саги.
 */
@Component
@RequiredArgsConstructor
public class SagaStepExecutor {

    private final RestClient.Builder restClientBuilder;
    private final SagaProperties properties;

    /**
     * Выполняет прямое действие шага (POST на {@link SagaStep#getActionUrl()}).
     *
     * @param step    описание шага
     * @param context контекст payload саги
     * @return результат с HTTP 2xx
     * @throws ParticipantHttpException при 4xx/5xx от участника
     * @throws IllegalStateException    при исчерпании повторов или сетевой ошибке
     */
    public StepHttpResult executeAction(SagaStep step, SagaContext context) {
        SagaEnvelope envelope = context.toEnvelope(step.getStepId(), step.getStepPayload());
        return callWithRetry(
                step.getActionUrl(),
                step.getTimeoutSeconds(),
                step.getStepId(),
                "action",
                envelope,
                toPolicy(properties.getRetry())
        );
    }

    /**
     * Выполняет компенсацию с корректным {@code sagaId} в конверте.
     *
     * @param sagaId          идентификатор саги
     * @param step            описание шага
     * @param payloadSnapshot снимок payload
     * @param compensation    настройки повторов
     * @return результат с HTTP 2xx
     */
    public StepHttpResult executeCompensationWithSettings(
            String sagaId,
            SagaStep step,
            Map<String, Object> payloadSnapshot,
            SagaProperties.Compensation compensation
    ) {
        SagaEnvelope envelope = SagaEnvelope.builder()
                .sagaId(sagaId)
                .stepId(step.getStepId())
                .payload(payloadSnapshot != null ? payloadSnapshot : Map.of())
                .build();
        return callWithRetry(
                step.getCompensationUrl(),
                step.getTimeoutSeconds(),
                step.getStepId(),
                "compensation",
                envelope,
                toPolicy(compensation)
        );
    }

    private static RetryPolicy toPolicy(SagaProperties.Retry retry) {
        return new RetryPolicy(retry.getMaxAttempts(), retry.getDelayMs());
    }

    private static RetryPolicy toPolicy(SagaProperties.Compensation compensation) {
        return new RetryPolicy(compensation.getMaxAttempts(), compensation.getDelayMs());
    }

    private StepHttpResult callWithRetry(
            String url,
            int timeoutSeconds,
            String stepId,
            String kind,
            SagaEnvelope envelope,
            RetryPolicy policy
    ) {
        Exception last = null;
        for (int attempt = 1; attempt <= policy.maxAttempts(); attempt++) {
            try {
                return httpPost(url, timeoutSeconds, envelope);
            } catch (Exception e) {
                last = e;
                if (attempt < policy.maxAttempts()) {
                    sleep(policy.delayMs());
                }
            }
        }
        if (last instanceof ParticipantHttpException participantError) {
            throw participantError;
        }
        throw new IllegalStateException(
                kind + " " + stepId + " failed after " + policy.maxAttempts() + " attempts: "
                        + (last != null ? last.getMessage() : "unknown"),
                last
        );
    }

    /**
     * POST с JSON-телом; проверяет, что участник вернул 2xx (иначе — {@link ParticipantHttpException}).
     */
    private StepHttpResult httpPost(String url, int timeoutSeconds, SagaEnvelope envelope) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(timeoutSeconds));
        factory.setReadTimeout(Duration.ofSeconds(timeoutSeconds));

        RestClient client = restClientBuilder.requestFactory(factory).build();

        try {
            return client.post()
                    .uri(url)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(envelope)
                    .exchange((request, response) -> {
                        int status = response.getStatusCode().value();
                        String body = readBody(response.getBody());
                        if (!response.getStatusCode().is2xxSuccessful()) {
                            throw new ParticipantHttpException(status, body);
                        }
                        return new StepHttpResult(status, body);
                    });
        } catch (ParticipantHttpException e) {
            throw e;
        } catch (RestClientException e) {
            throw new IllegalStateException("HTTP error for " + url + ": " + e.getMessage(), e);
        }
    }

    private static String readBody(InputStream body) {
        if (body == null) {
            return "";
        }
        try {
            return new String(body.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "";
        }
    }

    private static void sleep(long delayMs) {
        try {
            Thread.sleep(delayMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted during retry delay", e);
        }
    }

    /**
     * Внутренняя политика повторов HTTP-вызова.
     *
     * @param maxAttempts максимум попыток
     * @param delayMs     пауза между попытками, мс
     */
    private record RetryPolicy(int maxAttempts, long delayMs) {
    }
}
