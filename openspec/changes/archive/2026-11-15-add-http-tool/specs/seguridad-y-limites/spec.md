# Spec Delta

## MODIFIED Requirements

### Requirement: Alcance de desarrollo local
Las herramientas de alto privilegio (`shell`, `file`, `sqlite`, `process`,
`service`, `registry`, `browser`, `http`) SHALL operar sin sandbox,
allow-lists ni aislamiento de rutas, con los permisos del usuario del
servidor. La herramienta `browser` navega a URLs arbitrarias (red saliente),
ejecuta JavaScript arbitrario en la página y devuelve el contenido de las
páginas al cliente, extendiendo los riesgos R-01…R-04 al contenido web
(inyección de prompt vía páginas cargadas, R-04). La herramienta `http`
realiza peticiones HTTP no interactivas a URLs arbitrarias (red saliente) y
devuelve el contenido de las respuestas al cliente, extendiendo los riesgos
R-01…R-04 al contenido HTTP devuelto (inyección de prompt vía respuestas de
API, R-04). Este alcance (extendido a `browser` por la propuesta
add-browser-control y a `http` por la propuesta add-http-tool) es
explícitamente aceptado para uso local de desarrollo (DEC-4, ampliado por
add-tool-suite) y cualquier cambio de alcance requerirá una propuesta
explícita. (Requirement modificado — propuesta add-browser-control; riesgo
R-04 extendido al contenido web. Requirement modificado — propuesta
add-http-tool: `http` añadido a la lista y riesgo extendido al contenido
HTTP devuelto.)

#### Scenario: acceso a rutas arbitrarias
- **WHEN** el cliente indica una ruta fuera del directorio del servidor
- **THEN** la operación se permite (alcance aceptado)

#### Scenario: operación de sistema sin privilegios
- **WHEN** `service stop` o `process kill` no puede completarse por falta de privilegios
- **THEN** el resultado es `isError:true` con un mensaje claro (el alcance sin sandbox se mantiene, DEC-4)

#### Scenario: navegación a URL arbitraria
- **WHEN** `browser open` indica una URL externa cualquiera
- **THEN** la navegación se permite (alcance aceptado) y el contenido de la página se devuelve al cliente como texto

#### Scenario: petición HTTP a URL arbitraria
- **WHEN** `http request` indica una URL externa cualquiera
- **THEN** la petición se permite (alcance aceptado) y el contenido de la respuesta se devuelve al cliente como texto

## ADDED Requirements

### Requirement: Límite de salida de la herramienta http
El servidor SHALL acotar las salidas de la herramienta `http`: el cuerpo de
`request` a 64 KB (65 536 bytes) con un aviso explícito del límite
alcanzado, y `download` rechazará las descargas que superen 128 MB
(134 217 728 bytes) respondiendo `isError:true` indicando el límite.
(Requirement nuevo — propuesta add-http-tool; convención de salidas
acotadas: spec seguridad-y-limites «Límites de salida por herramienta» y
«Límite de tamaño de entrada de las herramientas .COM».)

#### Scenario: cuerpo truncado
- **WHEN** el cuerpo de la respuesta de `request` supera los 65 536 bytes
- **THEN** se devuelve el contenido acotado con un aviso del límite alcanzado

#### Scenario: descarga mayor de 128 MB
- **WHEN** `download` intenta guardar un recurso mayor que 134 217 728 bytes
- **THEN** el resultado es `isError:true` indicando el límite de 128 MB