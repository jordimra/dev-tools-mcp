# Proposal

## Why

El servidor MCP no tiene hoy ninguna forma de controlar navegadores web, pero el
repositorio ya incluye los tres ejecutables WebDriver oficiales
(`driver/chromedriver.exe` 157.0.8103, `driver/msedgedriver.exe` 157.0.4341,
`driver/geckodriver.exe` 0.37.1) y la máquina de desarrollo tiene Chrome, Edge y
Firefox instalados (verificado 2026-11-13). Este cambio añade la herramienta
`browser` para que el LLM navegue, lea e interactúe con páginas web de forma
sencilla y segura (headless por defecto).

## What Changes

- **Nueva herramienta MCP `browser`** con entrada única por `action` y
  **sesiones múltiples concurrentes** (una por navegador; decisión DEC-B2):
  - Sesión: `start` (`browser: chrome|edge|firefox`; `headless` por defecto
    `true` — DEC-B4), `close`, `status`.
  - Navegación: `open` (URL), `back`, `forward`, `refresh`, `url`, `title`,
    `source` (acotada).
  - Elementos: `find` (CSS o XPath), `click`, `fill` (limpia y escribe),
    `text`, `attribute`.
  - Diagnóstico: `screenshot` (PNG a fichero), `script` (JavaScript síncrono).
- **Cliente del protocolo W3C WebDriver implementado a mano** sobre
  `java.net.http.HttpClient` (JDK) (DEC-B3): cero dependencias runtime nuevas y
  se mantiene el build offline obligatorio (DEC-5). Se descarta Selenium
  4.21.0 (presente en el repo Maven local) por su peso transitorio y el hinchazón
  del fat JAR.
- **Resolución del driver**: parámetro/variable de entorno explícita →
  directorio `driver/` junto al CWD del servidor → `PATH`.
- Registro en `Main.tools()`; sin cambios al núcleo de protocolo
  (Main → McpServerFactory → Tool).
- **Impacto en línea base declarado**: `tools/list` (P-02) devuelve una
  herramienta más; se actualiza el test de caracterización que cuenta
  herramientas. Semánticas de protocolo (P-xx) inalteradas.

## Fuera de alcance

- Extensiones, proxies, intercepción de red, cookies/storage, iframes, esperas
  explícitas, descargas y protocolo CDP (DevTools).
- Sandbox o allow-list de URLs: se mantiene el modelo de confianza local DEC-4
  con los riesgos declarados, sin añadir restricciones nuevas.
- Navegadores distintos de Chrome, Edge y Firefox.

## Capabilities

### New Capabilities

- `browser`: control de Chrome, Edge y Firefox vía protocolo W3C WebDriver
  mediante los ejecutables de `driver/`: sesiones multi-navegador, navegación,
  interacción con elementos, screenshots y JavaScript.

### Modified Capabilities

- `seguridad-y-limites`: se extiende el alcance de desarrollo local a `browser`
  (navegación a URLs arbitrarias y ejecución de JS; riesgo R-04 extendido al
  contenido web) y se añade el límite de salida de `browser` (`source`,
  `script`).

## Impact

- **Código**: `BrowserTool` (herramienta nueva) + cliente W3C interno
  (paquete `com.example.mcp.browser`); registro en `Main.tools()`.
- **Dependencias**: ninguna nueva (solo JDK); el fat JAR crece de forma mínima.
- **Procesos**: por cada sesión activa, un proceso de driver y uno de navegador;
  limpieza en `close` y al finalizar el servidor.
- **Seguridad**: amplía la superficie DEC-4: red saliente a URLs arbitrarias,
  ejecución de JS arbitraria (R-01) y contenido de páginas devuelto al LLM
  (R-04, inyección de prompt vía contenido web; declarado y aceptado para
  contexto local).
- **Tests**: JUnit 5 con driver sintético (servidor HTTP falso); sin red real y
  sin navegador real (estrategia diagnóstico §5, DEC-5).
