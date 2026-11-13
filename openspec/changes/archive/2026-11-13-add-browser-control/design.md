# Design

## Context

Ver `proposal.md` (Why/What). Restricciones que condicionan el diseño:

- Arquitectura existente: `Main` registra las `Tool` en
  `McpServerFactory.create(...)`; la ejecución está serializada por el lock de
  `ToolAdapter` (bucle monohilo, R-06) y stdout es exclusivo del protocolo.
- Los drivers ya viven en `driver/` (verificado 2026-11-13):
  `chromedriver.exe` 157.0.8103, `msedgedriver.exe` 157.0.4341,
  `geckodriver.exe` 0.37.1; Chrome, Edge y Firefox instalados.
- Build offline obligatorio (DEC-5) y sin dependencias runtime nuevas sin
  justificación; fat JAR por `maven-assembly`.
- Los tres drivers implementan el protocolo W3C WebDriver sobre HTTP:
  `POST /session` (capacidades), comandos `POST/GET/DELETE /session/{id}/...`
  y `GET /status`; el driver arranca el navegador y lo mata al eliminar la
  sesión.

## Goals / Non-Goals

**Goals:**

- Herramienta `browser` con las acciones y límites de la spec `browser`
  (sesiones multi-navegador, navegación, elementos, screenshot, JS).
- Cliente W3C mínimo y robusto (timeouts, detección de sesión muerta,
  limpieza de procesos), sin dependencias nuevas.
- Tests JUnit 5 automatizables sin navegador real (driver sintético).

**Non-Goals:**

- CDP/DevTools, cookies, iframes, esperas explícitas, descargas, extensiones
  (fuera de alcance del cambio; ver proposal).
- Watchdog a nivel de SO para procesos huérfanos si el servidor muere a
  traición (documentado como limitación).

## Decisions

Decisiones de producto aprobadas por el usuario (2026-11-13), base de la spec:

- **DEC-B1**: control completo (navegación + elementos + screenshot + JS).
- **DEC-B2**: sesiones múltiples concurrentes (una por navegador).
- **DEC-B3**: cliente W3C implementado a mano; cero dependencias runtime nuevas.
- **DEC-B4**: headless por defecto (`headless:false` para modo visible).

Decisiones técnicas:

- **D1 — Cliente W3C con `java.net.http.HttpClient` + Jackson.**
  Un paquete `com.example.mcp.browser` con: `W3cClient` (HTTP JSON sobre
  127.0.0.1, payloads con `ObjectMapper` de Jackson), `BrowserSession`
  (estado: browser, sessionId, modo, timeout, procesos) y `DriverProcess`
  (arranque/fin del driver). JSON con Jackson 2, ya presente en el fat JAR
  como transitiva de `mcp-json-jackson2` (jackson-databind 2.21.1): **no
  añade dependencias** (regla build offline, DEC-5).
  - Alternativa rechazada — Selenium 4.21.0 (presente en el repo Maven local):
    docena de transitorias extra (netty, guava, otel…), fat JAR varias veces
    mayor, y la superficie W3C que se usa es pequeña (≈15 endpoints).
  - Alternativa rechazada — reutilizar `JsonUtil`: parser a mano pensado para
    el protocolo MCP; construir payloads W3C anidados sin librería es más
    error-prono que usar el Jackson ya empaquetado.
- **D2 — Puerto y arranque del driver.** El servidor elige un puerto efímero
  libre (`ServerSocket(0)` → cerrar → `--port=<n>` en chromedriver/msedgedriver;
  `geckodriver --port <n>`), arranca el driver con `ProcessBuilder` (argv por
  lista) y sondea `GET /status` hasta 20 s (reintentando el arranque una vez
  con otro puerto si la sondea no responde). Alternativa rechazada:
  `--port=0` con el driver eligiendo: chromedriver no imprime el puerto
  elegido, imposible de descubrir.
- **D3 — Registro de sesiones.** `BrowserTool` conserva un
  `Map<String, BrowserSession>` (clave: `chrome`/`edge`/`firefox`). Sin
  sincronización interna: la serialización de `ToolAdapter` (R-06) ya
  garantiza acceso único. `start` con navegador ya activo → cerrar la sesión
  previa (D5) y abrir la nueva.
