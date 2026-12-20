# 8. Conceptos de código (con ejemplos del repo)

Cada concepto: qué es, la sintaxis mínima y **dónde verlo** en el proyecto.

---

## Java

### Records
Clase inmutable de datos en una línea. Java genera constructor, getters (`email()`, no `getEmail()`),
`equals`, `hashCode` y `toString`.

```java
public record LoginRequest(@NotBlank @Email String email, @NotBlank String password) { }
var r = new LoginRequest("ana@mail.com", "secreta");
r.email();   // "ana@mail.com"
```
Dónde: todos los DTOs (`AuthDtos`, `OrderDtos`) y eventos (`libs/kiosko-events`).

### Records anidados y métodos estáticos de fábrica
```java
public record LoginResponse(boolean mfaRequired, String mfaToken, TokenResponse tokens) {
    public static LoginResponse mfaRequired(String token) { return new LoginResponse(true, token, null); }
}
```
Dónde: `AuthDtos.LoginResponse`, `FakePaymentGateway.Result`.

### Optional
Un valor que puede no estar. Obliga a manejar el "no existe" en vez de recibir `null`.
```java
User user = users.findById(id).orElseThrow(() -> ApiException.notFound("Usuario no encontrado"));
users.findByEmail(email).filter(u -> !u.isEmailVerified()).ifPresent(this::sendVerification);
```
Dónde: repositorios y servicios.

### Lambdas, referencias a métodos y streams
```java
order.getItems().stream()                       // recorre la lista
     .map(i -> new OrderCreated.Item(i.getSku(), i.getQuantity(), i.getUnitPrice()))
     .toList();
Collectors.toMap(ProductSnapshot::sku, Function.identity())   // Clase::método = lambda corta
quantities.merge(sku, qty, Integer::sum);                     // suma si la clave ya existe
```
Dónde: `OrderService.create`, `OrderPlacementService`, `InventoryService.reserve`.

### Interfaz funcional propia
```java
@FunctionalInterface
private interface ReservationAction { void apply(StockItem item, Reservation r, Instant now); }
apply(orderId, (item, r, now) -> { item.release(r.getQuantity(), now); r.markReleased(now); });
```
Dónde: `InventoryService` (permite que `commit` y `release` compartan el mismo recorrido).

### Text blocks
SQL de varias líneas sin concatenar: `"""` … `"""`. Dónde: `OutboxRepository.lockNextBatch`.

---

## Spring Core

### Beans e inyección de dependencias
Spring crea los objetos (beans) y los pasa por el **constructor**. Nunca haces `new AuthService(...)`.

```java
@Service
public class AuthService {
    private final UserRepository users;
    public AuthService(UserRepository users /*, ... */) { this.users = users; }
}
```

| Anotación | Significa |
|---|---|
| `@Component` | "Crea un bean de esta clase" (genérico) |
| `@Service` | Igual, pero indica lógica de negocio |
| `@Repository` / interfaces `JpaRepository` | Acceso a datos |
| `@RestController` | Bean que atiende HTTP y devuelve JSON |
| `@Configuration` + `@Bean` | Una clase con métodos que **fabrican** beans (`SecurityConfig.passwordEncoder()`) |

### Configuración tipada
```java
@ConfigurationProperties(prefix = "kiosko.auth")
public record AuthProperties(Duration accessTokenTtl, int maxFailedLogins, ...) { }
```
`access-token-ttl: 15m` del YAML → `Duration` de 15 minutos. Requiere `@ConfigurationPropertiesScan`.
Dónde: `AuthProperties`, `PaymentProperties`.

### Placeholders `${VAR:defecto}`
`url: ${AUTH_DB_URL:jdbc:postgresql://localhost:5432/auth_db}`: variable de entorno o el valor por
defecto. Sin defecto (`${AUTH_DB_PASSWORD}`) → si falta, **el servicio no arranca** (bien para secretos).

### `Clock` inyectado
`Instant.now(clock)` en vez de `Instant.now()`: en las pruebas se usa `Clock.fixed(...)`. Dónde:
`TimeConfig` + `TotpServiceTest`.

### Proxies (lo que hay detrás de `@Transactional`, `@Cacheable`)
Spring envuelve tu bean en un **proxy** que intercepta las llamadas. Consecuencia importante:
**una llamada desde dentro de la misma clase no pasa por el proxy** y la anotación se ignora. Por
eso `OrderPlacementService` y `OrderService` son clases separadas.

