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

### Requirement: Límite de tamaño de entrada de las herramientas .COM
El servidor SHALL rechazar la entrada de `disasm_com`, `cfg_com`, `annotate_dos_calls` y `string_scan` cuando el binario (por `path` o `bytes_b64`) supere 64 KB (65 536 bytes), respondiendo `isError:true` indicando el tamaño máximo. (Requirement nuevo — propuesta add-com-analysis-tools; convención de límites por herramienta: diagnóstico §1 y spec seguridad-y-limites «Límites de salida por herramienta».)

#### Scenario: binario mayor de 64 KB
- **WHEN** la entrada por `path` o `bytes_b64` supera 65 536 bytes
- **THEN** el resultado es `isError:true` indicando el tamaño máximo de 64 KB

### Requirement: Límites de recorrido de disasm_com y cfg_com
El servidor SHALL acotar `disasm_com` a 2 000 instrucciones por defecto (tope 10 000) y `cfg_com` a 256 bloques por defecto (tope 1 024), 20 000 instrucciones desensambladas y profundidad de llamada 8 (tope 32). El excedente SHALL producir la salida acotada con aviso explícito de truncamiento. (Requirement nuevo — propuesta add-com-analysis-tools; convención: spec seguridad-y-limites «Límites de líneas y entradas de las herramientas de add-tool-suite».)

#### Scenario: más bloques que el máximo
- **WHEN** el grafo de `cfg_com` supera `max_blocks`
- **THEN** la respuesta contiene el grafo parcial con un aviso explícito de truncamiento

### Requirement: Límite de recorrido de string_scan
El servidor SHALL acotar `string_scan` a 500 cadenas por defecto (tope 5 000), produciendo la salida acotada con aviso explícito de truncamiento al excederlo. (Requirement nuevo — propuesta add-com-analysis-tools; convención: spec seguridad-y-limites «Límites de líneas y entradas de las herramientas de add-tool-suite».)

#### Scenario: más cadenas que el máximo
- **WHEN** `string_scan` detecta más de `max_strings` cadenas
- **THEN** la respuesta contiene las primeras `max_strings` con aviso de truncamiento

### Requirement: Límite de salida de las herramientas .COM
El servidor SHALL acotar la salida de texto de `disasm_com` (listado desensamblado) a 100 000 caracteres, devolviendo el contenido acotado con un aviso explícito del límite alcanzado. (Requirement nuevo — propuesta add-com-analysis-tools; convención: spec seguridad-y-limites «Límite de salida de la herramienta ocr».)

#### Scenario: truncado con aviso
- **WHEN** el listado de `disasm_com` supera 100 000 caracteres
- **THEN** se devuelve el contenido acotado con un aviso explícito del límite alcanzado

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

### Requirement: Límite temporal del motor OCR
El servidor SHALL limitar cada ejecución del motor OCR externo (`tesseract`) a 120 segundos: al exceder el límite, el proceso se terminará y la acción `image` o `pdf` responderá `isError:true` indicando el timeout, sin interrumpir el proceso del servidor. (Requirement nuevo — propuesta fix-ocr-spec-alignment; convención: límites por herramienta de esta spec y diagnóstico §4 R-06. La línea base ejecutaba `tesseract` con `waitFor()` sin timeout, `OcrTool.ocrReadImage`.)

#### Scenario: el motor excede el tiempo límite
- **WHEN** `tesseract` no termina en 120 segundos durante `image` o `pdf`
- **THEN** el resultado es `isError:true` indicando el timeout de OCR y el servidor sigue sirviendo peticiones

#### Scenario: limpieza del temporal
- **WHEN** el OCR de una página de PDF completa (con éxito o con timeout)
- **THEN** el PNG temporal de esa página no queda en el sistema de ficheros

### Requirement: Registro de peticiones
El servidor SHALL registrar en stderr, por cada `tools/call` atendido, el nombre de la herramienta, la duración en milisegundos y el resultado (éxito o error), sin escribir nada en stdout (canal exclusivo del protocolo, requirement «Canal stdout exclusivo»). (Requirement nuevo — propuesta add-request-logging-smoke; la línea base solo registraba los errores de herramienta en stderr, `ToolAdapter`.)

#### Scenario: petición registrada en stderr
- **WHEN** el cliente invoca `echo` con éxito
- **THEN** stderr contiene una línea con el nombre de la herramienta, la duración en ms y el resultado, y stdout solo contiene la respuesta JSON-RPC

#### Scenario: petición fallida registrada
- **WHEN** la herramienta lanzada responde con error
- **THEN** stderr registra la herramienta y el resultado de error (el mensaje ya se devuelve al cliente como `isError:true`)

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

### Requirement: Límite temporal de la conversión PDF
El servidor SHALL limitar cada ejecución del convertidor externo LibreOffice (acción `convert` de la herramienta `pdf`) a 120 segundos: al exceder el límite (o el `timeout_ms` indicado, máximo 120 000 ms), el proceso se termina y `convert` responde `isError:true` indicando el timeout, sin interrumpir el proceso del servidor. (Requirement nuevo — propuesta add-pdf-create; convención: requirement «Límite temporal del motor OCR» de esta spec; DEC-P3.)

#### Scenario: el convertidor excede el tiempo límite
- **WHEN** la conversión no termina en 120 segundos
- **THEN** el resultado es `isError:true` indicando el timeout de conversión y el servidor sigue sirviendo peticiones

#### Scenario: timeout_ms por encima del máximo
- **WHEN** se indica `timeout_ms` mayor que 120 000
- **THEN** el resultado es `isError:true` indicando el máximo permitido y no se inicia el proceso

### Requirement: Límites de la herramienta yaml
El servidor SHALL rechazar la entrada de `yaml` si el documento (por `yaml`
o `file`) supera 512 KB (524 288 caracteres), respondiendo `isError:true`
indicando el máximo; las salidas de `parse`, `format` y `query` SHALL
acotarse a 100 000 caracteres y `query` a 200 resultados, con aviso
explícito de truncamiento. (Requirement nuevo — propuesta add-yaml-tool;
convención: límites por herramienta de esta spec; cifras en design D3.)

#### Scenario: documento mayor de 512 KB
- **WHEN** la entrada por `yaml` o `file` supera 524 288 caracteres
- **THEN** el resultado es `isError:true` indicando el tamaño máximo de 512 KB

#### Scenario: salida truncada
- **WHEN** la salida de `parse` o `format` supera los 100 000 caracteres
- **THEN** se devuelve el contenido acotado con un aviso explícito del límite alcanzado

#### Scenario: query acotado
- **WHEN** `query` resuelve más de 200 resultados
- **THEN** la respuesta contiene los 200 primeros con un aviso de truncamiento

### Requirement: Límite de entrada de la herramienta markdown
El servidor SHALL rechazar la entrada de `markdown to_pdf` cuando el documento (por `content` o `path`) supere 200 000 caracteres, respondiendo `isError:true` indicando el máximo permitido y sin generar PDF, sin interrumpir el proceso del servidor. (Requirement nuevo — propuesta add-markdown-to-pdf; convención: límites por herramienta de esta spec; DEC-M4.)

#### Scenario: documento mayor de 200 000 caracteres
- **WHEN** `to_pdf` recibe un documento de más de 200 000 caracteres
- **THEN** el resultado es `isError:true` indicando el máximo de 200 000 caracteres y el servidor sigue sirviendo peticiones

#### Scenario: documento dentro del límite
- **WHEN** `to_pdf` recibe un documento de menos de 200 000 caracteres
- **THEN** la generación se procesa normalmente
