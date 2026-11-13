# Proposal

## Why

El cambio archivado `2026-11-13-fix-browser-script-return` (D2:
`return (function(){<code>}).apply(null, arguments)`) NO resuelve el defecto
original: la prueba E2E con Chrome real (`script` con `navigator.userAgent`)
sigue devolviendo `(sin valor)`. Causa: la IIFE tiene **cuerpo de bloque** —
la expresión final se evalúa como sentencia de expresión y la función interna
retorna `undefined`; el valor se descarta antes de llegar al `return`
externo. El design.md D2 de ese cambio afirmaba que «la expresión suelta
final devuelve su valor por el return externo», lo cual es falso en
JavaScript: el retorno implícito solo existe en flechas con cuerpo de
expresión. Los tests unitarios no lo detectaron porque `FakeWebDriver`
simula el retorno por substring y no ejecuta JS.

## What Changes

- `BrowserTool.script` (BrowserTool.java): sustituir el envoltorio IIFE por
  `return (function(){ try { return eval("<code json>"); } catch (e) { if
  (e instanceof SyntaxError && /return/.test(e.message)) return
  (function(){<code>}).apply(null, arguments); throw e; } })()`:
  - el `eval` directo devuelve el valor de completado de la última sentencia
    (expresiones sueltas, asignaciones, código multi-sentencia) y se ejecuta
    en el ámbito de la función W3C: `arguments` (los `args`) sigue siendo
    accesible sin sombreado;
  - un `return` a nivel superior (SyntaxError «Illegal return statement» en
    eval) activa el fallback IIFE con `.apply(null, arguments)`;
  - los errores reales del código se re-lanzan sin ejecutarlo dos veces;
  - `<code json>`: el código como literal de string JSON escapado (nuevo
    helper `stringLiteral` con Jackson), inmune a comillas/escapes.
- `W3cClient.executeScript` NO se modifica (cliente W3C fiel).
- La descripción del parámetro `code` en `inputSchema()` se mantiene
  («basta una expresión final o un return explícito»).
- Tests: `FakeWebDriver` extrae el código del usuario del envoltorio
  (`userCodeOf`) porque el envoltorio contiene los literales `return` y
  `throw e`, que colisionaban con sus reglas por substring; el assert de
  `BrowserToolTest.scriptWrapperPreservesArguments` espera el nuevo
  envoltorio.

## Capabilities

### New Capabilities

Ninguna.

### Modified Capabilities

- `browser`: requirement «Ejecución de JavaScript» — refinamiento de la
  redacción del contrato (la última sentencia devuelve su valor de
  completado, incluida la forma multi-sentencia) y nuevo escenario
  «multi-sentencia con expresión final».

## Impact

- Código: `src/main/java/com/example/mcp/tools/BrowserTool.java` (acción
  `script` + helper `stringLiteral`); `src/test/java/com/example/mcp/browser/
  FakeWebDriver.java` (soporte de tests: `userCodeOf`);
  `src/test/java/com/example/mcp/tools/BrowserToolTest.java` (assert del
  envoltorio). `W3cClient.java` sin cambios.
- Sin dependencias nuevas (build offline intacto); sin impacto en stdout/
  stderr ni en el bucle monohilo.
- Tests: `mvn -o test` — tests de browser verdes. Los 8 fallos preexistentes
  de `ServiceToolTest`/`ClipboardToolTest` son de ambiente (llaman a
  `powershell` 5.1, inexistente en la máquina; fallan igual con el árbol
  limpio, verificado con `git stash`).
- E2E (Chrome 157 real, headless, vía la tool MCP `browser`): `script`
  `navigator.userAgent` sin `return` → UA completa (ya no `(sin valor)`);
  con `return` → idéntico.
- No afecta a los defectos D-01/D-02 pendientes ni a los quirks Q-01…Q-05
  congelados.

## Fuera de alcance

- Scripts asíncronos (W3C `execute/async`), Promises ni esperas de resultado.
- Argumentos no primitivos (objetos, funciones) para `script`.
- Modificar `W3cClient.executeScript`.
- Reescribir el historial del cambio archivado
  `2026-11-13-fix-browser-script-return` (su design D2 queda corregido por
  este cambio; el archivo no se altera).