---

## Transacciones (`@Transactional`)

| Variante | Efecto | Dónde |
|---|---|---|
| `@Transactional` | Todo el método en una transacción; rollback si sale `RuntimeException` | casi todos los servicios |
| `readOnly = true` | Optimiza lecturas (sin dirty checking) | consultas |
| `noRollbackFor = ApiException.class` | **Confirma** los cambios aunque se lance esa excepción | `AuthService.login`, `RefreshTokenService.rotate`, `MfaService.completeLogin` |
| `propagation = MANDATORY` | Falla si no hay una transacción ya abierta | `OutboxWriter`, `ProcessedEventGuard` |
| (por defecto) `REQUIRED` | Se une a la transacción existente o abre una | — |

**Ojo con la propagación de reglas**: si un método `@Transactional` normal llama a otro con
`noRollbackFor`, la regla que manda al final es la del **exterior**. Por eso `AuthService.refresh`
también tiene `noRollbackFor`.

---

## JPA / Hibernate / Spring Data

| Concepto | Sintaxis | Dónde |
|---|---|---|
| Entidad | `@Entity @Table(name = "users")` + constructor `protected` vacío | todas las entidades |
| Clave primaria | `@Id private UUID id;` (la generamos en el constructor) | — |
| Id autogenerado | `@GeneratedValue(strategy = IDENTITY)` → BIGSERIAL | `OutboxEvent` |
| Enum como texto | `@Enumerated(EnumType.STRING)` | `Role`, `OrderStatus` |
| Relación 1–N | `@OneToMany(mappedBy = "order", cascade = ALL, orphanRemoval = true)` | `Order.items` |
| Relación N–1 | `@ManyToOne(fetch = LAZY) @JoinColumn(name = "order_id")` | `OrderItem.order` |
| Repositorio | `interface UserRepository extends JpaRepository<User, UUID>` | todos |
| Query derivada | `findByEmail`, `findAllBySkuIn`, `existsByOrderId`, `findTop50By…OrderBySentAtDesc` | repositorios |
| JPQL | `@Query("update RefreshToken t set t.revokedAt = :now where …")` + `@Modifying` | `RefreshTokenRepository` |
| SQL nativo | `@Query(value = "… FOR UPDATE SKIP LOCKED", nativeQuery = true)` | `OutboxRepository` |
| Bloqueo pesimista | `@Lock(LockModeType.PESSIMISTIC_WRITE)` → `SELECT … FOR UPDATE` | `StockItemRepository`, tokens |
| Bloqueo optimista | `@Version private long version;` | `Order` |
| Evitar N+1 | `@EntityGraph(attributePaths = "items")` | `OrderRepository.findWithItemsById` |
| Paginación | `PageRequest.of(page, size, Sort.by("createdAt").descending())` | listados |
| Dirty checking | Cambiar una entidad gestionada → UPDATE automático al hacer commit | `AuthService.login` |
| `open-in-view: false` | La sesión de BD no se queda abierta hasta que se escribe la respuesta | todos los `application.yml` |
| `ddl-auto: validate` | Hibernate no crea tablas; verifica que coincidan con Flyway | todos |

### Flyway
Archivos `V1__descripcion.sql`, `V2__…` en `db/migration`. Se aplican una vez, en orden, y quedan
registrados en `flyway_schema_history`. **Nunca edites uno ya aplicado**: crea `V3__…`.

---

## Spring Web (MVC)

| Anotación / clase | Qué hace |
|---|---|
| `@RequestMapping("/api/orders")` | Prefijo de rutas del controller |
| `@GetMapping("/{id}")`, `@PostMapping` | Método HTTP + ruta |
| `@PathVariable UUID id` | Trozo de la URL, convertido a UUID |
| `@RequestParam(defaultValue = "0") int page` | `?page=…` |
| `@RequestBody` + `@Valid` | JSON → record, validado |
| `@ResponseStatus(HttpStatus.ACCEPTED)` | Código de éxito |
| `ResponseEntity.accepted().location(uri).body(x)` | Control total de estado, headers y cuerpo |
| `@RestControllerAdvice` + `@ExceptionHandler` | Manejo global de errores (`ApiExceptionHandler`) |
| `ProblemDetail` | Formato estándar de error (RFC 9457) |
| `RestClient` | Cliente HTTP (`CatalogClient`) |
| `ParameterizedTypeReference<List<X>>` | Decirle a Jackson el tipo genérico completo |

