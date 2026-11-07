# Spec Delta

## Purpose

Operaciones de git sobre repositorios locales (log, diff, status, blame, stash, branch) expuestas como herramienta `git`, con salidas acotadas y errores claros cuando el repositorio o el binario no existen.

## ADDED Requirements

### Requirement: Acciones sobre repositorio local
Cada acción de `git` SHALL operar sobre el repositorio local indicado por el argumento `path` (por defecto, el directorio actual del servidor), y SHALL responder un error claro cuando la ruta no es un repositorio git o el binario `git` no está disponible. (Requirement nuevo — propuesta add-tool-suite; config: build offline, sin dependencias nuevas.)

#### Scenario: No es un repositorio
- **WHEN** se invoca `status` en una ruta sin directorio `.git`
- **THEN** el resultado es `isError:true` indicando que no es un repositorio git, incluyendo la ruta

#### Scenario: binario git ausente
- **WHEN** el binario `git` no existe en el PATH
- **THEN** el resultado es `isError:true` indicando que git no está disponible

### Requirement: Log y blame acotados
Las acciones `log` y `blame` SHALL devolver un número acotado de entradas (por defecto 20, máximo 200) y SHALL indicar el truncamiento cuando se alcanza el límite. (Requirement nuevo — propuesta add-tool-suite; convención de línea base de salidas acotadas: diagnóstico §1, spec seguridad-y-limites.)

#### Scenario: log por defecto
- **WHEN** se invoca `log` sin `max_entries`
- **THEN** la respuesta contiene 20 entradas con hash, autor, fecha y mensaje

#### Scenario: truncamiento
- **WHEN** `log` se invoca con `max_entries:200` y el historial tiene más entradas
- **THEN** se devuelven 200 entradas y se incluye un aviso de límite alcanzado

### Requirement: Diff y status
Las acciones `diff` y `status` SHALL mostrar los cambios del working tree (y del índice cuando se solicite) con un límite de 2000 líneas y aviso de truncamiento, y SHALL indicar que no hay cambios pendientes cuando el árbol está limpio. (Requirement nuevo — propuesta add-tool-suite.)

#### Scenario: árbol limpio
- **WHEN** se invoca `status` en un repositorio sin cambios
- **THEN** la respuesta indica que no hay cambios pendientes

#### Scenario: diff acotado
- **WHEN** el `diff` supera las 2000 líneas
- **THEN** la salida se trunca con aviso explícito del límite

### Requirement: Mutaciones de branch y stash
Las acciones `branch` (listar, crear, cambiar) y `stash` (listar, push, pop, drop) SHALL aplicar la operación sobre el repositorio indicado y SHALL reportar el resultado, respondiendo `isError:true` si la rama o el stash no existen o la operación falla. (Requirement nuevo — propuesta add-tool-suite; alcance DEC-4 extendido a repositorios locales por la propuesta.)

#### Scenario: crear rama
- **WHEN** se invoca `branch` con `action:create, name:feature-x`
- **THEN** la rama se crea y la respuesta indica su nombre

#### Scenario: pop de stash inexistente
- **WHEN** se invoca `stash` con `action:pop` y no hay stashes en el repositorio
- **THEN** el resultado es `isError:true` indicando que no hay stashes
