# Documento de Requerimientos de Producto (PRD)

## Proyecto: Hub de Notificaciones Distribuido, Resiliente y Seguro

### 1. Visión General del Producto

El sistema consiste en una API RESTful que actúa como un Hub centralizado para la recepción de solicitudes de notificación provenientes de múltiples clientes externos. El backend procesa estas solicitudes de forma asincrónica , garantizando la resiliencia en la entrega a través de múltiples canales de despacho y manteniendo un estricto desacoplamiento entre la recepción del mensaje y su procesamiento. El acceso a la API está protegido mediante un esquema de autenticación por tokens dinámicos (API Keys) gestionados en base de datos.

#### 1.1 Stack Tecnológico y Sistema de Construcción (Build Tool)

* **Build System:** El proyecto se construirá e integrará de manera obligatoria utilizando **Apache Maven** como herramienta de gestión de dependencias y ciclo de vida de construcción (utilizando el archivo `pom.xml` estándar).
* **Core Runtime:** **Java 21** (LTS) aprovechando características modernas como Records, Text Blocks y Pattern Matching.
* **Framework:** **Spring Boot 3.x** (proveyendo el contenedor de inyección de dependencias, seguridad y soporte de transacciones).
* **Database:** **PostgreSQL** para la persistencia relacional.

---

### 2. Requerimientos Funcionales (FR)

#### RF-01: Ingress API (`POST /api/v1/notifications`)

* **Contrato de Entrada:** Recibe un payload JSON con los campos obligatorios: `recipient`, `subject`, `body`, `priority` y un campo Enum llamado `channel` (`LOG`, `EMAIL`, `SERVICE`).
* **Validación Condicional de Destinatario (Recipient):** Dependiendo del canal seleccionado en `channel`, la aplicación validará semánticamente (Nivel 2) el formato del campo `recipient`:
  * Si `channel` es `EMAIL`, se validará que `recipient` tenga un formato de dirección de correo electrónico válido (ej: `user@example.com`).
  * Si `channel` es `SERVICE`, se validará que `recipient` sea una URL válida utilizando los protocolos `http://` o `https://`.
  * Si `channel` es `LOG`, se aceptará cualquier cadena de caracteres no vacía que identifique el destino.
  Cualquier incumplimiento en estas reglas resultará en un rechazo inmediato de la petición con código `400 Bad Request`.
* **Validación de Metadata para Canal `SERVICE`:** Si el canal es `SERVICE`, se validará obligatoriamente que dentro del mapa `metadata` existan las claves: `service`, `apikey` y `url`.
  * El atributo `service` dentro de metadata debe estar en **mayúsculas** y solo admitirá los valores `WHATSAPP` o `TELEGRAM`. Cualquier otro texto o formato incorrecto lanzará un mensaje de error inmediato al usuario (`400 Bad Request`) y la notificación no será recepcionada.
* **Validación de Parámetros de Reintentos en Metadata:** El usuario puede enviar de forma opcional parámetros específicos de reintento en el mapa `metadata`. El sistema debe validar que:
  * No se reciban valores numéricos negativos.
  * El número máximo de reintentos permitido es **10**.
  * El tiempo de espera entre cada reintento no supere los **2700 segundos**.
  Si no se cumplen estas condiciones o los tipos de datos son inválidos, se informará al usuario mediante una excepción descriptiva y no se aceptará la solicitud.
* **Idempotencia (Idempotency-Key):** Para evitar envíos duplicados frente a reintentos automáticos del cliente, la API validará el uso de un header `Idempotency-Key`.
  * **Resolución de Colisiones Concurrentes (Condición de Carrera):** Debido a que dos peticiones idénticas de un cliente móvil inestable pueden golpear el servidor exactamente al mismo milisegundo, la verificación no debe basarse en un simple chequeo previo de lectura y escritura (`SELECT` y luego `INSERT`), ya que ambos hilos verían que la clave no existe provocando fallos cruzados.
  * **Estrategia Atómica:** El sistema intentará insertar la clave de idempotencia de manera directa en la tabla `IDEMPOTENCY` protegida por su llave primaria única. Si se produce una excepción de violación de restricción de unicidad en la base de datos (como `DataIntegrityViolationException` de Spring / PostgreSQL constraint violation), el hilo que pierda la carrera abortará su transacción con un rollback seguro, capturará la excepción sin propagarla como un error al cliente, recuperará la notificación previamente registrada por el hilo ganador asociada a esa clave de idempotencia, y retornará de forma limpia exactamente la misma respuesta exitosa `202 Accepted` con el `uuid` original de la transacción ganadora.
  * En flujos no concurrentes estándar, si la clave ya existe al consultar la base, aborta la creación de nuevos registros y retorna inmediatamente el mismo `202 Accepted` con el `uuid` generado en la transacción original.
* **Respuesta RESTful / HATEOAS:** Ante una solicitud válida, el endpoint responde un código `202 Accepted`. El payload de retorno contendrá la información enviada por el cliente, un identificador único en formato **UUID** (ocultando el ID secuencial interno de la base de datos) y un atributo con la **URL directa** para poder consultar el estado asincrónico del mensaje.

#### RF-02: Endpoint de Consulta de Estado (`GET /api/v1/notifications/{uuid}`)

