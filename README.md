# Hub de Notificaciones Distribuido (Prueba Técnica Java Senior)

Este repositorio contiene la implementación de un servicio REST que actúa como un hub centralizado para recibir, encolar asincrónicamente y despachar notificaciones a través de múltiples canales (`LOG`, `EMAIL` y `SERVICE`/Webhooks). El sistema está diseñado asegurando la resiliencia mediante políticas de reintentos individuales, aislamiento de dependencias y una arquitectura robusta orientada a eventos.

## 🎯 ¿Por qué este proyecto y cómo lo resolvimos?

**El Problema:**
En sistemas distribuidos modernos, la necesidad de enviar notificaciones (emails, mensajes de WhatsApp, webhooks) es constante. Hacerlo de forma sincrónica acopla los servicios, degrada los tiempos de respuesta y expone al sistema a fallas en cadena si el proveedor externo (ej: servidor SMTP o API de WhatsApp) se cae. 

**La Solución:**
Desarrollamos un Hub Centralizado que:
1. **Desacopla la recepción del envío:** Al recibir la solicitud, el sistema guarda la intención en PostgreSQL e inmediatamente devuelve un `202 Accepted` al cliente con un ID único para trazabilidad.
2. **Procesa asincrónicamente con prioridad:** Se despachan las notificaciones utilizando un pool de hilos respaldado por una `PriorityBlockingQueue`, asegurando que los mensajes críticos (`HIGH`) salgan primero.
3. **Garantiza la resiliencia:** Si el envío falla, no bloqueamos hilos (`Thread.sleep` prohibido). Utilizamos tareas programadas (Scheduling) para intentar nuevamente en el futuro según las directivas de reintento configurables por cada mensaje.
4. **Protege contra concurrencia:** Implementamos llaves de idempotencia (`Idempotency-Key`) procesadas atómicamente a nivel base de datos para evitar envíos duplicados durante ráfagas de peticiones o caídas de red.

---

## 🚀 Cómo levantar el proyecto

El proyecto está diseñado para ser levantado desde cero con un solo comando utilizando Docker y Docker Compose, ofreciendo una experiencia de onboarding "un solo click".

### Precondiciones
- **Docker** y **Docker Compose** instalados.

### Pasos para iniciar (Entorno Local)

1. **Levantar los servicios (Aplicación + PostgreSQL + Observabilidad):**
   ```bash
   docker-compose up --build -d
   ```
   *Esto iniciará la base de datos, el backend Java, Prometheus, Loki, Grafana y Mailhog en red aislada.*
   
   **NOTA (Testing del Canal EMAIL):** El servicio de correo local **Mailhog** se levantará automáticamente en este paso. Para visualizar en tiempo real los correos electrónicos enviados por la aplicación (y evitar generar SPAM real), puedes ingresar a la interfaz gráfica accediendo desde tu navegador a: `http://localhost:8025`.

2. **Obtener la API Key Inicial (Bootstrap):**
   Por seguridad, el sistema nace cerrado. Al levantarse, detectará que la DB está vacía y generará por consola una credencial `ADMIN` temporal válida por 1 día.
   ```bash
   docker-compose logs -f app | grep "Bootstrap"
   # Copia la llave que tiene el formato: nhub_XXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXX
   ```

3. **Verificar que la API responde:**
   El servicio REST principal quedará expuesto en `http://localhost:8080`.

---

## 🧪 Validaciones y Testing

Para el evaluador técnico, el proyecto incluye suites de pruebas unitarias y de integración preparadas para ser ejecutadas de forma independiente o a través de Maven.

### Precondiciones para Testing Local
- **Java 21** y **Maven 3.9+** instalados en la máquina host.
- (Opcional) Docker encendido si se ejecutan las pruebas de integración que utilizan Testcontainers.

### Ejecución de Pruebas Unitarias
Valida la lógica de negocio pura (dominio, validaciones complejas de metadatos, enrutamiento) de manera aislada con una meta de cobertura estricta del 85% impuesta por JaCoCo.
```bash
# Ejecutar solo los test unitarios
mvn test
```