### Bean Validation
`@NotBlank`, `@Email`, `@Size(min, max)`, `@Pattern(regexp)`, `@Min`, `@Max`, `@DecimalMin`,
`@Digits`, `@NotEmpty`, `List<@Valid ItemRequest>`. Dónde: todos los DTOs.

---

## Spring Security

| Pieza | Qué hace | Dónde |
|---|---|---|
| `SecurityFilterChain` | Cadena de filtros: quién entra a qué ruta | `*/config/SecurityConfig` |
| `.requestMatchers(...).permitAll()` / `.hasRole("ADMIN")` / `.authenticated()` | Reglas | idem |
| `.oauth2ResourceServer(o -> o.jwt(...))` | Validar `Bearer` JWT | idem |
| `SessionCreationPolicy.STATELESS` | Sin sesión en el servidor | idem |
| `@AuthenticationPrincipal Jwt jwt` | El token validado en el controller | controllers |
| `jwt.getSubject()`, `getClaimAsString("email")` | Leer claims | `OrderPlacementService` |
| `PasswordEncoder` | `encode()` y `matches()` | `AuthService` |
| `JwtEncoder` / `JwtDecoder` | Firmar / verificar | `JwtConfig` |
| `ServerHttpSecurity` | Versión reactiva (WebFlux) | gateway |

---

## Kafka con Spring

| Pieza | Qué hace | Dónde |
|---|---|---|
| `KafkaTemplate<String, String>` | Publicar: `send(topic, key, value)` → `CompletableFuture` | `OutboxRelay` |
| `@KafkaListener(topics = …)` | Método que se ejecuta por cada mensaje | `*Listener` |
| `spring.kafka.consumer.group-id` | Grupo de consumidores del servicio | `application.yml` |
| `DefaultErrorHandler` + `FixedBackOff` | Reintentos | `KafkaErrorConfig` |
| `DeadLetterPublishingRecoverer` | Enviar a `.DLT` | idem |

---

## Otras piezas de Spring

| Pieza | Qué hace | Dónde |
|---|---|---|
| `@Scheduled(fixedDelay = 500)` / `cron` | Tareas periódicas (requiere `@EnableScheduling`) | `OutboxRelay`, `TokenCleanupJob` |
| `@Cacheable` / `@CacheEvict` | Caché (requiere `@EnableCaching`) | `ProductService` |
| `CircuitBreakerFactory.create("x").run(llamada, fallback)` | Circuit breaker | `CatalogClient` |
| `ApplicationRunner` | Código al terminar de arrancar | `AdminBootstrap` |
| `JavaMailSender` + `SimpleMailMessage` | Enviar correos | `MailService` |
| `Mono` / `Flux` | Valores reactivos (0..1 / 0..N) | `RateLimitConfig` |

---

## Criptografía usada (JCA)

| Uso | API | Dónde |
|---|---|---|
| Azar seguro | `new SecureRandom().nextBytes(b)` | `SecureTokens` |
| Hash de tokens | `MessageDigest.getInstance("SHA-256")` | `SecureTokens.sha256Hex` |
| HMAC del TOTP | `Mac.getInstance("HmacSHA1")` | `TotpService` |
| Cifrado autenticado | `Cipher.getInstance("AES/GCM/NoPadding")` + `GCMParameterSpec` + `updateAAD` | `SecretCipher` |
| Llaves RSA | `KeyPairGenerator.getInstance("RSA")`, `PKCS8EncodedKeySpec`, `X509EncodedKeySpec` | `RsaKeyManager` |
| Comparación en tiempo constante | `MessageDigest.isEqual(a, b)` | `TotpService.verify` |

---

## Docker

| Concepto | Dónde |
|---|---|
| Multi-stage build (compilar en una imagen, ejecutar en otra más chica) | `docker/service.Dockerfile` |
| `ARG MODULE` para reusar un Dockerfile | idem |
| `--mount=type=cache` (caché de Maven entre builds) | idem |
| Usuario sin privilegios (`USER app`) | idem |
| Perfiles de compose (`profiles: [apps]`) | `docker-compose.yml` |
| `depends_on` + `condition: service_healthy` | idem |
| Anclas YAML (`x-service-env: &service-env` / `<<: *service-env`) | idem |
| Volúmenes con nombre (`pgdata`, `authkeys`) | idem |
| Scripts de inicialización (`/docker-entrypoint-initdb.d`) | `infra/postgres/init` |
