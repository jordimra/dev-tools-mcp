# Design

## Context

Ver `proposal.md` (Why/What). Restricciones que condicionan el diseño:

- Arquitectura existente: `Main` registra las `Tool` en
  `McpServerFactory.create(...)`; la ejecución está serializada por el lock
  de `ToolAdapter` (bucle monohilo, R-06); stdout es exclusivo del protocolo.
- `java.net.http.HttpClient` del JDK ya se usa en producción por
  `com.example.mcp.browser.W3cClient` (W3cClient.java líneas 10, 43, 53) y
  Jackson 2 está en el fat JAR (transitiva de mcp-json-jackson2): cero
  dependencias nuevas (build offline, DEC-5).
- Límites y convención de aviso de truncamiento: spec
  `seguridad-y-limites` («Límites de salida por herramienta», «Límite de
  tamaño de entrada de las herramientas .COM»).
- Patrón de `timeout_seconds` (defecto 30, máx 120): spec `browser`
  «Navegación» (DEC-B1).
- Tests: JUnit 5, fixtures en `@TempDir`, nunca red real (diagnóstico §5,
  DEC-5); patrón de servidor HTTP falso: `com.sun.net.httpserver.HttpServer`
  en 127.0.0.1 con puerto dinámico (como `W3cClientTest`).

## Goals / Non-Goals

**Goals:**

- `HttpTool` con las acciones y límites de la spec `http`
  (`request` con método/headers/body/timeout; `download` con límite de
  tamaño), sin dependencias nuevas.
- Errores de red claros (DNS, conexión, timeout, TLS) como `isError:true`
  sin interrumpir el servidor.
- Tests JUnit 5 automatizables sin red real.

**Non-Goals:**

- Autenticación, cookies, reintendos, streaming, protocolos no HTTP,
  allow-lists de destinos, paralelismo (fuera de alcance; ver proposal).

## Decisions

- **D1 — Cliente con `java.net.http.HttpClient` del JDK, sin dependencias
  nuevas.** `HttpTool` (paquete `com.example.mcp.tools`, una clase por tool,
  patrón existente) construye un único `HttpClient` (timeout de conexión 10 s)
  compartido por todas las llamadas; el timeout por petición se aplica con
  `HttpRequest.timeout(...)`. Alternativas rechazadas:
  - Reutilizar `W3cClient`: es un cliente del protocolo W3C acoplado a
    127.0.0.1 y a payloads de driver; no encaja.
  - Apache HttpClient / OkHttp: no garantizan presencia en el repo Maven
    local y romperían el build offline obligatorio (DEC-5); el JDK cubre el
    caso (evidencia: W3cClient.java).
- **D2 — Esquema de entrada y registro.** `inputSchema` de entrada única
  con `action` (enum `request`|`download`), `method` (enum de métodos, solo
  `request`), `url`, `headers` (objeto string→string), `body` (string),
  `timeout_seconds` (entero) y `path` (solo `download`). Registro en
  `Main.tools()` tras `BrowserTool`.
- **D3 — Cifras de límites (consecuencia de specs).**
  - Cuerpo de `request`: **64 KB (65 536 bytes)**, acotado con aviso
    explícito al truncar. Justificación: coherente con el límite existente de
    64 KB de las herramientas .COM (spec seguridad-y-limites) y con la
    convención de salidas acotadas del servidor; protege la memoria y el
    payload JSON-RPC (límite de línea 16 MB, spec protocolo-mcp).
  - `download`: **128 MB (134 217 728 bytes)**; al excederlo se aborta, se
    elimina el fichero parcial y se responde `isError`. Justificación:
    descargas a disco sin bufferizar en memoria; 128 MB cubre casos de
    desarrollo (binarios, dumps pequeños) sin riesgo realista de agotar el
    disco en local.
  - `timeout_seconds`: defecto **30**, máximo **120**; valores mayores se
    acotan a 120 (patrón browser, DEC-B1).
  - Encabezados: se devuelven todos los encabezados de la respuesta, sin
    límite por valor (los encabezados HTTP son estructuralmente pequeños;
    no se sobredimensiona el diseño).
  - El `body` de entrada de `request` no tiene límite propio: lo acota el
    límite de línea del transporte (16 MB, SDK; spec protocolo-mcp).
- **D4 — Formato de salida de `request`.** Texto plano coherente con el
  resto de herramientas (ToolAdapter convierte a `content:[{type:"text"}]`):
  primera línea `HTTP <código> <razón>`, una línea por encabezado
  (`Nombre: valor`), línea en blanco y el cuerpo; si se truncó, última línea
  `[AVISO: cuerpo truncado a 64 KB (65 536 bytes)]`. Con `HEAD` no se emite
  sección de cuerpo. `request` devuelve cualquier estado HTTP (4xx/5xx
  incluidos) como respuesta de éxito: el cliente interpreta el código.
