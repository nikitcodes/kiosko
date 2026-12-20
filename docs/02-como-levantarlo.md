# 2. Cómo levantarlo

## 2.1 Requisitos

| Programa | Para qué | Notas |
|---|---|---|
| Docker Desktop | Correr PostgreSQL, Kafka, Redis, Mailpit, Jaeger (y opcionalmente los servicios) | En Windows usa el backend WSL 2. Dale al menos **6 GB de RAM** en Settings → Resources |
| JDK 21 o superior | Compilar y correr los servicios desde IntelliJ | IntelliJ puede descargarlo: File → Project Structure → SDK → Download JDK |
| IntelliJ IDEA | Editor + Maven integrado + cliente HTTP para los `.http` | Community sirve; Ultimate además trae vista de Spring |

No necesitas instalar Maven aparte: IntelliJ trae uno.

## 2.2 Los secretos: el archivo `.env`

En la raíz hay un `.env` **ya generado con contraseñas aleatorias** (y un `.env.example` de
plantilla). Lo leen:

- `docker compose`, automáticamente.
- Cada servicio cuando lo corres desde IntelliJ, gracias a esta línea de su `application.yml`:
  `spring.config.import: optional:file:../../.env[.properties]`

`.env` está en `.gitignore`: **nunca lo subas a GitHub**. Si subes el proyecto, quien lo clone
copia `.env.example` como `.env` y pone sus propios valores.

## 2.3 Modo A — todo en Docker (lo más simple)

```bash
cd D:\Repos\kiosko
docker compose --profile apps up -d --build
```

- La primera vez compila los 7 servicios dentro de Docker (5–10 min). Las siguientes, segundos.
- `--profile apps` incluye los microservicios; sin él solo se levanta la infraestructura.
- Verás los logs de un servicio con `docker compose logs -f order-service`.

Comprobar que todo está arriba:

```bash
docker compose ps
```

Todos deben estar `running` y `kafka-init` en `exited (0)` (ese termina después de crear los tópicos).

## 2.4 Modo B — infraestructura en Docker, servicios en IntelliJ (para depurar)

Este es el modo para **poner breakpoints** y ver el código ejecutándose.

1. Solo infraestructura:
   ```bash
   docker compose up -d
   ```
2. Abre la carpeta `kiosko` en IntelliJ (File → Open → el `pom.xml` raíz → "Open as Project").
   Espera a que Maven descargue las dependencias (barra de abajo).
3. Corre las clases `*Application.java` de cada servicio (clic en ▶ junto al `main`). Orden
   recomendado: `AuthServiceApplication` primero, luego el resto, el gateway al final.
4. En la configuración de ejecución, el *Working directory* debe ser la carpeta del módulo
   (`services/auth-service`, etc.), que es el valor por defecto. Así encuentra `../../.env`.

Con el modo B, auth-service escribe sus llaves RSA en `services/auth-service/.keys/` (ignorada por Git).

> No mezcles: si un servicio corre en Docker y otro en IntelliJ, las direcciones (`auth-service`
> vs `localhost`) no coinciden. Usa A o B completos.

## 2.5 Las ventanas para observar

| URL | Qué mirar |
|---|---|
| http://localhost:8025 — **Mailpit** | Correos de verificación, recuperación, bloqueo, pedidos |
| http://localhost:8090 — **Kafka UI** | Topics → `order.created` → Messages: el JSON de cada evento. Consumers: el avance (offset) de cada grupo |
| http://localhost:16686 — **Jaeger** | Service: `api-gateway` → Find Traces: una compra con sus llamadas a catalog y los eventos |
| `docker compose exec postgres psql -U kiosko_admin -d order_db` | Consultar tablas: `select id, status, total from orders;` |

## 2.6 Primera prueba (5 minutos)

En IntelliJ abre `http/01-registro-y-verificacion.http`, elige el entorno **local** arriba a la
derecha y ejecuta las peticiones 1→4 con ▶. Luego `06-compras-saga.http` (0, A1, A2).
Si usas Postman: Import → `postman/kiosko.postman_collection.json`.

## 2.7 Problemas comunes

| Síntoma | Causa | Solución |
|---|---|---|
| `bind: address already in use` (5432, 6379, 9092, 8080) | Tienes PostgreSQL/Redis/otro programa local en ese puerto | Detén el programa local o cambia el puerto izquierdo en `docker-compose.yml` (`"127.0.0.1:5433:5432"`) |
| auth-service: `password authentication failed for user "auth_user"` | El volumen de PostgreSQL se creó con contraseñas viejas del `.env` | `docker compose down -v` (borra volúmenes) y vuelve a levantar |
| `TOTP_ENCRYPTION_KEY debe ser exactamente 32 bytes` | Falta o está mal la variable en `.env` | Genera una con el comando que está comentado en `.env` |
| `/docker-entrypoint-initdb.d/01-create-databases.sh: bad interpreter` | El `.sh` tiene saltos de línea Windows (CRLF) | En IntelliJ, abajo a la derecha cambia `CRLF` por `LF` y guarda. `.gitattributes` lo previene al clonar |
| order-service: `CATALOG_UNAVAILABLE` (503) | catalog-service caído o el circuit breaker abierto | Revisa `docker compose logs catalog-service`; el circuito se cierra solo a los 10 s |
| Los servicios arrancan pero no consumen eventos | Los tópicos no existen | `docker compose logs kafka-init` debe listar los tópicos; si no, `docker compose up kafka-init` |
| Todo va lentísimo | Poca RAM para Docker | Sube la memoria en Docker Desktop o usa el modo B |
| `EMAIL_NOT_VERIFIED` al comprar | El JWT dice `email_verified: false` | Verifica el correo (01) y **vuelve a hacer login o refresh**: el claim se actualiza en el token nuevo |

## 2.8 Apagar

```bash
docker compose --profile apps down      # para todo, conserva los datos de PostgreSQL
docker compose --profile apps down -v   # para todo y BORRA los datos (empezar de cero)
```

## 2.9 Compilar y correr las pruebas

```bash
mvn clean verify        # desde la raíz: compila los 8 módulos y corre las pruebas unitarias
```

Desde IntelliJ: panel Maven (derecha) → kiosko → Lifecycle → verify.