* Permite a los clientes consultar el estado actual en el que se encuentra la notificación mediante su `uuid`.

#### RF-03: Gestión de API Keys (Seguridad)

* **Endpoint de Creación (`POST /api/v1/apikeys`):** Permite generar nuevas API Keys. Este endpoint requiere de forma exclusiva el rol `ADMIN` y debe recibir en el payload el rol de la llave que se desea generar (`ADMIN` o `NOTIFICATION`). Las nuevas llaves creadas por aquí tendrán una validez de **10 días**.

---

### 3. Seguridad con Spring Security

* **Autenticación mediante API Key:** El acceso a los endpoints de notificación (`POST /api/v1/notifications`), consulta (`GET /api/v1/notifications/{uuid}`) y creación de llaves estará securizado por **Spring Security** implementando un filtro personalizado antes del filtro de autenticación estándar de la arquitectura.
* **Validación Segura de API Key (Estrategia de Optimización de BCrypt):** Debido a que **BCrypt utiliza un salt dinámico aleatorio, es criptográficamente imposible realizar una búsqueda directa en SQL** (tipo `WHERE encrypted_key = :rawKey`). Para evitar el anti-patrón de leer la tabla de autenticación completa a la memoria de la JVM en cada petición HTTP, el filtro de Spring Security implementará la siguiente optimización:
  * **Filtro SQL de Llaves Activas:** El filtro realizará una consulta a la base de datos para recuperar únicamente las API Keys que se encuentren vigentes y no expiradas (`WHERE expires_at > NOW()`). Como el ecosistema de clientes autorizados integrados es típicamente acotado, esto reduce el universo de comparación a un puñado extremadamente pequeño de llaves activas.
  * **Comprobación en Memoria:** El sistema iterará sobre este grupo reducido de llaves recuperadas y validará la coincidencia en memoria de manera segura utilizando el comprobador de hashing estándar de Spring Security (`PasswordEncoder.matches(rawKey, encryptedKey)`). Si no encuentra coincidencia o todas están expiradas, se rechazará inmediatamente la petición HTTP con código de estado `401 Unauthorized` bloqueando el acceso al pipeline.
* **Control de Acceso basado en Roles (RBAC):**
* Los endpoints de **notificación** y **verificación de estado** podrán ser accedidos por usuarios con los roles `ADMIN` y `NOTIFICATION`.
* El endpoint de **creación de API Keys** solo podrá ser accedido por el rol `ADMIN`.


* **Inicialización Segura (Bootstrap):** Al iniciar la aplicación, un componente de inicialización verificará si la tabla de autenticación contiene al menos un registro con el rol `ADMIN`.
* Si no existen llaves con rol `ADMIN`, generará automáticamente una API Key válida por **1 día** con el rol `ADMIN` y la mostrará explícitamente en la terminal de logs para permitir la primera interacción.
* Si ya existen registros `ADMIN`, el sistema continuará de forma normal sin generar ninguna llave adicional.



---

### 4. Requerimientos No Funcionales (NFR) y Resiliencia

#### NFR-01: Simulación del Canal `SERVICE` (Webhook de Prueba)

* **Endpoint Simulado del Webhook:** Para emular un receptor externo de servicios como WhatsApp o Telegram, la aplicación expondrá un endpoint local de prueba `POST /api/v1/webhook` (controlado por un Web Controller exclusivo en la infraestructura de testing).
* **Contrato de Datos (Reuso):** El cliente HTTP del despachador de servicios enviará a este webhook exactamente el mismo payload JSON recibido en el endpoint original, serializado bajo la estructura del Record **`NotificationRequest`**.
* **Comportamiento del Webhook de Simulación:**
  * Si la `metadata` del request contiene la clave-valor `("status", "FAIL")`, el webhook responderá inmediatamente con un código de error HTTP **`500 Internal Server Error`** para simular la caída del servicio externo.
  * Si no contiene dicha clave o el valor es exitoso, responderá de forma predeterminada con un código de éxito HTTP **`200 OK`**.

#### NFR-02: Política de Reintentos Asíncronos y No Bloqueantes (Task Scheduling)

* El sistema leerá las propiedades predeterminadas desde el archivo `application.properties`:
```properties
notification.retry.max-attempts=3
notification.retry.delay-seconds=300
```
* **Prioridad Dinámica:** Si el cliente define parámetros válidos en la `metadata` de su solicitud (`max_attempts` y `retry_delay`), estos tendrán prioridad absoluta sobre las configuraciones globales.
* **Prohibición Estricta de Bloqueo de Hilos (Anti-patrón Thread.sleep):** Queda **ESTRICTAMENTE PROHIBIDO** invocar `Thread.sleep` o causar cualquier bloqueo de hilo dentro del pool asíncrono para esperar el tiempo de delay entre reintentos. Esto saturaría rápidamente los hilos activos del `ThreadPoolTaskExecutor` provocando la inoperabilidad de la API.
* **Implementación Basada en Scheduling:** Para lograr reintentos asíncronos eficientes y no bloqueantes, el sistema utilizará el programador de tareas de Spring (**`TaskScheduler`** o `ScheduledExecutorService`). Al fallar un despacho, se liberará de inmediato el hilo de ejecución actual y se programará la ejecución del siguiente reintento en una fecha futura (calculada sumando el tiempo de delay a la hora actual), persistiendo el estado en la tabla `NOTIFICATIONS` y registrando el intento en la tabla `DISPATCHES`.