- **D4 — Capacidades de arranque.** `browserName: chrome|msedge|firefox`;
  headless vía `goog:chromeOptions.args: ["--headless=new"]` (chrome) y
  `moz:firefoxOptions.args: ["-headless"]` (firefox); Edge usa su propio
  prefijo de vendor `ms:edgeOptions` (msedgedriver no respeta
  `goog:chromeOptions`). Timeout de carga desde `timeout_seconds` (defecto
  30 s, tope 120 s) aplicado con el comando W3C `POST /session/{id}/timeouts`
  (`pageLoad`) tras crear la sesión — `pageLoadTimeout` NO es una capacidad
  W3C y chromedriver moderno la rechaza (`unrecognized capability`).
  El binario del navegador NO se expone como parámetro (mínimo viable); sin
  embargo, si existe en su ubicación estándar de Windows (Program Files /
  LOCALAPPDATA) se pasa como `binary` en las opciones del vendor, porque el
  descubrimiento de binario de msedgedriver falla en algunos entornos
  («cannot find msedge binary») con el navegador instalado; si no existe,
  el driver resuelve el navegador instalado.
- **D5 — Cierre y limpieza.** `close` (y reposición de sesión) hacen
  `DELETE /session/{id}` y, si el driver sigue vivo, `destroy()` +
  `destroyForcibly()`; los navegadores hijos se cubren con
  `ProcessHandle.descendants().destroy()`. Al finalizar `Main` (en el
  `finally` junto al cierre del transporte), `BrowserTool.shutdown()` cierra
  todas las sesiones. Si la sesión muere por fuera, la siguiente acción
  detecta el fallo (HTTP 404/`session not created`/conexión rechazada),
  limpia la entrada y responde `isError` (spec: «Errores y limpieza»).
- **D6 — Errores y salidas.** Fallos → excepción con mensaje claro;
  `ToolAdapter` la convierte en `isError:true` (línea base, sin cambios).
  Límites de salida por la spec seguridad-y-limites: `source`/`script`
  100 000, `text` de elemento 10 000, `find` 50 elementos × 100 caracteres,
  todos con aviso de truncamiento (convención de las herramientas
  existentes).
- **D7 — Canal stdout preservado.** Los procesos de driver/navegador NUNCA se
  conectan a stdout/stderr del servidor: su salida se captura en buffers
  acotados (últimos 8 KB, en memoria) solo para diagnosticar fallos de
  arranque; el navegador headless no produce salida. Logs del cambio →
  stderr (SLF4J→log4j2 existente).
- **D8 — Tests sin navegador real.** JUnit 5 (DEC-5):
  (a) `W3cClient` contra un driver sintético (`com.sun.net.httpserver` del
  JDK en localhost, sin red externa), (b) resolución de driver con ficheros
  en `@TempDir`, (c) límites/truncados con payloads sintéticos. Verificación
  manual con los tres navegadores reales como tarea final (máquina de
  desarrollo, fuera de suite).

## Risks / Trade-offs

- [Desajuste de versiones driver↔navegador] chromedriver/msedgedriver 157
  exigen Chrome/Edge compatibles → Mitigación: versión fijada en el repo;
  error de arranque con el mensaje del driver; `driver_path` y `PATH`
  permiten alternativas.
- [Carrera de puerto] otro proceso coge el puerto efímero entre la elección y
  el bind del driver → Mitigación: sondea `/status` + reintentar una vez con
  nuevo puerto; si falla, `isError` claro.
- [Comandos lentos bloquean el bucle monohilo] (R-06): una `open` a 30 s
  impide atender otras peticiones → Aceptado: igual criterio que `shell`
  (300 s); timeouts acotados (`timeout_seconds` ≤ 120 s; timeout HTTP de
  comando = `timeout_seconds` + 30 s).
- [Inyección de prompt vía contenido web] (R-04 extendido) → Aceptado por
  DEC-4 ampliado (contexto local); el contenido web se trata como datos no
  fiables por el cliente (harness).
- [Procesos huérfanos si el servidor muere a traición] → Mitigación a
  alcance: limpieza en `close`/`shutdown`/fin de sesión; fuera de alcance:
  watchdog SO (documentado como limitación).
- [Headless en Windows] `--headless=new` (Chrome/Edge) y `-headless`
  (Firefox) son estables en las versiones instaladas; si una versión
  concreta falla, `headless:false` deja usable la sesión visible.

## Migration Plan

Cambio aditivo y compatible: nueva herramienta + spec nueva + delta de
`seguridad-y-limites`. Sin cambios en protocolo, esquemas existentes ni
dependencias del pom. Despliegue: `mvn package` → `target/mcp-server.jar`.
Rollback: revertir el registro en `Main.tools()` (o el commit); no hay estado
persistente que migrar. Puerta de salida: `mvn test` verde (nuevos tests +
suite existente) y smoke manual con los 3 navegadores.

## Open Questions

Ninguna: las decisiones que afectarían a specs o tareas (alcance, sesiones,
implementación, headless) fueron resueltas con el usuario antes de escribir
los artefactos.
