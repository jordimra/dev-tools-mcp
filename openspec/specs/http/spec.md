# http Specification

## Purpose
Cliente HTTP no interactivo expuesto como herramienta `http` en el servidor
MCP: peticiones puntuales por métodos REST (con headers, cuerpo y timeout) y
descarga a fichero local, con validación de URL, salidas acotadas y errores
claros (propuesta add-http-tool).

## Requirements

### Requirement: Acción request
La herramienta `http` SHALL exponer la acción `request` con `method` (enum `GET`, `POST`, `PUT`, `PATCH`, `DELETE`, `HEAD`), `url`, `headers` (objeto opcional) y `body` (texto opcional, solo en métodos con cuerpo), y SHALL devolver el código HTTP, los encabezados y el cuerpo de la respuesta. `GET` y `HEAD` no envían cuerpo por defecto; `HEAD` no devuelve cuerpo. (Requirement nuevo — propuesta add-http-tool; límite de cuerpo: spec seguridad-y-limites.)

#### Scenario: GET exitoso
- **WHEN** se invoca `request` con `method:GET` sobre una URL que responde 200
- **THEN** la respuesta contiene el código 200, los encabezados de la respuesta y el cuerpo

#### Scenario: POST con cuerpo
- **WHEN** se invoca `request` con `method:POST`, `body` y `headers` con `Content-Type`
- **THEN** la petición se envía con el cuerpo y los encabezados indicados y se devuelve la respuesta recibida

#### Scenario: GET y HEAD sin cuerpo
- **WHEN** se invoca `request` con `method:GET` o `method:HEAD` sin `body`
- **THEN** la petición se envía sin cuerpo

#### Scenario: HEAD sin cuerpo de respuesta
- **WHEN** se invoca `request` con `method:HEAD` sobre una URL que respondería con cuerpo
- **THEN** la respuesta contiene el código y los encabezados, sin cuerpo

### Requirement: Timeout de petición
La acción `request` SHALL aceptar `timeout_seconds` (defecto 30, máximo 120; valores superiores acotados a 120). Si el servidor no responde dentro del límite, la acción SHALL responder `isError:true` indicando timeout de la petición, sin interrumpir el servidor. (Requirement nuevo — propuesta add-http-tool; patrón: spec browser «Navegación», DEC-B1.)

#### Scenario: timeout por defecto
- **WHEN** se invoca `request` sin `timeout_seconds` contra una URL que no responde en 30 segundos
- **THEN** la respuesta es `isError:true` indicando timeout de la petición y el servidor sigue sirviendo peticiones

#### Scenario: timeout_seconds sobre el máximo
- **WHEN** se invoca `request` con `timeout_seconds:300`
- **THEN** la petición se realiza con el límite de 120 segundos

### Requirement: Validación de URL y errores de red
Las acciones `request` y `download` SHALL aceptar únicamente `url` con esquema
`http` o `https`, y ante fallos de resolución DNS, establecimiento de
conexión, handshake TLS o respuesta tardía SHALL responder `isError:true` con
un mensaje claro indicando el tipo de fallo, sin interrumpir el servidor.
(Requirement nuevo — propuesta add-http-tool; semántica de errores a nivel
de herramienta: línea base, diagnóstico §2.1 P-05.)

#### Scenario: esquema no soportado
- **WHEN** se invoca `request` con `url:"ftp://host/f"`
- **THEN** la respuesta es `isError:true` indicando que solo se aceptan `http`/`https`

#### Scenario: fallo de DNS o de conexión
- **WHEN** se invoca `request` con una URL cuyo host no se resuelve o rechaza la conexión
- **THEN** la respuesta es `isError:true` con un mensaje claro de fallo de DNS o de conexión y el servidor sigue sirviendo peticiones

#### Scenario: fallo TLS
- **WHEN** se invoca `request` con una URL `https` cuyo certificado no es validable
- **THEN** la respuesta es `isError:true` con un mensaje claro de fallo TLS

### Requirement: Cuerpo de respuesta acotado
El cuerpo de la respuesta de `request` SHALL acotarse a 64 KB (65 536 bytes),
devolviendo el contenido acotado con un aviso explícito del límite
alcanzado. (Requirement nuevo — propuesta add-http-tool; convención de
salidas acotadas: spec seguridad-y-limites «Límites de salida por
herramienta».)

#### Scenario: cuerpo dentro del límite
- **WHEN** el cuerpo de la respuesta es menor que 65 536 bytes
- **THEN** se devuelve el cuerpo completo sin aviso

#### Scenario: cuerpo truncado
- **WHEN** el cuerpo de la respuesta supera los 65 536 bytes
- **THEN** se devuelve el contenido acotado a 65 536 bytes con un aviso explícito del límite de 64 KB alcanzado

### Requirement: Descarga a fichero local
La herramienta `http` SHALL exponer la acción `download` con `url` y `path` (destino): creará los directorios intermedios de `path` (patrón `file write`, línea base), devolverá la ruta guardada y el tamaño en bytes, y rechazará las descargas que superen 128 MB (134 217 728 bytes) respondiendo `isError:true` indicando el límite, sin dejar fichero parcial. (Requirement nuevo — propuesta add-http-tool; límite: spec seguridad-y-limites.)

#### Scenario: descarga con directorios intermedios
- **WHEN** se invoca `download` con un `path` que incluye directorios que no existen
- **THEN** se crean los directorios y la respuesta incluye la ruta guardada y el tamaño en bytes

#### Scenario: descarga sobre el límite
- **WHEN** se invoca `download` sobre un recurso mayor que 134 217 728 bytes
- **THEN** la respuesta es `isError:true` indicando el límite de 128 MB y no queda fichero parcial en el destino

#### Scenario: descarga de recurso inexistente
- **WHEN** se invoca `download` sobre una URL que responde 404
- **THEN** la respuesta es `isError:true` indicando el código HTTP 404
