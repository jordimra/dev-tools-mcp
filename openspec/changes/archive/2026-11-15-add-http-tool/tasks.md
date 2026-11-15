# Tasks

## 1. `HttpTool`: acción `request`

- [x] 1.1 Implementar el esqueleto de `HttpTool` (design D1/D2/D4/D6):
  `inputSchema` con `action` (enum `request`|`download`), `method` (enum
  `GET`/`POST`/`PUT`/`PATCH`/`DELETE`/`HEAD`), `url`, `headers`, `body`,
  `timeout_seconds` y `path`; `java.net.http.HttpClient` compartido
  (connectTimeout 10 s); validación de `url` (solo `http`/`https`); método
  package-private de resolución de timeout (defecto 30, tope 120; design
  D3/D8). Verificación: `HttpToolTest` (JUnit 5) contra
  `com.sun.net.httpserver.HttpServer` en 127.0.0.1 con puerto dinámico:
  GET 200 (código, encabezados y formato de salida D4), POST con cuerpo y
  headers (el servidor sintético los eco), GET/HEAD sin cuerpo por defecto,
  HEAD sin cuerpo de respuesta, `ftp://` → `isError`, clamping de
  `timeout_seconds` (ausente → 30; 300 → 120) sin red; `mvn -o test` verde.
- [x] 1.2 Implementar `request` con límite de cuerpo y mapeo de errores
  (design D3/D4/D6): cuerpo acotado a 65 536 bytes con aviso explícito al
  truncar; timeout por llamada (`HttpRequest.timeout`); errores DNS,
  conexión, timeout y TLS → `isError` con mensaje claro sin interrumpir el
  servidor. Verificación (regresión JUnit 5 en la misma tarea): tests en
  `HttpToolTest` — respuesta de 100 KB → truncado a 64 KB con aviso;
  `timeout_seconds:1` contra un handler que duerme 5 s → `isError` de
  timeout; `http://no-existe.invalid` → `isError` de DNS; puerto cerrado →
  `isError` de conexión; mapeo `SSLException` → mensaje TLS (excepción
  sintética, D6/D8); `mvn -o test` verde.

## 2. `HttpTool`: acción `download`

- [x] 2.1 Implementar `download` (spec `http` «Descarga a fichero local»,
  design D3/D5): `url` + `path` con directorios intermedios creados (patrón
  `file write`) y sobreescrita si existe; descarga a disco por bloques de
  8 KB con contador de bytes y límite package-private (defecto
  134 217 728 bytes); al exceder: abortar, eliminar el fichero parcial y
  `isError` indicando el límite; no-2xx → `isError` con el código HTTP;
  respuesta con ruta guardada y tamaño en bytes. Verificación (regresión
  JUnit 5 en la misma tarea): tests en `HttpToolTest` — descarga de
  10 KB a `@TempDir/sub/dir/fichero.bin` (directorios creados; ruta y
  tamaño en la respuesta), descarga de 200 KB con el límite probatorio
  bajado a 100 KB → `isError` y sin fichero parcial en el destino,
  404 → `isError` con código; `mvn -o test` verde.
## 3. Registro y verificación final

- [x] 3.1 Registrar `new HttpTool()` en `Main.tools()` (tras `BrowserTool`,
  con el comentario javadoc de acciones) y actualizar el test de línea base
  `McpServerProtocolTest` (31 → 32 herramientas, P-02). Verificación:
  `mvn -o test` verde con el recuento a 32 y el resto de la suite
  inalterado.
- [ ] 3.2 Build offline y smoke de protocolo: `mvn -o package` genera
  `target/mcp-server.jar`; smoke estándar (`initialize`,
  `notifications/initialized`, `tools/list`, `ping`) vía
  `Get-Content req.jsonl -Encoding UTF8 | java -jar target\mcp-server.jar`
  → `tools/list` incluye `http` con su `inputSchema` (32 herramientas) y el
  resto del protocolo es invariante (P-01…P-10). Verificación: salidas del
  smoke comparadas con la línea base.
- [x] 3.3 Verificación manual con servidor HTTP local (máquina de
  desarrollo; solo loopback 127.0.0.1, sin red externa): `request`
  GET/POST/PUT/PATCH/DELETE/HEAD contra un servidor estático/eco local
  (código, encabezados, cuerpo, truncado a 64 KB con aviso), `download`
  con directorios intermedios y recurso sobre el límite, y timeout (handler
  que duerme). Verificación: checklist observable por spec (cada acción
  produce la respuesta esperada; sin fichero parcial al exceder el límite)
  con stdout limitado a JSON-RPC.

## Workflow follow-up

- Archivar el cambio (`openspec archive`) una vez revisados los artefactos
  y con `mvn test` verde.
- Verificar el archive: `openspec/specs/http/spec.md` creado con el Purpose
  y los requirements, y fusionados los deltas de `seguridad-y-limites`
  (alcance ampliado + límite de `http`) y `protocolo-mcp` (32
  herramientas).