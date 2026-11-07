# Herramienta Plantillas (template)

## Purpose
Renderizado de plantillas estilo Mustache sin dependencias externas, expuesto como herramienta `template`.

## Requirements

### Requirement: Sustitución de variables
La acción `render` SHALL sustituir `{{var}}` con el valor del objeto de datos (argumento `data` parseado como JSON), con acceso a propiedades anidadas mediante puntos (`a.b`), y SHALL escapar HTML los valores por defecto, salvo en `{{&var}}` (crudo). (Requirement nuevo — propuesta add-tool-suite; config: sin dependencias de runtime nuevas.)

#### Scenario: sustitución simple
- **WHEN** se invoca `render` con la plantilla `Hola {{nombre}}` y `data:{"nombre":"Ana"}`
- **THEN** la respuesta es `Hola Ana`

#### Scenario: escape HTML
- **WHEN** la plantilla es `{{msg}}` y `data:{"msg":"<b>"}`
- **THEN** la respuesta es `&lt;b&gt;`, mientras que `{{&msg}}` devuelve `<b>`

#### Scenario: variable desconocida
- **WHEN** la plantilla referencia una variable ausente en los datos
- **THEN** la variable se renderiza como cadena vacía (no es un error)

### Requirement: Secciones
Las plantillas SHALL soportar secciones `{{#name}}…{{/name}}` que iteran arrays (con `.` para el elemento y `{{index}}` para la posición) o se renderizan una vez para valores no vacíos, y secciones inversas `{{^name}}…{{/name}}` que se renderizan cuando el valor está vacío, es falso o no existe. (Requirement nuevo — propuesta add-tool-suite.)

#### Scenario: iteración de array
- **WHEN** la plantilla es `{{#items}}- {{.}}{{/items}}` y `data:{"items":["a","b"]}`
- **THEN** la respuesta lista los dos elementos

#### Scenario: sección inversa
- **WHEN** los datos no contienen `items`
- **THEN** se renderiza el contenido de `{{^items}}…{{/items}}`

### Requirement: Alcance del subconjunto
El subconjunto soportado SHALL NO incluir partials, lambdas ni comentarios, y la herramienta SHALL responder `isError:true` cuando se detecte una sección o tag sin cerrar. (Requirement nuevo — propuesta add-tool-suite; decisión de alcance: subconjunto sin dependencias.)

#### Scenario: sección sin cerrar
- **WHEN** la plantilla contiene `{{#x}}` sin `{{/x}}` correspondiente
- **THEN** el resultado es `isError:true` indicando la sección sin cerrar

#### Scenario: datos inválidos
- **WHEN** el argumento `data` no es JSON válido
- **THEN** el resultado es `isError:true` indicando el error de JSON