### Ejecución de Pruebas de Integración (Testcontainers & Wiremock)
Las pruebas de integración levantan un contenedor efímero de PostgreSQL real usando Testcontainers y simulan los proveedores externos (Webhooks) utilizando WireMock, asegurando el aislamiento completo.
```bash
# Ejecutar toda la suite de validación (incluye test unitarios, de integración y reporte JaCoCo)
mvn verify
```
*Si no dispones de Docker localmente y los Testcontainers fallan, puedes excluirlos con:*
```bash
mvn verify -Dexcluded.groups="integration-docker"
```

El reporte de cobertura de JaCoCo se generará en: `target/site/jacoco/index.html`.

---

## 📊 Observabilidad y Monitoreo

Este proyecto incorpora una capa de observabilidad completa que permite monitorear su salud, métricas y trazabilidad en tiempo real.

### 1. Estado de Salud del Servicio (Spring Boot Actuator)
Para comprobar rápidamente si la aplicación principal y sus dependencias (como la base de datos PostgreSQL) están operativas, podés consultar el endpoint de salud de Actuator:
*   **URL:** `http://localhost:8080/actuator/health`

### 2. Métricas Custom y Prometheus
El sistema expone métricas tanto estándar de la JVM como custom del negocio (usando `Micrometer` a través de `MetricsService`), las cuales son recolectadas automáticamente.
*   **Endpoint de raspado (Scrape):** `http://localhost:8080/actuator/prometheus`
*   **Consola de Prometheus:** El servidor de recolección temporal está accesible en `http://localhost:9090`.

### 3. Trazabilidad Asincrónica y Logs (Loki + Promtail)
El rastro de una notificación no se pierde cuando cruza fronteras de hilos. Un `traceId` único es generado (`SLF4J MDC`) apenas la petición entra al Ingress API y es propagado hacia el *Thread Pool* asincrónico mediante un `TaskDecorator`.
*   La aplicación emite todos sus logs en formato JSON directamente a la consola.
*   **Promtail** los recolecta e indexa automáticamente en **Grafana Loki**.
*   **Visualización Básica (LogQL):** Si se desean consultar logs de forma manual, se puede usar Grafana (ver sección siguiente) e introducir consultas como `{container_name="notification-hub-app"} |= "traceId"` para seguir el flujo de una notificación específica en todo el ecosistema.

### 4. Acceso Visual a Dashboards (Grafana)
Para visualizar el estado operativo, buscar logs de manera amigable o interactuar con el entorno si no hay dashboards pre-importados:
1.  **URL de Acceso:** Ingresá a `http://localhost:3000` en tu navegador.
2.  **Credenciales:** Autenticate usando `admin` como usuario y `admin` como contraseña (valores por defecto).
3.  **Exploración de Logs:**
    *   Dirigite al menú lateral izquierdo y seleccioná el ícono de la brújula (**Explore**).
    *   En el selector superior, elegí la fuente de datos **Loki**.
    *   En el campo de "Log browser", ingresá una query como `{container_name="notification-hub-app"}` para ver todos los logs del servicio, o `{container_name="notification-hub-app"} |= "tu-trace-id-aqui"` para rastrear una ejecución específica.
4.  **Exploración de Métricas:** De la misma manera, en **Explore**, puedes seleccionar la fuente de datos **Prometheus** e ingresar métricas como `system_cpu_usage` o métricas custom de notificaciones para ver su comportamiento.

---

## 📚 Documentación de Endpoints (API)

Todas las peticiones a la API deben incluir el header de seguridad:
`X-API-KEY: <tu_api_key_generada>`

### 1. Ingress API - Enviar Notificación
Recibe y encola una notificación de forma asincrónica. Soporta control de concurrencia mediante idempotencia.

* **URL:** `POST /api/v1/notifications`
* **Roles Permitidos:** `ADMIN`, `NOTIFICATION`
* **Headers Opcionales:** `Idempotency-Key: <cadena-unica-cliente>`

