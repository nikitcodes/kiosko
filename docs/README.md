# Documentación de Kiosko

Este tutorial explica **cómo se mueve cada dato** por el sistema: quién lo recibe, dónde se
valida, en qué tabla se guarda, qué evento dispara y quién lo escucha. Léelo en este orden:

| # | Documento | Qué aprendes |
|---|---|---|
| 1 | [Arquitectura](01-arquitectura.md) | Las piezas, por qué existen y cómo se hablan (HTTP vs Kafka) |
| 2 | [Cómo levantarlo](02-como-levantarlo.md) | Docker, IntelliJ, las UIs y problemas comunes |
| 3 | [Recorrido de una compra](03-recorrido-de-una-compra.md) | Una compra trazada clase por clase y tabla por tabla |
| 4 | [Seguridad y login](04-seguridad-y-login.md) | **Todo el flujo de autenticación** a detalle |
| 5 | [Servicios](servicios/README.md) | Ficha de cada microservicio: endpoints, tablas, eventos, clases |
| 6 | [Eventos y Kafka](06-eventos-y-kafka.md) | Tópicos, outbox, idempotencia, reintentos, DLT |
| 7 | [Datos](07-datos.md) | Las 6 bases de datos y sus tablas |
| 8 | [Conceptos de código](08-conceptos-de-codigo.md) | Spring, JPA, transacciones, records... con ejemplos del repo |
| 9 | [Pruebas y experimentos](09-pruebas-y-experimentos.md) | Cómo romper el sistema a propósito y ver qué pasa |
| 10 | [Auditoría de seguridad](10-auditoria-de-seguridad.md) | Resultado de la revisión de seguridad y qué se corrigió |
| — | [Glosario](glosario.md) | Términos en una línea |

**Diagramas interactivos**: abre [`diagramas/index.html`](diagramas/index.html) en el navegador.
Puedes hacer clic en cada nodo para ver su explicación, hacer zoom y exportarlos como imagen.

Los diagramas que ves dentro de estos `.md` usan **Mermaid**: GitHub e IntelliJ los dibujan solos
(en IntelliJ, activa el plugin "Mermaid" si no los ves).

> Convención: cuando un documento dice `auth-service/.../AuthService.java` se refiere a
> `services/auth-service/src/main/java/pe/kiosko/auth/...`. Abre ese archivo al leer: el código
> tiene comentarios que continúan la explicación.
