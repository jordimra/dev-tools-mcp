# Design

## Context

Ver proposal.md para la motivación. Estado actual:

- Tool `browser` (spec `browser`): `BrowserTool` (com.example.mcp.tools) despacha las acciones (BrowserTool.java:139-156) sobre sesiones por navegador (`BrowserSession`) que mantienen un `W3cClient` (com.example.mcp.browser), cliente WebDriver W3C sobre `java.net.http.HttpClient`.
- `W3cClient` ya expone los primitivos necesarios: `findElements(using, value)` (W3cClient.java:143), `getUrl` (:92), `getTitle` (:127) y `executeScript(script, args)` (:210, con el envoltorio de la acción `script`).
- Patrones de timeout existentes: `start` usa `timeout_seconds` 30/120 (DEC-B1; BrowserTool.java:50-51 y :602-605); `shell` usa 30/300 (ShellTool.java:27-28).
- Bucle monohilo (línea base): las `tools/call` se procesan de forma serializada (spec `seguridad-y-limites`, Requirement "Procesamiento secuencial"); stdout es exclusivo del protocolo y los logs van a stderr (línea base, `ToolAdapter`).
- Build offline: cero dependencias nuevas; tests JUnit 5 con `FakeWebDriver` (sin red).

## Goals / Non-Goals

**Goals:**
- Implementar la acción `wait_for` solo sobre primitivos existentes (cero endpoints W3C nuevos, cero dependencias nuevas).
- Semántica determinista y documentada de los 4 objetivos, `negate`, timeouts y formato de respuesta.
- Bloqueo acotado del bucle monohilo (máximo 60 s).

**Non-Goals:**
- Esperas de iframes, condiciones compuestas o por eventos (ver "Fuera de alcance" del proposal).
- Cambiar los timeouts 30/120 de `start`, los de `shell`, ni el protocolo, el SDK ni `ToolAdapter`.

## Decisions

### D1 (DEC-W1): `timeout_seconds` defecto 10 s, máximo 60 s
- No se reutilizan 30/120 de `start` (DEC-B1): ese timeout cubre la carga de página (I/O de red pesada); `wait_for` hace polling de condiciones de UI (DOM, URL, título, JS) y un bloqueo largo es normalmente señal de defecto (selector equivocado, página equivocada) que consume el bucle monohilo.
- El máximo de 60 s acota el peor caso de bloqueo a un minuto.
- Precedente: timeouts distintos por tool/acción ya existen (`shell` 30/300, ShellTool.java:27-28; `maven` 300 s, spec `seguridad-y-limites`).
- Validación: valor menor que 1 o mayor que 60 → `isError:true` indicando el rango válido, mismo estilo que `start` (BrowserTool.java:602-605).
- Alternativa descartada: reutilizar 30/120 — el defecto 30 s es excesivo para una espera de UI y el máximo 120 s bloquea el bucle demasiado tiempo.

### D2 (DEC-W2): intervalo de polling fijo de 250 ms, no parametrizado
- 4 comprobaciones/s bastan para condiciones de UI. Primera comprobación inmediata (sin sleep inicial); después `Thread.sleep(250)` entre comprobaciones.
- El intervalo no se expone como parámetro: valores por debajo del RTT del driver son inútiles y valores mayores no reducen el bloqueo (ya lo acota el timeout); añadirlo solo amplía la superficie de uso erróneo.
- Tiempo transcurrido con `System.nanoTime()` (monotónico); la respuesta incluye segundos (a una decimal) y el número de comprobaciones.
- `InterruptedException` → `isError:true` (el servidor no expone cancelación); se conserva el flag de interrupción.
- Alternativa descartada: backoff adaptativo — complica el timing y los tests sin beneficio medible.

### D3 (DEC-W3): matching de `url`/`title`: substring case-sensitive
- "Contiene" es la semántica intuitiva y simétrica para ambos objetivos (útil con query strings, fragments y títulos con prefijos).
- Sin regex: evita ReDoS y ambigüedad; el matching avanzado ya es posible con `target:js` (`document.location.href`, `document.title`).
- Alternativas descartadas: coincidencia exacta (rompe el uso habitual con URLs con query) y regex (superficie de ataque y de error sin necesidad).

