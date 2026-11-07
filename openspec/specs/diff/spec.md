# Herramienta Diferencias (diff)

## Purpose
Comparación de dos ficheros o strings a nivel de líneas y generación y aplicación de patches unificados, expuestas como herramienta `diff`.

## Requirements

### Requirement: Comparación de dos entradas
La acción `compare` SHALL comparar dos ficheros o dos strings línea a línea y SHALL reportar las líneas añadidas, eliminadas y sin cambios, con un límite de 2000 líneas de diff y aviso de truncamiento, y SHALL responder sin diferencias cuando las entradas son idénticas. (Requirement nuevo — propuesta add-tool-suite; convención de línea base de salidas acotadas: diagnóstico §1.)

#### Scenario: entradas idénticas
- **WHEN** se invoca `compare` con dos strings idénticos
- **THEN** la respuesta indica 0 diferencias

#### Scenario: líneas añadidas y eliminadas
- **WHEN** una entrada tiene una línea añadida y la otra una línea eliminada
- **THEN** la respuesta muestra la línea eliminada con prefijo `-`, la añadida con prefijo `+` y el recuento de cada una

#### Scenario: salida acotada
- **WHEN** el diff supera las 2000 líneas
- **THEN** la salida se trunca con aviso explícito del límite

### Requirement: Generación de patch
La acción `patch` SHALL generar un diff unificado con contexto (3 líneas por defecto) entre dos ficheros o dos strings, incluyendo los cabeceros con los nombres o rutas de origen y destino. (Requirement nuevo — propuesta add-tool-suite.)

#### Scenario: patch válido
- **WHEN** se invoca `patch` sobre dos ficheros distintos
- **THEN** la respuesta es un patch unificado con cabeceras `---`/`+++` y hunks `@@`

### Requirement: Aplicación de patch
La acción `apply` SHALL aplicar un patch unificado a un fichero y SHALL dejar el fichero sin modificar si el patch no se aplica limpiamente, respondiendo `isError:true` con la posición del fallo. (Requirement nuevo — propuesta add-tool-suite; convención de línea base de errores seguros: spec file, requirement «Borrado».)

#### Scenario: aplicación exitosa
- **WHEN** se invoca `apply` con un patch válido sobre el fichero
- **THEN** el fichero contiene los cambios y la respuesta indica el número de hunks aplicados

#### Scenario: patch que no aplica
- **WHEN** el contexto del patch no coincide con el fichero
- **THEN** el resultado es `isError:true` con la posición del fallo y el fichero queda sin modificar
