package org.example.minisaga.service;

import org.example.minisaga.config.SagaProperties;
import org.example.minisaga.exception.QueueFullException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Сценарии очереди: ограничение параллелизма и 429 при переполнении.
 */
class QueueManagerTest {

    @Test
    @DisplayName("При переполнении очереди submit бросает QueueFullException")
    void submit_whenQueueFull_throwsQueueFullException() throws Exception {
        SagaProperties properties = new SagaProperties();
        properties.getQueue().setConcurrency(1);
        properties.getQueue().setCapacity(1);

        QueueManager queueManager = new QueueManager(properties);
        CountDownLatch blocker = new CountDownLatch(1);

        CompletableFuture<Void> first = queueManager.submit(() -> {
            try {
                blocker.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return null;
        });

        CompletableFuture<Void> second = queueManager.submit(() -> {
            try {
                blocker.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return null;
        });

        assertThatThrownBy(() -> queueManager.submit(() -> "third"))
                .isInstanceOf(QueueFullException.class);

        blocker.countDown();
        first.get(5, TimeUnit.SECONDS);
        second.get(5, TimeUnit.SECONDS);
        queueManager.shutdown();
    }

    @Test
    @DisplayName("Не больше concurrency задач выполняется одновременно")
    void submit_respectsConcurrencyLimit() throws Exception {
        // InterruptedException из latch.await в задачах
        SagaProperties properties = new SagaProperties();
        properties.getQueue().setConcurrency(2);
        properties.getQueue().setCapacity(10);

        QueueManager queueManager = new QueueManager(properties);
        AtomicInteger inFlight = new AtomicInteger();
        AtomicInteger maxInFlight = new AtomicInteger();
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);

        List<CompletableFuture<Void>> futures = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            futures.add(queueManager.submit(() -> {
                try {
                    start.await(5, TimeUnit.SECONDS);
                    int current = inFlight.incrementAndGet();
                    maxInFlight.updateAndGet(max -> Math.max(max, current));
                    release.await(5, TimeUnit.SECONDS);
                    inFlight.decrementAndGet();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return null;
            }));
        }

        start.countDown();
        Thread.sleep(200);
        release.countDown();

        for (CompletableFuture<Void> f : futures) {
            f.get(5, TimeUnit.SECONDS);
        }

        assertThat(maxInFlight.get()).isLessThanOrEqualTo(2);
        queueManager.shutdown();
    }

    @Test
    @DisplayName("capacity=0: приём отключён, submit всегда QueueFullException")
    void submit_whenCapacityZero_alwaysRejected() {
        SagaProperties properties = new SagaProperties();
        properties.getQueue().setCapacity(0);
        properties.getQueue().setConcurrency(5);

        QueueManager queueManager = new QueueManager(properties);

        assertThat(queueManager.isDisabled()).isTrue();
        assertThatThrownBy(() -> queueManager.submit(() -> "x"))
                .isInstanceOf(QueueFullException.class);
    }

    @Test
    @DisplayName("capacity=-1: неограниченная очередь, лишние задачи не отклоняются")
    void submit_whenUnbounded_acceptsBeyondFixedCapacity() throws Exception {
        SagaProperties properties = new SagaProperties();
        properties.getQueue().setCapacity(-1);
        properties.getQueue().setConcurrency(1);

        QueueManager queueManager = new QueueManager(properties);
        assertThat(queueManager.isUnbounded()).isTrue();

        CountDownLatch blocker = new CountDownLatch(1);
        List<CompletableFuture<Void>> futures = new ArrayList<>();
        for (int i = 0; i < 15; i++) {
            futures.add(queueManager.submit(() -> {
                try {
                    blocker.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return null;
            }));
        }

        blocker.countDown();
        for (CompletableFuture<Void> f : futures) {
            f.get(10, TimeUnit.SECONDS);
        }
        queueManager.shutdown();
    }
}
