# 5. Fichas de los servicios

Cada ficha responde: ¿qué hace?, ¿qué expone?, ¿qué guarda?, ¿qué eventos produce y consume? y
¿qué hace cada clase?

| Servicio | Puerto | Base | Ficha |
|---|---|---|---|
| api-gateway | 8080 | — (Redis) | [api-gateway.md](api-gateway.md) |
| auth-service | 8081 | auth_db | [auth-service.md](auth-service.md) |
| catalog-service | 8082 | catalog_db + Redis | [catalog-service.md](catalog-service.md) |
| order-service | 8083 | order_db | [order-service.md](order-service.md) |
| inventory-service | 8084 | inventory_db | [inventory-service.md](inventory-service.md) |
| payment-service | 8085 | payment_db | [payment-service.md](payment-service.md) |
| notification-service | 8086 | notification_db | [notification-service.md](notification-service.md) |

## Estructura que repiten todos

```text
services/<servicio>/
├── pom.xml                         dependencias (cada una comentada)
└── src/main/
    ├── java/pe/kiosko/<servicio>/
    │   ├── <Servicio>Application   main + anotaciones que activan funciones (@EnableScheduling...)
    │   ├── config/                 SecurityConfig, TimeConfig, y la config propia del servicio
    │   ├── common/                 ApiException, ApiExceptionHandler, PageResponse
    │   ├── messaging/              Outbox*, ProcessedEvent*, EventJson, KafkaErrorConfig
    │   └── <dominio>/              entidades, repositorios, servicio, controller, listener
    └── resources/
        ├── application.yml         puerto, base, Kafka, seguridad (comentado)
        └── db/migration/V*.sql     esquema (Flyway)
```

Capas, de afuera hacia adentro:

```mermaid
flowchart LR
    HTTP([HTTP]) --> CTRL[Controller<br/>traduce JSON ↔ Java]
    KAFKA([Kafka]) --> LIS[Listener<br/>traduce evento ↔ Java]
    CTRL --> SVC[Service<br/>reglas de negocio + @Transactional]
    LIS --> SVC
    SVC --> ENT[Entidad<br/>estado + reglas propias]
    SVC --> REPO[Repository<br/>SQL vía JPA]
    SVC --> OUT[OutboxWriter<br/>evento en la misma TX]
    REPO --> DB[(PostgreSQL)]
    OUT --> DB
```
