# Design

## Context

W3C WebDriver compila el script de `execute/sync` como el cuerpo de una
función cuya lista de parámetros son los `args`: una expresión suelta se
evalúa y se descarta; solo un `return` explícito produce valor.
`W3cClient.executeScript` (W3cClient.java:210-218) envía el código tal cual y
`BrowserTool.script` (BrowserTool.java:421-427) renderiza `null` como
`(sin valor)` (renderResult, BrowserTool.java:448-451). La motivación y el
alcance están en proposal.md; el comportamiento objetivo, en el requirement
«Ejecución de JavaScript» del delta de `specs/browser/spec.md`.

## Goals / Non-Goals

**Goals:**
- Que `script` devuelva el valor de una expresión suelta (sin `return`) y siga
  aceptando `return` explícitos, conservando `args` vía `arguments`.
- Test de regresión que capture el defecto original contra el driver sintético.

**Non-Goals:**
- No tocar `W3cClient` (su contrato de cliente W3C fiel se preserva).
- Sin scripts asíncronos/Promises ni args no primitivos (fuera de alcance del
  cambio).

## Decisions

### D1: El envoltorio vive en `BrowserTool.script`, no en `W3cClient`

`W3cClient` es un cliente delgado del protocolo W3C: su contrato (documentado
en `W3cClientTest`) es enviar el script tal cual y devolver lo que devuelva el
driver. Mutar la entrada dentro del cliente sorprendería a otros usuarios
futuros y ocultaría el comportamiento W3C real. La conveniencia de «basta una
expresión» es parte del contrato usuario-visible de la acción `script`
(herramienta MCP), por lo que el envoltorio se aplica en
`BrowserTool.script`, justo antes de llamar a `executeScript`.

Alternativa descartada: envolver en `W3cClient.executeScript` (viable, pero
altera el contrato del cliente y su línea base de caracterización).

### D2: Envoltorio `return (function(){<code>}).apply(null, arguments)`

- El código del usuario ya es válido como cuerpo de función (W3C lo compila
  así), por lo que sigue siéndolo dentro de la IIFE: sentencias, labels,
  `return` anticipados y finales. La expresión suelta final devuelve su valor
  por el `return` externo; los `return` explícitos del usuario son legales.
- `.apply(null, arguments)` reenvía el objeto `arguments` de la función W3C
  como parámetros de la IIFE: dentro del código del usuario `arguments`
  conserva valores y `length` (sin el sombreado vacío de la IIFE sin
  parámetros).

Alternativas consideradas:

- `return (function(){<code>})()` (IIFE sin parámetros): correcta para el
  valor de retorno, pero la IIFE sin parámetros sombrea `arguments` con un
  objeto vacío: scripts que usen `arguments[0]` (los `args` de W3C) romperían.
  Descartada por esa regresión; `.apply` la elimina con el mismo coste.
- Anteponer `return ` si el código no contiene `return` (alternativa simple):
  rechazada por tres defectos — (a) `return var x = 1; ...` es SyntaxError:
  scripts basados en sentencias que hoy (aunque en silencio) ejecutan pasarían
  a fallar; (b) falsos positivos del detector (`return` dentro de cadenas,
  identificadores tipo `returnValue` o de funciones anidadas) dejan el defecto
  vivo para expresiones sueltas; (c) no cubre código multi-sentencia con
  expresión final (`var x = 1;\nx`).

### D3: Tests de regresión sobre `FakeWebDriver`

El driver sintético actual devuelve `"resultado"` para cualquier script
(FakeWebDriver.java:225-236), así que el defecto no era observable en tests.
Cambios de soporte (solo test, sin red):

- `FakeWebDriver.lastScript()`: accede al último script recibido en
  `/execute/sync` (patrón ya usado por `lastCapabilities()`).
- `FakeWebDriver.setStrictScriptReturn(boolean)` (defecto `false`): modo que
  simula la exigencia W3C de `return` explícito — el handler de `/execute/sync`
  devuelve valor solo si el script recibido contiene `return`; si no, valor
  `null`. Con el defecto presente, `script` con expresión suelta devolvería
  `(sin valor)` y el test nuevo fallaría.

Escenarios de regresión en `BrowserToolTest` (modo estricto activado):
expresión suelta (`navigator.userAgent`) → valor, no `(sin valor)`; `return`
explícito → valor; `code:"arguments[0]"` con `args:[7]` → el script enviado
contiene el envoltorio con `.apply(null, arguments)` y no hay error.
Nota: el driver sintético no ejecuta JS, así que el valor real de `arguments`
se verifica por estructura del script enviado; la comprobación de valor se
completa en smoke con driver real (fuera de los tests offline).

### D4: Descripción del parámetro `code`

La descripción del parámetro `code` en `inputSchema()` (BrowserTool.java:125-126)
pasa a: «Código JavaScript a ejecutar (script); basta una expresión final o un
return explícito». Orienta al modelo LLM que consume la herramienta.

## Risks / Trade-offs

- [Riesgo] El envoltorio aparece en las pilas de error de JS (el mensaje del
  driver apunta al código envuelto). → Mitigación: el mensaje de error sigue
  incluyendo el texto del usuario; no se cambia el formato de error.
- [Riesgo] `arguments.callee` (u otros alias) en código estricto cambia de
  identidad al cruzar la IIFE. → Mitigación: `callee` está prohibido en modo
  estricto y no es idiomático en scripts de página; se documenta como
  limitación aceptada.
- [Trade-off] El modo estricto del fake driver detecta `return` por substring
  (naive), no por parsing. → Aceptado: es una aproximación de test; el
  contrato real lo define el driver W3C y el modo estricto solo se activa en
  los tests nuevos.
- [Riesgo] Scripts con `})()` dentro de cadenas literales. → Sin impacto: el
  envoltorio no parsea el código del usuario; el driver lo parsea con una
  sola capa de función más, y la validez como cuerpo de función se conserva.
- Sin dependencias nuevas (build offline intacto), sin I/O adicional: no hay
  impacto en el bucle monohilo ni en stdout/stderr (solo concatenación de
  strings en proceso).

## Migration Plan

Sin migración: compatible hacia atrás. Scripts con `return` explícito
comportan idéntico; scripts con expresión suelta pasan de `(sin valor)`
silencioso a devolver su valor (el fix). Rollback: revertir la línea del
envoltorio en `BrowserTool.script`.
