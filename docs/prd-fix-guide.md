# Guía de Fixes — Alineación con el PRD
## Hub de Notificaciones Distribuido

> **Rama base:** `develop`  
> **Convención de ramas:** `fix/NN-descripcion-corta`  
> **Convención de commits:** Conventional Commits (`fix:`, `refactor:`, `test:`)

Esta guía fue generada revisando **código real** archivo por archivo contra el PRD.
Cada sección incluye la evidencia exacta de la discrepancia antes de proponer la acción.

---

## Estado actual de ramas

```
main
└── develop  ← base de todos los fixes
    ├── fix/01-notification-response-contract  (mergeada ✓)
    ├── fix/02-retry-config-properties         (mergeada ✓)
    ├── fix/03-log-audit-lifecycle-events      (mergeada ✓)
    ├── fix/04-dispatch-attempt-type-field     (mergeada ✓)
    └── fix/05-testcontainers-wiremock         (mergeada ✓)
```

Los fixes que siguen se numeran desde el **06** para mantener la secuencia.

---

## Tabla de resumen completa

| Fix | Rama | Impacto | Archivos clave | PRD |
|-----|------|---------|----------------|-----|
| 06 | `fix/06-notification-status-response-contract` | 🔴 Alto | `NotificationStatusResponse.java`, `NotificationController.java` | NFR-08 §3 |
| 07 | `fix/07-dispatch-attempt-dto-contract` | 🔴 Alto | `DispatchAttemptDto.java`, `NotificationController.java` | NFR-08 §4 |
| 08 | `fix/08-notification-request-contract` | 🟠 Medio | `NotificationRequest.java`, `NotificationController.java` | NFR-08 §1 |
| 09 | `fix/09-webhook-profile-docker` | 🟠 Medio | `docker-compose.yml`, `SecurityConfig.java` | NFR-01 |
| 10 | `fix/10-logback-compression-policy` | 🟡 Bajo | `logback-spring.xml` | NFR-03 |
| 11 | `fix/11-exception-handler-complete` | 🟠 Medio | `GlobalExceptionHandler.java` | NFR-06 |
| 12 | `fix/12-notification-entity-retry-fields` | 🔴 Alto | `NotificationEntity.java`, `Notification.java`, `NotificationRepositoryAdapter.java` | §6 DDL |
| 13 | `fix/13-idempotency-entity-field-name` | 🟡 Bajo | `IdempotencyEntity.java` | §6 DDL |
| 14 | `fix/14-test-coverage-jacoco` | 🟠 Medio | `pom.xml`, `src/test/` | §5.1 |
| 19 | `fix/19-promtail-log-types` | 🟡 Bajo | `promtail-config.yml` | NFR-03 |

---

## Verificado como correcto (no requiere fix)

Los siguientes puntos fueron verificados en el código real:

| Componente | Resultado |
|------------|-----------|
| `AdminBootstrapInitializer` — genera ADMIN key en arranque | ✅ Correcto |
| `ApplicationCrashRecovery` — re-encola RECEIVED/PROCESSING en arranque | ✅ Correcto |
| `AsyncConfig` — PriorityBlockingQueue, 10/50 threads, CallerRunsPolicy | ✅ Correcto |
| `MdcTaskDecorator` — propaga MDC al worker thread | ✅ Correcto |
| `RetryPolicyConfig` — lee `application.properties` y expone defaults | ✅ Correcto |
| `SecurityConfig` — BCrypt strength 10, 401/403 con RFC 7807 | ✅ Correcto |
| `ApiKeyAuthenticationFilter` — filtra claves activas, valida en memoria | ✅ Correcto |
| `ApiKeyController` — genera clave 37 chars, 10 días de validez | ✅ Correcto |
| `EmailSenderAdapter` — simula FAIL por metadata | ✅ Correcto |
| `LogSenderAdapter` — emite RECEIVED/PROCESSING/SENT/FAILED, additivity=false | ✅ Correcto |
| `MetricsService` — expone 4 métricas custom con Micrometer | ✅ Correcto |
| `application.properties` — actuator endpoints, retry policy, SMTP | ✅ Correcto |
| `docker-compose.yml` — postgres, app, loki, promtail, prometheus, grafana | ✅ Correcto (salvo Fix 09) |
| Validación nivel 2 en `Notification.java` — email, URL, metadata SERVICE | ✅ Correcto |
| Idempotencia atómica con `DataIntegrityViolationException` | ✅ Correcto |
| `TestWebhookController` — simula 500 por metadata `status=FAIL` | ✅ Correcto (salvo Fix 09) |

---

## Orden de ejecución recomendado

```
Fix 12 (campos DB)  →  Fix 06 (status response)  →  Fix 07 (dispatch attempt DTO)
    →  Fix 08 (request contract)  →  Fix 09 (webhook docker)
    →  Fix 10 (logback)  →  Fix 11 (exception handler)
    →  Fix 13 (idempotency field)  →  Fix 14 (coverage)
```

Fix 12 va primero porque si el schema de la DB cambia después de los DTOs puede haber
conflictos de contexto en los tests. Los fixes de contrato (06/07/08) van juntos porque
afectan el mismo flujo HTTP. Los fixes menores (10/13) y de calidad (14) van al final. El Fix 15 corrige la desviación descubierta post-implementación.

---

## Fix 06 — Contrato de `NotificationStatusResponse` (campos, tipos y nombres)

### Evidencia del gap

**PRD NFR-08 §3** exige este record exacto:

```java
public record NotificationStatusResponse(
    UUID uuid,
    String recipient,
    String channel,          // String, no enum
    String subject,
    String body,
    String priority,         // String, no enum
    String status,           // String, no enum
    LocalDateTime lastStatusAt,
    List<DispatchAttemptDto> attempts
) {}
```

**Código actual** en `NotificationStatusResponse.java`:

```java
public record NotificationStatusResponse(
    UUID id,                  // ← WRONG: debería ser 'uuid'
    String recipient,
    String subject,           // ← WRONG: orden distinto al PRD
    String body,
    Priority priority,        // ← WRONG: tipo enum, debe ser String
    Channel channel,          // ← WRONG: tipo enum, debe ser String
    Status status,            // ← WRONG: tipo enum, debe ser String
    int currentAttempts,      // ← EXTRA: no existe en el PRD
    LocalDateTime createdAt,  // ← EXTRA: no existe en el PRD
    LocalDateTime updatedAt,  // ← EXTRA: no existe en el PRD (se requiere lastStatusAt)
    List<DispatchAttemptDto> dispatches  // ← WRONG: nombre, debe ser 'attempts'
) {}
```

