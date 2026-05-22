# Etapa 5: Canales de Envío (LOG, EMAIL, Webhook) y Consulta de Estado (Senders & Failures)

Esta etapa implementa los conectores físicos de salida del Hub. Al finalizar, la aplicación podrá despachar mensajes de forma real a través de los tres canales. Se configurará el aislamiento estricto de los logs de auditoría física para el canal `LOG`, se desarrollará la integración SMTP para `EMAIL` con simulación integrada de fallas, y se consumirá un servicio REST externo para el canal `SERVICE` pegando contra un Webhook simulado localmente. Se incluye también la consulta final de estado.

---

## 🎯 Alineación con el PRD
* **RF-02 (Consulta de Estado):** Endpoint de consulta pública asincrónica `GET /api/v1/notifications/{uuid}` devolviendo todo el historial detallado de intentos desde la tabla `DISPATCHES`.
* **NFR-01 (Simulación SERVICE):** Creación del controlador de testing `POST /api/v1/webhook` que simula caídas y responde `500` si recibe el estado "FAIL" en la metadata, o `200 OK` en flujos exitosos.
* **NFR-03 (Flujo B - Auditoría):** logger aislado en Logback (`notification.dispatch.audit`) con **aditividad desactivada** para el canal `LOG`. Almacena en JSON estructurado los payloads de envío completos con rotación rigurosa de 50MB, rotación de 12 horas y compresión `.gz`.
* **NFR-09 (Simulación EMAIL):** Adaptador de correo que inspecciona la metadata y simula caídas físicas de red arrojando una excepción `MailSendException` controlada si recibe "FAIL".

---

## 🌿 Preparación de la Rama (Git)

```bash
# Asegurarse de estar en develop actualizado
git checkout develop
git pull origin develop

# Crear y pararse en la rama de la etapa
git checkout -b feature/05-senders-webhook-failures
```

---

## 📋 Plan de Trabajo y Commits Atómicos (Work Units)

### Unidad de Trabajo 1: Logger de Auditoría Aislado (Canal LOG)
* **¿Qué hacer?**
  * Crear el adaptador `LogSenderAdapter` (capa de infraestructura) que implemente el puerto de envío.
  * Configurar en `logback-spring.xml` un Logger dedicado (`notification.dispatch.audit`) con la propiedad `additivity="false"` para evitar que los payloads gigantes de la mensajería se filtren en la consola principal o logs generales de la app.
  * El appender del logger debe escribir a un archivo físico (`logs/notification-audit.log`) y aplicar la política de rotación definida: 50MB por archivo, rotación cada 12 horas, compresión automática `.gz` al día 11, y borrado definitivo al día 21.
  * El formato debe ser un JSON estructurado nativo que represente el ciclo de vida completo (`RECEIVED`, `PROCESSING`, `SENT`, `FAILED`) junto con el `channel` ("LOG") y el `uuid` original de correlación.
* **Mensaje de Commit Recomendado:**
  ```bash
  git add logback-spring.xml src/
  git commit -m "feat(sender): implement log sender adapter with isolated audit logging configuration"
  ```

### Unidad de Trabajo 2: Adaptador SERVICE y Webhook de Simulación
* **¿Qué hacer?**
  * En el paquete de infraestructura de testing, crear un controlador web expuesto en `POST /api/v1/webhook`. Debe de-serializar la petición reutilizando el Record `NotificationRequest`.
  * Si la metadata contiene la clave-valor `("status", "FAIL")`, retornar un HTTP `500 Internal Server Error`. En caso contrario, responder con un HTTP `200 OK`.
  * Crear el adaptador `ServiceSenderAdapter` en la infraestructura de la aplicación. Utilizar `RestTemplate` o `WebClient` para realizar la llamada HTTP POST al Webhook externo enviando el payload original de la notificación.
* **Mensaje de Commit Recomendado:**
  ```bash
  git add src/
  git commit -m "feat(sender): implement service adapter and testing webhook with status fail simulator"
  ```

### Unidad de Trabajo 3: Adaptador EMAIL y Simulación de Fallas SMTP
* **¿Qué hacer?**
  * Crear el adaptador `EmailSenderAdapter` inyectando la interfaz `JavaMailSender` de Spring Boot.
  * Al intentar enviar el correo, inspeccionar el mapa de metadata de la notificación:
    * Si contiene la clave-valor `("status", "FAIL")`, el adaptador debe abortar el envío real de forma inmediata y lanzar una excepción controlada del framework de Spring (`org.springframework.mail.MailSendException`).
    * Si no contiene la clave, proceder al envío real de forma estándar.
* **Mensaje de Commit Recomendado:**
  ```bash
  git add src/
  git commit -m "feat(sender): implement email adapter with spring mail and SMTP failure simulator"
  ```

### Unidad de Trabajo 4: Endpoint de Consulta de Estado de Notificación
* **¿Qué hacer?**
  * Crear el endpoint público `GET /api/v1/notifications/{uuid}`.
  * Recuperar la notificación por su UUID único. Si no existe, lanzar la excepción `EntityNotFoundException` que el manejador global mapeará a un HTTP `404 Not Found` (RFC 7807).
  * Retornar el Record `NotificationStatusResponse` que incluye toda la información de la notificación más la lista de intentos recuperados de la tabla `DISPATCHES` mapeados individualmente en la estructura Record `DispatchAttemptDto`.
* **Mensaje de Commit Recomendado:**
  ```bash
  git add src/
  git commit -m "feat(ingress): implement GET status endpoint returning full dispatch attempt history"
  ```

### Unidad de Trabajo 5: Pruebas Físicas de Despacho y Simulación
* **¿Qué hacer?**
  * Escribir tests de integración y mocks para cada canal.
  * Validar que al enviar una petición con `("status", "FAIL")` al canal `SERVICE`, la llamada HTTP falle, se registre el error 500 en `DISPATCHES`, y se inicie el flujo de reintentos no bloqueante.
  * Validar de igual forma el comportamiento de fallas simuladas en el canal `EMAIL`.
* **Mensaje de Commit Recomendado:**
  ```bash
  git add src/
  git commit -m "test(sender): write mock and integration tests for each notification channel"
  ```

---

## 🔍 Criterios de Aceptación y Verificación

1. **Compilación y Tests:**
   ```bash
   mvn clean test
   ```
   *(Todos los tests de adaptadores y webhooks de prueba deben pasar al 100%).*

2. **Verificación de Aislamiento de Logs (Canal LOG):**
   Envía una petición al canal `LOG`. Verifica que en la consola estándar no se imprima el payload completo del cuerpo del mensaje. Luego, abre el archivo físico `logs/notification-audit.log` y comprueba que se haya escrito allí la entrada en formato JSON con el payload intacto y el UUID correspondiente.

---

## 🔀 Integración a `develop`

```bash
git checkout develop
git pull origin develop
git merge --no-ff feature/05-senders-webhook-failures -m "merge: integrate feature/05-senders-webhook-failures into develop"
git push origin develop
```