#### NFR-03: Política y Aislamiento de Logs (Observabilidad y Auditoría)

Para asegurar la escalabilidad, la protección de datos personales (PII) y el control de disco en entornos de alta concurrencia, el sistema gestionará dos flujos de logs independientes con políticas estrictas de rotación, compresión y retención.

##### Flujo A: Logs de Infraestructura y Observabilidad General
* **Propósito:** Registra hitos operativos livianos de la aplicación (arranque, recepción de peticiones HTTP, encolado de tareas, inicio/fin de reintentos, errores de base de datos, etc.). No debe incluir payloads de mensajería completos.
* **Formato:** JSON estructurado nativo (usando Logback con Logstash Encoder o Spring Boot 3.4+ JSON support) que incluya obligatoriamente las claves contextuales de SLF4J MDC (`traceId`, `idempotencyKey`).
* **Políticas de Rotación y Retención (Log Rolling):**
  * **Tamaño Máximo:** Máximo de **25 MB** por archivo activo.
  * **Antigüedad de Rotación:** Frecuencia diaria (máximo **24 horas** de antigüedad para el archivo activo antes de rotar).
  * **Compresión:** Los archivos rotados históricos se mantendrán en texto plano durante los primeros 15 días, y se **comprimirán automáticamente en formato `.gz` a partir del día 16**.
  * **Retención Física:** El historial completo se mantendrá durante 30 días. En el **día 31 se eliminarán definitivamente** del servidor.

##### Flujo B: Logs de Notificaciones (Audit Log de Despacho para Canal `LOG`)
* **Propósito:** Registra de forma aislada el ciclo de vida y los payloads completos (cuerpo, asunto, destinatario, metadata) de las notificaciones que utilizan el canal de despacho `LOG`.
* **Aislamiento Estricto:** Este logger (`notification.dispatch.audit`) se configurará con **aditividad desactivada** (`additivity="false"`) en Logback, asegurando que estos payloads masivos se escriban **únicamente** en su archivo de auditoría y no colapsen la consola estándar ni los logs de infraestructura.
* **Formato:** Cada evento se registrará como un objeto JSON estructurado autónomo que refleje el payload completo y tres estados del ciclo de vida del despacho: recepción (`RECEIVED`), intento de despacho (`PROCESSING`), y resultado final (`SENT` o `FAILED`). **Para garantizar la trazabilidad, el JSON de auditoría incluirá obligatoriamente el campo `channel` (con valor "LOG") y el `uuid` único de correlación original.**
* **Políticas de Rotación y Retención (Log Rolling):**
  * **Tamaño Máximo:** Máximo de **50 MB** por archivo activo.
  * **Antigüedad de Rotación:** Frecuencia de rotación cada **12 horas** (máximo 12 horas de antigüedad para el archivo activo antes de rotar).
  * **Compresión:** Los archivos históricos se mantendrán en texto plano durante los primeros 10 días, y se **comprimirán automáticamente en formato `.gz` a partir del día 11**.
  * **Retención Física:** El historial completo se mantendrá durante 20 días. En el **día 21 se eliminarán definitivamente** del servidor.

#### NFR-04: Arquitectura Hexagonal y Principios SOLID

* La estructura del proyecto seguirá estrictamente una **Arquitectura Hexagonal (Ports & Adapters)**. Esto garantiza el aislamiento total de la capa de dominio respecto a la infraestructura (frameworks, bases de datos y colas).
* **Organización de Paquetes:** El código se dividirá en `domain` (modelos de negocio, puertos in/out, sin dependencias de Spring), `application` (casos de uso que implementan los puertos de entrada e inyectan los de salida) e `infrastructure` (adaptadores web REST, repositorios JPA, adaptadores de colas y beans de configuración).
* Para cumplir con la restricción de sustituir el motor de mensajería asíncrona sin alterar las reglas de negocio, se aplicará el **Principio de Inversión de Dependencias (DIP)**. La lógica interactuará con un `NotificationQueuePort` (puerto de salida). El adaptador inicial implementará esto mediante eventos en memoria de Spring, permitiendo una futura migración a RabbitMQ/Kafka con solo inyectar un adaptador nuevo.
* **Motor Asincrónico y Gestión de Hilos por Prioridades (Priority Queue):** El procesamiento asíncrono se implementará utilizando `@Async` sobre el listener de eventos de Spring o un despachador de tareas asíncronas. Para asegurar la criticidad de los mensajes, el pool de hilos (`ThreadPoolTaskExecutor` o similar) se configurará obligatoriamente utilizando una **`PriorityBlockingQueue`** de Java en lugar de la cola FIFO (`LinkedBlockingQueue`) tradicional:
  * **Cola de Prioridades:** Las tareas de despacho encoladas se envolverán en un objeto ejecutable comparable (`PriorityTask`) que implemente la interfaz `Comparable`.
  * **Criterio de Ordenación (Pesos):** Las prioridades de dominio se mapearán numéricamente a pesos internos: `HIGH` = 3, `MEDIUM` = 2, `LOW` = 1. Las tareas se ordenarán de forma descendente según este peso, asegurando que cuando un hilo del pool se libere, tome inmediatamente el mensaje más prioritario en espera.
  * **Core Pool Size:** 10 hilos activos.
  * **Max Pool Size:** 50 hilos máximo.
  * **Queue Capacity:** Capacidad de cola de hasta **10,000** tareas concurrentes.
  * **Rejection Policy:** `ThreadPoolExecutor.CallerRunsPolicy` (cuando la cola se sature, el hilo HTTP del cliente procesará la tarea, forzando una contrapresión natural sobre el emisor).
  * **MDC Context Propagation (TaskDecorator):** Se implementará un `TaskDecorator` personalizado para copiar el contexto de diagnóstico de logs (`MDC`) desde el hilo web original hacia el hilo worker asignado antes de iniciar la tarea de despacho.