**Constructor en `NotificationController.java` (líneas 120-132):**
Construye el record en el mismo orden incorrecto, incluyendo los campos extras.

### Archivos a modificar

- `src/main/java/com/hub/notification/infrastructure/web/dto/NotificationStatusResponse.java`
- `src/main/java/com/hub/notification/infrastructure/web/NotificationController.java`

---

### Pasos

#### 1. Crear y moverse a la rama

```bash
git checkout develop
git pull origin develop
git checkout -b fix/06-notification-status-response-contract
```

#### 2. Reescribir `NotificationStatusResponse.java`

Reemplazar el record completo para que coincida exactamente con el PRD:

```java
package com.hub.notification.infrastructure.web.dto;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Contrato de respuesta para GET /api/v1/notifications/{uuid}.
 * Definido en NFR-08 §3 del PRD.
 */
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

#### 3. Commit del record

```bash
git add src/main/java/com/hub/notification/infrastructure/web/dto/NotificationStatusResponse.java
git commit -m "fix(dto): align NotificationStatusResponse fields, types and order with PRD NFR-08"
```

#### 4. Actualizar `NotificationController.java` — método `getNotificationStatus`

El constructor del response debe cambiar a:

```java
NotificationStatusResponse response = new NotificationStatusResponse(
    notification.getId(),              // uuid       (UUID)
    notification.getRecipient(),       // recipient  (String)
    notification.getChannel().name(),  // channel    (String)
    notification.getSubject(),         // subject    (String)
    notification.getBody(),            // body       (String)
    notification.getPriority().name(), // priority   (String)
    notification.getStatus().name(),   // status     (String)
    notification.getUpdatedAt(),       // lastStatusAt: updatedAt representa el último cambio de estado
    dispatches                         // attempts   (List<DispatchAttemptDto>)
);
```

> **Nota:** El nombre `updatedAt` en el dominio es semánticamente equivalente a `lastStatusAt` del PRD
> porque `updateStatus()` y `incrementAttempts()` siempre actualizan `updatedAt`.
> No hay necesidad de agregar un nuevo campo, sólo se renombra en la vista.

#### 5. Compilar

```bash
mvn compile -q
```

#### 6. Ejecutar tests unitarios

```bash
mvn test -Dexcluded.groups="integration-docker"
```

Si algún test asertta los campos viejos (`id`, `dispatches`, tipos enum), corregirlo.

#### 7. Commit de controlador y tests

```bash
git add src/main/java/com/hub/notification/infrastructure/web/NotificationController.java
git add src/test/
git commit -m "fix(controller): rebuild NotificationStatusResponse with PRD-compliant field mapping"
```

#### 8. Merge a develop

```bash
git checkout develop
git merge --no-ff fix/06-notification-status-response-contract \
  -m "merge: fix/06-notification-status-response-contract into develop"
git push origin develop
```

---

## Fix 07 — Contrato de `DispatchAttemptDto` (campos extras y nombres incorrectos)

### Evidencia del gap

**PRD NFR-08 §4** exige:

```java
public record DispatchAttemptDto(
    LocalDateTime dispatchDate,
    String type,
    String status,
    String errorInfo
) {}
```

**Código actual** en `DispatchAttemptDto.java`:

```java
public record DispatchAttemptDto(
    UUID id,               // ← EXTRA: no existe en el PRD
    int attemptNumber,     // ← EXTRA: no existe en el PRD
    String type,
    String status,
    String errorMessage,   // ← WRONG: debe ser 'errorInfo'
    LocalDateTime createdAt  // ← WRONG: debe ser 'dispatchDate'
) {}
```

**Mapping en `NotificationController.java` (líneas 109-118):**
Mapea también los campos extras `a.getId()` y `a.getAttemptNumber()` que deben eliminarse.

### Archivos a modificar

- `src/main/java/com/hub/notification/infrastructure/web/dto/DispatchAttemptDto.java`
- `src/main/java/com/hub/notification/infrastructure/web/NotificationController.java`

---

### Pasos

> **Prerequisito:** el Fix 06 debe estar mergeado en `develop`.

#### 1. Crear y moverse a la rama

```bash
git checkout develop
git pull origin develop
git checkout -b fix/07-dispatch-attempt-dto-contract
```

#### 2. Reescribir `DispatchAttemptDto.java`

```java
package com.hub.notification.infrastructure.web.dto;

import java.time.LocalDateTime;

/**
 * DTO de intento de despacho anidado en NotificationStatusResponse.
 * Definido en NFR-08 §4 del PRD.
 */
public record DispatchAttemptDto(
    LocalDateTime dispatchDate,
    String type,
    String status,
    String errorInfo
) {}
```

#### 3. Commit del record

```bash
git add src/main/java/com/hub/notification/infrastructure/web/dto/DispatchAttemptDto.java
git commit -m "fix(dto): rename fields in DispatchAttemptDto to match PRD (dispatchDate, errorInfo)"
```

#### 4. Actualizar el mapping en `NotificationController.java`

En el método `getNotificationStatus`, cambiar el stream de construcción:

```java
List<DispatchAttemptDto> dispatches = attempts.stream()
    .map(a -> new DispatchAttemptDto(
        a.getCreatedAt(),    // → dispatchDate
        a.getType(),         // → type
        a.getStatus(),       // → status
        a.getErrorMessage()  // → errorInfo
    ))
    .toList();
```

> Los campos `a.getId()` y `a.getAttemptNumber()` **ya no** van al DTO de respuesta.

#### 5. Compilar

```bash
mvn compile -q
```

#### 6. Ejecutar tests

```bash
mvn test -Dexcluded.groups="integration-docker"
```

Actualizar cualquier test que construya `DispatchAttemptDto` con los parámetros viejos.

#### 7. Commit de controlador y tests

```bash
git add src/main/java/com/hub/notification/infrastructure/web/NotificationController.java
git add src/test/
git commit -m "fix(controller): update DispatchAttemptDto mapping to use PRD field names"
```

#### 8. Merge a develop

```bash
git checkout develop
git merge --no-ff fix/07-dispatch-attempt-dto-contract \
  -m "merge: fix/07-dispatch-attempt-dto-contract into develop"
