# Etapa 3: Ingress API e Idempotencia Concurrente Atómica (Ingress & Idempotency)

Esta etapa implementa la puerta de entrada principal del Hub. Al finalizar, la API estará preparada para recibir solicitudes de notificación validando minuciosamente la estructura de los datos (Nivel 1) y los invariants de negocio por canal (Nivel 2). También se garantiza que ante peticiones concurrentes idénticas en el mismo milisegundo, el sistema prevenga duplicaciones mediante una inserción atómica en base de datos.

---

## 🎯 Alineación con el PRD
* **RF-01 (Ingress API):** Payload JSON recibido en `POST /api/v1/notifications`, validación bicapa y respuesta HATEOAS `202 Accepted` con UUID y URL de estado.
* **RF-01 (Idempotencia):** Header `Idempotency-Key` atómico protegiendo concurrencia cruzada mediante rollback transaccional y catch de violación de llave única.
* **NFR-06 (Excepciones):** Manejador global centralizado de excepciones `@RestControllerAdvice` aplicando el estándar **RFC 7807 (Problem Details)** para todas las fallas técnicas y de negocio.
* **NFR-07 (Validación Bicapa):** Validación sintáctica Nivel 1 (anotaciones Jakarta sobre Records inmutables) y validación semántica Nivel 2 (Java puro en la capa de Dominio).
* **NFR-08 (Records):** Contratos web estrictos utilizando Java 21 Records (`NotificationRequest` y `NotificationResponse`).

---

## 🌿 Preparación de la Rama (Git)

```bash
# Asegurarse de estar en develop actualizado
git checkout develop
git pull origin develop

# Crear y pararse en la rama de la etapa
git checkout -b feature/03-ingress-idempotency
```

---

## 📋 Plan de Trabajo y Commits Atómicos (Work Units)

### Unidad de Trabajo 1: Entidades de Dominio y Validación Semántica (Nivel 2)
* **¿Qué hacer?** 
  * Crear el Record `NotificationRequest` exactamente con las anotaciones Jakarta obligatorias detalladas en `NFR-08` (Validación Nivel 1).
  * Crear la entidad de Dominio `Notification` y sus Enums (`Channel`, `Priority`, `Status`).
  * Implementar las reglas de negocio de **Validación Nivel 2** dentro del constructor o método de fábrica de `Notification`:
    * EMAIL requiere recipient con patrón de email válido.
    * SERVICE requiere recipient con URL HTTP/HTTPS válida, y presencia obligatoria en `metadata` de: `apikey`, `url`, y `service` (este último debe ser solo `WHATSAPP` o `TELEGRAM` en mayúsculas).
    * Parámetros de reintentos en `metadata` no negativos, máximo 10 reintentos, y delay no mayor a 2700 segundos.
  * Crear excepciones de negocio personalizadas para cada incumplimiento.
* **Mensaje de Commit Recomendado:**
  ```bash
  git add src/
  git commit -m "feat(notification): define notification domain model and dynamic channel validations"
  ```

### Unidad de Trabajo 2: Persistencia e Idempotencia Atómica Concurrente
* **¿Qué hacer?**
  * Crear las tablas `NOTIFICATIONS` e `IDEMPOTENCY` en PostgreSQL. `IDEMPOTENCY` debe tener `idempotency_key` como clave primaria y una relación 1:1 única con el UUID de `NOTIFICATIONS`.
  * Desarrollar la lógica de negocio para gestionar la idempotencia de forma atómica:
    * El caso de uso intentará insertar de forma atómica la llave de idempotencia en la base de datos.
    * Si la base arroja una excepción de restricción de clave única (como `DataIntegrityViolationException` de Spring/PostgreSQL), la transacción fallida se abortará limpiamente mediante rollback. El catcher capturará este error sin propagarlo al cliente, recuperará de forma segura el UUID generado por el hilo ganador de la carrera, y retornará la respuesta normal `202 Accepted`.
    * En flujos no concurrentes estándar, si la clave ya existe al consultar la base, se recupera y retorna la misma respuesta sin crear nuevos registros.
* **Mensaje de Commit Recomendado:**
  ```bash
  git add src/
  git commit -m "feat(idempotency): implement atomic database-level concurrency idempotency handler"
  ```

### Unidad de Trabajo 3: Controlador Ingress API y Manejo Global de Excepciones (RFC 7807)
* **¿Qué hacer?**
  * Implementar el `@RestController` expuesto en `POST /api/v1/notifications`, validando la API Key del header y el cuerpo de la petición.
  * Retornar `202 Accepted` mapeando el Record `NotificationResponse` que incluye el link `statusUrl` (apuntando al endpoint de consulta por UUID).
  * Crear un `@RestControllerAdvice` global para interceptar todas las excepciones descritas en `NFR-06` (fallas sintácticas de formato JSON, violaciones de validación Jakarta, excepciones custom de negocio, accesos denegados, etc.) y formatearlas usando la API nativa `ProblemDetail` de Spring Boot 3 para cumplir con la especificación **RFC 7807**.
* **Mensaje de Commit Recomendado:**
  ```bash
  git add src/
  git commit -m "feat(ingress): implement post ingress controller with dual validation and hateoas response"
  ```

### Unidad de Trabajo 4: Pruebas de Integración y Colisión de Concurrencia
* **¿Qué hacer?**
  * Escribir tests de integración robustos utilizando Testcontainers (PostgreSQL) y MockMvc.
  * **Test de Concurrencia Cruzada (Garantía de Robustez):** Utilizar clases de concurrencia como `ExecutorService` y `CountDownLatch` para disparar simultáneamente 20 peticiones idénticas con el mismo `Idempotency-Key` en fracciones de milisegundos.
  * Validar que solo una petición inserte el registro físico en la base de datos, mientras que las otras 19 capturan la excepción limpia y retornan exactamente el mismo `202 Accepted` con el mismo UUID sin fugar errores 500 al cliente.
* **Mensaje de Commit Recomendado:**
  ```bash
  git add src/
  git commit -m "test(ingress): add integration and concurrency tests for idempotency key collisions"
  ```

---

## 🔍 Criterios de Aceptación y Verificación

1. **Compilación y Tests:**
   ```bash
   mvn clean test
   ```
   *(Todos los tests de validación sintáctica, semántica y las pruebas de colisiones concurrentes de idempotencia deben pasar al 100%).*

2. **Verificación de Errores (RFC 7807):**
   Envía una petición inválida (ej. sin recipient o prioridad errónea) y verifica que el JSON de respuesta contenga los atributos del estándar de errores (ej. `type`, `title`, `status`, `detail`, `instance`).

---

## 🔀 Integración a `develop`

```bash
git checkout develop
git pull origin develop
git merge --no-ff feature/03-ingress-idempotency -m "merge: integrate feature/03-ingress-idempotency into develop"
git push origin develop
```