* Se utilizará **Java 21** para el desarrollo, implementando logs estructurados que registren detalladamente cada petición entrante, intento de despacho y respuesta.
#### NFR-05: Trazabilidad Asincrónica (SLF4J MDC)

* Para asegurar la trazabilidad de los logs en un entorno asincrónico, se exigirá el uso de **SLF4J MDC (Mapped Diagnostic Context)**.
* **UUID Interno (Trace ID):** Al recibir una solicitud HTTP, el sistema inyectará el `uuid` generado internamente en el MDC (como `traceId`). Este valor se copiará obligatoriamente desde el hilo HTTP hacia el hilo worker en background (por ejemplo, mediante un `TaskDecorator` en Spring) para garantizar que todo el ciclo de vida de la notificación comparta el mismo identificador en los logs.
* **Correlación de Llave Externa:** Si la petición incluyera el header `Idempotency-Key` enviado por el cliente, este valor también se inyectará en el MDC. Esto permite una búsqueda híbrida en producción: se pueden rastrear problemas buscando tanto por el UUID interno del sistema como por la llave original proporcionada por el cliente.

#### NFR-06: Manejo Global de Excepciones (RestControllerAdvice)

* Toda excepción lanzada por la aplicación será interceptada centralizadamente mediante un `@RestControllerAdvice`.
* **Estándar de Respuesta:** Las respuestas de error seguirán estrictamente la especificación **RFC 7807 (Problem Details for HTTP APIs)**, aprovechando el soporte nativo de Spring Boot 3 (`ProblemDetail`).
* **Mapeo Extensivo de Excepciones:** Se garantizará el manejo explícito de los siguientes escenarios para evitar el filtrado accidental de stacktraces al cliente:
  * **Errores de Validación (`MethodArgumentNotValidException` / `ConstraintViolationException`):** Captura fallos de anotaciones (ej. `@NotBlank`). El payload de error deberá incluir una lista estructurada detallando **qué campos específicos** fallaron y el motivo. Mapeo a `400 Bad Request`.
  * **Errores de Formato HTTP (`HttpMessageNotReadableException`):** Intercepta JSONs malformados o errores de de-serialización de enumeradores. Mapeo a `400 Bad Request`.
  * **Excepciones de Negocio Custom:** Excepciones propias del dominio (ej. metadata inválida para un canal). Mapeo a `400 Bad Request` o `422 Unprocessable Entity` con un `detail` semánticamente correcto.
  * **Recursos No Encontrados (`NoResourceFoundException`, `EntityNotFoundException`):** Mapeo a `404 Not Found`. Específicamente utilizado para el endpoint de consulta de estado por UUID si el ID no existe en la base.
  * **Seguridad (`AccessDeniedException`, Excepciones de Auth):** Mapeo a `403 Forbidden` y `401 Unauthorized`. Los mensajes devueltos serán extremadamente genéricos para evitar fugas de información hacia posibles atacantes.
  * **Fallo Catastrófico (Catch-all - `Exception.class` / `RuntimeException`):** Actuará como red de seguridad final. Generará un log asincrónico a nivel `ERROR` con el stacktrace completo (utilizando el MDC), pero le devolverá al cliente de manera segura un código `500 Internal Server Error` con un mensaje opaco genérico ("Se ha producido un error interno"), protegiendo así la estructura interna de la base de datos o el código ante excepciones no esperadas.

#### NFR-07: Estrategia de Validación Bicapa

Para mantener la pureza de la Arquitectura Hexagonal y no acoplar reglas de negocio al framework web, se implementará una validación estricta dividida en dos niveles:
* **Nivel 1: Validación Sintáctica (Infraestructura / REST):** Se utilizará el estándar **Jakarta Validation API** (anotaciones como `@NotBlank`, `@NotNull`, `@NotEmpty`) a través de la dependencia `spring-boot-starter-validation`. Estas validaciones se aplicarán exclusivamente sobre **Java Records** (inmutables), los cuales reemplazarán a los clásicos DTOs basados en clases en toda la capa de entrada/salida. Su objetivo es rechazar tempranamente peticiones con estructuras vacías o malformadas antes de que alcancen la capa de negocio.
* **Nivel 2: Validación Semántica y de Negocio (Dominio):** Las validaciones condicionales y complejas requeridas por el sistema (ej. comprobar que el formato del `recipient` coincida con el canal —email para EMAIL, URL para SERVICE—, o que la `metadata` tenga las claves exactas si el canal es `SERVICE`, o que los `retry_delay` no excedan los límites numéricos) se ejecutarán mediante código Java puro dentro de los Casos de Uso o constructores de las Entidades de Dominio. Las fallas aquí arrojarán excepciones customizadas (ej. `InvalidNotificationMetadataException` o `InvalidRecipientFormatException`) protegiendo el núcleo del software independientemente de si los datos entran por HTTP o por una futura cola de mensajes.