git push origin develop
```

---

## Fix 08 — `NotificationRequest`: channel y priority como String (Nivel 1 sintáctico)

### Evidencia del gap

**PRD NFR-08 §1** define el record de entrada como:

```java
public record NotificationRequest(
    @NotBlank String recipient,
    @NotBlank @Pattern(regexp="^(LOG|EMAIL|SERVICE)$") String channel,  // String
    @NotBlank String subject,
    @NotBlank String body,
    @NotBlank @Pattern(regexp="^(LOW|MEDIUM|HIGH)$") String priority,   // String
    Map<String, String> metadata
) {}
```

**Código actual** en `NotificationRequest.java`:

```java
public record NotificationRequest(
    @NotBlank String recipient,
    @NotBlank String subject,
    @NotBlank String body,
    @NotNull Priority priority,   // ← WRONG: tipo enum, debe ser String con @Pattern
    @NotNull Channel channel,     // ← WRONG: tipo enum, debe ser String con @Pattern
    Map<String, String> metadata
) {}
```

**Impacto concreto:**
1. Si el cliente envía un valor inválido para `channel` (ej: `"PUSH"`), Jackson lanza `HttpMessageNotReadableException` con un mensaje interno de la JVM en lugar del mensaje de error semántico definido en el PRD.
2. El orden de los campos en el JSON de entrada es distinto al del PRD, lo que puede confundir a los consumidores aunque Jackson no sea order-sensitive.
3. Falta la validación `@Pattern` que el PRD especifica explícitamente para el nivel 1 sintáctico.

**En `NotificationController.java` (líneas 46-53):** El controlador convierte los campos String del request a enum para construir el dominio. Si `channel` y `priority` son enums en el record, esta conversión ocurre implícitamente por Jackson pero sin el mensaje de error correcto.

### Archivos a modificar

- `src/main/java/com/hub/notification/infrastructure/web/dto/NotificationRequest.java`
- `src/main/java/com/hub/notification/infrastructure/web/NotificationController.java`

---

### Pasos

#### 1. Crear y moverse a la rama

```bash
git checkout develop
git pull origin develop
git checkout -b fix/08-notification-request-contract
```

#### 2. Reescribir `NotificationRequest.java`

```java
package com.hub.notification.infrastructure.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import java.util.Map;

/**
 * Contrato de entrada para POST /api/v1/notifications.
 * Definido en NFR-08 §1 del PRD.
 * Nivel 1: validación sintáctica con Jakarta Validation (String + @Pattern).
 */
public record NotificationRequest(
    @NotBlank(message = "El destinatario ('recipient') es obligatorio")
    String recipient,

    @NotBlank(message = "El canal de despacho ('channel') es obligatorio")
    @Pattern(regexp = "^(LOG|EMAIL|SERVICE)$",
             message = "El canal debe ser LOG, EMAIL o SERVICE")
    String channel,

    @NotBlank(message = "El asunto ('subject') es obligatorio")
    String subject,

    @NotBlank(message = "El cuerpo de la notificación es obligatorio")
    String body,

    @NotBlank(message = "La prioridad ('priority') es obligatoria")
    @Pattern(regexp = "^(LOW|MEDIUM|HIGH)$",
             message = "La prioridad debe ser LOW, MEDIUM o HIGH")
    String priority,

    Map<String, String> metadata
) {}
```

#### 3. Commit del record

```bash
git add src/main/java/com/hub/notification/infrastructure/web/dto/NotificationRequest.java
git commit -m "fix(dto): change channel and priority to String with @Pattern in NotificationRequest per PRD NFR-08"
```

#### 4. Actualizar `NotificationController.java` — método `ingressNotification`

El constructor de `Notification` espera `Priority` y `Channel` como enums. Agregar conversión explícita:

```java
Notification notification = new Notification(
    request.recipient(),
    request.subject(),
    request.body(),
    Priority.valueOf(request.priority()),   // String → enum
    Channel.valueOf(request.channel()),     // String → enum
    request.metadata()
);
```

> `valueOf()` lanzará `IllegalArgumentException` si el valor no es válido, pero
> el `@Pattern` del record ya garantiza que sólo llegan valores válidos a este punto.

#### 5. Compilar

```bash
mvn compile -q
```

#### 6. Ejecutar tests

```bash
mvn test -Dexcluded.groups="integration-docker"
```

Si algún test construye `NotificationRequest` con tipos `Priority`/`Channel`, actualizar a `String`.

#### 7. Verificar que los errores de validación mantienen el mensaje correcto

Enviar manualmente (o via test) un request con `channel: "PUSH"` y verificar que la respuesta es `400` con el mensaje del `@Pattern`, no un error interno de Jackson.

#### 8. Commit de controlador y tests

```bash
git add src/main/java/com/hub/notification/infrastructure/web/NotificationController.java
git add src/test/
git commit -m "fix(controller): parse channel and priority String to enum after @Pattern validation"
```

#### 9. Merge a develop

```bash
git checkout develop
git merge --no-ff fix/08-notification-request-contract \
  -m "merge: fix/08-notification-request-contract into develop"
git push origin develop
```

---

## Fix 09 — `TestWebhookController`: disponible solo en perfiles `test`/`dev`, no en producción

### Evidencia del gap

**PRD NFR-01** dice:

> *"la aplicación expondrá un endpoint local de prueba `POST /api/v1/webhook`
> (controlado por un Web Controller exclusivo en la infraestructura de testing)"*

El código actual en `TestWebhookController.java` usa:

```java
@Profile({"test", "dev"})
```

Esto está **bien para ambientes controlados**, pero hay dos problemas:

1. **Seguridad:** El endpoint `/api/v1/webhook` está marcado como `permitAll()` en `SecurityConfig` (línea 57). Cualquiera puede invocarlo sin API Key. El PRD habla de un endpoint de simulación pero no exime su seguridad.
2. **Perfil en Docker:** En el `docker-compose.yml` no se define `SPRING_PROFILES_ACTIVE`, por lo que la aplicación corre con el perfil por defecto y el webhook **no estará disponible** cuando se use `docker compose up`. Esto puede confundir al evaluador que quiera probar el canal SERVICE.

### Archivos a revisar/modificar

- `src/main/java/com/hub/notification/infrastructure/web/TestWebhookController.java`
- `docker-compose.yml`
- `src/main/java/com/hub/notification/infrastructure/security/SecurityConfig.java`

---

### Pasos

#### 1. Crear y moverse a la rama

```bash
git checkout develop
git pull origin develop
git checkout -b fix/09-webhook-profile-docker
```

#### 2. Agregar perfil `dev` en docker-compose.yml

En el servicio `app`, agregar la variable de entorno:

```yaml
environment:
  SPRING_PROFILES_ACTIVE: dev
  # ... resto de las variables existentes
