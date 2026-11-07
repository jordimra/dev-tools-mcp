# Herramienta Maven

## Purpose
Operaciones de Maven (ejecución de goals, lectura de pom.xml y consulta de dependencias del repositorio local) expuestas como herramienta `maven`, con timeout y salidas acotadas.

## Requirements

### Requirement: Ejecución de goals
La acción `run` SHALL ejecutar un goal de Maven (p. ej. `validate`, `compile`, `test`, `package`) en el proyecto indicado por `path`, con un timeout de 300 s y una salida acotada a 50 000 caracteres con aviso de truncamiento, y SHALL reportar el código de salida. (Requirement nuevo — propuesta add-tool-suite; convención de línea base de límites de `shell`: diagnóstico §1, DEC-4.)

#### Scenario: ejecución exitosa
- **WHEN** se invoca `run` con `goal:validate` en un proyecto válido
- **THEN** la respuesta contiene el código de salida 0 y la salida del goal

#### Scenario: timeout
- **WHEN** el goal supera el timeout
- **THEN** el resultado es `isError:true` indicando el timeout y la salida parcial capturada

#### Scenario: mvn ausente
- **WHEN** el binario `mvn` no existe en el PATH
- **THEN** el resultado es `isError:true` indicando que Maven no está disponible

### Requirement: Lectura de pom.xml
La acción `pom` SHALL parsear el `pom.xml` de la ruta indicada y SHALL devolver las coordenadas GAV del proyecto, sus dependencias (groupId, artifactId, versión, scope) y los plugins declarados. (Requirement nuevo — propuesta add-tool-suite.)

#### Scenario: pom con dependencias
- **WHEN** se invoca `pom` en un proyecto con `pom.xml`
- **THEN** la respuesta lista las coordenadas GAV, cada dependencia y cada plugin

#### Scenario: pom inexistente
- **WHEN** la ruta no contiene `pom.xml`
- **THEN** el resultado es `isError:true` incluyendo la ruta buscada

### Requirement: Dependencias del repositorio local
La acción `deps` SHALL buscar en el repositorio local de Maven (por defecto `~/.m2/repository`) los artefactos que coincidan con `groupId`/`artifactId` (y opcionalmente `versión`) y SHALL listar las versiones instaladas con sus rutas. (Requirement nuevo — propuesta add-tool-suite; config: build offline, el repositorio local es la fuente de dependencias.)

#### Scenario: artefacto instalado
- **WHEN** se invoca `deps` con `artifactId:sqlite-jdbc`
- **THEN** la respuesta lista las versiones instaladas y la ruta de cada una en el repositorio local

#### Scenario: sin coincidencias
- **WHEN** el artefacto no existe en el repositorio local
- **THEN** la respuesta indica que no se encontró ninguna versión