**Ejemplo cURL:**
```bash
curl -X POST http://localhost:8080/api/v1/notifications \
  -H "Content-Type: application/json" \
  -H "X-API-KEY: nhub_A1b2C3d4E5f6G7h8I9j0K1l2M3n4O5p6" \
  -d '{
    "recipient": "http://localhost:8080/api/v1/webhook",
    "channel": "SERVICE",
    "subject": "Alerta de Sistema",
    "body": "Su pago ha sido procesado con éxito.",
    "priority": "HIGH",
    "metadata": {
      "service": "WHATSAPP",
      "apikey": "sk_test_12345",
      "url": "http://localhost:8080/api/v1/webhook",
      "max_attempts": "3",
      "retry_delay": "300"
    }
  }'
```

**💡 Simulación de Fallas (Para probar el circuito de reintentos):**
Si quieres probar que el sistema reintenta los envíos cuando un proveedor externo falla, puedes inyectar `"status": "FAIL"` dentro de `metadata`.
- Para el canal `EMAIL`: Al detectar esta clave, el sistema abortará el envío antes de contactar al SMTP y lanzará una excepción simulada.
- Para el canal `SERVICE`: Si usas nuestra URL de prueba `http://localhost:8080/api/v1/webhook` como destinatario, el webhook analizará el payload y responderá con un HTTP `500 Internal Server Error` de manera forzada si detecta este flag.
```json
    "metadata": {
      "status": "FAIL",
      "service": "WHATSAPP",
      "apikey": "token_secreto_whatsapp"
    }
  }'
```

* **Respuesta Exitosa (`202 Accepted`):**
```json
{
  "uuid": "123e4567-e89b-12d3-a456-426614174000",
  "recipient": "https://api.proveedor.com/webhook",
  "channel": "SERVICE",
  "subject": "Alerta de Sistema",
  "body": "Su pago ha sido procesado con éxito.",
  "priority": "HIGH",
  "metadata": { ... },
  "statusUrl": "http://localhost:8080/api/v1/notifications/123e4567-e89b-12d3-a456-426614174000"
}
```

### 2. Consulta de Estado
Permite revisar en qué estado se encuentra el envío y ver un historial de intentos.

* **URL:** `GET /api/v1/notifications/{uuid}`
* **Roles Permitidos:** `ADMIN`, `NOTIFICATION`

**Ejemplo cURL:**
```bash
curl -X GET http://localhost:8080/api/v1/notifications/123e4567-e89b-12d3-a456-426614174000 \
  -H "X-API-KEY: nhub_A1b2C3d4E5f6G7h8I9j0K1l2M3n4O5p6"
```

* **Respuesta Exitosa (`200 OK`):**
```json
{
  "uuid": "123e4567-e89b-12d3-a456-426614174000",
  "recipient": "http://localhost:8080/api/v1/webhook",
  "channel": "SERVICE",
  "subject": "Alerta de Sistema",
  "body": "Su pago ha sido procesado con éxito.",
  "priority": "HIGH",
  "status": "SENT",
  "lastStatusAt": "2026-05-22T12:00:00",
  "attempts": [
    {
      "dispatchDate": "2026-05-22T11:55:00",
      "type": "ENVIO",
      "status": "FAIL",
      "errorInfo": "500 Internal Server Error"
    },
    {
      "dispatchDate": "2026-05-22T12:00:00",
      "type": "ENVIO",
      "status": "SUCCESS",
      "errorInfo": null
    }
  ]
}
```

### 3. Crear nuevas API Keys
Genera credenciales de acceso para nuevos clientes. Válidas por 10 días.

* **URL:** `POST /api/v1/apikeys`
* **Roles Permitidos:** Sólo `ADMIN`

**Ejemplo cURL:**
```bash
curl -X POST http://localhost:8080/api/v1/apikeys \
  -H "Content-Type: application/json" \
  -H "X-API-KEY: <api_key_admin_generada_en_logs>" \
  -d '{
    "role": "NOTIFICATION"
  }'
```

* **Respuesta Exitosa (`201 Created`):**
```json
{
  "rawApiKey": "nhub_A1b2C3d4E5f6G7h8I9j0K1l2M3n4O5p6",
  "role": "NOTIFICATION",
  "createdAt": "2026-05-22T12:00:00",
  "expiresAt": "2026-06-01T12:00:00"
}
```

