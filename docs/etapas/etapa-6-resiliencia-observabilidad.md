# Etapa 6: Resiliencia ante Caídas Catastróficas y Observabilidad Unificada (Crash Recovery, Prometheus & Loki)

Esta etapa consolida la resiliencia productiva y el monitoreo unificado del Hub. Al finalizar, el sistema será capaz de recuperarse automáticamente de caídas repentinas de la JVM volviendo a procesar los mensajes asíncronos huérfanos. Además, toda la infraestructura local quedará empaquetada en un entorno de orquestación de Docker Compose pre-configurado con bases de datos relacionales, métricas raspadas por Prometheus y logs capturados por Loki para ser visualizados en tableros interactivos de Grafana.

---

## 🎯 Alineación con el PRD
* **NFR-11 (Crash Recovery):** Escucha el evento de inicialización exitosa de Spring (`ApplicationReadyEvent`), detecta notificaciones huérfanas en estado `RECEIVED` o `PROCESSING` debido a caídas imprevistas de la JVM y las vuelve a encolar automáticamente asumiendo su prioridad original.
* **NFR-12 (Métricas & Logs):** Recolección nativa de métricas de Spring Boot Actuator, histogramas y contadores customizados (`notification.received.total`, `notification.dispatch.attempts`, etc.), y exportación de logs estructurados correlacionados en Grafana mediante Loki y Prometheus a través del `traceId` de MDC.
* **NFR-13 (Docker Compose):** Orquestación declarativa en un solo comando (`docker compose up -d`) que aprovisiona automáticamente bases de datos relacionales, configuraciones de raspado de Prometheus y la integración de Grafana con sus respectivos orígenes de datos y paneles de visualización.

---

## 🌿 Preparación de la Rama (Git)

```bash
# Asegurarse de estar en develop actualizado
git checkout develop
git pull origin develop

# Crear y pararse en la rama de la etapa
git checkout -b feature/06-resilience-observability
```

---

## 📋 Plan de Trabajo y Commits Atómicos (Work Units)

### Unidad de Trabajo 1: Recuperador Automático de Arranque (Crash Recovery)
* **¿Qué hacer?**
  * Crear el componente de resiliencia `ApplicationCrashRecovery` (capa de infraestructura). Debe escuchar el arranque exitoso mediante `@EventListener(ApplicationReadyEvent.class)`.
  * Buscar en la base de datos de manera asíncrona todas las notificaciones que hayan quedado colgadas en estado `RECEIVED` o `PROCESSING` antes del apagado imprevisto.
  * Re-encolar automáticamente cada notificación recuperada en el pool de despacho asíncrono (`PriorityBlockingQueue`), respetando el orden y peso de prioridad original del mensaje. Esto garantiza la semántica de entrega "al menos una vez" (at-least-once delivery) ante fallas físicas.
* **Mensaje de Commit Recomendado:**
  ```bash
  git add src/
  git commit -m "feat(resilience): implement crash recovery scheduler to re-enqueue orphaned processing items on startup"
  ```

### Unidad de Trabajo 2: Métricas Nativas y Customizadas de Prometheus (Actuator)
* **¿Qué hacer?**
  * Exponer los endpoints seguros de `/actuator/health` y `/actuator/prometheus` en el archivo `application.properties`.
  * Inyectar el `MeterRegistry` de Micrometer en los Casos de Uso.
  * Desarrollar e integrar las métricas custom de negocio especificadas en el PRD:
    * `notification.received.total` (contador con etiquetas `channel` y `priority`).
    * `notification.dispatch.attempts` (contador con etiquetas `channel`, `priority` y `status`).
    * `notification.dispatch.duration` (histograma/timer que mida el tiempo tomado para realizar la llamada física de envío).
    * `notification.active.retries` (medidor instantáneo / Gauge de elementos encolados en espera activa).
* **Mensaje de Commit Recomendado:**
  ```bash
  git add application.properties src/
  git commit -m "config(observability): add actuator, micrometer metrics and prometheus scraping registry"
  ```

### Unidad de Trabajo 3: Infraestructura Local Unificada (Docker Compose & Grafana Provisioning)
* **¿Qué hacer?**
  * Finalizar el archivo `Dockerfile` multi-stage optimizando las capas de caché de Maven.
  * Crear el archivo `docker-compose.yml` en la raíz orquestando: `postgres` (con healthcheck), `app` (con build local y dependencia estricta `postgres` en estado `service_healthy`), `loki`, `promtail` (leyendo logs del socket de Docker), `prometheus` (con su archivo `prometheus.yml` raspando a `app` en intervalos de 5 segundos), y `grafana`.
  * Crear la subcarpeta `docker/grafana/provisioning/` con la autoconfiguración de orígenes de datos (Prometheus y Loki pre-cargados) y un Dashboard de Spring Boot listo para visualizar las métricas y logs en vivo de forma integrada.
* **Mensaje de Commit Recomendado:**
  ```bash
  git add Dockerfile docker-compose.yml docker/
  git commit -m "deploy(docker): compose infrastructure, setup loki, promtail, prometheus configs and dashboards"
  ```

### Unidad de Trabajo 4: Pruebas de Resiliencia ante Caídas del Servidor
* **¿Qué hacer?**
  * Escribir un test de integración robusto.
  * Insertar varios mensajes en la base de datos simulando el estado `RECEIVED` en PostgreSQL de forma directa sin pasar por el pool asíncrono (simulando que el servidor se cayó antes de procesarlos).
  * Disparar el evento de arranque exitoso (`ApplicationReadyEvent`) y validar con esperas asíncronas asertivas que el componente los recupera, los procesa y realiza la entrega de manera transparente.
* **Mensaje de Commit Recomendado:**
  ```bash
  git add src/
  git commit -m "test(resilience): write integration tests verifying system recovery after simulated JVM restart"
  ```

---

## 🔍 Criterios de Aceptación y Verificación

1. **Compilación y Tests:**
   ```bash
   mvn clean test
   ```
   *(Todos los tests deben pasar exitosamente).*

2. **Verificación de "Un Solo Click" (Aislado):**
   Detén y recreá únicamente los contenedores de este proyecto (sin tocar ni afectar ningún otro contenedor local que tengas corriendo de otros proyectos):
   ```bash
   docker compose down && docker compose up -d --build
   ```
   *(Verificá que los servicios específicos del Hub se levanten de forma automatizada y aislada).*
3. **Verificación de Grafana:**
   Abre tu navegador en `http://localhost:3000` (Grafana), ingresa con las credenciales por defecto (`admin`/`admin`), y comprueba que los DataSources de Loki y Prometheus estén pre-cargados y el Dashboard esté mostrando las métricas y los logs correlacionados en vivo del contenedor de la aplicación.

---

## 🔀 Integración a `develop`

```bash
git checkout develop
git pull origin develop
git merge --no-ff feature/06-resilience-observability -m "merge: integrate feature/06-resilience-observability into develop"
git push origin develop
```
