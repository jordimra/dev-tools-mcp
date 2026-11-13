# Spec Delta

## MODIFIED Requirements

### Requirement: Alcance de desarrollo local
Las herramientas de alto privilegio (`shell`, `file`, `sqlite`, `process`,
`service`, `registry`, `browser`) SHALL operar sin sandbox, allow-lists ni
aislamiento de rutas, con los permisos del usuario del servidor. La
herramienta `browser` navega a URLs arbitrarias (red saliente), ejecuta
JavaScript arbitrario en la página y devuelve el contenido de las páginas al
cliente, extendiendo los riesgos R-01…R-04 al contenido web (inyección de
prompt vía páginas cargadas, R-04). Este alcance (extendido a `browser` por
la propuesta add-browser-control) es explícitamente aceptado para uso local
de desarrollo (DEC-4, ampliado por add-tool-suite) y cualquier cambio de
alcance requerirá una propuesta explícita. (Requirement modificado —
propuesta add-browser-control; riesgo R-04 extendido al contenido web.)

#### Scenario: acceso a rutas arbitrarias
- **WHEN** el cliente indica una ruta fuera del directorio del servidor
- **THEN** la operación se permite (alcance aceptado)

#### Scenario: operación de sistema sin privilegios
- **WHEN** `service stop` o `process kill` no puede completarse por falta de privilegios
- **THEN** el resultado es `isError:true` con un mensaje claro (el alcance sin sandbox se mantiene, DEC-4)

#### Scenario: navegación a URL arbitraria
- **WHEN** `browser open` indica una URL externa cualquiera
- **THEN** la navegación se permite (alcance aceptado) y el contenido de la página se devuelve al cliente como texto

## ADDED Requirements

### Requirement: Límite de salida de la herramienta browser
El servidor SHALL acotar las salidas de la herramienta `browser`: `source` y
`script` a 100 000 caracteres, `text` de elemento a 10 000 caracteres y
`find` a 50 elementos con el texto de cada elemento acotado a 100
caracteres, devolviendo el contenido acotado con un aviso explícito del
límite alcanzado. (Requirement nuevo — propuesta add-browser-control;
convención de límites por herramienta: spec seguridad-y-limites «Límite de
salida de la herramienta ocr».)

#### Scenario: source truncado
- **WHEN** la salida de `source` supera los 100 000 caracteres
- **THEN** se devuelve el contenido acotado con un aviso del límite alcanzado

#### Scenario: find acotado
- **WHEN** `find` coincide con más de 50 elementos
- **THEN** se devuelven los 50 primeros con un aviso de truncamiento

#### Scenario: texto de elemento acotado
- **WHEN** el texto visible de un elemento supera los 10 000 caracteres
- **THEN** `text` devuelve el contenido acotado con un aviso del límite alcanzado
