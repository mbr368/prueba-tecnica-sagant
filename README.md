# Hub de Notificaciones Distribuido (Prueba Técnica Java Senior)

Este repositorio contiene la implementación de un servicio REST que actúa como un hub centralizado para recibir, encolar asincrónicamente y despachar notificaciones a través de múltiples canales (LOG y SERVICE/Webhooks), asegurando la resiliencia mediante políticas de reintentos individuales.

## 🚀 Cómo levantar el proyecto

El proyecto está diseñado para ser levantado desde cero con un solo comando utilizando Docker.

```bash
# 1. Clonar el repositorio
git clone <URL_DEL_REPOSITORIO>
cd hub-notificaciones

# 2. Levantar los servicios (Aplicación + Base de Datos PostgreSQL)
docker-compose up --build -d

# 3. Revisar los logs para obtener la API Key de inicialización
docker-compose logs -f app
```

El servicio REST principal quedará expuesto en el puerto `8080`.

## 📋 Precondiciones

Para compilar y correr el sistema necesitas tener instalados:
- **Docker** y **Docker Compose**.
- (Opcional para desarrollo local sin Docker) **Java 21** y **Maven**.

## 🔑 Credenciales de Prueba

El sistema utiliza seguridad mediante **API Keys** dinámicas hasheadas con BCrypt.

**Bootstrap Inicial:** Al correr la aplicación por primera vez con una base de datos vacía, el sistema genera automáticamente una credencial de tipo `ADMIN` (válida por 1 día) y la imprime en la consola de logs.
* **Header requerido en las peticiones:** `X-API-KEY: <tu_api_key_generada>`

Podés utilizar esta llave inicial para llamar al endpoint `POST /api/v1/apikeys` y crear más llaves para futuros clientes con rol `NOTIFICATION`.

## 🏗️ Decisiones de Diseño

1. **Aislamiento de Lógica y Colas (DIP):** Se aplicó el Principio de Inversión de Dependencias para desacoplar el procesamiento asincrónico de las reglas de negocio. Actualmente la cola funciona en memoria, pero la abstracción permite migrar a RabbitMQ o Kafka en el futuro creando un simple adaptador, sin tocar un solo servicio de la capa de dominio.
2. **Modelo Relacional Inmutable y Desacoplado:** Cada solicitud entrante representa un único despacho a través de un canal específico (`LOG`, `EMAIL`, o `SERVICE`). El atributo `recipient` se valida condicionalmente según el canal seleccionado (ej. formato email o URL de webhook). Al persistir la notificación en la tabla `NOTIFICATIONS` (1:1 con la petición y clave de idempotencia), su ciclo de vida y reintentos se gestionan de forma totalmente aislada, simplificando el modelo y eliminando acoplamientos innecesarios.
3. **Resiliencia Basada en Metadata:** Las políticas de reintento son dinámicas y configurables. El sistema soporta defaults globales (ej. 3 reintentos), pero permite que el cliente, mediante el envío del mapa de `metadata` en el payload, sobrescriba la cantidad de retries y delay específicos priorizando la criticidad del mensaje.

## ⚖️ Trade-offs y Limitaciones

Por restricciones de tiempo, se tomaron las siguientes decisiones conscientes:
* **Motor de Mensajería Transitorio:** Se utilizó un despachador en memoria en lugar de un broker robusto (RabbitMQ/Kafka). Esto limita la persistencia del mensaje "en vuelo" en caso de una caída abrupta del nodo, recayendo en la base de datos relacional para recuperar el estado no procesado al reiniciar. Con más tiempo, se integraría un broker de colas externo real.
* **Monitoreo/Métricas Avanzadas:** Se priorizó el volcado de logs estructurados analíticos. Con más tiempo, integraría dependencias como Micrometer con Prometheus y Grafana para visualizar la saturación de las colas, tiempo de vida y la tasa de fallos de despacho en tiempo real.
* **Canal Email:** Se priorizaron a nivel de desarrollo los canales `LOG` y `SERVICE` (webhook HTTP), cubriendo el mínimo técnico de dos canales requeridos. El despachante SMTP quedó como un adaptador futuro.

## 🌐 Consideración sobre Jakarta EE

**Pregunta de diseño (del evaluador):** *Si este servicio debiera deployarse en un servidor de aplicaciones Jakarta EE (como WildFly), ¿qué cambiarías en el diseño y por qué?*

Al pasar a Jakarta EE, el diseño de la infraestructura cambiaría radicalmente: **delegaría por completo la gestión de recursos pesados (pooling de conexiones, concurrencia de hilos y transaccionalidad distribuida) al Application Server**, abandonando la gestión manual de hilos por framework de la aplicación standalone para no colapsar la JVM.

Los cambios arquitectónicos serían:
1. **Manejo de Asincronía y Colas:** Reemplazaría la ejecución asincrónica basada en memoria (`@Async` o `ExecutorService` de Java SE) por los estándares empresariales **JMS (Java Message Service)**. Despacharía la notificación interna a una cola JMS y utilizaría **MDBs (Message-Driven Beans)** para que el Application Server levante y destruya instancias asincrónicas de manera concurrente y transaccional, controlando nativamente los límites del thread pool.
2. **Inyección de Dependencias:** Sustituiría el framework contenedor de Spring por **CDI (Contexts and Dependency Injection)** (`@Inject`, `@ApplicationScoped`).
3. **Exposición REST:** Migraría Spring Web MVC hacia la especificación **JAX-RS**.
4. **Persistencia:** En lugar de inicializar conexiones localmente en `application.properties`, le solicitaría al servidor un `DataSource` (ej. Agroal/Hikari) pre-provisto vía **JNDI**. Utilizaría **JPA puro** manejado con **JTA (Jakarta Transactions)** para que el servidor garantice consistencia y rollbacks si el encolado JMS y la Base de Datos fallan a la vez.
