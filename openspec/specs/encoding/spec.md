# Herramienta Codificaciones (encoding)

## Purpose
Conversiones de codificación (Base64, URL, hex, charsets) sobre texto o ficheros, expuestas como herramienta `encoding`.

## Requirements

### Requirement: Base64, URL y hex
Las acciones `base64`, `url` y `hex` SHALL codificar o decodificar texto (y `base64`/`hex`, además, un fichero indicado por `path`), y SHALL responder `isError:true` con un mensaje claro cuando la entrada no es válida para decodificar. (Requirement nuevo — propuesta add-tool-suite.)

#### Scenario: round-trip base64 con acentos
- **WHEN** se codifica texto con acentos con `base64 encode` y luego se decodifica
- **THEN** el texto final es idéntico al original (UTF-8)

#### Scenario: base64 inválido
- **WHEN** `base64 decode` recibe una cadena con caracteres no válidos
- **THEN** el resultado es `isError:true` indicando el error de decodificación

### Requirement: Conversión de charsets
La acción `charset` SHALL convertir texto o un fichero del charset `from` al charset `to` (p. ej. windows-1252 → UTF-8), reportando los charsets usados, y SHALL responder `isError:true` cuando el charset no está soportado por el JVM o la secuencia no es válida en el charset origen. (Requirement nuevo — propuesta add-tool-suite; relacionado con el defecto de línea base D-04, mojibake de `shell`, diagnóstico §2.3.)

#### Scenario: windows-1252 a UTF-8
- **WHEN** se invoca `charset` con `from:windows-1252, to:UTF-8`
- **THEN** la respuesta es el texto re-codificado en UTF-8 e indica los charsets usados

#### Scenario: charset no soportado
- **WHEN** `from` o `to` no es un charset disponible en el JVM
- **THEN** el resultado es `isError:true` indicando el charset no soportado

### Requirement: Salida acotada
La salida de `base64`, `url`, `hex` y `charset` SHALL acotarse a 50 000 caracteres con aviso de truncamiento. (Requirement nuevo — propuesta add-tool-suite; convención de línea base de límites de `shell`: diagnóstico §1.)

#### Scenario: salida larga
- **WHEN** la salida codificada supera los 50 000 caracteres
- **THEN** la salida se trunca con aviso explícito del límite
