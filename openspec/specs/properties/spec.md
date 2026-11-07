# Herramienta Ficheros de Configuración (properties)

## Purpose
Lectura y escritura de ficheros de configuración .properties, .ini y .env, expuestos como herramienta `properties`.

## Requirements

### Requirement: Lectura de ficheros de configuración
La acción `read` SHALL listar las parejas clave/valor del fichero (con su sección en el caso de .ini), acotadas a 500 claves con aviso de truncamiento, y SHALL detectar el formato por la extensión (.properties, .ini, .env) o por el argumento `format`. (Requirement nuevo — propuesta add-tool-suite; convención de línea base de salidas acotadas: diagnóstico §1.)

#### Scenario: fichero .properties
- **WHEN** se invoca `read` sobre un fichero .properties
- **THEN** la respuesta es una tabla de clave/valor con el número de línea de cada pareja

#### Scenario: .ini con secciones
- **WHEN** se invoca `read` sobre un .ini con cabeceras de sección
- **THEN** las parejas se muestran agrupadas por su sección

#### Scenario: formato no reconocido
- **WHEN** la extensión no es reconocida y no se indica `format`
- **THEN** el resultado es `isError:true` sugiriendo el argumento `format`

### Requirement: Escritura y borrado de claves
Las acciones `set` y `delete` SHALL insertar o reemplazar una clave (con sección opcional en el caso de .ini) y eliminar una clave, respectivamente, preservando el orden y los comentarios del fichero en la medida de lo posible, y `delete` SHALL responder de forma idempotente si la clave no existe. (Requirement nuevo — propuesta add-tool-suite; convención de línea base: spec file, «Borrado» (idempotencia).)

#### Scenario: upsert de clave
- **WHEN** se invoca `set` sobre una clave ya existente
- **THEN** el valor se reemplaza en su sitio y el resto del fichero se conserva

#### Scenario: borrado de clave inexistente
- **WHEN** se invoca `delete` sobre una clave que no existe
- **THEN** la respuesta indica que no había nada que borrar (no es un error)
