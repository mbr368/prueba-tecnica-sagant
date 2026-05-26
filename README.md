# Hub de Notificaciones Distribuido (Prueba Técnica Java Senior)

Este repositorio contiene la implementación de un servicio REST que he desarrollado para actuar como un hub centralizado, diseñado para recibir, encolar asincrónicamente y despachar notificaciones a través de múltiples canales (`LOG`, `EMAIL` y `SERVICE`/Webhooks). He diseñado este sistema asegurando una alta resiliencia mediante políticas de reintentos individuales, aislamiento de dependencias y una arquitectura robusta orientada a eventos.

## 🎯 ¿Por qué este proyecto y cómo lo he resuelto?

**El Problema:**
En los sistemas distribuidos modernos, la necesidad de enviar notificaciones (emails, webhooks) es constante. Realizar este proceso de forma sincrónica acopla los servicios, degrada los tiempos de respuesta y expone al sistema a fallas en cadena si el proveedor externo (ej: servidor SMTP o API) presenta caídas.

**La Solución:**
Para solventar esto, he desarrollado un Hub Centralizado que:
1. **Desacopla la recepción del envío:** Al recibir la solicitud, el sistema que diseñé guarda la intención en PostgreSQL e inmediatamente devuelve un `202 Accepted` al cliente con un ID único para trazabilidad.
2. **Procesa asincrónicamente con prioridad:** He implementado el despacho de notificaciones utilizando un pool de hilos respaldado por una `PriorityBlockingQueue`, asegurando que los mensajes críticos (`HIGH`) salgan primero.
3. **Garantiza la resiliencia:** Si el envío falla, mi diseño asegura que no se bloqueen hilos (el uso de `Thread.sleep` está estrictamente prohibido). He utilizado tareas programadas (Scheduling) para intentar el envío nuevamente en el futuro, según las directivas de reintento que pueden ser configuradas para cada mensaje.
4. **Protege contra concurrencia:** He implementado llaves de idempotencia (`Idempotency-Key`) procesadas atómicamente a nivel de base de datos para evitar envíos duplicados durante ráfagas de peticiones o caídas de red.

---

## 🚀 Cómo levantar el proyecto

He diseñado el proyecto para que pueda ser levantado desde cero con un solo comando utilizando Docker y Docker Compose, ofreciendo una experiencia de onboarding sencilla y directa.

### Precondiciones
- **Docker** y **Docker Compose** instalados en tu sistema.

### Pasos para iniciar (Entorno Local)

1. **Levantar los servicios (Aplicación + PostgreSQL + Observabilidad):**
   ```bash
   docker-compose up --build -d
   ```
   *Esto iniciará la base de datos, el backend Java, Prometheus, Loki, Grafana y Mailhog en una red aislada.*
   
   **NOTA (Testing del Canal EMAIL):** El servicio de correo local **Mailhog** se levantará automáticamente en este paso. Para visualizar en tiempo real los correos electrónicos enviados por la aplicación (y evitar generar SPAM real), puedes ingresar a la interfaz gráfica accediendo desde tu navegador a: `http://localhost:8025`.

2. **Obtener la API Key Inicial (Bootstrap):**
   Por seguridad, he configurado el sistema para que nazca cerrado. Al levantarse, el código detectará que la DB está vacía y generará por consola una credencial `ADMIN` temporal válida por 1 día.
   ```bash
   docker-compose logs -f app | grep "Bootstrap"
   # Copia la llave que tiene el formato: nhub_XXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXX
   ```

3. **Verificar que la API responde:**
   El servicio REST principal quedará expuesto en `http://localhost:8080`.

---

## 🧪 Validaciones y Testing

Para facilitar la labor del evaluador técnico, he incluido en el proyecto suites de pruebas unitarias y de integración preparadas para ser ejecutadas de forma independiente o a través de Maven.

### Precondiciones para Testing Local
- **Java 21** y **Maven 3.9+** instalados en la máquina host.
- (Opcional) Docker encendido si deseas ejecutar las pruebas de integración que utilizan Testcontainers.

