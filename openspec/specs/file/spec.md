# Herramienta de ficheros

## Purpose
Define las operaciones de sistema de ficheros expuestas a través de la herramienta `file` (13 acciones), sus límites de salida, la semántica de búsqueda y los comportamientos congelados de la línea base (p. ej. sensibilidad a acentos en búsquedas, Q-01).

## Requirements

### Requirement: Lectura de ficheros
La acción `read` SHALL devolver el contenido del fichero con una cabecera de ruta, tamaño y número de líneas, y SHALL rechazar ficheros mayores de 2 MB y directorios.

#### Scenario: lectura con acentos
- **WHEN** se lee un fichero UTF-8 con acentos
- **THEN** la respuesta contiene la cabecera `--- <ruta> (<tamaño>, <n> líneas) ---` y el contenido idéntico

#### Scenario: fichero demasiado grande
- **WHEN** el fichero supera 2 MB
- **THEN** el resultado es un error indicando que es demasiado grande y sugiriendo `search_content`

### Requirement: Escritura y append
Las acciones `write` y `append` SHALL crear los directorios intermedios si no existen, y `append` SHALL preservar el contenido previo del fichero.

#### Scenario: write crea directorios intermedios
- **WHEN** `write` apunta a una ruta cuyo directorio no existe
- **THEN** se crea el directorio y el fichero, y la respuesta indica el tamaño escrito

#### Scenario: append conserva contenido
- **WHEN** `append` añade texto a un fichero existente
- **THEN** el contenido original se conserva y la respuesta indica el tamaño total resultante

### Requirement: Borrado
La acción `delete` SHALL eliminar ficheros y directorios vacíos; para directorios no vacíos SHALL requerir `recursive:true`; y SHALL responder de forma idempotente si la ruta no existe.

#### Scenario: directorio no vacío sin recursive
- **WHEN** se borra un directorio no vacío sin `recursive`
- **THEN** el resultado es un error sugiriendo `recursive: true`

#### Scenario: ruta inexistente
- **WHEN** se borra una ruta que no existe
- **THEN** la respuesta indica que no había nada que borrar (no es un error)

### Requirement: Movimiento y copia
Las acciones `move` y `copy` SHALL crear el directorio padre del destino si no existe y SHALL reemplazar el destino si existe.

#### Scenario: move sobre destino existente
- **WHEN** `move` apunta a un destino que ya existe
- **THEN** el destino es reemplazado y la respuesta indica origen y destino

### Requirement: Listado de directorios
La acción `list_dir` SHALL listar las entradas del directorio con directorios primero y orden alfabético insensible a mayúsculas, incluyendo tipo, tamaño y fecha de modificación.

#### Scenario: listado ordenado
- **WHEN** se lista un directorio con ficheros y subdirectorios
- **THEN** la tabla muestra primero las entradas DIR y después FILE, ordenadas alfabéticamente sin distinguir mayúsculas

### Requirement: Árbol de directorios
La acción `tree` SHALL producir un árbol recursivo limitado por `max_depth` (por defecto 4), mostrando los tamaños de fichero y marcando el truncamiento.

#### Scenario: límite de profundidad
- **WHEN** el árbol excede `max_depth`
- **THEN** se muestra el marcador de truncamiento y no se expanden niveles adicionales

### Requirement: Metadatos
La acción `file_info` SHALL devolver ruta absoluta, tipo, tamaño (si es fichero), fechas de creación, modificación y lectura, visibilidad, permisos de escritura y extensión.

#### Scenario: info de fichero
- **WHEN** se pide `file_info` de un fichero existente
- **THEN** la respuesta contiene todas las propiedades anteriores

### Requirement: Búsqueda de contenido
La acción `search_content` SHALL buscar el patrón (literal o regex) de forma insensible a mayúsculas en ficheros de texto, de forma recursiva por defecto, con límites de 500 ficheros y 200 coincidencias.

#### Scenario: coincidencia con línea
- **WHEN** el patrón literal aparece en una línea de un fichero
- **THEN** la coincidencia se devuelve como `<ruta>:<número de línea>:  <texto>`

#### Scenario: límite de coincidencias
- **WHEN** hay más de 200 coincidencias
- **THEN** se devuelven 200 y la respuesta avisa del límite alcanzado

### Requirement: Búsqueda de ficheros por nombre
La acción `find_files` SHALL buscar ficheros cuyo nombre coincida con el patrón: como texto literal por defecto, con glob (`*`, `?`) o como regex con `regex:true`.

#### Scenario: patrón parcial
- **WHEN** el patrón es un subtringo del nombre (p. ej. `filetest`)
- **THEN** el fichero `filetest.txt` aparece en los resultados

#### Scenario: glob (defecto D-02 de la línea base; DEC-2)
- **WHEN** el patrón es `*.txt`
- **THEN** todos los ficheros `.txt` del árbol aparecen en los resultados

#### Scenario: regex válida
- **WHEN** el patrón es `.*\.txt` con `regex:true`
- **THEN** los ficheros `.txt` aparecen en los resultados

### Requirement: Sustitución en fichero
La acción `replace_in_file` SHALL sustituir todas las ocurrencias del patrón (literal o regex) y SHALL reportar el número de sustituciones sin modificar el fichero si no hay coincidencias.

#### Scenario: sustitución con conteo
- **WHEN** el patrón literal aparece una vez
- **THEN** se escribe el fichero actualizado y la respuesta indica "1 sustitución(es) realizadas"

#### Scenario: sin coincidencias
- **WHEN** el patrón no existe en el fichero
- **THEN** el fichero no se modifica y la respuesta indica que el patrón no se encontró

### Requirement: Semántica de búsqueda
Las búsquedas de `file` (contenido y nombres) SHALL ser insensibles a mayúsculas y sensibles a acentos (comportamiento de línea base congelado, Q-01).

#### Scenario: búsqueda sensible a acentos
- **WHEN** el texto contiene `único` y se busca `unico` (sin acento)
- **THEN** no hay coincidencias
- **AND** la búsqueda de `único` (con acento) sí produce coincidencia
