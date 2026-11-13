# Tasks

## 1. Envoltorio `eval` + fallback en `BrowserTool.script`

- [x] 1.1 En `BrowserTool.script` sustituir el envoltorio `return (function(){<code>}).apply(null, arguments)` por `return (function(){ try { return eval("<código json>"); } catch (e) { if (e instanceof SyntaxError && /return/.test(e.message)) return (function(){<code>}).apply(null, arguments); throw e; } })()` y añadir el helper estático `stringLiteral(String)` (literal de string JSON vía Jackson) con su documentación. La descripción del parámetro `code` en `inputSchema()` se mantiene. Verificación: compilación y tareas 2.1/2.2.

## 2. Adaptación del soporte de tests

- [x] 2.1 `FakeWebDriver.userCodeOf(String)`: extraer el código del usuario del literal dentro de `return eval("...")` (unescape de `\" \\ \n \t \r \uXXXX`); las reglas de contenido del handler de `/execute/sync` («throw», «num») pasan a aplicarse al código extraído (o al script tal cual si no viene envuelto) y la regla de retorno estricto sigue aplicándose al script completo. Verificación: `mvn -o test -Dtest=BrowserToolTest` verde.
- [x] 2.2 `BrowserToolTest.scriptWrapperPreservesArguments`: actualizar el assert del script enviado al nuevo envoltorio (prefijo `return (function(){ try { return eval("arguments[0]");` + fallback con `.apply(null, arguments)`). Verificación: idem 2.1.

## 3. Verificación

- [x] 3.1 `mvn -o test`: todos los tests de `browser` verdes. Los 8 fallos de `ServiceToolTest`/`ClipboardToolTest` confirmados preexistentes de ambiente (llaman a `powershell` 5.1, inexistente en la máquina; `git stash` + re-ejecución en árbol limpio reproduce los mismos fallos).
- [x] 3.2 `mvn -o package -DskipTests` → `target/mcp-server.jar` generado sin errores.
- [x] 3.3 E2E con Chrome real 157 (headless, vía la tool MCP `browser` del `dev-tools-mcp`): `start` → `open https://example.com` → `title` (`Example Domain`) → `script` `navigator.userAgent` **sin** `return` → UA completa `HeadlessChrome/157.0.0.0` (ya no `(sin valor)`) → `script` `return navigator.userAgent` → idéntico → `screenshot` (PNG, 25 600 B) → `close`.

## Workflow follow-up

- [x] Archivar el cambio tras la verificación: implementado y verificado; el delta se sincroniza en `openspec/specs/browser/spec.md` (requirement «Ejecución de JavaScript»: refinamiento de la redacción del contrato + escenario «multi-sentencia con expresión final»).