### Ejecución de Pruebas Unitarias
He escrito estas pruebas para validar la lógica de negocio pura (dominio, validaciones complejas de metadatos, enrutamiento) de manera aislada, logrando cumplir con una meta de cobertura estricta del 85% impuesta mediante JaCoCo.
```bash
# Ejecutar solo los test unitarios
mvn test
```

### Ejecución de Pruebas de Integración (Testcontainers & Wiremock)
He diseñado las pruebas de integración para levantar un contenedor efímero de PostgreSQL real usando Testcontainers y para simular los proveedores externos (Webhooks) utilizando WireMock, lo que asegura un aislamiento completo.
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

He incorporado a este proyecto una capa de observabilidad completa que permite monitorear su salud, analizar sus métricas y visualizar su trazabilidad en tiempo real.

### 1. Estado de Salud del Servicio (Spring Boot Actuator)
Para comprobar rápidamente si la aplicación principal y sus dependencias (como la base de datos PostgreSQL) están operativas, he expuesto el endpoint de salud de Actuator:
*   **URL:** `http://localhost:8080/actuator/health`

### 2. Métricas Custom y Prometheus
El sistema expone métricas tanto estándar de la JVM como métricas custom de negocio (que he implementado usando `Micrometer` a través de `MetricsService`), las cuales son recolectadas automáticamente.
*   **Endpoint de raspado (Scrape):** `http://localhost:8080/actuator/prometheus`
*   **Consola de Prometheus:** El servidor de recolección temporal que he configurado está accesible en `http://localhost:9090`.

### 3. Trazabilidad Asincrónica y Logs (Loki + Promtail)
Me he asegurado de que el rastro de una notificación no se pierda cuando cruza fronteras de hilos. Para lograrlo, he implementado la generación de un `traceId` único (`SLF4J MDC`) apenas la petición entra al Ingress API, el cual es propagado hacia el *Thread Pool* asincrónico mediante un `TaskDecorator`.
*   He configurado la aplicación para emitir todos sus logs en formato JSON directamente a la consola.
*   **Promtail** los recolecta e indexa automáticamente en **Grafana Loki**.
*   **Visualización Básica (LogQL):** Si deseas consultar logs de forma manual, puedes usar Grafana (ver sección siguiente) e introducir consultas como `{container_name="notification-hub-app"} |= "traceId"` para seguir el flujo de una notificación específica en todo el ecosistema que he construido.

### 4. Acceso Visual a Dashboards (Grafana)
Para visualizar el estado operativo, buscar logs de manera amigable o interactuar con el entorno en caso de que no haya dashboards pre-importados, he dejado la siguiente configuración:
1.  **URL de Acceso:** Ingresá a `http://localhost:3000` en tu navegador.
2.  **Credenciales:** Autenticate usando `admin` como usuario y `admin` como contraseña (valores por defecto).
3.  **Exploración de Logs:**
    *   Dirigite al menú lateral izquierdo y seleccioná el ícono de la brújula (**Explore**).
    *   En el selector superior, elegí la fuente de datos **Loki**.
    *   **Filtrado Sencillo (Log Type):** He configurado Promtail para etiquetar automáticamente los flujos. Si despliegas el menú de "Label filters", podrás elegir la etiqueta `log_type` y seleccionar `infra` (para ver logs de Spring/Base de datos) o `audit` (para aislar exclusivamente el rastro de las notificaciones de negocio).
    *   En el campo de "Log browser", también podés ingresar una query como `{container_name="notification-hub-app"} |= "tu-trace-id-aqui"` para rastrear la vida de una petición específica a través de todos los hilos, combinando tanto logs de infraestructura como de auditoría en la misma vista.
4.  **Exploración de Métricas:** De la misma manera, en **Explore**, puedes seleccionar la fuente de datos **Prometheus** e ingresar métricas como `system_cpu_usage` o aquellas métricas custom de notificaciones que he desarrollado para observar su comportamiento.

---

## 📚 Documentación de Endpoints (API)

Todas las peticiones a la API que he construido deben incluir el header de seguridad:
`X-API-KEY: <tu_api_key_generada>`

### 1. Ingress API - Enviar Notificación
Recibe y encola una notificación de forma asincrónica. He implementado control de concurrencia mediante mecanismos de idempotencia.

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
      "apikey": "sk_test_12345",
      "max_attempts": "3",
      "retry_delay": "300"
    }
  }'
