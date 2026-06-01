package org.example.minisaga.config;

import lombok.Data;
import org.example.minisaga.model.SagaStep;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Привязка настроек оркестратора из {@code application.yml} (префикс {@code saga}).
 * <p>
 * Содержит параметры очереди, повторов, компенсаций и именованные шаблоны саг.
 */
@Data
@ConfigurationProperties(prefix = "saga")
public class SagaProperties {

    /** Параметры очереди и пула воркеров. */
    private Queue queue = new Queue();

    /** Политика хранения завершённых саг в памяти. */
    private Storage storage = new Storage();

    /** Параметры повторных попыток при выполнении шагов. */
    private Retry retry = new Retry();

    /** Параметры повторных попыток при компенсации. */
    private Compensation compensation = new Compensation();

    /**
     * Именованные шаблоны саг для запуска без изменения Java-кода.
     * Ключ — имя шаблона (например, {@code order-flow}), значение — описание шагов.
     */
    private Map<String, Template> templates = new LinkedHashMap<>();

    /**
     * Настройки очереди ожидающих саг и параллелизма воркеров.
     */
    @Data
    public static class Queue {

        /**
         * Ёмкость очереди ожидающих саг:
         * <ul>
         *   <li>{@code &gt; 0} — ограниченная очередь, при переполнении HTTP 429</li>
         *   <li>{@code -1} — без ограничения (фактически лимит памяти JVM)</li>
         *   <li>{@code 0} — оркестратор не принимает саги, всегда HTTP 429</li>
         * </ul>
         */
        private int capacity = 100;

        /** Количество саг, выполняемых параллельно воркерами пула (игнорируется при {@code capacity = 0}). */
        private int concurrency = 5;
    }

    /**
     * Удаление саг из in-memory хранилища после финального статуса.
     */
    @Data
    public static class Storage {

        /**
         * {@link SagaRetentionPolicy#IMMEDIATE} — сразу при {@code COMPLETED}/{@code COMPENSATED};
         * {@link SagaRetentionPolicy#TTL} — по истечении {@link #ttlAfterFinal} шедулером.
         */
        private SagaRetentionPolicy retention = SagaRetentionPolicy.TTL;

        /** Сколько хранить сагу после {@code finishedAt} (только для {@link SagaRetentionPolicy#TTL}). */
        private Duration ttlAfterFinal = Duration.ofHours(1);

        /** Период запуска очистки TTL, миллисекунды. */
        private long cleanupIntervalMs = 60_000;
    }

    /**
     * Политика повторов при вызове {@code actionUrl} шага.
     */
    @Data
    public static class Retry {

        /** Максимальное число попыток выполнения HTTP-вызова. */
        private int maxAttempts = 3;

        /** Пауза между попытками, миллисекунды. */
        private long delayMs = 1000;
    }

    /**
     * Политика повторов при вызове {@code compensationUrl}.
     */
    @Data
    public static class Compensation {

        /** Максимальное число попыток компенсирующего HTTP-вызова. */
        private int maxAttempts = 5;

        /** Пауза между попытками компенсации, миллисекунды. */
        private long delayMs = 2000;
    }

    /**
     * Шаблон саги: упорядоченный список шагов из конфигурации.
     */
    @Data
    public static class Template {

        /** Шаги саги в порядке выполнения. */
        private List<SagaStep> steps = List.of();
    }
}