- **D5 — `download`: descarga a disco con límite aplicado en vuelo.**
  Destino con directorios intermedios creados (`Files.createDirectories` del
  padre, patrón `file write`, línea base); existe el fichero → se sobreescribe
  (patrón `file write`). Implementación: `BodyHandlers.ofInputStream()` y
  copia por bloques (8 KB) contando bytes; al superar 128 MB se cierra el
  flujo, se elimina el fichero parcial y se lanza la excepción de límite.
  Respuesta: ruta guardada + tamaño en bytes. No-2xx → `isError` con el
  código HTTP. Alternativa rechazada: `BodyHandlers.ofFile()` (imposible de
  acotar a mitad de transferencia) y `ofByteArray()` (128 MB en memoria).
- **D6 — Validación y mapeo de errores.** `url` con `java.net.URI`: solo
  esquemas `http`/`https` (lo demás → `isError` «solo se aceptan
  http/https»). Mapeo a mensajes claros, en esa línea: fallo de resolución
  (`UnknownHostException` → «fallo de DNS»), conexión rechazada
  (`ConnectException` → «no se pudo conectar»), timeout
  (`HttpTimeoutException` → «timeout de la petición»), TLS (`SSLException` →
  «fallo de verificación TLS»). La excepción viaja a `ToolAdapter`, que la
  convierte en `isError:true` (línea base, sin cambios); el servidor sigue
  sirviendo peticiones (semántica P-05).
- **D7 — Bucle monohilo y canales stdout/stderr.** Sin procesos hijos ni
  hilos propios del tool: el `HttpClient` del JDK gestiona su propio
  executor; la llamada es bloqueante (`send`) dentro del lock de ToolAdapter.
  Un `request` a 120 s bloquea el bucle: aceptado, mismo criterio que `shell`
  (300 s) y `browser` (carga ≤ 120 s). Nada se escribe en stdout desde la
  herramienta (solo ToolAdapter escribe respuestas JSON-RPC); logs → stderr.
- **D8 — Tests sin red real (JUnit 5, `src/test/java/com/example/mcp/`).**
  `HttpToolTest` contra `com.sun.net.httpserver.HttpServer` en 127.0.0.1 con
  puerto dinámico (patrón `W3cClientTest`): GET/POST que eco método,
  encabezados y cuerpo; HEAD sin cuerpo; truncado a 64 KB (servidor emite
  >64 KB); `download` a `@TempDir` (directorio intermedio + tamaño) y
  descarga sobre el límite (servidor emite >límite; el límite es un campo
  package-private con default 128 MB para que el test lo baje sin esperar
  128 MB); `timeout_seconds:1` contra un handler que duerme → `isError`
  timeout; el clamping de `timeout_seconds` (defecto 30, tope 120) se
  verifica sobre el método package-private de resolución (sin red, sin
  espera); DNS fallido con host `.invalid`; esquema `ftp://` → `isError`.
  El escenario TLS real no se prueba con handshake (requería red real): el
  mapeo `SSLException` → mensaje se cubre con el test de mapeo de D6.
- **D9 — Impacto de protocolo mínimo.** +1 herramienta en `Main.tools()`
  (32); se actualiza el test de caracterización `McpServerProtocolTest`
  (31 → 32). Sin cambios en semánticas P-01…P-10 ni en esquemas existentes.

## Risks / Trade-offs

- [Peticiones largas bloquean el bucle monohilo] (R-06) → Mitigación:
  timeout acotado a 120 s; aceptado con el criterio de `shell`/`browser`.
- [Inyección de prompt vía contenido HTTP] (R-04) → Aceptado por DEC-4
  (contexto local de desarrollo); el contenido se trata como dato no fiable
  por el cliente (harness).
- [SSRF a destinos internos (metadata cloud, LAN)] → Sin allow-lists por
  decisión explícita (fuera de alcance declarado en la propuesta); riesgo
  documentado, mismo alcance que `browser` (red saliente a URLs arbitrarias).
- [Agotamiento de memoria o disco] → Mitigación: cuerpo de `request` 64 KB;
  descarga 128 MB con aborto y limpieza del parcial.
- [`com.sun.net.httpserver` en tests] → API interna del JDK, solo en
  `src/test` (surefire); no añade dependencia al fat JAR.

## Migration Plan

Cambio aditivo: `HttpTool` nueva + spec `http` + deltas de
`seguridad-y-limites` y `protocolo-mcp`. Sin cambios de protocolo, esquemas
existentes, pom.xml ni dependencias. Despliegue: `mvn package` →
`target/mcp-server.jar`. Rollback: revertir el registro en `Main.tools()` (o
el commit); sin estado persistente que migrar. Puerta de salida: `mvn test`
verde (nuevos tests + suite existente) y smoke estándar con `tools/list` a
32 herramientas.

## Open Questions

Ninguna: las cifras de límites (D3) y los patrones (timeout, errores,
formato de salida) quedan fijados por este diseño; no hay decisión en
suspenso que afecte a specs o tareas.