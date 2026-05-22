# Etapa 4: Despacho Asíncrono, Cola de Prioridades y Reintentos no Bloqueantes (Async Dispatcher & Scheduling)

Esta etapa implementa el cerebro distribuidor del Hub. Al finalizar, el procesamiento HTTP de la API estará totalmente desacoplado de la entrega. La app procesará mensajes en background utilizando un pool de hilos asíncronos gestionado por una cola de prioridades inteligente. Ante fallos de red o caídas de terceros, el sistema reprogramará el siguiente reintento en una fecha futura de forma no bloqueante sin saturar los recursos de hardware.

---

## 🎯 Alineación con el PRD
* **NFR-02 (Task Scheduling):** Propiedades de reintento dinámicas en metadata y prohibición absoluta de `Thread.sleep` o bloqueos en hilos de background, utilizando en su lugar el programador de tareas asíncrono **`TaskScheduler`**.
* **NFR-04 (Hexagonal & DIP):** Desacoplamiento asíncrono mediante el puerto de salida `NotificationQueuePort` implementado con eventos en memoria (DIP) y listos para migrar a RabbitMQ o Kafka sin alterar el Dominio.
* **NFR-04 (Priority Queue):** Motor asíncrono configurado con una **`PriorityBlockingQueue`** mapeando pesos internos (`HIGH` = 3, `MEDIUM` = 2, `LOW` = 1) y límites estrictos del pool (10 core, 50 max, 10,000 cap y contrapresión de descarte mediante `CallerRunsPolicy`).
* **NFR-04 y NFR-05 (MDC Context):** Implementación de un `TaskDecorator` personalizado para propagar el MDC de SLF4J (`traceId` e `idempotencyKey`) desde el hilo web hacia el worker asíncrono.

---

## 🌿 Preparación de la Rama (Git)

```bash
# Asegurarse de estar en develop actualizado
git checkout develop
git pull origin develop

# Crear y pararse en la rama de la etapa
git checkout -b feature/04-async-dispatcher-scheduling
```

---

## 📋 Plan de Trabajo y Commits Atómicos (Work Units)

### Unidad de Trabajo 1: Puerto de Salida Hexagonal y Eventos Asíncronos
* **¿Qué hacer?**
  * Crear el puerto de salida `NotificationQueuePort` en la capa de `application`.
  * Desarrollar la lógica de negocio del Caso de Uso para que al recibir una notificación exitosa, la guarde en estado `RECEIVED` en la base de datos e invoque el puerto de salida enviando el evento.
  * Implementar el adaptador inicial en la capa de `infrastructure` utilizando el sistema de eventos en memoria de Spring (`ApplicationEventPublisher`).
  * Crear el listener de eventos de Spring configurado con `@Async` para interceptar la notificación entrante.
* **Mensaje de Commit Recomendado:**
  ```bash
  git add src/
  git commit -m "feat(dispatch): implement comparable priority tasks and custom async thread pool executor"
  ```

### Unidad de Trabajo 2: Configuración del Pool de Hilos con Cola de Prioridades y MDC
* **¿Qué hacer?**
  * Configurar el bean ejecutor de tareas asíncronas (`ThreadPoolTaskExecutor`).
  * En lugar del buffer de cola FIFO por defecto, instanciar manualmente una **`PriorityBlockingQueue`** de Java con capacidad para 10,000 elementos.
  * Envolver los eventos en un objeto ejecutable comparable (`PriorityTask`) que implemente la interfaz `Comparable`. El criterio de comparación ordenará las tareas de forma descendente basándose en el peso de prioridad: `HIGH` = 3, `MEDIUM` = 2, `LOW` = 1.
  * Implementar un `TaskDecorator` que copie el mapa de contexto MDC del hilo emisor y lo pegue en el hilo receptor antes del inicio de la tarea asíncrona, garantizando que el `traceId` se mantenga constante en la consola.
* **Mensaje de Commit Recomendado:**
  ```bash
  git add src/
  git commit -m "feat(dispatch): add mdc tracing propagation to worker threads using task decorator"
  ```

### Unidad de Trabajo 3: Mecanismo de Reintentos No Bloqueante (TaskScheduler)
* **¿Qué hacer?**
  * Crear la tabla `DISPATCHES` para registrar cada intento individual de envío de la notificación (relación 1:N con `NOTIFICATIONS`).
  * Diseñar la lógica de despacho y reintentos: Si la llamada al canal falla:
    * Registrar el intento fallido en `DISPATCHES` en estado `FAIL` persistiendo el mensaje de error o stacktrace.
    * Calcular el siguiente reintento sumando el delay (segundos) a la fecha y hora actual.
    * **Prohibición de Bloqueos:** Queda terminantemente prohibido usar `Thread.sleep`. En su lugar, inyectar el programador **`TaskScheduler`** de Spring y planificar la tarea de despacho para que corra de forma asíncrona en esa fecha y hora futura.
    * Actualizar el estado de la notificación a `PROCESSING` y registrar el número actual de intentos en `current_attempts` en la base de datos.
* **Mensaje de Commit Recomendado:**
  ```bash
  git add src/
  git commit -m "feat(retry): implement non-blocking rescheduling using task scheduler and dispatch history"
  ```

### Unidad de Trabajo 4: Pruebas y Validación de la Cola de Prioridades y Scheduler
* **¿Qué hacer?**
  * Escribir tests de integración y unitarios verificando la lógica de encolado.
  * Inundar la cola asíncrona desactivando temporalmente los workers de envío y validar que al reactivarlos, el pool procese los mensajes estrictamente ordenados de mayor a menor prioridad (`HIGH` -> `MEDIUM` -> `LOW`).
  * Validar que los reintentos se programan de forma asíncrona en la fecha correcta, y que el hilo worker se libera instantáneamente tras programar la tarea en el `TaskScheduler`.
* **Mensaje de Commit Recomendado:**
  ```bash
  git add src/
  git commit -m "test(dispatch): verify priority queue ordering and non-blocking retry behaviors"
  ```

---

## 🔍 Criterios de Aceptación y Verificación

1. **Compilación y Tests:**
   ```bash
   mvn clean test
   ```
   *(Los tests de concurrencia y ordenamiento de prioridad deben pasar de forma determinista).*

2. **Verificación de Logs y MDC:**
   Observa la consola de logs durante la ejecución de las pruebas. Valida que el `traceId` inyectado en el hilo HTTP se visualice exactamente igual dentro de las líneas de logs impresas por el hilo asíncrono worker en background.

---

## 🔀 Integración a `develop`

```bash
git checkout develop
git pull origin develop
git merge --no-ff feature/04-async-dispatcher-scheduling -m "merge: integrate feature/04-async-dispatcher-scheduling into develop"
git push origin develop
```