```

#### 📋 Atributos Soportados en `metadata`
El Hub de Notificaciones soporta de forma dinámica diversos atributos opcionales dentro del mapa `metadata` que configuran o alteran el comportamiento del despacho:

| Atributo | Tipo | Descripción | Canales |
| :--- | :--- | :--- | :--- |
| `max_attempts` | Entero (`0` a `10`) | Configura de forma dinámica la cantidad máxima de intentos de despacho asíncronos para esta notificación específica, sobrescribiendo el límite global del sistema (`application.properties`). | `EMAIL`, `SERVICE` |
| `retry_delay` | Entero (`0` a `2700`) | Define el tiempo de espera en segundos entre reintentos sucesivos para este mensaje, sobrescribiendo la configuración por defecto del sistema. | `EMAIL`, `SERVICE` |
| `status` | String (`FAIL`) | **Simulador de Fallas**: Al inyectar esta clave con el valor `FAIL`, el sistema emula de manera determinista un fallo de red o caída del proveedor para probar el pipeline de reintentos sin afectar servidores reales. | `EMAIL`, `SERVICE` |
| `apikey` | String | Credencial o token de autorización para el servicio externo receptor del webhook. | `SERVICE` |
| `service` | String | Identificador del proveedor destinatario (e.g. `TELEGRAM` o `WHATSAPP`). Su validación estricta de nombres fue flexibilizada para admitir cualquier string de uso libre por parte del webhook. | `SERVICE` |

> [!IMPORTANT]
> Para el canal **`SERVICE`**, el mapa `metadata` es **OBLIGATORIO** y no puede estar vacío, pero el sistema no exige obligatoriamente ningún atributo interno específico. Podés enviar atributos personalizados o genéricos libremente según lo requiera tu webhook receptor.

**💡 Cómo probar la simulación de fallas y reintentos asíncronos:**
* **Para el canal `EMAIL`**: Al detectar `"status": "FAIL"` en la metadata, el adaptador de despacho abortará el envío real y lanzará una excepción controlada simétrica a un corte de conexión del servidor SMTP.
* **Para el canal `SERVICE`**: Si utilizás la URL local `http://localhost:8080/api/v1/webhook` como `recipient` de tu petición, el controlador de pruebas interceptará el payload y forzará un código de respuesta HTTP `500 Internal Server Error` al detectar este flag, disparando los reintentos automáticos programados.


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
Permite revisar en qué estado se encuentra el envío y ver el historial de intentos que el sistema ha registrado.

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
Genera credenciales de acceso para nuevos clientes. Válidas por 10 días, según las restricciones que he impuesto.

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

*(Importante: Es la única vez que el servicio muestra `rawApiKey`. He asegurado que el backend sólo guarde el hash BCrypt).*

---

## 🏗️ Toma de Decisiones de Cada Aspecto del Proyecto

He planificado y ejecutado minuciosamente cada aspecto técnico de este Hub de Notificaciones buscando resiliencia, aislamiento, y un alto nivel de seguridad en mi entrega.

### 1. Arquitectura Hexagonal (Ports & Adapters)
He optado por esta arquitectura para **aislar por completo el núcleo de negocio**. Las reglas estrictas (como que un destinatario sea un email válido si el canal es `EMAIL`) las he programado para que vivan puras en el `Domain`, sin importar de dónde venga la petición. Si el día de mañana se desea cambiar la base de datos o reemplazar Spring Boot por otro framework, el modelo de dominio que he construido no sufrirá ningún cambio.

### 2. Manejo de Concurrencia mediante Base de Datos (DB-First)
Uno de los grandes desafíos que enfrenté al diseñar este sistema asíncrono fue contemplar la recepción de la misma petición dos veces al mismo tiempo (ej: fallos de red en móviles). En vez de recurrir al anti-patrón de hacer un `SELECT` y luego un `INSERT` (el cual es vulnerable a condiciones de carrera), he decidido **insertar directamente el ID de idempotencia**. Le he delegado la responsabilidad de frenar las colisiones al motor relacional de PostgreSQL (`UNIQUE Constraint`), garantizando que sea matemáticamente imposible duplicar envíos.

