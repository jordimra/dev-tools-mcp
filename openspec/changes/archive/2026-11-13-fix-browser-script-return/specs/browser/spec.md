# Spec Delta

## MODIFIED Requirements

### Requirement: Ejecución de JavaScript
La acción `script` con `code` SHALL ejecutar JavaScript síncrono en el
contexto de la página de la sesión indicada, con argumentos opcionales
`args` (valores primitivos) expuestos al código vía `arguments`. El código
se compila como cuerpo de función: una expresión suelta final (sin
`return`) SHALL devolver su valor y los `return` explícitos SHALL ser
legales. El resultado serializable SHALL devolverse como texto (JSON si no
es cadena), acotado según seguridad-y-limites. Un error de JavaScript o de
evaluación SHALL responder `isError:true` con el mensaje del error.
(Requirement modificado — origen: propuesta add-browser-control DEC-B1;
defecto observado: la expresión suelta se descartaba en silencio porque W3C
exige `return` explícito y `W3cClient` envía el código tal cual,
W3cClient.java:210-218.)

#### Scenario: script con valor de retorno
- **WHEN** se invoca `script` con código que devuelve una expresión
- **THEN** la respuesta incluye el valor devuelto

#### Scenario: expresión suelta sin return
- **WHEN** se invoca `script` con una expresión suelta sin instrucción `return` (p. ej. `navigator.userAgent`)
- **THEN** la respuesta incluye el valor de la expresión y no es `(sin valor)`

#### Scenario: return explícito
- **WHEN** se invoca `script` con código que contiene un `return` explícito
- **THEN** la respuesta incluye el valor del `return`

#### Scenario: argumentos vía arguments
- **WHEN** se invoca `script` con `code:"arguments[0] + arguments[1]"` y `args:[1, 2]`
- **THEN** la respuesta incluye el valor `3`

#### Scenario: error de JavaScript
- **WHEN** el código lanza una excepción de JavaScript
- **THEN** la respuesta es `isError:true` con el mensaje del error de JS
