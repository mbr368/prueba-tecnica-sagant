# Reporte de Desviación del PRD: Canal SERVICE y Uso de RestTemplate

## 1. Visión General del Hallazgo
Se ha detectado una desviación respecto a lo estipulado en el PRD original en la implementación de la característica de envío de notificaciones de tipo `SERVICE`.

Actualmente, la característica está haciendo las peticiones utilizando `RestTemplate` dentro de la clase `ServiceSenderAdapter` para contactar a proveedores externos. 

## 2. Lo definido en el PRD (Comportamiento Esperado)
Como quedó absolutamente claro en el PRD original:
*   **El adaptador NO debe hacer ninguna acción externa real.** 
*   No debe usarse `RestTemplate` para ejecutar llamadas hacia endpoints en Internet.

## 3. Flujo Correcto de Simulación (Webhook Local)
La especificación exige que cuando se recibe una notificación de tipo `SERVICE`, **se debe enviar directamente al endpoint local `/api/v1/webhook`** junto con los datos recibidos, sin intentar contactar a la URL externa.

### 3.1 Comportamiento del Endpoint Interno
Dentro del endpoint `/api/v1/webhook`, la lógica debe evaluar la petición:
*   Va a retornar status OK (`200 OK`) por defecto.
*   A menos que la petición que llega contenga el atributo `metadata -> status -> FAIL`.
*   En ese caso, debe retornar un error tipo HTTP (como `500 Internal Server Error`).

## 4. Objetivo
La idea fundamental descrita en el PRD es que se pruebe de esta manera la característica de notificación tipo `SERVICE` de forma interna y aislada, validando el circuito de reintentos ante fallos sin requerir componentes, clientes HTTP externos ni infraestructura real.
