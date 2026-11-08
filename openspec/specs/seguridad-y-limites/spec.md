# Seguridad, límites y canal de protocolo

## Purpose
Define las garantías operativas comunes a todo el servidor: canal stdout exclusivo del protocolo, logs en stderr, codificación UTF-8, límites de salida por herramienta, procesamiento secuencial y el alcance de desarrollo local de las herramientas de alto privilegio (riesgos aceptados DEC-4 / R-01…R-04).

## Requirements

### Requirement: Canal stdout exclusivo
El stdout SHALL reservarse exclusivamente a mensajes JSON-RPC del protocolo MCP; toda salida de logs, errores o depuración SHALL ir a stderr.

#### Scenario: logs en stderr
- **WHEN** el servidor inicia y finaliza
- **THEN** stdout solo contiene mensajes JSON-RPC y stderr contiene las líneas "[MCP] Servidor iniciando..." y "[MCP] Servidor finalizado."

### Requirement: Codificación UTF-8 del protocolo
El servidor SHALL forzar UTF-8 en stdout y stderr para que los mensajes de protocolo y los resultados de las herramientas sean legibles con acentos y caracteres Unicode.

#### Scenario: respuesta con acentos
- **WHEN** una herramienta devuelve texto con acentos
- **THEN** los bytes en stdout son UTF-8 válido

### Requirement: Límites de salida por herramienta
El servidor SHALL acotar las salidas: `file` read 2 MB y búsqueda 500 ficheros/200 líneas; `shell` 300 s y 50 000 caracteres; `pdf` 100 000 caracteres/200 coincidencias; `excel` 200 filas/256 columnas/100 coincidencias; `word` 100 000 caracteres/200 coincidencias.

#### Scenario: truncado con aviso
- **WHEN** una salida supera su límite
- **THEN** se devuelve el contenido acotado con un aviso explícito del límite alcanzado

### Requirement: Procesamiento secuencial
El servidor SHALL procesar las peticiones de stdin de forma secuencial y bloqueante: una `tools/call` impide atender otras hasta terminar (bucle monohilo de línea base).

#### Scenario: petición larga bloquea
- **WHEN** una `tools/call` de `shell` con timeout largo está en curso
- **THEN** las peticiones siguientes esperan a su finalización

### Requirement: Alcance de desarrollo local
Las herramientas de alto privilegio (`shell`, `file`, `sqlite`, `process`, `service`, `registry`) SHALL operar sin sandbox, allow-lists ni aislamiento de rutas, con los permisos del usuario del servidor; este alcance (riesgos R-01…R-04, extendido a las herramientas de sistema por la propuesta add-tool-suite) es explícitamente aceptado para uso local de desarrollo (DEC-4, ampliado por add-tool-suite) y cualquier cambio de alcance requerirá una propuesta explícita.

#### Scenario: acceso a rutas arbitrarias
- **WHEN** el cliente indica una ruta fuera del directorio del servidor
- **THEN** la operación se permite (alcance aceptado)

#### Scenario: operación de sistema sin privilegios
- **WHEN** `service stop` o `process kill` no puede completarse por falta de privilegios
- **THEN** el resultado es `isError:true` con un mensaje claro (el alcance sin sandbox se mantiene, DEC-4)

### Requirement: Mensajes de error
Los errores de herramienta SHALL incluir el mensaje de la excepción (con las rutas y detalles que esta contenga), como comportamiento de línea base aceptado en contexto local (R-09).

#### Scenario: error con ruta
- **WHEN** una operación falla por ruta no existente
- **THEN** el mensaje del error incluye la ruta indicada

### Requirement: Límites de líneas y entradas de las herramientas de add-tool-suite
El servidor SHALL acotar las salidas de las herramientas nuevas por número de líneas o entradas: `git` 2000 líneas, `diff` 2000 líneas, `csv` 500 filas, `properties` 500 claves, `process` 500 entradas, `registry` 200 entradas y 200 caracteres por valor, `service` 200 entradas, `zip` 500 entradas y `maven` 300 s de timeout. (Propuesta add-tool-suite; convención de línea base de salidas acotadas: diagnóstico §1.)

#### Scenario: truncado con aviso
- **WHEN** una salida de una herramienta nueva supera su límite de líneas o entradas
- **THEN** se devuelve el contenido acotado con un aviso explícito del límite alcanzado

### Requirement: Límites de caracteres de las herramientas de add-tool-suite
El servidor SHALL acotar las salidas de las herramientas nuevas por número de caracteres: `maven` 50 000, `clipboard` 100 000, `xml` 100 000, `json` 100 000, `encoding` 50 000 y `template` 100 000. (Propuesta add-tool-suite; convención de línea base de salidas acotadas: diagnóstico §1.)

#### Scenario: truncado con aviso
- **WHEN** la salida de `json`, `xml` o `template` supera los 100 000 caracteres
- **THEN** se devuelve el contenido acotado con un aviso explícito del límite alcanzado

### Requirement: Límite de salida de la herramienta ocr
El servidor SHALL acotar la salida de la herramienta `ocr` (acciones `image` y `pdf`) a 100 000 caracteres, devolviendo el contenido acotado con un aviso explícito del límite alcanzado. (Requirement nuevo — propuesta add-ocr-tool; convención de salidas acotadas: diagnóstico §1 y spec seguridad-y-limites «Límites de salida por herramienta».)

#### Scenario: truncado con aviso
- **WHEN** el texto reconocido de `image` o `pdf` supera los 100 000 caracteres
- **THEN** se devuelve el contenido acotado con un aviso explícito del límite alcanzado
