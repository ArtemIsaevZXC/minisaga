# Minisaga

In-memory оркестратор распределённых транзакций по паттерну **Saga** (оркестрация).  
Сервис принимает план шагов, последовательно вызывает участников по HTTP, накапливает бизнес-payload и при сбое запускает компенсации.

**Стек:** Java 17+, Spring Boot 3.4, без внешней БД.

---

## Содержание

1. [Возможности](#возможности)
2. [Как это работает](#как-это-работает)
3. [Быстрый старт](#быстрый-старт)
4. [Конфигурация](#конфигурация)
5. [REST API](#rest-api)
6. [Контракт участников](#контракт-участников)
7. [Payload и статус саги](#payload-и-статус-саги)
8. [Примеры (curl)](#примеры-curl)
9. [Очередь и коды HTTP](#очередь-и-коды-http)
10. [Mock-участники](#mock-участники)
11. [Нагрузочный тест и HTML-отчёт](#нагрузочный-тест-и-html-отчёт)
12. [Тесты проекта](#тесты-проекта)
13. [Ограничения и развитие](#ограничения-и-развитие)
14. [Структура кода](#структура-кода)

---

## Возможности

| Область | Реализация |
|---------|------------|
| Очередь саг | `BlockingQueue` + `ThreadPoolExecutor`, настраиваемые `capacity` и `concurrency` |
| Вызов участников | `RestClient`, таймаут на шаг, повторы |
| Состояние | `ConcurrentHashMap` в памяти JVM |
| Компенсации | `@Async`, откат шагов в обратном порядке |
| Payload | Накопление между шагами через `SagaEnvelope` |
| Шаблоны саг | YAML в `application.yml` без изменения Java |
| Успех шага | Только HTTP **2xx**; **4xx/5xx** → сбой и компенсация |
| Хранение после завершения | Политика `immediate` или `ttl` + шедулер очистки |

---

## Как это работает

### Жизненный цикл саги

```
PENDING → EXECUTING → COMPLETED
                   ↘ FAILED → COMPENSATING → COMPENSATED
```

| Статус | Описание |
|--------|----------|
| `PENDING` | Принята, ждёт свободного воркера |
| `EXECUTING` | Выполняются шаги (action) по порядку |
| `COMPLETED` | Все шаги успешны |
| `FAILED` | Один из шагов вернул ошибку |
| `COMPENSATING` | Идут компенсирующие вызовы |
| `COMPENSATED` | Компенсации завершены (финальный статус при сбое) |

### Поток выполнения

```mermaid
sequenceDiagram
    participant Client
    participant API as SagaController
    participant Orch as SagaOrchestrator
    participant Queue as QueueManager
    participant Worker as saga-worker
    participant Step as SagaStepExecutor
    participant Mock as Участник HTTP

    Client->>API: POST /api/saga/execute
    API->>Orch: executeAsync
    Orch->>Queue: submit(runSaga)
    alt очередь переполнена / capacity=0
        Queue-->>API: QueueFullException
        API-->>Client: 429
    else принято
        Queue->>Worker: runSaga
        loop каждый шаг
            Worker->>Step: POST actionUrl + SagaEnvelope
            Step->>Mock: HTTP
            Mock-->>Step: 2xx + payload
            Step-->>Worker: обновить контекст
        end
        Worker-->>API: 200 COMPLETED
        API-->>Client: 200
    end
    Note over Orch,Mock: При 4xx/5xx — FAILED, @Async компенсации
```

### Внутренние компоненты

- **QueueManager** — ограничение параллелизма и ёмкости очереди ожидания.
- **SagaOrchestratorService** — план шагов, журналы, статистика.
- **SagaStepExecutor** — HTTP к участникам, retry.
- **CompensationService** — асинхронный откат успешных шагов.
- **SagaRetentionService** — удаление завершённых саг из памяти по политике.

---

## Быстрый старт

### Требования

- JDK 17+
- Maven 3.9+ (в проекте есть `mvnw`)

### Запуск

```bash
.\mvnw.cmd spring-boot:run
```

Сервис: **http://localhost:8080**

### Проверка

```bash
curl -s http://localhost:8080/actuator/health
curl -s http://localhost:8080/api/saga/stats
```

### Минимальный запуск саги (шаблон из YAML)

```bash
curl -s -X POST "http://localhost:8080/api/saga/template/order-flow?sagaId=demo-1" \
  -H "Content-Type: application/json" \
  -d "{\"orderId\":\"ORD-1\",\"amount\":1500}"
```

```bash
curl -s "http://localhost:8080/api/saga/demo-1/status"
```

---

## Конфигурация

Все параметры — префикс `saga` в `src/main/resources/application.yml`.

### Очередь (`saga.queue`)

| Параметр | По умолчанию | Описание |
|----------|--------------|----------|
| `capacity` | `100` | Ёмкость очереди ожидания (см. таблицу ниже) |
| `concurrency` | `5` | Число воркеров, выполняющих саги параллельно |

**Значения `capacity`:**

| Значение | Поведение |
|----------|-----------|
| `> 0` | Ограниченная очередь; при переполнении — **HTTP 429** |
| `-1` | Неограниченная очередь (практический лимит — память JVM) |
| `0` | Приём саг отключён — **всегда HTTP 429** |

Максимум саг «в системе» при `capacity > 0`: **`concurrency + capacity`** (активные + ожидающие).

### Хранилище (`saga.storage`)

In-memory карта состояний для `GET /status` (не путать с очередью задач).

| Параметр | По умолчанию | Описание |
|----------|--------------|----------|
| `retention` | `ttl` | `immediate` — удалить сразу после `COMPLETED`/`COMPENSATED`; `ttl` — по таймеру |
| `ttl-after-final` | `1h` | Сколько хранить сагу после `finishedAt` (только для `ttl`) |
| `cleanup-interval-ms` | `60000` | Период запуска шедулера очистки, мс |

При `immediate` запрос `GET /status` после завершения саги может вернуть **404**.

### Повторы шагов (`saga.retry`)

| Параметр | По умолчанию |
|----------|--------------|
| `max-attempts` | `3` |
| `delay-ms` | `1000` |

### Компенсации (`saga.compensation`)

| Параметр | По умолчанию |
|----------|--------------|
| `max-attempts` | `5` |
| `delay-ms` | `2000` |

### Шаблоны (`saga.templates`)

Именованные цепочки шагов в YAML. Пример — `order-flow` (booking → payment → shipment).  
Новые демо-шаги можно добавлять только в конфиг, без правок Java.

```yaml
saga:
  templates:
    order-flow:
      steps:
        - stepId: booking
          actionUrl: http://localhost:8080/mock/booking/create
          compensationUrl: http://localhost:8080/mock/booking/cancel
          timeoutSeconds: 5
        # ...
```

---

## REST API

Базовый путь: `/api/saga`

| Метод | URL | Описание |
|-------|-----|----------|
| `POST` | `/execute` | Запуск саги (тело: `sagaId`, `payload`, `steps`) |
| `POST` | `/template/{name}?sagaId=` | Запуск по YAML-шаблону |
| `GET` | `/{sagaId}/status` | Статус, payload, логи шагов и компенсаций |
| `GET` | `/stats` | Счётчики оркестратора и очереди |
| `GET` | `/templates` | Список зарегистрированных шаблонов |

### Коды ответа `POST /execute` и `/template/...`

| HTTP | Когда |
|------|--------|
| **200** | Сага успешно завершена (`COMPLETED`) |
| **409** | Сбой шага (`FAILED`, компенсация запущена) |
| **429** | Очередь переполнена или `capacity=0` |
| **400** | Валидация, дубликат `sagaId`, неизвестный шаблон |

`GET /{sagaId}/status` — **404**, если сага не найдена (удалена по retention или не создавалась).

---

## Контракт участников

Оркестратор вызывает `actionUrl` и `compensationUrl` методом **POST** с телом:

```json
{
  "sagaId": "order-42",
  "stepId": "payment",
  "payload": {
    "orderId": "ORD-1",
    "amount": 100,
    "bookingId": "BK-abc"
  }
}
```

### Правила ответа участника

| Исход | HTTP | Действие оркестратора |
|-------|------|------------------------|
| Успех | **2xx** | Шаг OK; поля из `payload` ответа сливаются в контекст саги |
| Ошибка | **4xx** или **5xx** | `FAILED`, компенсация уже выполненных шагов |

Пример успешного ответа:

```json
{
  "sagaId": "order-42",
  "stepId": "booking",
  "payload": {
    "orderId": "ORD-1",
    "bookingId": "BK-abc123",
    "bookingStatus": "BOOKED"
  }
}
```

---

## Payload и статус саги

Ответ `GET /api/saga/{id}/status`:

| Поле | Смысл |
|------|--------|
| `payload` | Плоские бизнес-данные: входные поля + всё, что добавили шаги |
| `stepOutputs` | **Дельта по шагу** — только новые/изменённые поля (например, `booking` → `bookingId`) |
| `stepLog` | Журнал выполнения action (успех/ошибка, HTTP-код) |
| `compensationLog` | Журнал компенсаций |

Служебные вложенные ключи вида `steps.booking` в `payload` не дублируются — JSON остаётся компактным.

---

## Примеры (curl)

### Успех по шаблону

```bash
curl -s -X POST "http://localhost:8080/api/saga/template/order-flow?sagaId=success-1" \
  -H "Content-Type: application/json" \
  -d '{"orderId":"ORD-1","amount":1500,"customerId":"user-7"}'
```

```bash
curl -s "http://localhost:8080/api/saga/success-1/status"
```

Ожидание: HTTP **200** на execute, `"status":"COMPLETED"`.

> В mock payment без `failPayment` возможен случайный сбой (~50%). Для гарантированного успеха в тестах используйте явный сценарий с `failPayment: false` или шаги без payment.

### Сбой payment и компенсация booking

```bash
curl -s -X POST http://localhost:8080/api/saga/execute \
  -H "Content-Type: application/json" \
  -d "{\"sagaId\":\"fail-demo-1\",\"payload\":{\"orderId\":\"ORD-9\",\"amount\":500,\"failPayment\":true},\"steps\":[{\"stepId\":\"booking\",\"actionUrl\":\"http://localhost:8080/mock/booking/create\",\"compensationUrl\":\"http://localhost:8080/mock/booking/cancel\",\"timeoutSeconds\":5},{\"stepId\":\"payment\",\"actionUrl\":\"http://localhost:8080/mock/payment/charge\",\"compensationUrl\":\"http://localhost:8080/mock/payment/refund\",\"timeoutSeconds\":5}]}"
```

Ожидание: HTTP **409**, статус `FAILED` → `COMPENSATING` → `COMPENSATED`, в `compensationLog` — откат booking.

### Полный заказ (три шага вручную)

```bash
curl -s -X POST http://localhost:8080/api/saga/execute \
  -H "Content-Type: application/json" \
  -d "{\"sagaId\":\"order-42\",\"payload\":{\"orderId\":\"ORD-42\",\"amount\":2999},\"steps\":[{\"stepId\":\"booking\",\"actionUrl\":\"http://localhost:8080/mock/booking/create\",\"compensationUrl\":\"http://localhost:8080/mock/booking/cancel\",\"timeoutSeconds\":5},{\"stepId\":\"payment\",\"actionUrl\":\"http://localhost:8080/mock/payment/charge\",\"compensationUrl\":\"http://localhost:8080/mock/payment/refund\",\"timeoutSeconds\":5},{\"stepId\":\"shipment\",\"actionUrl\":\"http://localhost:8080/mock/shipment/create\",\"compensationUrl\":\"http://localhost:8080/mock/shipment/cancel\",\"timeoutSeconds\":5}]}"
```

### Мониторинг

```bash
curl -s http://localhost:8080/api/saga/stats
```

Поля `queued`, `active`, `completed`, `failed`, `stored` — снимок оркестратора и очереди.

---

## Очередь и коды HTTP

### Когда возвращается 429

1. **`capacity = 0`** — оркестратор не принимает новые саги.
2. **`capacity > 0`** — заняты все `concurrency` воркеров и заполнена очередь (`capacity` слотов). Лишний запрос отклоняется **сразу**, без ожидания.

При **`capacity = -1`** отказ по переполнению очереди не применяется (ограничение — ресурсы JVM).

### Пример расчёта

`concurrency=5`, `capacity=100` → до **105** саг одновременно в обработке/ожидании; 106-й запрос — **429**.

---

## Mock-участники

Встроенные эндпоинты для демо и тестов (`MockServicesController`):

| Шаг | Action | Compensation |
|-----|--------|--------------|
| Booking | `POST /mock/booking/create` | `POST /mock/booking/cancel` |
| Payment | `POST /mock/payment/charge` | `POST /mock/payment/refund` |
| Shipment | `POST /mock/shipment/create` | `POST /mock/shipment/cancel` |

В payload payment: **`failPayment: true`** → HTTP **500** (гарантированный сбой для демо компенсации).

---

## Нагрузочный тест и HTML-отчёт

Демо-прогон с визуальным отчётом (без UI приложения). Не входит в обычный `mvn test` (JUnit-тег `load`).

### Запуск

```powershell
.\mvnw.cmd test -Pload-test
```

По умолчанию (профиль `load`): **500** запросов, **25** параллельных клиентов, **25%** сценариев с ошибкой оплаты.

Усиленный прогон:

```powershell
.\mvnw.cmd test -Pload-test "-Dload.requests=1000" "-Dload.concurrency=40" "-Dload.failureRatio=0.25"
```

> **PowerShell:** свойства `-Dload.*` обязательно в кавычках (`"-Dload.requests=1000"`), иначе Maven получит ошибку `Unknown lifecycle phase ".requests=1000"`.

### Результат

| Файл | Описание |
|------|----------|
| `target/saga-load-report/report.html` | Карточки метрик + **SVG-графики** (RPS во времени, donut HTTP, перцентили, накопительная доля по задержке) |
| `src/test/resources/load/report.html` | HTML-шаблон отчёта |

Сценарии прогона: успех (booking + shipment) и сбой (booking + payment с `failPayment=true` → **409**).

### Как получить HTTP 429 в отчёте

В обычном прогоне саги слишком быстрые — очередь не переполняется. Нужны узкая очередь, много клиентов и задержка шага:

```powershell
.\mvnw.cmd test -Pload-test `
  "-Dspring.profiles.active=test,load" `
  "-Dsaga.queue.capacity=5" `
  "-Dsaga.queue.concurrency=2" `
  "-Dload.requests=100" `
  "-Dload.concurrency=100" `
  "-Dload.stepDelayMs=800" `
  "-Dload.failureRatio=0"
```

`load.stepDelayMs` добавляет шаг `POST /mock/test/delay`, удерживающий воркер. Слотов: `concurrency + capacity` (в примере — **7**).

---

## Тесты проекта

```powershell
.\mvnw.cmd test                 # unit + integration (без load)
.\mvnw.cmd test -Pload-test     # только нагрузочный демо-прогон
```

Основные сценарии: успешная сага, сбой payment + компенсация, переполнение очереди (**429**), `capacity=0`, контекст payload.

---

## Ограничения и развитие

Текущая версия — **демонстрационный in-memory оркестратор** в одном JVM-процессе. Ниже — осознанные ограничения и логичные направления доработки.

### Архитектура и надёжность

| Сейчас | Возможное развитие |
|--------|-------------------|
| Состояние саг только в памяти | Персистентное хранилище (PostgreSQL, Redis) — переживание рестарта |
| Один экземпляр сервиса | Кластер оркестраторов, лидерство / шардирование по `sagaId` |
| Нет идемпотентности участников «из коробки» | Контракт `Idempotency-Key`, дедупликация повторных доставок |
| Компенсация best-effort без гарантии доставки | Outbox / очередь компенсаций, DLQ, ручной replay |

### Очередь и масштабирование

| Сейчас | Возможное развитие |
|--------|-------------------|
| Локальный `ThreadPoolExecutor` | Внешняя очередь (Kafka, RabbitMQ) между API и воркерами |
| `capacity = -1` ограничен RAM | Backpressure на уровне брокера, метрики глубины очереди |
| HTTP-поток блокируется до конца саги | Асинхронный API: `202 Accepted` + polling / webhook о результате |

### Наблюдаемость и эксплуатация

| Сейчас | Возможное развитие |
|--------|-------------------|
| Базовый `/stats` и логи | Prometheus, распределённые трейсы (OpenTelemetry), дашборды |
| HTML-отчёт только в load-тесте | Постоянный UI или экспорт метрик в Grafana |
| Нет аутентификации API | OAuth2 / API keys, rate limit на уровне gateway |

### Функциональность Saga

| Сейчас | Возможное развитие |
|--------|-------------------|
| Линейная цепочка шагов | Параллельные ветки, условные переходы, таймауты на всю сагу |
| Жёсткий контракт JSON payload | Схемы (JSON Schema), версионирование шагов |
| Mock-участники в том же приложении | Реальные микросервисы, service discovery, circuit breaker |

### Безопасность

| Сейчас | Возможное развитие |
|--------|-------------------|
| Доверенная сеть, произвольные URL шагов | Allowlist хостов, mTLS между оркестратором и участниками |
| Payload в открытом виде в памяти | Шифрование чувствительных полей, маскирование в логах |

---

## Структура кода

```
src/main/java/org/example/Minisaga/
├── config/          SagaProperties, AppConfig
├── service/
│   ├── SagaOrchestratorService   # оркестрация
│   ├── QueueManager              # очередь + пул
│   ├── SagaStepExecutor          # HTTP к участникам
│   ├── CompensationService       # @Async откаты
│   └── SagaRetentionService      # очистка хранилища
├── model/           SagaState, SagaContext, SagaEnvelope, SagaStep, логи
├── web/             SagaController, MockServicesController, DTO
└── exception/       QueueFullException, SagaNotFoundException, …

src/test/java/.../load/           SagaLoadDemoTest, LoadTestChartBuilder (SVG)
src/test/resources/load/        report.html, report-bar-row.html
```

### Зависимости

- `spring-boot-starter-web`
- `spring-boot-starter-validation`
- `spring-boot-starter-actuator`

Без БД и лишних фреймворков.

---

## Лицензия и назначение

Учебный/демонстрационный проект для паттерна Saga с оркестрацией, очередью и компенсациями в одном процессе. Блок [Ограничения и развитие](#ограничения-и-развитие) задаёт вектор возможных production-доработок.
