# Especificación: Simulación de Despacho para Canal SERVICE

## 1. Visión General
De acuerdo con el PRD original del Hub de Notificaciones, el canal `SERVICE` tiene como objetivo notificar a proveedores externos como WhatsApp o Telegram a través de Webhooks. Sin embargo, para probar exhaustivamente las capacidades de resiliencia y el circuito asincrónico de reintentos sin depender de infraestructura externa, se desarrolló una característica de simulación controlada dentro de la misma aplicación.

## 2. Comportamiento del Despachador (ServiceSenderAdapter)
Cuando la aplicación procesa asincrónicamente una notificación cuyo canal es `SERVICE`:

1.  **Uso de `RestTemplate`:** El adaptador `ServiceSenderAdapter` utiliza `RestTemplate` (un cliente HTTP síncrono proporcionado por Spring) para enviar el payload estructurado hacia la URL definida en el campo `recipient` de la notificación original.
2.  **Transparencia de Enrutamiento:** El despachador no tiene conocimiento de si la URL corresponde a un servicio real en Internet o al webhook interno simulado. Simplemente ejecuta la petición HTTP `POST` a la URL y evalúa el código de estado retornado.

## 3. El Endpoint Simulado (`/api/v1/webhook`)
Para ejecutar pruebas de integración y simular escenarios de caída de red o saturación del proveedor externo, se expone un Web Controller interno en la ruta `/api/v1/webhook`.

Si el campo `recipient` apunta a esta ruta (por ejemplo: `http://localhost:8080/api/v1/webhook`), el controlador interceptará la llamada.

### 3.1. Lógica de Respuesta del Webhook
El endpoint `/api/v1/webhook` analiza el payload entrante buscando específicamente el mapa `metadata`.

*   **Escenario de Éxito (Por defecto):** Si el atributo `metadata -> status` no existe o tiene un valor distinto de `FAIL`, el webhook devolverá un código de estado `200 OK`. El `ServiceSenderAdapter` lo interpretará como un despacho exitoso y la notificación avanzará al estado `SENT`.
*   **Escenario de Fallo Simulado:** Si el atributo `metadata -> status` tiene exactamente el valor `"FAIL"`, el webhook retornará intencionalmente un código de estado **`500 Internal Server Error`**.

## 4. Prueba del Circuito de Reintentos
La respuesta `500 Internal Server Error` del webhook provoca que el `RestTemplate` en el `ServiceSenderAdapter` levante una excepción. 

Como dicta el PRD original, esta excepción no genera una acción correctiva invasiva (no altera el flujo general), sino que simplemente se deja propagar. El framework de procesamiento asíncrono captura la excepción del intento de despacho (marcando el intento como fallido en la tabla `DISPATCHES`) y recalcula la fecha del próximo envío sumando el `retry_delay`.

De esta manera, testeamos todo el ciclo asincrónico, el motor de scheduling y el registro de intentos fallidos sin necesidad de un proveedor externo o interrupciones de red reales.
