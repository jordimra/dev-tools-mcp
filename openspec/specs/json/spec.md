# Herramienta JSON (json)

## Purpose
Parseo, consulta (JSONPath), validación (subconjunto de JSON Schema) y formateo de documentos JSON, expuestos como herramienta `json`.

## Requirements

### Requirement: Parseo y formateo
Las acciones `parse` y `format` SHALL verificar la validez del JSON y SHALL devolver una vista pretty-printed acotada a 100 000 caracteres con aviso de truncamiento, y SHALL reportar la posición del error cuando el documento no es JSON válido. (Requirement nuevo — propuesta add-tool-suite.)

#### Scenario: JSON válido
- **WHEN** se invoca `format` sobre un JSON válido
- **THEN** la respuesta es el documento pretty-printed (indentación 2)

#### Scenario: JSON inválido
- **WHEN** el documento tiene un error de sintaxis
- **THEN** el resultado es `isError:true` con la posición del error

### Requirement: Consultas JSONPath
La acción `jsonpath` SHALL evaluar el subconjunto documentado (raíz `$`, propiedades con punto, índices con corchetes, búsqueda recursiva con `..`, filtros simples `[?...]`) y SHALL devolver un array JSON de coincidencias, o un array vacío cuando no haya coincidencias. (Requirement nuevo — propuesta add-tool-suite; config: sin dependencias de runtime nuevas.)

#### Scenario: consulta por índice
- **WHEN** se invoca `jsonpath` con `$[0].nombre`
- **THEN** la respuesta es un array JSON con las coincidencias

#### Scenario: sin coincidencias
- **WHEN** la ruta no existe en el documento
- **THEN** la respuesta es un array vacío (no es un error)

#### Scenario: expresión no soportada
- **WHEN** la expresión usa sintaxis fuera del subconjunto documentado
- **THEN** el resultado es `isError:true` indicando que la expresión no está soportada

### Requirement: Validación de esquema (subconjunto)
La acción `validate` SHALL validar el documento contra un JSON Schema local usando el subconjunto documentado (type, required, properties, items, enum, minimum, maximum, minLength, maxLength, pattern) y SHALL listar las violaciones con el JSON pointer de cada una. (Requirement nuevo — propuesta add-tool-suite; JSON Schema completo fuera de alcance según la propuesta.)

#### Scenario: violación de required
- **WHEN** el documento omite una propiedad requerida por el esquema
- **THEN** el resultado es `isError:true` con el JSON pointer de la propiedad faltante

#### Scenario: documento válido
- **WHEN** el documento cumple el esquema
- **THEN** la respuesta indica que la validación fue exitosa
