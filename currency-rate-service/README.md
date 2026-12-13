# Currency Rate Service

Сервис для реализации конверсии курсов валют.

## Запуск

Из корня проекта запустите
`docker compose up -d --build`. 
Для запуска одного сервиса со всеми его зависимостями: `docker compose up -d --build currency-rate-service`.
Данные хранятся в томе `currency-data`.
Тесты запустить командой `./gradlew test`.

## Обновление

Планировщик запускается при старте и затем через `RATES_INTERVAL` после завершения
предыдущего запуска (по умолчанию PT1H). Блокировка ShedLock `updateRates`
использует время базы. Для отключения планировщика задайте `RATES_SCHEDULING=false`.

В начальной конфигурации активны USD, EUR и GBP. Основной источник ERA -
[Rates By Exchange Rate API](https://www.exchangerate-api.com), резервный FRK -
[Frankfurter](https://frankfurter.dev/v1/). Оба возвращают дневные котировки
относительно USD. ERA передаёт Unix-время, для даты FRK принято 00:00 UTC.
Адреса можно переопределить через `RATES_EXCHANGEURL` и `RATES_FRANKFURTERURL`.
Приоритет и доступность задаются в `rate_providers`.

Пока провайдеры не опубликовали более свежий снимок, повторный запуск может
завершиться с `no_valid_snapshot`. Текущие курсы при этом сохраняются. До первого
успешного обновления запрос курса возвращает 404. При изменении справочника валют
или коэффициентов новые настройки применятся со следующим свежим снимком.

Пример коэффициента для одного направления в базе currency_service

```sql
INSERT INTO rate_adjustments(source_code, destination_code, coefficient, valid_from)
VALUES ('USD', 'EUR', 0.995, now());
```

Базовое значение коэффициента равно 1. Вычисление использует BigDecimal и одно
округление после применения коэффициента (`RATES_SCALE=12`, `RATES_ROUNDING=HALF_EVEN`).

## Внутренний API

[Контракт OpenAPI](openapi/currency-rate-service.yaml) служит источником интерфейса
контроллера, DTO и Feign-клиента Individuals API.

- `GET /api/v1/rates?from=USD&to=EUR` возвращает открытый интервал.
- `GET /api/v1/rates?from=USD&to=EUR&timestamp=2026-01-02T00:00:00Z` ищет
  запись на полуоткрытом интервале [начало, конец). `effectiveAt` и совместимое
  поле `rateTimestamp` обозначают начало интервала, `rateId` идентифицирует запись.
- `GET /api/v1/currencies`, `GET /api/v1/rate-providers` возвращают справочники.
- `GET /api/v1/health` проверяет доступность HTTP, `GET /actuator/health` также проверяет БД.

В Grafana доступны метрики Prometheus `rates_update_success_total`,
`rates_update_failed_total`, `rates_update_skipped_total`, `rates_update_pairs_total`,
`rates_update_duration_seconds_count`, `rates_provider_failures_total` и
`rates_queries_total`. Для поиска логов в Loki используйте
`{app="currency-rate-service"}`. Трассировки отправляются в Tempo.

## Перевод через Individuals API

Оба запроса требуют Bearer JWT и `Content-Type: application/json`.
Пользователь определяется по `sub`.

`POST /v1/transactions/transfer/init`

```json
{
  "walletUid": "fba21646-e466-402a-86da-2921ee670690",
  "targetWalletUid": "17fe1d84-c439-43cc-a77c-e0d43da445a5",
  "amount": 100.00
}
```

Ответ содержит `fee`, `debitAmount`, `creditAmount`, `rateSnapshot`, `available`,
`quoteToken` и `expiresAt`. При одинаковых валютах курс равен 1.
Комиссия 0,5% списывается сверх суммы, зачисление округляется до двух знаков HALF_UP.

`POST /v1/transactions/transfer/confirm` требует дополнительный заголовок
`Idempotency-Key` с UUID. Тело запроса

```json
{"quoteToken":"<значение из init>"}
```

Transaction Service проверяет подпись, срок (по умолчанию пять минут) и владельца.
Ошибки `INVALID_QUOTE` и `EXPIRED_QUOTE` возвращаются с HTTP 400, чужой токен - 403.
Повтор с тем же ключом в пределах срока действия возвращает прежний результат.
Попытка повторно использовать подтверждённый токен с другим ключом даёт 409.

Для нескольких экземпляров Transaction Service или сохранения действительности
токенов при рестарте задайте общий `QUOTE_SIGNING_KEY` в Base64. Без настройки ключ создаётся в памяти при старте каждого экземпляра.
