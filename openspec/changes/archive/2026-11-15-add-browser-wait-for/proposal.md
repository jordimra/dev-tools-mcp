# Proposal

## Why

La tool `browser` no ofrece espera explícita: `click`, `fill`, `text`, `attribute` y `find` son inmediatas y, ante un elemento ausente o stale, la spec solo sugiere "revisar con `find`" (spec `browser`, Requirement "Interacción con elementos"). Evidencia: `BrowserTool` ejecuta la acción de forma inmediata (BrowserTool.java:139-156 y :385) y la lista de acciones no incluye espera (README.md:67). El cliente MCP debe hacer el polling a mano con `find`/`script`, ineficiente y no determinista.

## What Changes

- Nueva acción `wait_for` en la tool `browser`: espera explícita por polling de intervalo fijo 250 ms (primera comprobación inmediata, DEC-W2) hasta que se cumple uno de 4 objetivos o se agota `timeout_seconds` (defecto 10 s, máximo 60 s, DEC-W1):
  - `selector` (por defecto): el selector (CSS por defecto o `using:xpath`) pasa a coincidir con ≥1 elemento; con `negate:true` espera a que deje de coincidir (restringido a este objetivo, DEC-W4).
  - `url`: la URL actual contiene el valor (substring case-sensitive, DEC-W3).
  - `title`: el título contiene el valor (substring case-sensitive, DEC-W3).
  - `js`: un script con el mismo mecanismo que la acción `script` evalúa a valor truthy (DEC-W5).
- Timeout → `isError:true` indicando objetivo, valor, timeout y cómo verificar (`find`/`source`); sesión muerta → detección y limpieza según el Requirement "Errores y limpieza de sesiones" (línea base, sin cambios).
- Requirement "Interacción con elementos" (spec `browser`): el fallo por elemento ausente/stale pasa a sugerir también `wait_for` además de `find`.
- Bucle monohilo (línea base; spec `seguridad-y-limites` "Procesamiento secuencial"): `wait_for` bloquea `tools/call` hasta `timeout_seconds` (máx 60 s) — comportamiento esperado, no defecto.
- Solo sobre primitivos existentes de `W3cClient` (`findElements` W3cClient.java:143, `getUrl` :92, `getTitle` :127, `executeScript` :210): cero endpoints W3C nuevos, cero dependencias nuevas (build offline).

## Capabilities

### New Capabilities

(ninguna)

### Modified Capabilities

- `browser`: nuevo Requirement "Espera explícita (wait_for)" y modificación del Requirement "Interacción con elementos".

## Impact

- `src/main/java/com/example/mcp/tools/BrowserTool.java`: nueva rama `wait_for` en el dispatch (:139-156) y propiedades `target`, `value`, `negate` en el `inputSchema` (:95-101); los timeouts 30/120 de `start` (DEC-B1, :50-51) se conservan.
- `src/main/java/com/example/mcp/browser/W3cClient.java`: sin cambios.
- Tests: JUnit 5 con `FakeWebDriver` (sin red) en `src/test/java/com/example/mcp/`.
- `protocolo-mcp`: sin delta (el Requirement "Enumeración de herramientas" lista las 31 tools por nombre; no se añade tool nueva).
- `seguridad-y-limites`: sin delta (la salida de `wait_for` es de formato fijo y mínima; justificación en design D6).
- README.md: `wait_for` se añade a la lista de acciones de `browser` (:67).

## Fuera de alcance

- Espera a carga de iframes o de contenido específico más allá de los 4 objetivos declarados.
- Condiciones compuestas (AND/OR) y exposición del intervalo de polling como parámetro.
- Esperas asíncronas o basadas en eventos (incompatibles con el bucle monohilo de línea base sin cambiar el protocolo).
- Cambios en los límites por acción de `seguridad-y-limites` ni en el timeout 30/120 de `start`.