### 3. Asincronismo y Scheduling No-Bloqueante
En lugar de encolar notificaciones y usar métodos peligrosos como `Thread.sleep` (lo cual satura y tumba los servidores al quedarse sin hilos disponibles), he decidido aplicar el patrón de **Scheduling Asíncrono**. Cuando un proveedor falla, el hilo actual muere de inmediato, y mi lógica registra en la base de datos el fallo, calculando cuándo será el próximo intento. El despachador que he diseñado sólo procesará de nuevo la notificación cuando esa fecha madure, asegurando que la API principal siga operando al 100%.

### 4. Seguridad de "Memoria Inteligente" con BCrypt
Guardar API Keys en texto plano es inaceptable, por lo que decidí hashearlos con `BCrypt`. Sin embargo, esto introduce el problema del 'Salt' aleatorio, lo que hace imposible buscarlos directamente en la DB mediante un simple `WHERE`. Para evitar traer toda la base de datos a memoria por cada request, he implementado un filtro intermedio. El sistema que desarrollé primero filtra a nivel SQL **sólo las credenciales que se encuentran activas y vigentes**, logrando que la posterior verificación computacional contra el hash en memoria (`PasswordEncoder.matches()`) sea eficiente y 100% segura.

### 5. Validación Dividida (Bicapa)
Para no ensuciar el Dominio con dependencias del framework, he implementado dos capas de defensa:
*   **Defensa Sintáctica:** He usado Java Records inmutables junto con anotaciones estándar de Jakarta (`@NotBlank`, `@Pattern`) en la capa `REST` para rechazar estructuras inválidas o vacías al milisegundo, actuando como escudo principal.
*   **Defensa Semántica:** Las condiciones de negocio cruzadas (ej: "si el canal es SERVICE debe haber un apikey en metadata") las he colocado en los constructores de las Entidades, levantando excepciones personalizadas de dominio que se traducen automáticamente al cliente en formato JSON estándar (RFC 7807) a través de un `@RestControllerAdvice` que he configurado.

### 6. Despacho por Prioridades Dinámicas
He implementado una `PriorityBlockingQueue` interna. Un mensaje de prioridad `HIGH` siempre se colará adelante en el pool de hilos respecto a un mensaje de prioridad `LOW` que haya llegado antes, garantizando la fluidez y precedencia de las alertas vitales.


### 8. Trazabilidad Asincrónica Total
He configurado SLF4J con `MDC` para generar un único `traceId` apenas el Request toca el Ingress API. Además, he desarrollado un *Decorator* (`TaskDecorator`) que copia este contexto cuando la tarea se inyecta en el *Thread Pool* en background, permitiéndome rastrear el ciclo de vida completo del mensaje sin perder el rastro al cruzar hilos, optimizando su posterior integración en herramientas modernas de observabilidad como **Grafana Loki**.

---

## 🏛️ Migración a Jakarta EE (Ej: WildFly) — Decisiones de Diseño

Si este servicio debiera migrarse y desplegarse en un Servidor de Aplicaciones **Jakarta EE** completo como **WildFly**, el diseño de la infraestructura cambiaría sustancialmente para aprovechar las capacidades nativas de la plataforma y respetar sus restricciones. Debido a que implementamos una **Arquitectura Hexagonal (Ports & Adapters)**, el núcleo del `Domain` y la capa `Application` permanecerían intactos, y solo deberíamos reescribir los adaptadores de la capa `Infrastructure`.

A continuación, se detallan las decisiones de diseño y los cambios tecnológicos principales:

### 1. Inyección de Dependencias y Ciclo de Vida (IoC)
*   **Qué cambia:** Reemplazaríamos el contenedor de Spring (`@Component`, `@Service`, `@Autowired`, `@Configuration`) por **CDI (Contexts and Dependency Injection)** nativo de Jakarta EE.
*   **Cómo y por qué:** Utilizaríamos anotaciones del estándar **Jakarta CDI** como `@Inject` (para inyección), `@ApplicationScoped` (para beans de aplicación como casos de uso), `@RequestScoped` (para beans de ciclo web) y `@Produces` (para factorías de configuración). WildFly, a través de su motor Weld, gestionará estos beans de forma nativa reduciendo el tiempo de arranque de la aplicación.

