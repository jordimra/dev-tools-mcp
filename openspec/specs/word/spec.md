# Herramienta Word

## Purpose
Define la lectura y manipulación de documentos Word a través de la herramienta `word` (Apache POI): .docx con lectura y escritura, .doc solo lectura; creación, extracción de texto, secciones, tablas, búsqueda, reemplazo y añadido de párrafos, incluyendo las limitaciones documentadas (aplastado de runs, Q-05).

## Requirements

### Requirement: Creación de documentos
La acción `create` SHALL crear documentos `.docx` con título opcional (encabezado Heading1) y párrafos con estilo (por defecto Normal); sobre fichero existente sin `overwrite` SHALL responder error; para `.doc` SHALL responder no soportado.

#### Scenario: creación .docx con título
- **WHEN** se crea un `.docx` con título y 2 párrafos
- **THEN** la respuesta indica el título y el número de párrafos

#### Scenario: creación .doc rechazada
- **WHEN** `create` apunta a un fichero `.doc`
- **THEN** el resultado es un error: la creación solo está soportada para .docx

### Requirement: Extracción de texto
La acción `extract_text` SHALL extraer el texto completo de `.docx` y `.doc`, truncado a `max_chars` (por defecto 100 000) con aviso.

#### Scenario: texto completo
- **WHEN** se extrae el texto de un `.docx`
- **THEN** la respuesta contiene el título y los párrafos en orden

### Requirement: Metadatos
La acción `info` SHALL reportar tamaño, formato, números de párrafos, tablas e imágenes, y las propiedades core/extendidas disponibles, para ambos formatos.

#### Scenario: info .docx
- **WHEN** se informa de un `.docx`
- **THEN** la respuesta incluye párrafos, tablas y las propiedades si existen

### Requirement: Estructura de secciones
La acción `list_sections` SHALL enumerar los párrafos de `.docx` con su estilo (con sangría por nivel de heading) y, para `.doc`, los párrafos sin información de estilo.

#### Scenario: secciones con estilos
- **WHEN** el documento tiene un Heading1 y párrafos Normal
- **THEN** cada línea muestra el índice, el estilo y el texto

### Requirement: Lectura de tablas
La acción `read_tables` SHALL extraer todas las tablas de `.docx` como texto alineado (celdas truncadas a 40 caracteres); para `.doc` SHALL responder un mensaje de no soportado.

#### Scenario: documento sin tablas
- **WHEN** el `.docx` no contiene tablas
- **THEN** la respuesta indica que el documento no contiene tablas

### Requirement: Búsqueda de texto
La acción `search` SHALL buscar el patrón (literal o regex) insensible a mayúsculas en párrafos y tablas, con contexto de 80 caracteres, limitada a 200 coincidencias.

#### Scenario: coincidencia en párrafo
- **WHEN** el patrón aparece en un párrafo
- **THEN** el resultado lo clasifica como `párr.N` con contexto

### Requirement: Reemplazo de texto
La acción `replace_text` SHALL reemplazar todas las ocurrencias en párrafos, tablas y encabezados/pies de `.docx`, reportar el conteo y guardar; para `.doc` SHALL responder no soportado. La sustitución conserva el estilo del primer run del párrafo (limitación documentada, Q-05).

#### Scenario: reemplazo con conteo
- **WHEN** el texto antiguo aparece una vez
- **THEN** la respuesta indica "1 sustitución(es)" y el documento se guarda

#### Scenario: reemplazo en .doc
- **WHEN** `replace_text` apunta a un `.doc`
- **THEN** el resultado es un error indicando que la escritura solo está soportada para .docx

### Requirement: Añadido de párrafos
La acción `append_text` SHALL añadir los párrafos indicados al final de un `.docx` con el estilo indicado (por defecto Normal) y guardar; para `.doc` SHALL responder no soportado.

#### Scenario: añadir párrafo
- **WHEN** se añade un párrafo a un `.docx`
- **THEN** la respuesta indica el número de párrafos añadidos

### Requirement: Guardado atómico
Las acciones de escritura de `word` (`replace_text`, `append_text` y `create` sobre `.docx`) SHALL guardar el documento de forma atómica mediante fichero temporal `<nombre>.mcp_tmp` y reemplazo: si el guardado falla, no SHALL quedar ningún fichero `.mcp_tmp` en el directorio y el documento original SHALL quedar intacto. (Requirement nuevo — propuesta fix-excel-word-tmp-cleanup: corrige el quirk Q-06 del diagnóstico §3, `WordTool.saveDocx` sin limpieza en fallo; convención: spec excel «Escritura de celdas y rangos».)

#### Scenario: guardado con éxito
- **WHEN** `replace_text` completa en un `.docx`
- **THEN** el documento se guarda y no queda fichero `.mcp_tmp`

#### Scenario: guardado fallido
- **WHEN** el reemplazo del documento falla durante una escritura
- **THEN** el resultado es `isError:true`, no queda `<nombre>.mcp_tmp` y el documento original conserva su contenido anterior
