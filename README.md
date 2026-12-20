# Kiosko — e-commerce con microservicios (proyecto de práctica)

Tienda online pequeña construida con **7 microservicios Java / Spring Boot**, comunicados por
**HTTP** (síncrono) y **Kafka** (eventos asíncronos), cada uno con **su propia base de datos
PostgreSQL**, y con un **servicio de login propio** (JWT firmado con RSA, refresh tokens con
rotación, 2FA con TOTP, verificación de correo, recuperación de contraseña, bloqueo por intentos y
rate limiting).

El objetivo no es vender café: es **aprender cómo se conecta todo**. Cada archivo de código está
comentado, y la carpeta [`docs/`](docs/README.md) es un tutorial completo.

```text
                        ┌──────────────┐
  Cliente (.http /      │ API Gateway  │  :8080  ← única puerta de entrada
  Postman)  ──────────▶ │ JWT + rate   │
                        │ limit + rutas│
                        └──────┬───────┘
          ┌───────────┬────────┼─────────┬────────────┬──────────────┐
          ▼           ▼        ▼         ▼            ▼              ▼
     auth-service  catalog   order   inventory     payment     notification
       :8081       :8082     :8083     :8084        :8085          :8086
      auth_db    catalog_db order_db inventory_db payment_db  notification_db
                  + Redis      │          │            │              │
                               └──────────┴──── Kafka ─┴──────────────┘
```

## Arranque rápido

Requisitos: **Docker Desktop**, **JDK 21+** e **IntelliJ IDEA** (trae Maven integrado).

```bash
# 1. Todo en Docker (infra + los 7 servicios). La primera vez tarda varios minutos compilando.
docker compose --profile apps up -d --build

# 2. Abre http/01-registro-y-verificacion.http en IntelliJ y ejecuta las peticiones en orden.
```

| Herramienta | URL | Para qué |
|---|---|---|
| API Gateway | http://localhost:8080 | la API |
| Mailpit | http://localhost:8025 | bandeja falsa: ahí llegan todos los correos |
| Kafka UI | http://localhost:8090 | ver tópicos y mensajes |
| Jaeger | http://localhost:16686 | trazas: una compra recorriendo todos los servicios |

Detalles, modo IntelliJ y solución de problemas: [docs/02-como-levantarlo.md](docs/02-como-levantarlo.md).

## Estructura de carpetas

```text
kiosko/
├── pom.xml                      POM padre (multi-módulo Maven)
├── docker-compose.yml           infraestructura + servicios
├── .env / .env.example          secretos locales (.env NO se sube a Git)
├── docker/service.Dockerfile    un Dockerfile para todos los servicios
├── infra/
│   ├── postgres/init/           crea una BD y un usuario por servicio
│   └── kafka/create-topics.sh   crea los tópicos de Kafka
├── libs/kiosko-events/          contratos de los eventos (records Java) compartidos
├── services/
│   ├── api-gateway/             Spring Cloud Gateway (WebFlux)
│   ├── auth-service/            login, JWT, 2FA, correo, contraseñas
│   ├── catalog-service/         productos y precios (+ caché Redis)
│   ├── order-service/           pedidos, inicio de la saga, circuit breaker
│   ├── inventory-service/       stock y reservas
│   ├── payment-service/         pagos (pasarela simulada)
│   └── notification-service/    correos de pedidos
├── http/                        peticiones para IntelliJ (.http)
├── postman/                     la misma colección para Postman
├── docs/                        tutorial + diagramas interactivos
├── THREAT-MODEL.md              quién puede atacar, qué se protege y dónde se hace cumplir
└── .claude/skills/              skills de Claude (mermaid, archify, security-audit)
```

## Documentación

Empieza por **[docs/README.md](docs/README.md)**. Los diagramas interactivos están en
[`docs/diagramas/`](docs/diagramas/index.html): ábrelos con doble clic, se ven en el navegador.

Seguridad: el modelo de amenazas está en [`THREAT-MODEL.md`](THREAT-MODEL.md) y el resultado de la
revisión (qué se encontró y cómo se corrigió) en [`docs/10-auditoria-de-seguridad.md`](docs/10-auditoria-de-seguridad.md).

## Skills de Claude incluidas

En `.claude/skills/` están las skills usadas para construir este proyecto (Claude Code las carga
solas al abrir esta carpeta): **mermaid** (diagramas en los `.md`), **archify** (diagramas
interactivos) y **security-audit** (auditoría). Ver [`.claude/README.md`](.claude/README.md).

## Stack

Java 21 · Spring Boot 4.1 · Spring Cloud 2025.1 (Gateway, CircuitBreaker/Resilience4j) ·
Spring Security 7 (OAuth2 Resource Server, Nimbus JOSE) · Spring Data JPA / Hibernate 7 · Flyway ·
PostgreSQL 17 · Apache Kafka 4 (KRaft) · Redis 7 · Mailpit · Jaeger (OpenTelemetry) · Docker Compose.