```

Esto permite que el webhook esté disponible en el entorno Docker y sea usable por el evaluador.

#### 3. Commit de docker-compose

```bash
git add docker-compose.yml
git commit -m "fix(docker): activate dev profile in docker-compose to expose test webhook endpoint"
```

#### 4. Verificar el comportamiento del webhook en `SecurityConfig`

Evaluar si el endpoint `/api/v1/webhook` debe ser público (`permitAll()`) o protegido.  
Si se decide protegerlo, cambiar en `SecurityConfig.java`:

```java
// Opción A: mantenerlo público (actual, simple para pruebas)
.requestMatchers("/api/v1/webhook/**").permitAll()

// Opción B: protegerlo con ADMIN o NOTIFICATION
.requestMatchers("/api/v1/webhook/**").hasAnyRole("ADMIN", "NOTIFICATION")
```

> **Decisión:** El PRD lo describe como infraestructura de testing sin mencionar seguridad.
> Se recomienda mantener `permitAll()` en el perfil `dev`, pero agregar un comentario explícito.

#### 5. Agregar comentario aclaratorio en `SecurityConfig`

```java
// Test webhook endpoint - only active in 'dev'/'test' profiles (see TestWebhookController)
// Intentionally public to facilitate integration testing without API Key overhead
.requestMatchers("/api/v1/webhook/**").permitAll()
```

#### 6. Compilar y testear

```bash
mvn compile -q
mvn test -Dexcluded.groups="integration-docker"
```

#### 7. Commit y merge

```bash
git add src/main/java/com/hub/notification/infrastructure/security/SecurityConfig.java
git commit -m "fix(security): add clarifying comment on webhook permitAll scope"

git checkout develop
git merge --no-ff fix/09-webhook-profile-docker \
  -m "merge: fix/09-webhook-profile-docker into develop"
git push origin develop
```

---

## Fix 10 — Logback: compresión de archivos históricos según el PRD

### Evidencia del gap

**PRD NFR-03** especifica:

| Flujo | Política de compresión |
|-------|------------------------|
| A (infra) | Texto plano los primeros 15 días, **.gz a partir del día 16** |
| B (audit) | Texto plano los primeros 10 días, **.gz a partir del día 11** |

**Código actual** en `logback-spring.xml`:

```xml
<!-- Flujo A -->
<fileNamePattern>${LOG_PATH}/infra-info-%d{yyyy-MM-dd}.%i.log.gz</fileNamePattern>

<!-- Flujo B -->
<fileNamePattern>${LOG_PATH}/notification-audit-%d{yyyy-MM-dd_HH}.%i.log.gz</fileNamePattern>
```

**Problema:** Ambos patrones usan `.log.gz` directamente, lo que significa que **todos** los archivos rotados se comprimen de inmediato, ignorando el período de gracia de 15/10 días en texto plano que exige el PRD.

El comportamiento correcto requiere separar el patrón: archivos recientes sin compresión (`.log`) y archivos viejos comprimidos (`.log.gz`). Logback no soporta esto nativo con `SizeAndTimeBasedRollingPolicy` en una sola policy — se necesita ajustar el patrón para que los primeros N días usen `.log` y los posteriores `.log.gz`.

> **Alternativa pragmática:** Cambiar la extensión del patrón a `.log` (sin `.gz`) siempre,  
> y documentar que la compresión tardía es una mejora operacional que requiere un cron externo
> (ej: `logrotate`). Esta es una limitación conocida de Logback puro.

### Archivos a modificar

- `src/main/resources/logback-spring.xml`

---

### Pasos

#### 1. Crear y moverse a la rama

```bash
git checkout develop
git pull origin develop
git checkout -b fix/10-logback-compression-policy
```

#### 2. Investigar opciones en logback

Verificar si la versión de logback en uso (heredada de Spring Boot 3.3) soporta la clase
`TimeBasedFileNamingAndTriggeringPolicy` con política de compresión diferida.

```bash
mvn dependency:tree | grep logback
```

#### 3. Ajustar `logback-spring.xml`

La solución más correcta dentro de Logback puro es cambiar el patrón a `.log` (sin `.gz`)
para cumplir la política de texto plano y documentar el comportamiento:

**Flujo A:**
```xml
<rollingPolicy class="ch.qos.logback.core.rolling.SizeAndTimeBasedRollingPolicy">
    <!-- Files rotate daily, stored as plain text (compression via external logrotate after day 15) -->
    <fileNamePattern>${LOG_PATH}/infra-info-%d{yyyy-MM-dd}.%i.log</fileNamePattern>
    <maxFileSize>25MB</maxFileSize>
    <maxHistory>30</maxHistory>
    <totalSizeCap>1GB</totalSizeCap>
</rollingPolicy>
```

**Flujo B:**
```xml
<rollingPolicy class="ch.qos.logback.core.rolling.SizeAndTimeBasedRollingPolicy">
    <!-- Files rotate every 12h, stored as plain text (compression via external logrotate after day 10) -->
    <fileNamePattern>${LOG_PATH}/notification-audit-%d{yyyy-MM-dd_HH}.%i.log</fileNamePattern>
    <maxFileSize>50MB</maxFileSize>
    <maxHistory>40</maxHistory>  <!-- 20 days × 2 rollings/day -->
    <totalSizeCap>2GB</totalSizeCap>
</rollingPolicy>
```

> Si se quiere compresión inmediata (más sencillo operacionalmente, aunque no cumple la letra
> exacta del PRD), mantener `.log.gz` pero documentarlo como limitación conocida de Logback.

#### 4. Compilar y ejecutar tests

```bash
mvn compile -q
mvn test -Dexcluded.groups="integration-docker"
```

#### 5. Verificar manualmente que los archivos de log se crean correctamente

```bash
# Arrancar la aplicación localmente y verificar que se crean los archivos en /logs
ls -la logs/
```

#### 6. Commit y merge

```bash
git add src/main/resources/logback-spring.xml
git commit -m "fix(logging): adjust rolling file patterns per PRD NFR-03 compression policies"

git checkout develop
git merge --no-ff fix/10-logback-compression-policy \
  -m "merge: fix/10-logback-compression-policy into develop"
