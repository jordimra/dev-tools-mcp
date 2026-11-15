# yaml Specification

## Purpose
Procesado basico de documentos YAML (parseo a JSON, formateo normalizado, consulta por ruta de
claves y validacion de sintaxis) expuesto como tool `yaml`, completando la familia de formatos
estructurados junto a `json` y `xml`.

## Requirements

### Requirement: Parseo de YAML a JSON
La accion `parse` SHALL verificar la validez del documento YAML y SHALL devolverlo como JSON
canonico (pretty-print con indentacion de 2 espacios y orden de claves del documento) acotado a
100 000 caracteres con aviso de truncamiento. (Requirement nuevo — propuesta add-yaml-tool;
fuente: specs `json`/`xml` y patron de `JsonTool`.)

#### Scenario: YAML valido
- **WHEN** se invoca `parse` sobre un documento YAML valido
- **THEN** la respuesta es el documento en JSON canonico pretty-printed con indentacion de 2 espacios

#### Scenario: YAML con error de sintaxis
- **WHEN** el documento tiene un error de sintaxis
- **THEN** el resultado es `isError:true` con la linea y columna del error y un mensaje acotado

#### Scenario: documento vacio
- **WHEN** se invoca `parse` sobre un documento vacio o solo espacios
- **THEN** la respuesta es `null` (documento YAML canonico vacio)

#### Scenario: salida truncada
- **WHEN** la representacion JSON supera los 100 000 caracteres
- **THEN** la respuesta se devuelve acotada con un aviso explicito del limite alcanzado

### Requirement: Formateo YAML normalizado
La accion `format` SHALL devolver el documento YAML normalizado con indentacion estable de
2 espacios en estilo block preservando el orden de claves, acotado a 100 000 caracteres con
aviso de truncamiento. (Requirement nuevo — propuesta add-yaml-tool; decision D2 del design.)

#### Scenario: indentacion irregular
- **WHEN** se invoca `format` sobre un documento YAML con indentacion irregular
- **THEN** la respuesta es YAML con indentacion estable de 2 espacios en estilo block

#### Scenario: JSON valido como entrada
- **WHEN** se invoca `format` con texto que es JSON valido (subconjunto de YAML 1.2)
- **THEN** la respuesta es el mismo contenido normalizado a YAML

#### Scenario: YAML invalido
- **WHEN** el documento tiene un error de sintaxis
- **THEN** el resultado es `isError:true` con la linea y columna del error

### Requirement: Consulta por ruta de claves
La accion `query` SHALL evaluar una ruta de claves (segmentos separados por punto; los segmentos
enteros indexan listas) y SHALL devolver un array JSON con los nodos resueltos; si la ruta
resuelve a coleccion, el array SHALL listar los nodos resueltos, y sin coincidencias SHALL
devolver un array vacio (no es error). (Requirement nuevo — propuesta add-yaml-tool;
decision D2 del design; semantica paridad con `jsonpath`.)

#### Scenario: ruta por claves anidadas
- **WHEN** se invoca `query` con la ruta `a.b.0.c` sobre un documento donde la ruta existe
- **THEN** la respuesta es un array JSON que contiene el valor de `c`

#### Scenario: ruta que resuelve a coleccion
- **WHEN** el segmento final de la ruta es una lista
- **THEN** la respuesta es un array JSON con cada elemento resuelto como coincidencia

#### Scenario: sin coincidencias
- **WHEN** la ruta no existe en el documento
- **THEN** la respuesta es un array vacio (no es un error)

#### Scenario: resultados acotados
- **WHEN** la ruta resuelve mas de 200 nodos
- **THEN** la respuesta contiene los 200 primeros con un aviso explicito de truncamiento

#### Scenario: segmento no soportado
- **WHEN** la ruta usa un indice negativo o sintaxis no soportada
- **THEN** el resultado es `isError:true` indicando el segmento no soportado

### Requirement: Validacion de sintaxis
La accion `validate` SHALL verificar que el documento sea YAML parseable: ante sintaxis invalida
SHALL responder `isError:true` con un informe de errores que incluya linea y columna, y ante
documento valido SHALL indicar la validez. (Requirement nuevo — propuesta add-yaml-tool;
decision D2 del design; la validacion por esquema queda fuera de alcance segun la propuesta.)

#### Scenario: documento valido
- **WHEN** se invoca `validate` sobre un documento YAML parseable
- **THEN** la respuesta indica que la validacion fue exitosa

#### Scenario: error de sintaxis
- **WHEN** el documento tiene un error de sintaxis
- **THEN** el resultado es `isError:true` con la linea y columna del error

#### Scenario: documento multipagina
- **WHEN** el documento contiene varias paginas separadas por `---`
- **THEN** se procesa el primer documento (comportamiento documentado)

### Requirement: Caracteristicas soportadas del parser
El parser SHALL soportar escalares multilinea (`|` y `>`), anclas y alias, y los tags estandar
resueltos por el parser; un tag desconocido SHALL producir `isError:true` con el mensaje del
parser, y la resolucion de tipos seguira las reglas del parser utilizado. (Requirement nuevo
— propuesta add-yaml-tool; decision D2 del design: comportamiento del parser documentado.)

#### Scenario: anclas y alias
- **WHEN** el documento usa anclas y alias
- **THEN** las acciones resuelven los alias al valor anclado

#### Scenario: escalar multilinea
- **WHEN** el documento usa escalares en bloque (`|` o `>`)
- **THEN** `parse` y `format` preservan el contenido del escalar

#### Scenario: tag desconocido
- **WHEN** el documento contiene un tag no resuelto por el parser
- **THEN** el resultado es `isError:true` con el mensaje del parser