*(Importante: Es la única vez que se muestra `rawApiKey`. El backend sólo guarda el hash BCrypt).*

---

## 🏗️ Toma de Decisiones de Cada Aspecto del Proyecto

Cada aspecto técnico de este Hub de Notificaciones fue minuciosamente planificado y ejecutado buscando resiliencia, aislamiento, y un alto nivel de seguridad.

### 1. Arquitectura Hexagonal (Ports & Adapters)
Se optó por esta arquitectura para **aislar por completo el núcleo de negocio**. Las reglas estrictas (como que un destinatario sea un email válido si el canal es `EMAIL`) viven puras en el `Domain`, sin importar de dónde venga la petición. Si mañana se desea cambiar la base de datos o reemplazar Spring Boot por otro framework, el modelo de dominio no sufrirá ningún cambio.

### 2. Manejo de Concurrencia mediante Base de Datos (DB-First)
Uno de los grandes desafíos de un sistema asíncrono es recibir la misma petición dos veces al mismo tiempo (ej: fallos de red en móviles). En vez de usar el anti-patrón de `SELECT` y luego `INSERT` (que es vulnerable a condiciones de carrera), se decidió **insertar directamente el ID de idempotencia**. La responsabilidad de frenar las colisiones se le delegó al motor relacional de PostgreSQL (`UNIQUE Constraint`), garantizando que sea matemáticamente imposible duplicar envíos. 

### 3. Asincronismo y Scheduling No-Bloqueante
En lugar de encolar notificaciones y usar métodos peligrosos como `Thread.sleep` (lo cual satura y tumba los servidores al quedarse sin hilos disponibles), decidimos aplicar el patrón de **Scheduling Asíncrono**. Cuando un proveedor falla, el hilo actual muere de inmediato, y la base de datos registra el fallo calculando cuándo será el próximo intento. El despachador sólo procesará de nuevo la notificación cuando esa fecha madure, asegurando que la API principal siga operando al 100%.

### 4. Seguridad de "Memoria Inteligente" con BCrypt
Guardar API Keys en texto plano es inaceptable, pero hashearlos con `BCrypt` introduce el problema del 'Salt' aleatorio, lo que hace imposible buscarlos directamente en la DB mediante un `WHERE`. Para evitar traer toda la base de datos a memoria por cada request, implementamos un filtro intermedio. El sistema primero filtra a nivel SQL **sólo las credenciales que se encuentran activas y vigentes**, logrando que la posterior verificación computacional contra el hash en memoria (`PasswordEncoder.matches()`) sea eficiente y 100% segura.

### 5. Validación Dividida (Bicapa)
Para no ensuciar el Dominio con dependencias del framework, implementamos dos capas de defensa:
*   **Defensa Sintáctica:** Se usaron Java Records inmutables junto con anotaciones estándar de Jakarta (`@NotBlank`, `@Pattern`) en la capa `REST` para rechazar estructuras inválidas o vacías al milisegundo, actuando como escudo.
*   **Defensa Semántica:** Las condiciones de negocio cruzadas (ej: "si canal es SERVICE debe haber un apikey en metadata") viven en los constructores de las Entidades, levantando excepciones personalizadas del dominio que se traducen mágicamente al cliente en formato JSON estándar (RFC 7807) a través de un `@RestControllerAdvice`.

### 6. Despacho por Prioridades Dinámicas
Implementamos una `PriorityBlockingQueue` interna. Un mensaje de prioridad `HIGH` siempre se colará adelante en el pool de hilos de un mensaje de prioridad `LOW` que haya llegado antes, garantizando la fluidez de las alertas vitales.

### 7. Trazabilidad Asincrónica Total
Implementamos SLF4J con `MDC` para generar un único `traceId` apenas el Request toca el Ingress API. Desarrollamos un *Decorator* (`TaskDecorator`) que copia este contexto cuando la tarea se inyecta en el *Thread Pool* en background, permitiendo rastrear el ciclo de vida completo del mensaje sin perder el rastro al cruzar hilos, optimizando la posterior integración en herramientas modernas de observabilidad como **Grafana Loki**.