git push origin develop
```

---

## Fix 11 — `GlobalExceptionHandler`: handlers faltantes (NFR-06)

### Evidencia del gap

**PRD NFR-06** requiere manejo explícito de:

| Excepción | Código HTTP |
|-----------|-------------|
| `MethodArgumentNotValidException` | 400 ✓ (implementado) |
| `ConstraintViolationException` | 400 ✗ **faltante** |
| `HttpMessageNotReadableException` | 400 ✓ (implementado) |
| Excepciones de negocio custom | 400 / 422 ✓ parcial |
| `NoResourceFoundException` / `EntityNotFoundException` | 404 ✓ (implementado via NotificationNotFoundException) |
| `AccessDeniedException` | 403 ✗ **manejado en SecurityConfig pero no en el advice** |
| Excepciones de auth | 401 ✓ (manejado en SecurityConfig como AuthenticationEntryPoint) |
| `Exception.class` catch-all | 500 ✓ (implementado) |

**Faltante 1:** `ConstraintViolationException` (Jakarta) no tiene handler. Se dispara cuando falla validación en parámetros de path/query (`@PathVariable`, `@RequestParam`) via `@Validated`.

**Faltante 2:** `InvalidRecipientFormatException` hereda de `InvalidNotificationException` y es capturado por el handler de esta última (devuelve `400`). Sin embargo, el PRD §NFR-07 sugiere que errores semánticos del destinatario podrían mapearse a `422 Unprocessable Entity`. El handler actual devuelve `400` para ambos. Verificar si el PRD exige diferenciarlos.

### Archivos a modificar

- `src/main/java/com/hub/notification/infrastructure/web/exception/GlobalExceptionHandler.java`

---

### Pasos

#### 1. Crear y moverse a la rama

```bash
git checkout develop
git pull origin develop
git checkout -b fix/11-exception-handler-complete
```

#### 2. Agregar handler para `ConstraintViolationException`

```java
@ExceptionHandler(jakarta.validation.ConstraintViolationException.class)
public ProblemDetail handleConstraintViolation(ConstraintViolationException ex) {
    List<String> violations = ex.getConstraintViolations().stream()
        .map(v -> "'" + v.getPropertyPath() + "': " + v.getMessage())
        .toList();

    ProblemDetail pd = ProblemDetail.forStatusAndDetail(
        HttpStatus.BAD_REQUEST,
        "Parámetros de la petición inválidos."
    );
    pd.setType(URI.create("about:blank"));
    pd.setTitle("Violación de restricción de validación");
    pd.setProperty("violations", violations);
    return pd;
}
```

#### 3. Revisar si `InvalidRecipientFormatException` debe devolver 422

Leer el PRD NFR-06 y NFR-07. Si se confirma que el error de formato de recipient es semántico
(no sintáctico), agregar handler diferenciado:

```java
@ExceptionHandler(InvalidRecipientFormatException.class)
public ProblemDetail handleInvalidRecipient(InvalidRecipientFormatException ex) {
    ProblemDetail pd = ProblemDetail.forStatusAndDetail(
        HttpStatus.UNPROCESSABLE_ENTITY,
        ex.getMessage()
    );
    pd.setType(URI.create("about:blank"));
    pd.setTitle("Formato de destinatario inválido (Nivel 2)");
    return pd;
}
```

> **Importante:** si se agrega este handler, el handler de `InvalidNotificationException`
> ya NO capturará las subclases `InvalidRecipientFormatException` (Spring usa el tipo más específico).
> Verificar la jerarquía de excepciones del dominio.

#### 4. Compilar

```bash
mvn compile -q
```

#### 5. Agregar tests unitarios para los nuevos handlers

```bash
mvn test -Dexcluded.groups="integration-docker"
```

Casos a cubrir:
- Envío de path variable inválido → `400` con lista `violations`
- `recipient` con formato incorrecto según canal → `422` (si se implementó)

#### 6. Commit y merge

```bash
git add src/main/java/com/hub/notification/infrastructure/web/exception/GlobalExceptionHandler.java
git add src/test/
git commit -m "fix(exception): add ConstraintViolationException handler and 422 for InvalidRecipientFormat per PRD NFR-06"

git checkout develop
git merge --no-ff fix/11-exception-handler-complete \
  -m "merge: fix/11-exception-handler-complete into develop"
git push origin develop
```

---

## Fix 12 — `NotificationEntity`: falta campo `max_retries` y `retry_delay` en la tabla NOTIFICATIONS

### Evidencia del gap

**PRD §6 DDL, tabla NOTIFICATIONS** define explícitamente:

```
| max_retries     : Integer     |
| retry_delay     : Integer     |
```

**Código actual** en `NotificationEntity.java`: NO tiene los campos `maxRetries` ni `retryDelay`.  
La entidad almacena todos los demás campos, pero estos dos de la política de reintentos **no se persisten** en la base de datos.

**Impacto crítico:**
- Tras un crash y recovery (`ApplicationCrashRecovery`), las notificaciones re-encoladas
  perderán su configuración dinámica de reintentos (la que el cliente envió en `metadata`).
- El Crash Recovery re-encola la notificación pero el dispatcher la tomará con los valores
  de `application.properties` en lugar de los valores originales del cliente.
- El historial de la tabla no refleja la política aplicada, violando la trazabilidad del PRD.

### Archivos a modificar

- `src/main/java/com/hub/notification/infrastructure/persistence/NotificationEntity.java`
- `src/main/java/com/hub/notification/infrastructure/persistence/NotificationRepositoryAdapter.java`
- `src/main/java/com/hub/notification/domain/Notification.java` (agregar `maxRetries`/`retryDelay` como campos persistibles)

---

### Pasos

#### 1. Crear y moverse a la rama

```bash
git checkout develop
git pull origin develop
git checkout -b fix/12-notification-entity-retry-fields
```

#### 2. Agregar campos a `NotificationEntity.java`

```java
@Column(name = "max_retries")
private Integer maxRetries;

@Column(name = "retry_delay")
private Integer retryDelay;
```

Agregar getter/setter para ambos.

#### 3. Agregar campos a `Notification.java` (dominio)

Agregar `maxRetries` y `retryDelay` como campos calculados al momento de la ingesta:

```java
private final Integer maxRetries;   // Valor efectivo (metadata o default)
private final Integer retryDelay;   // Valor efectivo (metadata o default)
```

Y exponerlos como getters para que el `NotificationRepositoryAdapter` los pueda persistir.

> **Decisión de diseño:** El dominio puede calcular estos valores en el constructor o al momento
> de persistir. La clave es que queden guardados en la DB para sobrevivir un crash.

#### 4. Actualizar `NotificationRepositoryAdapter.java`

Asegurarse de que en el mapeo dominio→entidad se copien `maxRetries` y `retryDelay`, y en
el mapeo entidad→dominio se restauren correctamente para el crash recovery.

#### 5. Compilar

```bash
mvn compile -q
```

#### 6. Ejecutar tests

```bash
mvn test -Dexcluded.groups="integration-docker"
```

#### 7. Verificar crash recovery con los nuevos campos

Agregar un test que:
1. Crea una notificación con `max_attempts=5` en metadata
2. Simula un crash (la deja en RECEIVED/PROCESSING)
3. Verifica que al re-encolar, el dispatcher respeta `maxRetries=5` y no el default del config

#### 8. Commit y merge

```bash
git add src/main/java/com/hub/notification/infrastructure/persistence/NotificationEntity.java
git add src/main/java/com/hub/notification/infrastructure/persistence/NotificationRepositoryAdapter.java
git add src/main/java/com/hub/notification/domain/Notification.java
git add src/test/
git commit -m "fix(persistence): add max_retries and retry_delay fields to NOTIFICATIONS table per PRD DDL §6"

