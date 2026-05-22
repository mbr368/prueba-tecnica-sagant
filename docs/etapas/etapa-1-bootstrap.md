# Etapa 1: Esqueleto del Proyecto y Entorno Base (Bootstrap)

Esta etapa sienta las bases absolutas de la arquitectura del software y del entorno local. El objetivo es que al finalizar, el proyecto compile de forma nativa con Maven y en Docker, cuente con la estructura de paquetes de la arquitectura hexagonal y registre logs en formato JSON estructurado.

---

## 🎯 Alineación con el PRD
* **Build System:** Inicialización de Apache Maven (`pom.xml`) utilizando **Java 21** y **Spring Boot 3.x** (Sección 1.1).
* **NFR-03 (Flujo A):** Configuración base de Logs de Infraestructura estructurados en JSON utilizando Logback y SLF4J MDC.
* **NFR-13 (Docker):** Creación del `Dockerfile` multi-stage y un `docker-compose.yml` inicial (solo base de datos PostgreSQL y servicio de la app Spring Boot).

---

## 🌿 Preparación de la Rama (Git)

Antes de codear una sola línea, debés asegurarte de estar en la rama de integración `develop` actualizada, crear la rama específica de la feature y pararte en ella:

```bash
# Asegurarse de estar en develop actualizado
git checkout develop
git pull origin develop

# Crear y pararse en la rama de la etapa
git checkout -b feature/01-bootstrap
```

---

## 📋 Plan de Trabajo y Commits Atómicos (Work Units)

Debés realizar commits al finalizar cada unidad de trabajo funcional completa (incluyendo su lógica, configuraciones y tests). Evitá acumular cambios masivos.

### Unidad de Trabajo 1: El Corazón del Build (Maven & Pom)
* **¿Qué hacer?** Crear el archivo `pom.xml` en la raíz del proyecto. Debe incluir:
  * Parent de Spring Boot 3.x.
  * Versión de Java 21 configurada.
  * Dependencias base obligatorias: `spring-boot-starter-web`, `spring-boot-starter-security`, `spring-boot-starter-data-jpa`, `spring-boot-starter-validation`, `postgresql` driver y `spring-boot-starter-test`.
* **Estructura Hexagonal:** Crear la estructura física de directorios/paquetes en `src/main/java`:
  * `domain/` (Capa de negocio pura, sin dependencias de Spring).
  * `application/` (Casos de uso y puertos in/out).
  * `infrastructure/` (Adaptadores web, base de datos, colas y configuraciones de Spring).
* **Mensaje de Commit Recomendado:**
  ```bash
  git add pom.xml src/
  git commit -m "chore(bootstrap): setup multi-module maven skeleton and hexagonal packages"
  ```

### Unidad de Trabajo 2: Entorno Virtualizado (Dockerfile & Compose Base)
* **¿Qué hacer?** Crear la receta de Dockerfile multi-stage y el orquestador compose para levantar los servicios locales de base de datos y la aplicación.
  * `Dockerfile`: Etapa 1 (Build) basada en `maven:3.9-eclipse-temurin-21-alpine` compilando el jar. Etapa 2 (Runtime) basada en `eclipse-temurin:21-jre-alpine` copiando el jar compilado y ejecutando bajo usuario no-root.
  * `docker-compose.yml` inicial: Levantar servicio `postgres:16-alpine` mapeando puerto `5432` y volumen persistente, y el servicio `app` (apuntando al Dockerfile local).
* **Mensaje de Commit Recomendado:**
  ```bash
  git add Dockerfile docker-compose.yml
  git commit -m "chore(bootstrap): add dockerfile and basic docker compose for local db and app"
  ```

### Unidad de Trabajo 3: Logs Estructurados en JSON
* **¿Qué hacer?** Crear el archivo `logback-spring.xml` en `src/main/resources`. Configurar un appender de consola (`ConsoleAppender`) que formatee todas las salidas a JSON estructurado nativo (utilizando la dependencia `logstash-logback-encoder` o el soporte JSON de Spring Boot 3.4+). Debe incluir traceId de MDC en el layout.
* **Mensaje de Commit Recomendado:**
  ```bash
  git add src/main/resources/logback-spring.xml
  git commit -m "config(logging): setup structured json logging using logstash logback encoder"
  ```

### Unidad de Trabajo 4: Test de Humo y Verificación de Arranque
* **¿Qué hacer?** Crear un test de integración básico (`ApplicationStartupIT.java`) en `src/test/java` que utilice `@SpringBootTest` para validar que el contexto completo de Spring levanta de forma limpia sin colapsar.
* **Mensaje de Commit Recomendado:**
  ```bash
  git add src/test/
  git commit -m "test(bootstrap): add basic smoke integration test verifying application startup"
  ```

---

## 🔍 Criterios de Aceptación y Verificación

Antes de dar la etapa por terminada, ejecutá de forma local en tu máquina:

1. **Compilación y Tests Locales:**
   ```bash
   mvn clean test
   ```
   *(Debe compilar al 100% y pasar el test de humo de levantamiento de contexto).*

2. **Levantamiento en Docker:**
   ```bash
   docker compose up -d --build
   ```
   *(Verificá con `docker compose ps` que tanto la base de datos como la app estén en estado 'Up' y los logs se muestren en formato JSON).*

---

## 🔀 Integración a `develop`

Una vez verificados los pasos anteriores y sin ningún test fallando, procedé a unificar los cambios en la rama de desarrollo común:

```bash
# 1. Asegurar que local está limpio y comiteado
git status

# 2. Cambiar a develop y sincronizar con el remoto
git checkout develop
git pull origin develop

# 3. Mezclar la rama de la etapa manteniendo la historia (no fast-forward)
git merge --no-ff feature/01-bootstrap -m "merge: integrate feature/01-bootstrap into develop"

# 4. Empujar los cambios a GitHub
git push origin develop
```
