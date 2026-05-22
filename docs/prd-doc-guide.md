# Guía de Documentación: PRD para Mejoras en el README

## 1. Objetivo General
Este documento funciona como una Especificación de Requisitos (PRD) enfocada exclusivamente en estandarizar y definir las próximas actualizaciones de la documentación del proyecto (`README.md`). El requerimiento central es incorporar una sección completa, técnica y didáctica sobre la capa de **Observabilidad** del Hub de Notificaciones.

## 2. Flujo de Trabajo y Convención de Ramas
Para preservar la limpieza del historial del repositorio, **todo cambio exclusivo a la documentación** debe realizarse en ramas aisladas. 

*   **Convención:** Las ramas deben comenzar con el prefijo `docs/` seguido de una breve descripción del cambio.
*   **Ejemplo:** Para aplicar los cambios estipulados en este documento, se deberá crear la rama:
    ```bash
    git checkout -b docs/readme-observability
    ```
*   **Commit Message:** De igual forma, los commits deben seguir la convención `docs: <mensaje>`.
*   **Evaluación Integral:** Cada tarea o solicitud de modificación en la documentación exige una evaluación completa del código y la documentación existente. Cualquier cambio, impacto o ajuste necesario detectado en esta evaluación debe quedar obligatoriamente plasmado como un nuevo requerimiento dentro de este documento (`docs/prd-doc-guide.md`) antes de su ejecución.

## 3. Especificaciones para la Sección "Observabilidad"
El archivo `README.md` debe expandirse para incluir toda la información relacionada con el monitoreo, la salud y la trazabilidad del sistema. Deben incluirse explícitamente los siguientes apartados:

### 3.1. Estado de Salud del Servicio (Spring Boot Actuator)
El documento debe indicar a los evaluadores técnicos cómo comprobar rápidamente si la aplicación principal y sus dependencias (como la base de datos PostgreSQL) están operativas.
*   **Instrucción:** Indicar que se puede acceder al endpoint de salud.
*   **URL:** `http://localhost:8080/actuator/health`

### 3.2. Métricas Custom y Prometheus
Debe documentarse la existencia de las métricas expuestas mediante Micrometer (`MetricsService`) y la configuración de recolección temporal.
*   **Endpoint de raspado (Scrape):** `http://localhost:8080/actuator/prometheus`
*   **Consola de Prometheus:** Indicar que el servidor de Prometheus se encuentra levantado y accesible a través de `http://localhost:9090`.

### 3.3. Trazabilidad Asincrónica y Logs (Loki + Promtail)
Este es un aspecto arquitectónico clave que debe quedar bien documentado. 
*   **Explicación:** Se debe detallar cómo el `traceId` único generado al inicio de la petición (`SLF4J MDC`) viaja intacto desde el Thread de Tomcat hacia el Thread Pool asincrónico (vía `TaskDecorator`).
*   **Mecanismo:** Aclarar que la aplicación emite los logs en formato JSON directamente a la consola, donde son recolectados por **Promtail** e indexados en **Grafana Loki**.
*   **Etiquetado Semántico (Log Type):** Como Promtail fue configurado para separar proactivamente los flujos, el README debe enseñar al evaluador cómo usar la etiqueta `log_type` (`infra` o `audit`) directamente en Grafana para aislar visualmente el comportamiento de la base del sistema frente al procesamiento de negocio puro, sin requerir expresiones regulares.
*   **Configuración y Visualización Básica:** Si el contenedor de Grafana no viene con dashboards preconfigurados o si se necesita hacer consultas manuales, se debe explicar en detalle cómo usar el menú *Explore* de Grafana, seleccionar la fuente de datos Loki, y proporcionar ejemplos concretos de queries LogQL (por ejemplo, `{container_name="notification-hub-app"} |= "un-trace-id"` o filtrado por nivel de log).

### 3.4. Acceso Visual a Dashboards (Grafana)
El evaluador no debería tener que buscar en los archivos de Docker cómo acceder a los paneles visuales.
*   **URL de Acceso:** `http://localhost:3000`
*   **Instrucciones de Exploración:** Explicar paso a paso cómo el evaluador puede acceder a Grafana (credenciales si aplican, típicamente `admin/admin`), navegar al panel de *Explore*, seleccionar la fuente de datos (Loki) y visualizar en tiempo real los logs correlacionados mediante el `traceId`. Esto es crucial para probar la observabilidad si no hay paneles listos para usar.

### 3.5. Pruebas de Envío de Correos (Mailhog)
A partir del Fix 18, la infraestructura local cuenta con un servidor SMTP de pruebas (Mailhog).
*   **Explicación:** Se debe indicar al evaluador que al levantar el entorno con `docker-compose`, automáticamente se levanta el servicio Mailhog, permitiendo probar el canal `EMAIL` sin enviar SPAM a cuentas reales.
*   **Acceso a la Interfaz:** Indicar la URL de acceso a la interfaz web de Mailhog (`http://localhost:8025`), desde donde el evaluador podrá verificar visualmente la recepción y el contenido de los correos despachados por la aplicación.

## 4. Criterios de Aceptación
1. El `README.md` cuenta con un bloque robusto titulado "Observabilidad y Monitoreo" (o similar) y documenta el acceso a Mailhog.
2. Se listan claramente las rutas de acceso a:
   - Actuator Health
   - Consola de Prometheus
   - Dashboard de Grafana
   - Interfaz web de Mailhog
3. La implementación de estos cambios se realizó obligatoriamente en una rama con prefijo `docs/`.

---

## 5. Reestructuración de la Guía de Fixes (`prd-fix-guide.md`)
Además de las actualizaciones al README, este PRD estipula una reestructuración obligatoria del archivo `docs/prd-fix-guide.md` para mejorar su legibilidad como documento histórico.

### 5.1. Reordenamiento Estructural
Actualmente, la guía de fixes puede tener una estructura mixta. Debe ser reorganizada estrictamente en dos grandes bloques:

**Bloque 1: Resumen e Histórico (Al principio del documento)**
Toda la información de alto nivel debe moverse a la parte superior del archivo. Esto incluye:
1. **Estado actual de ramas** (Branching model y convenciones).
2. **Tabla de resumen completa** (El listado consolidado de todos los hallazgos y su estado de fix).
3. **Verificado como correcto** (El listado de requerimientos del PRD original que no requirieron fix porque estaban bien implementados).

El objetivo de este bloque es que cualquier desarrollador o auditor pueda abrir el archivo y entender el estado global del proyecto en los primeros segundos de lectura, usándolo como un log histórico de auditoría.

**Bloque 2: Detalle de Fixes (Al final del documento)**
A continuación del Bloque 1, se deben ubicar secuencialmente todas las descripciones profundas de cada fix (desde el Fix 01 hasta el Fix 17 actual). 
*   **Contenido:** Cada fix debe mantener su "Evidencia del gap", "Archivos a modificar", y "Pasos Detallados" con los comandos de Git.

### 5.2. Criterios de Aceptación de la Reestructuración
1. El archivo `prd-fix-guide.md` comienza directamente con la "Tabla de resumen completa" y demás resúmenes históricos.
2. Los detalles paso a paso de los Fixes están ubicados exclusivamente en la mitad inferior del documento.
3. El orden cronológico de los Fixes (01 al 17) se mantiene intacto.