git checkout develop
git merge --no-ff fix/12-notification-entity-retry-fields \
  -m "merge: fix/12-notification-entity-retry-fields into develop"
git push origin develop
```

---

## Fix 13 — `IdempotencyEntity`: nombre del campo UUID en la tabla IDEMPOTENCY

### Evidencia del gap

**PRD §6 DDL, tabla IDEMPOTENCY** define:

```
| FK | request_uuid : UUID (UNIQUE) |
```

**Código actual** en `IdempotencyEntity.java`:

```java
@Column(name = "notification_id", nullable = false, unique = true)
private UUID notificationId;
```

El nombre de columna en la DB es `notification_id` pero el PRD lo define como `request_uuid`.  
El nombre del campo Java es `notificationId` en lugar de `requestUuid`.

**Impacto:** Puramente cosmético en el contrato de la BD, pero genera inconsistencia con el PRD que un evaluador verificará directamente contra el DDL.

### Archivos a modificar

- `src/main/java/com/hub/notification/infrastructure/persistence/IdempotencyEntity.java`
- `src/main/java/com/hub/notification/infrastructure/persistence/JpaIdempotencyRepository.java`
- `src/main/java/com/hub/notification/infrastructure/persistence/NotificationRepositoryAdapter.java` (si usa este campo)

---

### Pasos

#### 1. Crear y moverse a la rama

```bash
git checkout develop
git pull origin develop
git checkout -b fix/13-idempotency-entity-field-name
```

#### 2. Renombrar el campo en `IdempotencyEntity.java`

```java
@Column(name = "request_uuid", nullable = false, unique = true)
private UUID requestUuid;
```

Actualizar constructor, getter y setter.

#### 3. Actualizar referencias en `NotificationRepositoryAdapter.java` y en el repositorio JPA

Buscar todos los usos de `notificationId` / `getNotificationId()` sobre `IdempotencyEntity`
y renombrarlos a `requestUuid` / `getRequestUuid()`.

```bash
grep -rn "notificationId\|getNotificationId" src/main/java/com/hub/notification/infrastructure/persistence/
```

#### 4. Compilar y verificar

```bash
mvn compile -q
```

> **Nota:** Si la aplicación usa `spring.jpa.hibernate.ddl-auto=update`, Hibernate
> creará la nueva columna `request_uuid` pero NO eliminará la antigua `notification_id`.
> Para limpieza completa, ejecutar un script DDL manual o cambiar a `ddl-auto=create-drop`
> en el entorno de prueba.

#### 5. Tests

```bash
mvn test -Dexcluded.groups="integration-docker"
```

#### 6. Commit y merge

```bash
git add src/main/java/com/hub/notification/infrastructure/persistence/IdempotencyEntity.java
git add src/main/java/com/hub/notification/infrastructure/persistence/
git add src/test/
git commit -m "fix(persistence): rename idempotency column from notification_id to request_uuid per PRD DDL §6"

git checkout develop
git merge --no-ff fix/13-idempotency-entity-field-name \
  -m "merge: fix/13-idempotency-entity-field-name into develop"
git push origin develop
```

---

## Fix 14. [X] Alcanzar 85% de test coverage con JaCoCo (§5.1)

### Evidencia del gap

**PRD §5.1** exige: **85-90% de cobertura de línea y rama** sobre dominio y capa de aplicación.  
El `pom.xml` actual **no tiene el plugin JaCoCo**, por lo que la cobertura no se mide ni valida.

### Archivos a modificar

- `pom.xml`
- `src/test/` (agregar tests donde la cobertura no alcance el umbral)

---

### Pasos

#### 1. Crear y moverse a la rama

```bash
git checkout develop
git pull origin develop
git checkout -b fix/14-test-coverage-jacoco
```

#### 2. Agregar JaCoCo en `pom.xml`

Dentro de `<build><plugins>`:

```xml
<plugin>
    <groupId>org.jacoco</groupId>
    <artifactId>jacoco-maven-plugin</artifactId>
    <version>0.8.12</version>
    <executions>
        <execution>
            <goals><goal>prepare-agent</goal></goals>
        </execution>
        <execution>
            <id>report</id>
            <phase>test</phase>
            <goals><goal>report</goal></goals>
        </execution>
        <execution>
            <id>check</id>
            <goals><goal>check</goal></goals>
            <configuration>
                <rules>
                    <rule>
                        <element>PACKAGE</element>
                        <includes>
                            <include>com.hub.notification.domain</include>
                            <include>com.hub.notification.application</include>
                        </includes>
                        <limits>
                            <limit>
                                <counter>LINE</counter>
                                <value>COVEREDRATIO</value>
                                <minimum>0.85</minimum>
                            </limit>
                            <limit>
                                <counter>BRANCH</counter>
                                <value>COVEREDRATIO</value>
                                <minimum>0.85</minimum>
                            </limit>
                        </limits>
                    </rule>
                </rules>
            </configuration>
        </execution>
    </executions>
</plugin>
```

#### 3. Commit de pom.xml

```bash
git add pom.xml
git commit -m "test(coverage): add JaCoCo plugin with 85% line and branch coverage check on domain and application"
```

#### 4. Generar reporte inicial

```bash
mvn test jacoco:report -Dexcluded.groups="integration-docker"
open target/site/jacoco/index.html
```

#### 5. Identificar clases con baja cobertura

Revisar el reporte. Priorizar:
- `Notification.java` — validaciones de nivel 2
- `IngressNotificationUseCase.java` — paths de idempotencia
- `AsyncNotificationDispatcher.java` — lógica de reintentos

#### 6. Agregar tests faltantes

Para cada clase identificada, agregar casos en `src/test/java/...`:

```bash
mvn test jacoco:report -Dexcluded.groups="integration-docker"
```

Repetir hasta superar el umbral del 85% en las capas requeridas.

#### 7. Commit de tests y merge

```bash
git add src/test/
git commit -m "test(coverage): add unit tests to reach 85% coverage on domain and application layers"

