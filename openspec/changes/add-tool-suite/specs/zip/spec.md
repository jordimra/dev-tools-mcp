# Spec Delta

## Purpose

Creación, listado y extracción de archivos ZIP y JAR, expuestos como herramienta `zip`.

## ADDED Requirements

### Requirement: Creación de archivos
La acción `create` SHALL empaquetar un fichero o un directorio (recursivo) en un ZIP, crear los directorios intermedios del destino, y SHALL requerir la flag `overwrite` explícita cuando el archivo ya exista. (Requirement nuevo — propuesta add-tool-suite; convención de línea base: spec excel, «create».)

#### Scenario: directorio
- **WHEN** se invoca `create` sobre un directorio con subdirectorios
- **THEN** el archivo contiene las entradas con sus rutas relativas

#### Scenario: archivo existente sin overwrite
- **WHEN** el destino existe y no se indica `overwrite`
- **THEN** el resultado es `isError:true` sugiriendo `overwrite:true`

### Requirement: Listado de entradas
La acción `list` SHALL devolver una tabla de entradas (nombre, tipo, tamaño comprimido y descomprimido, fecha), acotada a 500 entradas con aviso de truncamiento, y SHALL tratar los JAR como ZIP. (Requirement nuevo — propuesta add-tool-suite; convención de línea base de salidas acotadas: diagnóstico §1.)

#### Scenario: listado de JAR
- **WHEN** se invoca `list` sobre un .jar
- **THEN** la respuesta es la tabla de sus entradas

#### Scenario: archivo corrupto
- **WHEN** el fichero no es un ZIP válido
- **THEN** el resultado es `isError:true` indicando la corrupción

### Requirement: Extracción segura
La acción `extract` SHALL extraer todas las entradas (o la entrada indicada por `entry`) en el directorio `dest` (creándolo si no existe), reemplazar ficheros existentes solo con la flag `overwrite` explícita, y SHALL rechazar cualquier entrada que salga del directorio de destino (rutas absolutas o `..`) sin escribir nada. (Requirement nuevo — propuesta add-tool-suite; seguridad: prevención de zip-slip.)

#### Scenario: extracción a directorio nuevo
- **WHEN** se invoca `extract` con un `dest` que no existe
- **THEN** el directorio se crea y las entradas se extraen

#### Scenario: entrada hostil
- **WHEN** el archivo contiene una entrada `../malware.txt`
- **THEN** el resultado es `isError:true` indicando la entrada rechazada y no se escribe ningún fichero fuera de `dest`
