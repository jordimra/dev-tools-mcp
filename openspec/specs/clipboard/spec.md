# Herramienta Portapapeles (clipboard)

## Purpose
Lectura y escritura de texto del portapapeles de Windows desde el agente, expuestas como herramienta `clipboard`.

## Requirements

### Requirement: Lectura del portapapeles
La acción `get` SHALL devolver el contenido de texto del portapapeles de Windows, acotado a 100 000 caracteres con aviso de truncamiento, y SHALL indicar que el portapapeles está vacío (sin error) cuando no contiene contenido. (Requirement nuevo — propuesta add-tool-suite; convención de línea base de salidas acotadas: diagnóstico §1.)

#### Scenario: contenido de texto
- **WHEN** el portapapeles contiene texto y se invoca `get`
- **THEN** la respuesta es el texto del portapapeles

#### Scenario: portapapeles vacío
- **WHEN** el portapapeles no contiene contenido
- **THEN** la respuesta indica que el portapapeles está vacío (no es un error)

#### Scenario: contenido no textual
- **WHEN** el portapapeles contiene únicamente una imagen y se invoca `get`
- **THEN** el resultado es `isError:true` indicando que el contenido no es texto

### Requirement: Escritura en el portapapeles
La acción `set` SHALL reemplazar el contenido del portapapeles con el texto del argumento `text` y SHALL reportar el número de caracteres escritos. (Requirement nuevo — propuesta add-tool-suite.)

#### Scenario: escritura con acentos
- **WHEN** se invoca `set` con `text:"hola áéíóú ñ"`
- **THEN** la respuesta indica los caracteres escritos y una `get` posterior devuelve el texto idéntico en UTF-8

#### Scenario: argumento ausente
- **WHEN** se invoca `set` sin el argumento `text`
- **THEN** el resultado es `isError:true` indicando el argumento que falta (convención de línea base: diagnóstico §2.1, P-09)

### Requirement: Portabilidad
En sistemas operativos sin portapapeles de texto soportado, las acciones SHALL responder `isError:true` con un mensaje indicando que el SO no está soportado. (Requirement nuevo — propuesta add-tool-suite; config: Windows-first, código portable.)

#### Scenario: SO no soportado
- **WHEN** se invoca `get` en un sistema sin portapapeles de texto soportado
- **THEN** el resultado es `isError:true` indicando que el SO no está soportado