git checkout develop
git merge --no-ff fix/14-test-coverage-jacoco \
  -m "merge: fix/14-test-coverage-jacoco into develop"
git push origin develop
```

---

## Fix 15. [X] Corrección de Despachador SERVICE (Desviación RestTemplate)

### Evidencia del gap

Según el reporte **`docs/prd-service-simulation.md`**, la característica de envío para el canal `SERVICE` no debe realizar acciones hacia infraestructura externa ni usar `RestTemplate`.
Actualmente la clase `ServiceSenderAdapter` utiliza un cliente HTTP real en vez de enrutar los datos internamente hacia el controlador `/api/v1/webhook`.

### Archivos a modificar

- `src/main/java/com/hub/notification/infrastructure/sender/ServiceSenderAdapter.java`

---

### Pasos

#### 1. Crear y moverse a la rama

```bash
git checkout develop
git pull origin develop
git checkout -b fix/15-service-adapter-simulation
```

#### 2. Modificar el Código

Abre `ServiceSenderAdapter.java` y realiza las siguientes modificaciones:

1. Elimina la inyección de `RestTemplateBuilder` y el atributo `RestTemplate`.
2. Inyecta directamente el `TestWebhookController` (el controlador local) para simular el enrutamiento interno.
3. Modifica el método `send()` para que construya el `NotificationRequest` y llame directamente al método `receiveWebhook(requestPayload)` del controlador, sin hacer peticiones HTTP.
4. Captura si la respuesta devuelve algo distinto a `200 OK` (por ejemplo `500 INTERNAL_SERVER_ERROR`) para lanzar la excepción y detonar el reintento.

#### 3. Probar los cambios

Asegúrate de compilar y correr los tests para verificar que no se rompió la lógica asincrónica de reintentos:

```bash
mvn clean test
```

#### 4. Registrar los cambios (Commit)

```bash
git add src/main/java/com/hub/notification/infrastructure/sender/ServiceSenderAdapter.java
git commit -m "fix(sender): remove RestTemplate from ServiceSenderAdapter to comply with simulation PRD"
```

#### 5. Integrar a Develop

```bash
git checkout develop
git merge --no-ff fix/15-service-adapter-simulation -m "merge: fix/15-service-adapter-simulation into develop"
```

---

## Fix 16. [X] Corrección de Redundancia: Eliminación de `metadata -> url`

### Evidencia del gap

El código actual está recibiendo y validando un atributo llamado `url` dentro del mapa de `metadata` para las notificaciones de tipo `SERVICE`. Sin embargo, la URL del webhook ya se está enviando y validando correctamente a nivel del atributo principal `recipient` (ver `Notification.java` donde se valida `this.recipient` como URL).

Exigir `metadata -> url` es una redundancia arquitectónica. **El código no debe utilizar ni hacer referencia a `metadata -> url`**. En todo lugar donde se necesite el destino del webhook, se debe utilizar explícitamente el atributo `recipient`.

### Archivos a modificar

1. `src/main/java/com/hub/notification/domain/Notification.java`
2. `src/test/java/com/hub/notification/domain/NotificationTest.java`
3. `src/test/java/com/hub/notification/SendersIntegrationTest.java`
4. `src/test/java/com/hub/notification/IngressIntegrationTest.java`
5. `src/test/java/com/hub/notification/NotificationHubIntegrationTest.java`
6. `README.md`

---

### Pasos Detallados

#### 1. Crear y moverse a la rama

```bash
git checkout develop
git pull origin develop
git checkout -b fix/16-metadata-url-removal
```

#### 2. Modificar el Dominio (`Notification.java`)

Abre `Notification.java` y dirígete al método `validateServiceMetadata()` (aproximadamente en la línea 136).
Debes **eliminar completamente** el bloque que valida la existencia de la URL en la metadata.

Elimina este fragmento:
```java
        // Validar 'url'
        String url = this.metadata.get("url");
        if (url == null || url.isBlank()) {
            throw new InvalidNotificationMetadataException("Metadata must contain 'url' key for SERVICE channel");
        }
        validateUrl(url, "Metadata URL");