#### NFR-08: Contratos de Datos (Java 21 Records DTO)

Para implementar de forma rígida los contratos web, se definen los siguientes Java 21 Records inmutables con validación sintáctica Jakarta Validation:

##### 1. Request de Notificación: `NotificationRequest`
```java
public record NotificationRequest(
    @NotBlank(message = "El destinatario ('recipient') es obligatorio")
    String recipient,
    @NotBlank(message = "El canal de despacho ('channel') es obligatorio")
    @Pattern(regexp = "^(LOG|EMAIL|SERVICE)$", message = "El canal debe ser LOG, EMAIL o SERVICE")
    String channel,
    @NotBlank(message = "El asunto ('subject') es obligatorio")
    String subject,
    @NotBlank(message = "El cuerpo de la notificación es obligatorio")
    String body,
    @NotBlank(message = "La prioridad ('priority') es obligatoria")
    @Pattern(regexp = "^(LOW|MEDIUM|HIGH)$", message = "La prioridad debe ser LOW, MEDIUM o HIGH")
    String priority,
    Map<String, String> metadata
) {}
```

##### 2. Response de Notificación (`202 Accepted`): `NotificationResponse`
```java
public record NotificationResponse(
    UUID uuid,
    String recipient,
    String channel,
    String subject,
    String body,
    String priority,
    Map<String, String> metadata,
    String statusUrl
) {}
```

##### 3. Response de Estado de Notificación (`GET /api/v1/notifications/{uuid}`): `NotificationStatusResponse`
```java
public record NotificationStatusResponse(
    UUID uuid,
    String recipient,
    String channel,
    String subject,
    String body,
    String priority,
    String status,
    LocalDateTime lastStatusAt,
    List<DispatchAttemptDto> attempts
) {}
```

##### 4. nested Record de Intentos: `DispatchAttemptDto`
```java
public record DispatchAttemptDto(
    LocalDateTime dispatchDate,
    String type,
    String status,
    String errorInfo
) {}
```

##### 5. Request de Generación de API Keys: `ApiKeyRequest`
```java
public record ApiKeyRequest(
    @NotBlank(message = "El rol ('role') es obligatorio")
    @Pattern(regexp = "^(ADMIN|NOTIFICATION)$", message = "El rol debe ser ADMIN o NOTIFICATION")
    String role
) {}
```

##### 6. Response de API Key Generada: `ApiKeyResponse`
```java
public record ApiKeyResponse(
    String rawApiKey,
    String role,
    LocalDateTime createdAt,
    LocalDateTime expiresAt
) {}
```

#### NFR-09: Simulación de Fallas en el Canal `EMAIL`

* Para posibilitar la ejecución y validación determinista de las políticas de reintentos sobre el canal `EMAIL` sin requerir la caída real del servidor SMTP externo, se define una bandera de simulación en la metadata.
* **Comportamiento del Despachador:** Cuando el adaptador de envío de correo (`EmailSenderAdapter`) procese una notificación para el canal `EMAIL`, inspeccionará el mapa de `metadata`.
* Si la metadata contiene la clave-valor `("status", "FAIL")`, el adaptador **abortará inmediatamente la conexión/envío real y lanzará una excepción de mensajería controlada (como `org.springframework.mail.MailSendException` o una custom `EmailDispatchException`)** que simule un fallo de envío por red o caída del servidor SMTP.
* Esta excepción gatillará la lógica general de reintentos asincrónicos, permitiendo verificar los reintentos sucesivos en la base de datos de manera idéntica al canal `SERVICE`. Si la metadata no contiene dicha clave, el adaptador procederá al envío de forma normal (o mediante mock estándar si no hay un servidor SMTP real configurado).

#### NFR-10: Formato y Generación Segura de API Keys

* **Generación Segura:** Para crear nuevas API Keys en texto plano (tanto la llave de Bootstrap como las solicitadas dinámicamente), el sistema utilizará un generador criptográficamente seguro basado en **`java.security.SecureRandom`**.
* **Formato Estándar:** Las llaves generadas tendrán un prefijo identificable y una longitud fija para permitir el escaneo estático de credenciales filtradas y simplificar su validación. El formato será:
  * Prefijo: `nhub_`
  * Cuerpo: 32 caracteres alfanuméricos aleatorios (mayúsculas, minúsculas y números).
  * Longitud total: 37 caracteres (ej: `nhub_A1b2C3d4E5f6G7h8I9j0K1l2M3n4O5p6`).
