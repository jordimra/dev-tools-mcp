# Design

## Context

El cambio archivado `2026-11-13-fix-browser-script-return` documentó e
implementó el envoltorio IIFE (su D2): `return (function(){<code>}).apply(
null, arguments)`. La prueba E2E con Chrome real demostró que no satisface
el escenario «expresión suelta sin return»: `(function(){navigator.userAgent}
).apply(null, arguments)` devuelve `undefined`, porque el cuerpo de bloque de
una función NO retorna implícitamente la última expresión (eso solo ocurre
en flechas con cuerpo de expresión). La justificación del D2 anterior («la
expresión suelta final devuelve su valor por el return externo») era un
error semántico: el `return` externo devuelve el **resultado de la llamada**
a la IIFE, que es `undefined`. El contrato observable del requirement
«Ejecución de JavaScript» (spec `browser`) se mantiene: lo que cambia es el
mecanismo.

## Goals / Non-Goals

**Goals:**
- Que una expresión suelta (y el código multi-sentencia con expresión final)
  devuelva su valor.
- Que el `return` explícito a nivel superior siga siendo legal.
- Que `arguments` (los `args` W3C) siga siendo accesible desde el código del
  usuario.
- Una única ejecución del código del usuario (sin duplicar efectos
  secundarios).

**Non-Goals:**
- No tocar `W3cClient` (su contrato de cliente W3C fiel se preserva).
- Sin scripts asíncronos/Promises ni args no primitivos.

## Decisions

### D1: Envoltorio `eval` + fallback IIFE solo para `return` a nivel superior

```js
return (function(){
  try { return eval("<código como literal JSON>"); }
  catch (e) {
    if (e instanceof SyntaxError && /return/.test(e.message))
      return (function(){ <código tal cual> }).apply(null, arguments);
    throw e;
  }
})()
```

- El `eval` **directo** compila el código en el ámbito de la función que
  envuelve W3C: devuelve el **valor de completado** de la última sentencia
  (semántica REPL: `navigator.userAgent` → UA; `var x = 1;\nx` → `1`;
  `x = 1` → `1`) y el código accede a `arguments` (los args W3C) sin
  sombreado.
- Un `return` a nivel superior es un `SyntaxError` («Illegal return
  statement» en V8; «return outside of function» en SpiderMonkey) lanzado al
  evaluar, **antes de ejecutar ninguna sentencia** → el fallback IIFE (el
  mecanismo D2 del cambio anterior, válido para este caso) lo ejecuta como
  cuerpo de función reenviando `arguments` con `.apply(null, arguments)`.
- Los errores reales (TypeError, errores lanzados por el usuario, …) no son
  `SyntaxError` con «return» en el mensaje → se re-lanzan sin segunda
  ejecución del código.

Alternativas descartadas:

- IIFE `return (function(){<code>}).apply(null, arguments)` (D2 del cambio
  anterior): devuelve `undefined` para expresiones sueltas (cuerpo de bloque).
  Descartada: defecto demostrado en E2E.
- Flecha con cuerpo de expresión `(...a) => (<code>)`: código multi-sentencia
  → SyntaxError.
- Anteponer `return ` si el código no contiene `return`: los tres defectos
  documentados en el design del cambio anterior (SyntaxError en código
  basado en sentencias, falsos positivos del detector, no cubre
  multi-sentencia).
- Doble envío (script tal cual; si falla, envoltorio): duplica la ejecución
  de efectos secundarios y añade un ida-y-vuelta por comando.

### D2: Soporte de tests — extracción del código del usuario en el fake

El envoltorio contiene los literales `return` y `throw e`: las reglas por
substring de `FakeWebDriver` (`contains("throw")` → error «boom») se
disparaban con cualquier `script`. `FakeWebDriver.userCodeOf(script)`
extrae el código del usuario del literal dentro de `return eval("...")`
(unescape manual de `\" \\ \n \t \r \uXXXX`); las reglas de contenido
(«throw», «num») se aplican al código extraído y la regla de retorno estricto
sigue aplicándose al script completo (el envoltorio contiene siempre
`return`, igual que en el driver real). El fake no ejecuta JS: el valor real
de las expresiones se verifica en el E2E con driver real (fuera de los tests
offline), como ya hacía el cambio anterior.

### D3: Helper `stringLiteral(String)`

Coda el código del usuario como literal de string JSON (Jackson
`writeValueAsString`): comillas, backslashes y `\uXXXX` quedan escapados y
son seguros dentro del envoltorio. Alternativa descartada: escape manual
(riesgo de casos omitidos) o marcador de posición (acopla el formato del
envoltorio a la implementación de la codificación).

## Risks / Trade-offs

- [Riesgo] Detección del `return` ilegal vía `/return/.test(e.message)`:
  depende del mensaje del motor del driver. Mitigación: el filtro principal
  es `e instanceof SyntaxError` (los errores reales del usuario son otros
  tipos); el regex solo exige la palabra «return» y cubre V8 y SpiderMonkey.
- [Riesgo] Código que provoca un `SyntaxError` con «return» en el mensaje
  por otra causa (p. ej. un `eval` propio del usuario) → el fallback lo
  ejecuta como cuerpo de función; si era válido como script, el resultado
  puede diferir. Mitigación: caso de borde aceptado; el fallback solo se
  activa sobre `SyntaxError`.
- [Riesgo] `window.eval` sobreescrito por la página: el `eval` directo
  resuelve el identificador por la cadena de ámbitos y podría invocar la
  versión de la página. Mitigación: riesgo aceptado, coherente con la
  postura de seguridad por diseño del proyecto (herramientas de desarrollo
  local de confianza, sin sandbox — DEC-4 del diagnóstico). El `eval`
  indirecto `(0, eval)` se descarta porque ejecutaría en el ámbito global y
  rompería el acceso a `arguments`.
- [Riesgo] Las pilas de error de JS apuntan al envoltorio. Mitigación: el
  mensaje del driver sigue incluyendo el texto del usuario; no se cambia el
  formato de error (mismo trade-off que el cambio anterior).
- Sin dependencias nuevas (build offline intacto); sin I/O adicional: sin
  impacto en el bucle monohilo ni en stdout/stderr.

## Migration Plan

Sin migración: compatible hacia atrás. Scripts con `return` explícito:
comportamiento idéntico (vía el fallback IIFE). Expresiones sueltas: pasan
de `(sin valor)` (defecto del envoltorio IIFE) a devolver su valor (fix).
Rollback: revertir la línea del envoltorio y el helper `stringLiteral` en
`BrowserTool.script`, el assert en `BrowserToolTest` y `userCodeOf` en
`FakeWebDriver`.