```

#### 3. Limpiar las Pruebas Unitarias (`NotificationTest.java`)

Abre `NotificationTest.java`:
1. Elimina cualquier inserción de la llave `url` en los mapas `meta` (ej: `meta.put("url", "http://valid-url.com")`).
2. Elimina los tests específicos que validaban fallos por falta de la llave `url` (por ejemplo, el bloque que creaba `metaNullUrl` y esperaba una excepción `InvalidNotificationMetadataException`).

#### 4. Limpiar Pruebas de Integración

Revisa los siguientes archivos de integración y elimina los `metadata.put("url", ...)` que existan en la configuración de los Payload de prueba:
*   `SendersIntegrationTest.java` (aproximadamente en las líneas 154 y 190).
*   `IngressIntegrationTest.java` (aproximadamente en las líneas 143 y 206).
*   `NotificationHubIntegrationTest.java` (línea 249, en la construcción del Payload simulado, eliminar la llave `"url"`).

#### 5. Probar los cambios

Asegúrate de que no quede ninguna referencia estática a `"url"` (en el contexto de la metadata) compilando y corriendo toda la suite de tests:

```bash
mvn clean test
```

#### 6. Actualizar Documentación (`README.md`)

Abre el archivo `README.md` y revisa las secciones donde se expone la documentación de la API (ejemplos cURL o estructuras JSON). Asegúrate de que los ejemplos para el canal `SERVICE` ya no muestren ni soliciten la llave `"url"` dentro de `"metadata"`.

#### 7. Registrar los cambios (Commit)

Agrega todos los archivos modificados y registra el commit:

```bash
git add src/main/java/com/hub/notification/domain/Notification.java
git add src/test/
git add README.md
git commit -m "fix(domain): remove redundant 'url' from metadata, relying solely on 'recipient'"
```

#### 8. Integrar a Develop

```bash
git checkout develop
git merge --no-ff fix/16-metadata-url-removal -m "merge: fix/16-metadata-url-removal into develop"
```

---

## Fix 17. [X] Implementación de Mailhog para el Canal EMAIL

### Evidencia del gap

De acuerdo a las necesidades de testing local, el canal de notificaciones `EMAIL` debe utilizar el servicio de prueba llamado **Mailhog** para interceptar y validar los envíos sin generar SPAM real, permitiendo además una interfaz web gráfica para la evaluación de los correos enviados. Actualmente no hay un servidor de correo local implementado en el entorno de desarrollo.

### Archivos a modificar

1. `docker-compose.yml`
2. `src/main/resources/application.properties` (o perfiles dev)
3. `src/test/java/com/hub/notification/NotificationHubIntegrationTest.java` (y/o base de integración)
4. `README.md`

---

### Pasos Detallados (Agrupados por Dominio)

#### 1. Crear y moverse a la rama

```bash
git checkout develop
git pull origin develop
git checkout -b fix/17-mailhog-integration
```

#### 2. Cambio 1: Infraestructura y Configuración (Docker y Spring Boot)

*   Abre `docker-compose.yml` y agrega el servicio de Mailhog:
    ```yaml
      mailhog:
        image: mailhog/mailhog:v1.0.1
        ports:
          - "1025:1025" # Servidor SMTP
          - "8025:8025" # Interfaz Web
    ```
*   Abre `src/main/resources/application.properties` y configura las propiedades de correo (si no existe, puedes crear `application-dev.properties` o sobreescribirlo allí):
    ```properties
    spring.mail.host=localhost
    spring.mail.port=1025
    spring.mail.username=
    spring.mail.password=
    spring.mail.properties.mail.smtp.auth=false
    spring.mail.properties.mail.smtp.starttls.enable=false
    ```

Genera el primer commit estructural:
```bash
git add docker-compose.yml src/main/resources/
git commit -m "feat(infra): integrate Mailhog SMTP into docker-compose and spring application properties"
```

#### 3. Cambio 2: Integración en los Tests Automatizados

*   Abre el entorno de test (`NotificationHubIntegrationTest.java` o la clase base de Testcontainers) e instancia un contenedor dinámico para Mailhog usando la librería de Testcontainers (GenericContainer), asegurando que los puertos dinámicos del contenedor mapeen correctamente a las propiedades de Spring (`spring.mail.host` y `spring.mail.port`).
*   Configura el contenedor de Mailhog para exponer el puerto `1025`. En el bloque estático de Testcontainers, extrae el puerto mapeado mediante `mailhogContainer.getMappedPort(1025)` e inyéctalo en el registry de propiedades con `registry.add("spring.mail.port", () -> ...)`.

Verifica que las pruebas compilan y pasan:
```bash
mvn clean test
```

Genera el segundo commit para tests:
```bash
git add src/test/
git commit -m "test(email): configure Testcontainers to spin up Mailhog dynamically for integration tests"
```

#### 4. Cambio 3: Actualización de la Documentación

*   Modifica el archivo `README.md`. 
*   En la sección de testing local o "Levantar el proyecto", agrega una nota indicando que al correr `docker-compose up -d` se levantará Mailhog automáticamente.
*   Explica al evaluador que puede visualizar los correos electrónicos interceptados ingresando a la interfaz gráfica en su navegador a través de `http://localhost:8025`.

Genera el tercer commit para docs:
```bash
git add README.md
git commit -m "docs(readme): add Mailhog UI instructions and SMTP configuration notes"
```

#### 5. Integrar a Develop

```bash
git checkout develop
git merge --no-ff fix/17-mailhog-integration -m "merge: fix/17-mailhog-integration into develop"
```


---

## Fix 18. [X] Configuración de Mailhog en Docker Compose para Pruebas Locales

### Evidencia del gap

El PRD exige un entorno completo para evaluación local, incluyendo la verificación del envío de correos sin conectarse a un servidor SMTP real que pueda enviar SPAM. Si bien los tests automatizados (Fix 17) ya instancian un contenedor de Testcontainers dinámicamente, al hacer `docker-compose up` no se está desplegando ningún servidor de correo local para pruebas manuales, lo que impide al evaluador probar el canal `EMAIL` mediante Postman o cURL y verificar gráficamente el resultado.

### Archivos a modificar

1. `docker-compose.yml`
2. `src/main/resources/application.properties`

---

### Pasos Detallados

#### 1. Crear y moverse a la rama

```bash
git checkout develop
git pull origin develop
git checkout -b fix/18-mailhog-docker
```

#### 2. Modificar la infraestructura de Docker (`docker-compose.yml`)

Agregar el servicio `mailhog` a la red de `notification-network`:

```yaml
  mailhog:
    image: mailhog/mailhog:v1.0.1
    container_name: notification-mailhog
    ports:
      - "1025:1025" # Servidor SMTP
      - "8025:8025" # Interfaz Web
    networks:
      - notification-network
```

#### 3. Configurar la aplicación (`application.properties`)

Asegurar que la aplicación apunte a Mailhog cuando corra en Docker:

```properties
# Mailhog SMTP (Local dev)
spring.mail.host=mailhog
spring.mail.port=1025
spring.mail.username=
spring.mail.password=
spring.mail.properties.mail.smtp.auth=false
spring.mail.properties.mail.smtp.starttls.enable=false
```

#### 4. Registrar los cambios (Commit)

```bash
git add docker-compose.yml src/main/resources/application.properties
git commit -m "feat(infra): add Mailhog to docker-compose and configure SMTP for local evaluation"
```

#### 5. Integrar a Develop

```bash
git checkout develop
git merge --no-ff fix/18-mailhog-docker -m "merge: fix/18-mailhog-docker into develop"
```

---

## Fix 19. [X] Segmentación Semántica de Logs en Promtail

### Evidencia del gap

El README original indicaba que el evaluador debía utilizar filtrados por nombre de archivo o expresiones regulares en LogQL para separar el tráfico de infraestructura del de auditoría de negocio. Esto violaba el principio de observabilidad proactiva, donde la herramienta de ingesta debería ser la responsable de clasificar los datos de entrada para facilitar la vida del consumidor (Grafana).

### Archivos a modificar

1. `docker/promtail/promtail-config.yml`

---

### Pasos Detallados

#### 1. Crear y moverse a la rama

```bash
git checkout develop
git pull origin develop
git checkout -b fix/19-promtail-log-types
```

#### 2. Separar los Scrape Jobs en Promtail

Modificar el archivo `promtail-config.yml` para tener dos `job_name` distintos que agreguen la etiqueta estática `log_type` (`infra` o `audit`) dependiendo de la ruta del archivo `.log` que estén consumiendo.

#### 3. Registrar los cambios (Commit)

```bash
git add docker/promtail/promtail-config.yml
git commit -m "fix(infra): configure Promtail to explicitly label log_type for easier filtering"
```

#### 4. Integrar a Develop

```bash
git checkout develop
git merge --no-ff fix/19-promtail-log-types -m "merge: fix/19-promtail-log-types into develop"
```