* **Hasheado de Almacenamiento:** El texto plano de la llave (`rawApiKey`) se mostrará al usuario únicamente al momento de la creación (consola en Bootstrap o respuesta HTTP en `rawApiKey`). Luego, el sistema aplicará **BCrypt** con un factor de costo seguro (strength de 10) para guardar el hash en la columna `encrypted_key` de la tabla `AUTHENTICATION`. Nunca se almacenará la API Key en texto plano en la base de datos.

#### NFR-11: Resiliencia y Recuperación ante Caídas Catastróficas (Crash Recovery)

* **Garantía de Entrega (At-least-once delivery):** Si el servidor de la aplicación sufre un reinicio inesperado o una caída abrupta (crash de JVM, corte eléctrico) mientras hay notificaciones encoladas en memoria que no se llegaron a despachar (en estado `RECEIVED` o `PROCESSING`), se perderán las tareas en vuelo de la JVM. Para evitar que estos registros queden huérfanos e inconclusos en la base de datos de manera definitiva:
* **Recuperación en el Arranque (Startup Recovery):** Se implementará un componente que escuche el inicio exitoso del contexto de Spring (`ApplicationReadyEvent` o similar). Al levantarse el servidor, este componente buscará de manera asíncrona todas las notificaciones de la tabla `NOTIFICATIONS` que se encuentren en estado `RECEIVED` o `PROCESSING`.
* **Re-encolado Seguro:** El componente volverá a encolar automáticamente cada una de estas notificaciones huérfanas en el pool de despacho asíncrono respetando su orden de prioridad original, garantizando la consistencia del estado del Hub y asegurando la entrega del mensaje tras fallas críticas de infraestructura.

----

### 5. Estrategia de Testing y Calidad

Esta sección define el rigor de calidad esperado para la solución. El objetivo no es solo alcanzar una métrica, sino documentar el comportamiento esperado y prevenir regresiones.

#### 5.1 Alcance y Cobertura (Unit Testing)
* **Objetivo de Cobertura:** Se exigirá un mínimo de **85-90% de cobertura de código (Line & Branch Coverage)** sobre la capa de dominio, servicios de negocio y orquestación.
* **Herramientas:** JUnit 5 y Mockito.
* **Foco de validación:**
  * Lógica de enrutamiento de canales.
  * Políticas de reintento (verificando que se calculan correctamente los delays y los límites de intentos).
  * Validación de metadata (ej. canal SERVICE requiere `url` y `apikey`).
  * Seguridad: Validación de roles y expiración de tokens.
* **Anti-patrón a evitar:** No se testearán getters/setters vacíos ni configuraciones de framework estáticas que no aporten valor lógico.

#### 5.2 Pruebas de Integración (Integration Testing)
* **Objetivo:** Garantizar que las piezas clave se comunican correctamente con la infraestructura real sin mockear la base de datos.
* **Herramientas:** Spring Boot Test, Testcontainers (PostgreSQL) y MockMvc / REST Assured.
* **Foco de validación:**
  * **Ingress API (`POST /api/v1/notifications`):** Se validará el endpoint REST principal.
  * Se insertará un payload válido y se verificará que la API responda `202 Accepted` y que se haya insertado el registro correspondiente en la tabla `NOTIFICATIONS` con el canal y destinatario provistos.
  * **Seguridad:** Se comprobará el rechazo (`401/403`) al intentar acceder al endpoint sin una API Key válida o sin el rol `NOTIFICATION`/`ADMIN`.

#### 5.3 Aislamiento de Dependencias Externas
* Los despachantes hacia servicios de terceros (HTTP Webhooks, Servidor SMTP) **deben estar mockeados** en las pruebas de integración usando herramientas como **WireMock** o el propio Mockito en su defecto, para evitar fragilidad en el pipeline (flaky tests).

---

### 6. Modelado de la Base de Datos Relacional

Se estructuran cuatro tablas principales con relaciones explícitas, restricciones de unicidad e índices para garantizar la consistencia y la velocidad de consulta.

```
       +------------------------------------+
       |            IDEMPOTENCY             |
       +------------------------------------+
       | PK | idempotency_key : String      |
       | FK | request_uuid    : UUID (UNIQUE|
       |    | created_at      : Timestamp   |
       +------------------------------------+
                         | 1
                         |
                         | 1 (relación unívoca 1:1)
       +------------------------------------+
       |            NOTIFICATIONS           |
       +------------------------------------+
       | PK | id              : Long        |
       | IDX| uuid            : UUID(UNIQUE)|
       |    | channel         : Enum        |
       |    | recipient       : String      |
       |    | subject         : String      |
       |    | body            : Text        |
       |    | priority        : Enum        |
       |    | status          : Enum        |
       |    | max_retries     : Integer     |
       |    | retry_delay     : Integer     |
       |    | current_attempts: Integer     |
       |    | received_at     : Timestamp   |
       |    | last_status_at  : Timestamp   |
       +------------------------------------+
                         | 1
                         |
                         | N
       +------------------------------------+
       |              DISPATCHES            |
       +------------------------------------+
       | PK | id              : Long        |
       | FK | notification_id : Long        |
       |    | dispatch_date   : Timestamp   |
       |    | type            : Enum        | (ENVIO o RECEPCION)
       |    | status          : Enum        |
       |    | error_info      : Text        |
       +------------------------------------+

       +------------------------------------+
       |           AUTHENTICATION           |
       +------------------------------------+
       | PK | id              : Long        |
       |    | encrypted_key   : String      | (BCrypt Hash)
       |    | role            : Enum        | (ADMIN, NOTIFICATION)
       |    | created_at      : Timestamp   |
       |    | expires_at      : Timestamp   |
       +------------------------------------+

```

