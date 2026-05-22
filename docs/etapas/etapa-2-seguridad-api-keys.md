# Etapa 2: Seguridad, Roles e Inicialización Segura (Authentication & Bootstrap Key)

Esta etapa implementa la capa de seguridad criptográfica del Hub. Al finalizar, la API estará completamente protegida contra accesos no autorizados mediante un filtro de seguridad por API Keys dinámicas, optimizado con búsquedas en memoria para evitar penalizaciones en el motor de base de datos. Se incluirá la generación dinámica del administrador inicial (Bootstrap).

---

## 🎯 Alineación con el PRD
* **RF-03 (API Keys):** Endpoint `POST /api/v1/apikeys` restringido a administradores.
* **Sección 3 (Spring Security):** Filtro de seguridad, optimización criptográfica de BCrypt reduciendo lecturas de base de datos a llaves no expiradas, control de acceso basado en roles (RBAC) e inicialización automática de administrador (Bootstrap Key).
* **NFR-10 (Formato y Hashing):** Prefijo `nhub_` más 32 alfanuméricos seguros y almacenamiento protegido por hash BCrypt (costo 10) en la tabla `AUTHENTICATION`.

---

## 🌿 Preparación de la Rama (Git)

```bash
# Asegurarse de estar en develop actualizado
git checkout develop
git pull origin develop

# Crear y pararse en la rama de la etapa
git checkout -b feature/02-security-bootstrap
```

---

## 📋 Plan de Trabajo y Commits Atómicos (Work Units)

### Unidad de Trabajo 1: Modelo de API Key y Persistencia relacional
* **¿Qué hacer?** 
  * Crear la entidad de dominio `ApiKey` y su Record DTO `ApiKeyRequest` y `ApiKeyResponse` exactamente como lo detalla el `NFR-08` en el PRD.
  * Crear la tabla `AUTHENTICATION` utilizando DDL SQL (o migraciones). Debe incluir `id` (PK), `encrypted_key` (VARCHAR UNIQUE), `role` (ENUM/VARCHAR), `created_at` (TIMESTAMP), `expires_at` (TIMESTAMP).
  * Desarrollar el repositorio JPA para consultar llaves activas: `List<ApiKey> findByExpiresAtAfter(LocalDateTime now)`.
* **Mensaje de Commit Recomendado:**
  ```bash
  git add src/
  git commit -m "feat(security): define api key domain entity, repository and database migration"
  ```

### Unidad de Trabajo 2: Filtro de Autenticación de Spring Security (BCrypt Optimizado)
* **¿Qué hacer?**
  * Configurar Spring Security habilitando `@EnableWebSecurity` e inyectando un filtro personalizado (`ApiKeyAuthenticationFilter`) antes del filtro estándar de autenticación.
  * Implementar la optimización de BCrypt: El filtro debe consultar las llaves activas de la base usando el método del Repositorio anterior. Luego, iterar las llaves recuperadas y comparar la clave cruda recibida en el header HTTP con la clave guardada en base usando `PasswordEncoder.matches(rawKey, encryptedKey)` de Spring Security.
  * Si la validación es correcta, inyectar el token de seguridad en el contexto (`SecurityContextHolder`). De lo contrario, rechazar con `401 Unauthorized` usando el formato estandarizado RFC 7807 sin dar pistas sobre por qué falló la autenticación.
* **Mensaje de Commit Recomendado:**
  ```bash
  git add src/
  git commit -m "feat(security): implement secure dynamic bcrypt api-key authentication filter"
  ```

### Unidad de Trabajo 3: Inicializador Seguro del Administrador (Bootstrap)
* **¿Qué hacer?**
  * Crear un componente que implemente `ApplicationListener<ApplicationReadyEvent>` o `@EventListener`.
  * Al iniciar, consultar si existe al menos una API Key activa con rol `ADMIN`. Si no existe:
    * Generar una llave criptográfica segura usando `SecureRandom` con el formato `nhub_` + 32 alfanuméricos.
    * Hashear la llave con BCrypt (strength 10) y guardarla en la tabla `AUTHENTICATION` con validez de 1 día y rol `ADMIN`.
    * Imprimir la llave cruda (`nhub_...`) de forma muy llamativa en la terminal de logs para permitir al administrador la primera conexión.
* **Mensaje de Commit Recomendado:**
  ```bash
  git add src/
  git commit -m "feat(security): implement bootstrap admin key generator on application ready"
  ```

### Unidad de Trabajo 4: Endpoint de Creación de API Keys e Integración
* **¿Qué hacer?**
  * Crear el endpoint `POST /api/v1/apikeys`. Debe requerir obligatoriamente el rol `ADMIN`.
  * Recibir el Record `ApiKeyRequest` validando que el rol sea `ADMIN` o `NOTIFICATION`.
  * Generar y guardar la API Key hasheada (validez de 10 días) y retornar al cliente la llave cruda **una única vez** en el Record `ApiKeyResponse`.
  * Escribir tests de integración robustos simulando llamadas HTTP con llaves válidas, inválidas, expiradas, con roles incorrectos y validando la inicialización segura del arranque.
* **Mensaje de Commit Recomendado:**
  ```bash
  git add src/
  git commit -m "feat(security): add endpoint to generate custom api keys with integration tests"
  ```

---

## 🔍 Criterios de Aceptación y Verificación

1. **Compilación y Tests:**
   ```bash
   mvn clean test
   ```
   *(Todos los tests de seguridad y generación de llaves deben pasar).*

2. **Verificación de Logs:**
   Al levantar la app localmente con `mvn spring-boot:run` (o en Docker), debés ver la salida de consola mostrando la llave autogenerada con el prefijo `nhub_`.
3. **Verificación de Endpoint:**
   Usa una herramienta HTTP (curl, Postman) para intentar llamar al POST de llaves sin header (`401`), con una llave errónea (`401`) y con la llave ADMIN de los logs (`200 OK` retornando una nueva llave).

---

## 🔀 Integración a `develop`

```bash
git checkout develop
git pull origin develop
git merge --no-ff feature/02-security-bootstrap -m "merge: integrate feature/02-security-bootstrap into develop"
git push origin develop
```
