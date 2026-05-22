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

### 3.4. Acceso Visual a Dashboards (Grafana)
El evaluador no debería tener que buscar en los archivos de Docker cómo acceder a los paneles visuales.
*   **URL de Acceso:** `http://localhost:3000`
*   **Instrucciones:** Explicar cómo el evaluador puede acceder a Grafana, seleccionar la fuente de datos (Loki) y visualizar en tiempo real los logs correlacionados mediante el `traceId`.

## 4. Criterios de Aceptación
1. El `README.md` cuenta con un bloque robusto titulado "Observabilidad y Monitoreo" (o similar).
2. Se listan claramente las rutas de acceso a:
   - Actuator Health
   - Consola de Prometheus
   - Dashboard de Grafana
3. La implementación de estos cambios se realizó obligatoriamente en una rama con prefijo `docs/`.
