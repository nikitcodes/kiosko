# Glosario

| Término | En una línea |
|---|---|
| **202 Accepted** | "Recibí tu pedido; el resultado llegará después" |
| **401 / 403** | 401 = no sé quién eres; 403 = sé quién eres pero no puedes |
| **423 Locked** | La cuenta está bloqueada temporalmente |
| **429 Too Many Requests** | Superaste el límite de peticiones |
| **AAD** | Datos asociados que se autentican junto al cifrado (aquí, el id del usuario) |
| **AES-GCM** | Cifrado simétrico autenticado: oculta y detecta alteraciones |
| **amr** | Claim que dice cómo te autenticaste (`pwd`, `otp`) |
| **At-least-once** | Cada mensaje llega una o más veces (nunca cero) |
| **aud / iss / sub / exp** | Claims: para quién, quién lo emitió, a quién identifica, cuándo vence |
| **BCrypt** | Hash lento con sal para contraseñas |
| **Circuit breaker** | Deja de llamar a un servicio que falla, por un rato |
| **Claim** | Un dato dentro del JWT |
| **Compensación** | Acción que deshace un paso previo de una saga |
| **Consistencia eventual** | Los datos quedan coherentes, pero no al instante |
| **Consumer group** | Instancias que se reparten las particiones de un tópico |
| **Coreografía** | Saga sin director: cada servicio reacciona a eventos |
| **DLT** | Dead Letter Topic: donde van los mensajes que fallaron tras reintentos |
| **Dirty checking** | Hibernate detecta cambios en entidades y hace el UPDATE solo |
| **DTO** | Objeto que define la forma del JSON de entrada o salida |
| **Enumeración de usuarios** | Descubrir qué correos tienen cuenta por diferencias en las respuestas |
| **Flyway** | Versiona y aplica los scripts SQL del esquema |
| **HMAC** | Hash con llave; base del TOTP |
| **Idempotente** | Hacerlo dos veces = hacerlo una vez |
| **IDOR** | Acceder a datos ajenos cambiando un id en la URL |
| **JWKS** | JSON con las llaves públicas para verificar JWT |
| **JWT** | Token firmado con datos (header.payload.firma) |
| **kid** | Id de la llave con la que se firmó un JWT |
| **N+1** | Una consulta por cada elemento de una lista: lento |
| **Offset** | Posición de un mensaje en una partición de Kafka |
| **Outbox** | Tabla donde se guardan eventos en la misma transacción que el cambio de negocio |
| **Partición** | Subdivisión ordenada de un tópico |
| **Poison pill** | Mensaje que siempre hace fallar al consumidor |
| **Rate limiting** | Límite de peticiones por cliente en un tiempo |
| **Refresh token** | Token de larga vida para pedir access tokens nuevos |
| **Resource server** | Servicio que valida tokens pero no los emite |
| **Rotación** | Cada refresh entrega un refresh token nuevo y revoca el anterior |
| **RS256** | Firma JWT con RSA + SHA-256 (asimétrica) |
| **Saga** | Cadena de transacciones locales con compensaciones |
| **Sal (salt)** | Valor aleatorio que se mezcla con la contraseña antes de hashear |
| **SKIP LOCKED** | PostgreSQL salta filas bloqueadas por otra transacción |
| **Timing attack** | Deducir información midiendo cuánto tarda una respuesta |
| **Token bucket** | Algoritmo de rate limit con fichas que se recargan |
| **TOTP** | Código de 6 dígitos que cambia cada 30 s (RFC 6238) |