#### DDL Detallado y Diccionario de Datos

##### 1. Tabla: `IDEMPOTENCY` (Control estricto de duplicaciones)
Evita el procesamiento duplicado de solicitudes.

* `idempotency_key` (VARCHAR): Llave primaria (PK). La llave enviada por el cliente en el header `Idempotency-Key`.
* `request_uuid` (UUID): Identificador único global de la transacción. UNIQUE e INDEXADO para resolver instantáneamente reintentos del cliente y redireccionarlo al UUID original (relación 1:1 con `NOTIFICATIONS`).
* `created_at` (TIMESTAMP): Fecha y hora en la que se registró la transacción.

##### 2. Tabla: `NOTIFICATIONS` (Representa la entidad principal del Hub)
Cada petición crea exactamente un registro en esta tabla.

* `id` (BIGINT / LONG): Llave primaria autoincremental de control interno.
* `uuid` (UUID): Identificador global de la solicitud. **Constraint: UNIQUE e INDEXADO** para búsquedas ultrarrápidas en el GET.
* `channel` (VARCHAR / ENUM): Canal específico a despachar (`LOG`, `SERVICE`, `EMAIL`).
* `recipient` (VARCHAR): Destino de la notificación (formato validado según canal).
* `subject` (VARCHAR): Título o asunto.
* `body` (TEXT): Contenido completo del mensaje.
* `priority` (VARCHAR / ENUM): Prioridad del mensaje (`LOW`, `MEDIUM`, `HIGH`).
* `status` (VARCHAR / ENUM): Estado actual en el ciclo de vida (`RECEIVED`, `PROCESSING`, `SENT`, `FAILED`).
* `max_retries` (INTEGER): Número máximo de reintentos configurados.
* `retry_delay` (INTEGER): Tiempo en segundos entre reintentos.
* `current_attempts` (INTEGER): Contador acumulativo de los intentos de envío de despacho asincrónicos realizados hasta el momento (inicializado por defecto en 0).
* `received_at` (TIMESTAMP): Fecha y hora de recepción.
* `last_status_at` (TIMESTAMP): Fecha y hora de la última actualización de estado.

##### 3. Tabla: `DISPATCHES` (Permite la trazabilidad $1:N$ de los intentos y reintentos)

* `id` (BIGINT / LONG): Llave primaria autoincremental.
* `notification_id` (BIGINT): Llave foránea (`FK`) apuntando a `NOTIFICATIONS(id)`. Establece la relación donde una notificación puede tener de 1 a N intentos de despacho.
* `dispatch_date` (TIMESTAMP): Fecha y hora del intento.
* `type` (VARCHAR / ENUM): Tipo de evento (`ENVIO` o `RECEPCION`).
* `status` (VARCHAR / ENUM): Estado del intento (`SUCCESS`, `FAIL`).
* `error_info` (TEXT): Almacena de manera íntegra el stacktrace, mensaje de error HTTP o fallo devuelto por el proveedor.

##### 4. Tabla: `AUTHENTICATION` (Soporte de persistencia para Spring Security)

* `id` (BIGINT / LONG): Llave primaria autoincremental.
* `encrypted_key` (VARCHAR): El hash seguro de la API Key generado con **BCrypt**.
* `role` (VARCHAR / ENUM): Rol asociado (`ADMIN`, `NOTIFICATION`).
* `created_at` (TIMESTAMP): Fecha de creación.
* `expires_at` (TIMESTAMP): Fecha límite de validez (+1 día para la llave inicial y +10 días para las creadas dinámicamente).

#### NFR-12: Pila de Observabilidad Unificada (Grafana Loki & Prometheus)

Para garantizar un monitoreo transparente, proactivo y unificado en entornos productivos, el sistema integrará capacidades nativas de recolección de métricas y exportación de logs estructurados, preparándose para ser visualizado en paneles de **Grafana**.

##### 1. Recolección de Métricas con Prometheus
* **Métricas de la JVM y del Framework:** Se incorporarán obligatoriamente al archivo de dependencias las librerías `spring-boot-starter-actuator` y `micrometer-registry-prometheus`.
* **Configuración del Endpoint:** En `application.properties` se expondrán exclusivamente los endpoints de salud y métricas de Prometheus, protegiendo el resto de los endpoints administrativos para evitar fugas de información sensible:
  ```properties
  management.endpoints.web.exposure.include=health,prometheus
  management.endpoint.health.show-details=always
  ```
* **Métricas Custom del Negocio:** El sistema registrará métricas específicas utilizando el `MeterRegistry` de Micrometer para auditar el rendimiento de negocio:
  * `notification.received.total`: Contador de notificaciones ingresadas al Ingress API (etiquetado por canal y prioridad).
  * `notification.dispatch.attempts`: Contador de intentos de despacho (etiquetado por canal, prioridad y estado del resultado: SUCCESS/FAIL).
  * `notification.dispatch.duration`: Histograma del tiempo tomado para realizar el despacho físico de notificaciones.
  * `notification.active.retries`: Indicador instantáneo (Gauge) de notificaciones activas esperando reintento en el scheduler.

