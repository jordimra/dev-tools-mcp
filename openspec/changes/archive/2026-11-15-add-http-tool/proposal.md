# Proposal

## Why

El servidor MCP no tiene hoy ninguna herramienta para peticiones HTTP no
interactivas: la única herramienta con red saliente es `browser` (WebDriver
interactivo sobre W3C), que no sirve para consumir APIs/REST. La tabla del
README ("Herramientas (31)") no incluye ninguna tool de red no interactiva
(evidencia: README.md; `tools/list` 31 herramientas, diagnóstico §2.1 P-02).

## What Changes

- **Nueva herramienta MCP `http`** (NOVEDAD), entrada única por `action`,
  con dos acciones:
  - `request`: `method` (`GET`, `POST`, `PUT`, `PATCH`, `DELETE`, `HEAD`),
    `url` (solo `http`/`https`), `headers` (objeto opcional), `body` (texto
    opcional, solo métodos que llevan cuerpo) y `timeout_seconds` (defecto 30,
    máximo 120; patrón de `browser`, spec `browser` «Navegación»). Respuesta:
    código HTTP, encabezados seleccionados y cuerpo acotado a 64 KB con aviso
    explícito al truncar. `GET`/`HEAD` sin `body` por defecto; `HEAD` no
    devuelve cuerpo.
  - `download`: `url` + `path` (destino local; crea directorios intermedios
    como `file write`); devuelve ruta y tamaño, y rechaza descargas que
    superen 128 MB.
- **Implementación con `java.net.http.HttpClient` del JDK** (JDK 21), ya usado
  por `com.example.mcp.browser.W3cClient` (W3cClient.java líneas 10, 43, 53):
  cero dependencias nuevas y build offline obligatorio (DEC-5).
- **Validación de `url`** (solo `http`/`https`) y errores claros (`isError:true`)
  ante fallos de DNS, conexión, timeout y TLS (semántica de errores de
  herramienta, línea base P-05).
- Registro en `Main.tools()`; sin cambios al núcleo de protocolo
  (Main → McpServerFactory → StdioProtocolGuard → SDK mcp-core 2.1.0 →
  ToolAdapter → Tool).
- **Impacto en línea base declarado**: `tools/list` (P-02) devuelve una
  herramienta más (32); se actualiza el test de caracterización
  `McpServerProtocolTest` que cuenta herramientas. Resto de semánticas de
  protocolo (P-01…P-10) inalteradas.
- **Seguridad**: acceso a red saliente = superficie nueva bajo DEC-4 (riesgo
  documentado, mismo alcance que `browser`); sin allow-lists de destinos
  (fuera de alcance, no se declara ninguna restricción nueva).

## Fuera de alcance

- Autenticación, cookies y reintendos automáticos; streaming; protocolos no
  HTTP; allow-lists de destinos; paralelismo de peticiones.

## Capabilities

### New Capabilities

- `http`: cliente HTTP no interactivo vía la herramienta `http`: `request`
  (métodos REST, headers, body y timeout acotados, cuerpo de respuesta
  acotado) y `download` (fichero local con límite de tamaño), con validación de
  URL y errores claros.

### Modified Capabilities

- `seguridad-y-limites`: se extiende el alcance de desarrollo local a `http`
  (red saliente a URLs arbitrarias, mismo alcance que `browser`, DEC-4) y se
  añaden sus límites de salida (cuerpo de `request` 64 KB; descarga 128 MB).
- `protocolo-mcp`: se actualiza la enumeración de herramientas (31 → 32) y el
  gateo (recuentos de `tools/list`).

## Impact

- **Código**: nueva `HttpTool` en `com.example.mcp.tools`; registro en
  `Main.tools()`.
- **Dependencias**: ninguna (solo JDK `java.net.http` y Jackson ya presente en
  el fat JAR).
- **Protocolo**: `tools/list` (P-02) +1 herramienta; test de caracterización
  actualizado.
- **Seguridad**: amplía la superficie DEC-4 (R-01…R-04) a red no interactiva:
  el contenido HTTP devuelto al cliente es no fiable (R-04).
- **Tests**: JUnit 5 con `com.sun.net.httpserver.HttpServer` en loopback
  (127.0.0.1, puerto dinámico); nunca red real (estrategia diagnóstico §5).