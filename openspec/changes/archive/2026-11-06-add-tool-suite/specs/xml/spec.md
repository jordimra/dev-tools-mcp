# Spec Delta

## Purpose

Parseo, consulta (XPath), validación contra XSD y formateo de documentos XML, expuestos como herramienta `xml`.

## ADDED Requirements

### Requirement: Parseo y formateo
Las acciones `parse` y `format` SHALL verificar que el documento está bien formado y SHALL devolver una vista formateada (indentada) acotada a 100 000 caracteres con aviso de truncamiento, y SHALL reportar la posición del error (línea y columna) cuando el documento no está bien formado. (Requirement nuevo — propuesta add-tool-suite; config: javax.xml del JDK, sin dependencias nuevas.)

#### Scenario: documento bien formado
- **WHEN** se invoca `format` sobre un XML válido
- **THEN** la respuesta es el documento indentado con el mismo contenido

#### Scenario: documento mal formado
- **WHEN** el documento tiene una etiqueta sin cerrar
- **THEN** el resultado es `isError:true` con la línea y columna del error

### Requirement: Consultas XPath
La acción `xpath` SHALL evaluar una expresión XPath 1.0 sobre el documento y SHALL devolver los textos resultantes (o los nodos serializados) acotados a 100 000 caracteres, respondiendo sin resultados (sin error) cuando no hay coincidencias. (Requirement nuevo — propuesta add-tool-suite.)

#### Scenario: consulta de nodos
- **WHEN** se invoca `xpath` con `//producto/precio`
- **THEN** la respuesta lista el texto de los nodos coincidentes

#### Scenario: expresión inválida
- **WHEN** la expresión XPath es sintácticamente incorrecta
- **THEN** el resultado es `isError:true` con el mensaje de error de XPath

### Requirement: Validación contra XSD
La acción `validate` SHALL validar el documento contra un XSD local y SHALL listar todos los errores encontrados con su línea, o indicar que el documento es válido. (Requirement nuevo — propuesta add-tool-suite.)

#### Scenario: documento inválido
- **WHEN** el documento omite un elemento requerido por el esquema
- **THEN** el resultado es `isError:true` con los errores XSD y la línea de cada uno

#### Scenario: documento válido
- **WHEN** el documento cumple el esquema
- **THEN** la respuesta indica que la validación fue exitosa
