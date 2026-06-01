package org.example.minisaga.service;

import jakarta.annotation.PreDestroy;
import org.example.minisaga.config.SagaProperties;
import org.example.minisaga.exception.QueueFullException;
import org.springframework.stereotype.Component;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Очередь задач и пул воркеров для ограничения параллелизма выполнения саг.
 * <p>
 * {@code saga.queue.capacity}: {@code -1} — неограниченная очередь, {@code 0} — приём отключён (429),
 * {@code &gt; 0} — {@link ArrayBlockingQueue} фиксированной ёмкости.
 */
@Component
public class QueueManager {

    private final ThreadPoolExecutor executor;
    private final int configuredCapacity;
    private final boolean disabled;

    /**
     * Инициализирует пул и очередь по настройкам {@link SagaProperties#getQueue()}.
     *
     * @param properties конфигурация оркестратора
     */
    public QueueManager(SagaProperties properties) {
        SagaProperties.Queue queue = properties.getQueue();
        this.configuredCapacity = queue.getCapacity();
        int concurrency = Math.max(1, queue.getConcurrency());

        if (configuredCapacity == 0) {
            this.disabled = true;
            this.executor = null;
            return;
        }

        this.disabled = false;
        BlockingQueue<Runnable> workQueue = configuredCapacity < 0
                ? new LinkedBlockingQueue<>()
                : new ArrayBlockingQueue<>(configuredCapacity);

        this.executor = new ThreadPoolExecutor(
                concurrency,
                concurrency,
                0L,
                TimeUnit.MILLISECONDS,
                workQueue,
                r -> {
                    Thread t = new Thread(r, "saga-worker");
                    t.setDaemon(false);
                    return t;
                },
                new ThreadPoolExecutor.AbortPolicy()
        );
    }

    /**
     * @return {@code true}, если {@code capacity = 0} и новые саги не принимаются
     */
    public boolean isDisabled() {
        return disabled;
    }

    /**
     * Ставит задачу в очередь или передаёт свободному воркеру.
     *
     * @param task поставщик результата выполнения саги
     * @param <T>  тип результата
     * @return future, завершающийся по окончании {@code task}
     * @throws QueueFullException если приём отключён или очередь и пул переполнены
     */
    public <T> CompletableFuture<T> submit(Supplier<T> task) {
        if (disabled) {
            throw new QueueFullException();
        }
        CompletableFuture<T> future = new CompletableFuture<>();
        try {
            executor.execute(() -> {
                try {
                    future.complete(task.get());
                } catch (Exception e) {
                    future.completeExceptionally(e);
                }
            });
        } catch (RejectedExecutionException ex) {
            throw new QueueFullException();
        }
        return future;
    }

    /**
     * @return число задач в очереди ожидания (без учёта активно выполняемых)
     */
    public int getQueuedCount() {
        if (disabled || executor == null) {
            return 0;
        }
        return executor.getQueue().size();
    }

    /**
     * @return число саг, выполняемых воркерами в данный момент
     */
    public int getActiveCount() {
        if (disabled || executor == null) {
            return 0;
        }
        return executor.getActiveCount();
    }

    /**
     * @return значение {@code saga.queue.capacity} ({@code -1}, {@code 0} или положительное)
     */
    public int getCapacity() {
        return configuredCapacity;
    }

    /**
     * @return {@code true}, если очередь ожидания без ограничения ёмкости
     */
    public boolean isUnbounded() {
        return configuredCapacity < 0;
    }

    /**
     * @return текущий размер пула потоков
     */
    public int getPoolSize() {
        if (disabled || executor == null) {
            return 0;
        }
        return executor.getPoolSize();
    }

    /**
     * Корректно останавливает пул при завершении приложения.
     */
    @PreDestroy
    public void shutdown() {
        if (executor != null) {
            executor.shutdown();
            try {
                if (!executor.awaitTermination(30, TimeUnit.SECONDS)) {
                    executor.shutdownNow();
                }
            } catch (InterruptedException e) {
                executor.shutdownNow();
                Thread.currentThread().interrupt();
            }
        }
    }
}