##### 2. Exportación de Logs Estructurados para Grafana Loki
* **Formato Consola JSON:** De acuerdo al flujo A de `NFR-03`, la aplicación formateará la consola estándar en JSON estructurado utilizando `logstash-logback-encoder`.
* **Estructura e Indexación en Loki:** Para optimizar las consultas y evitar la sobreindexación de texto plano en Loki, el JSON enviado a `stdout` contendrá etiquetas clave auto-detectadas por el agente Promtail/Grafana Agent:
  * `app`: Identificador único de la aplicación (ej: `notification-hub`).
  * `env`: Entorno de ejecución (ej: `dev`, `prod`).
  * `traceId`: UUID único de correlación provisto por el MDC (SLF4J).
  * `idempotencyKey`: Clave de idempotencia del request en caso de existir en el MDC.
* **Correlación Directa:** La interfaz de Grafana permitirá saltar instantáneamente desde un gráfico de latencia o tasa de errores en Prometheus hacia la consola de logs correspondiente a través del `traceId` unificado.

#### NFR-13: Virtualización, Orquestación y Despliegue Local (Docker & Docker Compose)

Con el fin de asegurar la consistencia del entorno de ejecución, evitar el clásico escenario "en mi máquina funciona" y facilitar una experiencia de onboarding fluida y de "un solo click", el sistema completo debe estar contenedorizado y orquestado de forma declarativa.

##### 1. Containerización de la Aplicación (Dockerfile Multi-Stage)
El proyecto contará con un archivo `Dockerfile` en su directorio raíz para empaquetar la aplicación Spring Boot de forma eficiente y segura:
* **Construcción Multi-Stage:** 
  * **Etapa 1 (Build Stage):** Utilizará una imagen oficial de Maven con Java 21 (ej: `maven:3.9-eclipse-temurin-21-alpine`) para resolver dependencias y compilar el archivo `.jar` ejecutable dentro del contenedor, aislando la máquina host de cualquier herramienta de compilación local.
  * **Etapa 2 (Runtime Stage):** Utilizará una imagen de ejecución ultraliviana y segura (ej: `eclipse-temurin:21-jre-alpine`). Copiará únicamente el artefacto empaquetado construido en la etapa anterior y lo ejecutará bajo un usuario no-root (`nobody` o un usuario de sistema dedicado) para mitigar riesgos de seguridad en el contenedor.
* **Optimización de Capas (Layers):** Se estructurará el build para aprovechar la caché de Docker en las dependencias de Maven, reduciendo los tiempos de compilación subsiguientes.

##### 2. Orquestación del Entorno Completo (Docker Compose)
Se proveerá un archivo `docker-compose.yml` en la raíz del repositorio que orquestará el ciclo de vida de todos los servicios requeridos de forma aislada en una red virtual común (`notification-network`):
* **Servicio `postgres`:**
  * Utilizará una imagen oficial liviana (`postgres:16-alpine`).
  * Persistirá los datos en un volumen de Docker (`postgres_data`) para que la información no se pierda al reiniciar los contenedores.
  * Se configurará con variables de entorno para credenciales y nombre de base de datos de forma segura.
* **Servicio `app` (El Hub):**
  * Se construirá automáticamente a partir del `Dockerfile` multi-stage local.
  * Declarará una dependencia estricta con la base de datos (`depends_on` con comprobación de salud del contenedor `postgres` tipo `service_healthy`), asegurando que la aplicación no intente iniciar hasta que la base de datos relacional esté completamente lista para recibir conexiones y evitar fallos de arranque catastróficos en el driver de conexión.
  * Expondrá el puerto `8080` de manera local para interactuar con la API REST.
* **Servicios de Observabilidad (Grafana, Loki, Prometheus, Promtail):**
  * **`prometheus`:** Recopilará métricas del Hub raspando el endpoint `/actuator/prometheus` en el contenedor `app`.
  * **`loki`:** Motor centralizador de logs para recibir el flujo estructurado de consola.
  * **`promtail`:** Agente colector que leerá los logs generados en el socket de Docker para el servicio `app` y los inyectará en Loki en tiempo real.
  * **`grafana`:** Expondrá el puerto `3000`. Se configurará mediante aprovisionamiento declarativo (`provisioning/datasources` y `provisioning/dashboards`) para conectarse a Prometheus y Loki de forma automática y cargar un panel de control pre-construido.

##### 3. Experiencia de Onboarding de "Un Solo Click"
Cualquier desarrollador o evaluador que clone el repositorio de GitHub de forma limpia debe ser capaz de ejecutar en su terminal:
```bash
docker compose up -d --build
```
Tras esto, el sistema completo se auto-levantará, ejecutará las migraciones de la base de datos, inicializará las llaves de seguridad dinámicas requeridas (Bootstrap) en la terminal de logs, iniciará la recolección asíncrona de métricas y permitirá al usuario abrir su navegador en `http://localhost:3000` para visualizar inmediatamente los logs e indicadores de salud de la aplicación corriendo dentro del contenedor de Docker sin requerir ninguna instalación local adicional aparte de Docker Desktop.