### D4 (DEC-W4): `negate` restringido a `target:selector`
- Para `js`, la negación se expresa en el propio script (`!cond`); para `url`/`title`, esperar a que un substring desaparezca es un caso marginal cubrible con `js` (p. ej. `document.location.href.indexOf(x) === -1`).
- Restringir a `selector` minimiza la superficie semántica; `negate` con otro objetivo → `isError:true` (argumento inválido).
- Alternativa descartada: `negate` en los 4 objetivos — la semántica "dejar de contener" en `url`/`title` es ambigua ante navegaciones intermedias.

### D5 (DEC-W5): `target:js` y evaluación truthy
- Se reutiliza el envoltorio exacto de la acción `script` (spec `browser`, Requirement "Ejecución de JavaScript"; fixes fix-browser-script-return / fix-browser-script-eval-wrapper) vía `W3cClient.executeScript` (W3cClient.java:210).
- Truthy sobre el resultado serializado a JSON: el resultado cuenta como truthy si no es `false`, ni `null`, ni `0`, ni cadena vacía `""` (la serialización mapea `undefined`/`NaN` a `null`).
- Un error de JavaScript durante el polling no es fallo del objetivo: se trata como "no cumplido" y se sigue polling hasta el timeout (p. ej. script que consulta un elemento que aún no existe en el DOM).
- Alternativa descartada: fallar al primer error de JS — impediría el caso de uso principal (esperar a algo que aún no existe).

### D6 (DEC-W6): formato de respuesta y límites
- Éxito: `wait_for: OK — <target> (<value>) cumplido en X.X s (N comprobaciones)`.
- Timeout: `isError:true` con objetivo, valor, timeout y cómo verificar el estado (`find`/`source`).
- Sin límite de salida nuevo: la salida es de formato fijo y mínima (una línea). El Requirement "Límite de salida de la herramienta browser" (`seguridad-y-limites`) enumera las acciones de salida extensa (`source`, `script`, `text`, `find`); `wait_for` no se suma a ellas, por lo que no hay delta en esa spec.
- Sin delta en `protocolo-mcp`: el Requirement "Enumeración de herramientas" lista las 31 tools por nombre; no se añade tool nueva (el enum `wait_for` forma parte del `inputSchema` de `browser`).
- stdout/stderr: nada nuevo en stdout (la respuesta sale por `ToolAdapter`, línea base); sin logs nuevos (la duración de la petición ya la registra el registro de peticiones de la línea base, Requirement "Registro de peticiones" de `seguridad-y-limites`).

### D7: implementación mínima sobre la arquitectura existente
- `BrowserTool`: nueva rama `wait_for` en el dispatch + propiedades en el `inputSchema`: `target` (enum `selector|url|title|js`, defecto `selector`), `value` (string, requerido para `wait_for`), `negate` (booleano, defecto `false`); reutiliza `using` (solo con `target:selector`) y `timeout_seconds` (su descripción se ajusta para indicar 10/60 en `wait_for` y 30/120 en `start`).
- El bucle de polling vive en `BrowserTool` (usa la sesión y su `client()`, igual que las acciones actuales); `W3cClient`, `BrowserSession`, `DriverProcess` y `W3cException` sin cambios.
- Cadena `Main → McpServerFactory → StdioProtocolGuard → SDK mcp-core 2.1.0 → ToolAdapter → Tool` sin cambios; `ToolAdapter` ya convierte resultados y excepciones en `isError` (línea base).
- Dependencias: ninguna nueva (build offline; solo stdlib JDK: `Thread.sleep`, `System.nanoTime`, `String.contains`).

## Risks / Trade-offs

- [Bloquear el hilo del servidor con `Thread.sleep`] → acotado al máximo de 60 s (D1); el bucle monohilo es línea base documentada ("Procesamiento secuencial").
- [Carga de polling sobre el driver (4 peticiones/s)] → despreciable frente al uso normal; primera comprobación inmediata.
- [El truthy JSON pierde la distinción `undefined`/`NaN`/`null`] → mapeo documentado (D5); para casos exigentes, el script puede devolver comparaciones explícitas.
- [Selector con sintaxis inválida nunca coincidirá → timeout silencioso] → el mensaje de timeout sugiere verificar con `find`, que reporta el error W3C del selector.
- [Elementos stale] → no aplican a `wait_for`: cada comprobación consulta el DOM de nuevo (`findElements` no usa referencias guardadas).