### 2. Capa REST (Web API)
*   **Qué cambia:** Reemplazaríamos Spring MVC (`@RestController`, `@PostMapping`, `@RequestBody`) por **Jakarta RESTful Web Services (JAX-RS)**.
*   **Cómo y por qué:** Utilizaríamos el estándar JAX-RS anotando las clases controladoras con `@Path("/api/v1/notifications")`, `@POST`, `@GET`, `@Produces(MediaType.APPLICATION_JSON)` y `@Consumes(MediaType.APPLICATION_JSON)`. WildFly ya incluye un motor de JAX-RS integrado de alto rendimiento (RESTEasy), eliminando la necesidad de empaquetar un Tomcat embebido y reduciendo el tamaño del artefacto `.war` final.

### 3. Persistencia y Transaccionalidad (JPA & JTA)
*   **Qué cambia:** Reemplazaríamos Spring Data JPA y el manejo transaccional de Spring por **Jakarta Persistence (JPA)** y **Jakarta Transactions (JTA)** nativos.
*   **Cómo y por qué:** 
    *   En lugar de extender `JpaRepository`, inyectaríamos el `EntityManager` provisto por el contenedor usando `@PersistenceContext` en nuestros adaptadores de persistencia de infraestructura.
    *   Utilizaríamos transacciones administradas por el contenedor (CMT) con la anotación `@Transactional` (de `jakarta.transaction.Transactional`) o mediante Stateless EJBs (`@Stateless`), delegando la coordinación de rollback y commits atómicos a WildFly a través de su gestor de transacciones JTA nativo (Narayana).

### 4. Aislamiento Asincrónico y Procesamiento por Prioridades
*   **Qué cambia:** Reemplazaríamos la `PriorityBlockingQueue` de Java pura administrada manualmente y el `@Async` de Spring por **Jakarta Concurrency Utilities** o **Jakarta Messaging (JMS)**.
*   **Cómo y por qué:** 
    *   *La restricción clave:* En los servidores Jakarta EE, **está estrictamente prohibido crear hilos manualmente (`new Thread()`) o instanciar pools de hilos propios**, ya que el contenedor necesita administrar los hilos para inyectar contextos de transacciones, seguridad y monitorización.
    *   *La solución elegante:* Migraríamos la cola asíncrona hacia **Jakarta Messaging (JMS)** usando una cola de mensajería real gestionada por el Application Server (por ejemplo, el broker ActiveMQ Artemis integrado en WildFly). Los despachadores asíncronos pasarían a ser **MDBs (Message-Driven Beans)** anotados con `@MessageDriven` que consumirían los mensajes de la cola de forma segura y concurrente. Esto permite que el pool de hilos y la resiliencia física de la cola sean administrados externamente desde la consola de WildFly, aislando aún más la lógica de negocio.

### 5. Seguridad y Autenticación
*   **Qué cambia:** Reemplazaríamos el filtro interceptor de Spring Security por un mecanismo basado en **Jakarta Security**.
*   **Cómo y por qué:** Implementaríamos un `HttpAuthenticationMechanism` personalizado para interceptar el header `X-API-KEY` de forma estándar en el pipeline HTTP de Jakarta EE, junto con un `IdentityStore` que interactúe con nuestro adaptador de base de datos para buscar y verificar los hashes BCrypt de las API Keys. Esto nos permitiría utilizar la anotación declarativa de seguridad estándar `@RolesAllowed` en los endpoints.

### 6. Empaquetado y Distribución
*   **Qué cambia:** Cambiaríamos el empaquetado de la aplicación de un jar autoejecutable ("Fat JAR") de Spring Boot a un archivo web estándar **Thin WAR**.
*   **Cómo y por qué:** Debido a que WildFly ya provee en runtime todas las librerías del estándar Jakarta EE (CDI, JAX-RS, JPA, JTA, JMS, etc.), nuestro archivo de despliegue `.war` no necesita contener ninguna de estas dependencias pesadas dentro de `WEB-INF/lib`. Esto reduce el tamaño del artefacto de construcción de **~60MB a menos de 5MB**, acelerando el pipeline de CI/CD y optimizando el almacenamiento en el servidor de aplicaciones.
