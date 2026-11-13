# Proposal

## Why

La acción `script` de la herramienta `browser` descarta en silencio el valor de
cualquier código JavaScript que no contenga `return` explícito: la respuesta es
`(sin valor)`. Causa: W3C WebDriver compila el script como cuerpo de una función
que exige `return` explícito, y `W3cClient.executeScript` (W3cClient.java:210-218)
envía el código tal cual; una expresión suelta (el caso más habitual, p. ej.
`navigator.userAgent`) se evalúa y se descarta. El comportamiento observado
contradice el requirement existente «Ejecución de JavaScript» de la spec
`browser` («el resultado serializable SHALL devolverse como texto»).

## What Changes

- `BrowserTool.script` (BrowserTool.java:421-427): envolver el código del usuario
  antes de enviarlo, de modo que una expresión suelta devuelva su valor y un
  `return` explícito siga siendo legal. Wrapper elegido:
  `return (function(){<code>}).apply(null, arguments)` (justificación y
  alternativas descartadas en design.md).
- `W3cClient.executeScript` NO se modifica: mantiene su contrato de cliente W3C
  fiel (envía el script tal cual).
- Descripción del parámetro `code` en el input schema de la herramienta:
  aclarar que basta una expresión final o un `return` explícito.
- Tests de regresión (JUnit 5): `FakeWebDriver` (driver sintético) gana un
  accesor `lastScript()` y un modo opcional que simula la exigencia de `return`
  de W3C; `BrowserToolTest` gana escenarios para expresión suelta, `return`
  explícito y uso de `arguments`.

## Capabilities

### New Capabilities

Ninguna.

### Modified Capabilities

- `browser`: requirement «Ejecución de JavaScript» — se hace explícito que el
  código se compila como cuerpo de función: una expresión suelta (sin `return`)
  devuelve su valor, los `return` explícitos son legales y los `args` se exponen
  al código vía `arguments`.

## Impact

- Código: `src/main/java/com/example/mcp/tools/BrowserTool.java` (acción
  `script` + descripción del parámetro `code`);
  `src/test/java/com/example/mcp/browser/FakeWebDriver.java` (soporte de tests:
  `lastScript()` + modo de simulación). `W3cClient.java` sin cambios.
- Sin dependencias nuevas (build offline intacto), sin cambios al protocolo
  stdio, sin impacto en el bucle monohilo (concatenación de strings en proceso).
- Tests: escenarios nuevos en `BrowserToolTest`; los tests existentes no se
  modifican (el comportamiento por defecto de `FakeWebDriver` se preserva).
- No afecta a los defectos D-01/D-02 pendientes ni a los quirks Q-01…Q-05
  congelados.

## Fuera de alcance

- Scripts asíncronos (W3C `execute/async`), Promises ni esperas de resultado.
- Argumentos no primitivos (objetos, funciones) para `script`.
- Modificar `W3cClient.executeScript` (su contrato de enviar el script tal cual
  se preserva).
- Cambiar el render `(sin valor)` cuando el script no devuelve valor legítimamente.
