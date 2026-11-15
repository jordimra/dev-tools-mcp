# Herramienta Git

## Purpose
Operaciones de git sobre repositorios locales (log, diff, status, blame, stash, branch) expuestas como herramienta `git`, con salidas acotadas y errores claros cuando el repositorio o el binario no existen.

## Requirements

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

### Requirement: Staging (add)
La acción `add` SHALL indexar cambios del repositorio indicado por `path` (línea base: Requirement "Acciones sobre repositorio local"): con `paths` ejecuta `git add -- paths`, con `all:true` ejecuta `git add -A`; sin ninguno, `isError:true` con el uso; con ambos, prevalece `paths` (DEC-G1). La respuesta lista el estado resultante, acotado con aviso (DEC-G2). (Requirement nuevo — propuesta add-git-write-operations; mutaciones locales ya aceptadas, DEC-4.)

#### Scenario: add de fichero modificado
- **WHEN** se invoca `add` con `paths:["a.txt"]` sobre un fichero rastreado y modificado
- **THEN** el fichero queda indexado y la respuesta lo lista con su estado de índice

#### Scenario: add de todo el árbol
- **WHEN** se invoca `add` con `all:true` en un repositorio con ficheros nuevos, modificados y eliminados
- **THEN** todos los cambios quedan indexados y la respuesta los lista

#### Scenario: add sin parámetros
- **WHEN** se invoca `add` sin `paths` ni `all`
- **THEN** el resultado es `isError:true` indicando las dos opciones de uso (`paths` o `all:true`)

#### Scenario: paths prevalece sobre all
- **WHEN** se invoca `add` con `paths` y `all:true` a la vez
- **THEN** solo se indexan las rutas de `paths` y `all` se ignora (DEC-G1)

#### Scenario: estado acotado
- **WHEN** tras `add` el estado del repositorio supera las 200 entradas
- **THEN** la respuesta lista 200 entradas con aviso explícito de truncamiento (DEC-G2)

#### Scenario: ruta no existente
- **WHEN** `paths` incluye una ruta que no existe en el repositorio
- **THEN** el resultado es `isError:true` con el error de git (la pathspec no coincide con ningún fichero)

### Requirement: Commit local
La acción `commit` SHALL commitear en el repositorio indicado por `path` con `message` (obligatorio; una línea: salto de línea — `isError:true`, DEC-G3); con `paths`, commit parcial solo de esas rutas (DEC-G4). Con índice vacío y sin `paths`, `isError:true` sugiriendo `add` (sin `--allow-empty`, DEC-G6). La respuesta incluye el hash completo del HEAD y un shortstat (DEC-G5). (Requirement nuevo — propuesta add-git-write-operations; mutaciones locales ya aceptadas, DEC-4.)

#### Scenario: commit del índice
- **WHEN** se invoca `commit` con `message:"cambio X"` sobre un índice con ficheros indexados
- **THEN** el commit se crea y la respuesta incluye el hash completo (40 caracteres hexadecimales) y un resumen de ficheros y líneas (DEC-G5)

#### Scenario: commit parcial con paths
- **WHEN** se invoca `commit` con `message` y `paths` sobre un fichero modificado sin indexar
- **THEN** el commit se crea con el contenido del working tree de esas rutas (bypass del índice, DEC-G4) y la respuesta incluye el hash completo

#### Scenario: índice vacío
- **WHEN** se invoca `commit` con `message` y el índice está vacío y no se pasa `paths`
- **THEN** el resultado es `isError:true` indicando que no hay nada que commitear y sugiriendo la acción `add`

#### Scenario: mensaje multilinea
- **WHEN** se invoca `commit` con un `message` que contiene un salto de línea
- **THEN** el resultado es `isError:true` indicando que el mensaje debe ser de una línea

#### Scenario: sin mensaje
- **WHEN** se invoca `commit` sin `message`
- **THEN** el resultado es `isError:true` indicando el argumento faltante

#### Scenario: hook de usuario falla
- **WHEN** un hook `pre-commit` del repositorio del usuario falla durante el commit
- **THEN** el resultado es `isError:true` con el error reportado por git (comportamiento nativo; los hooks no se desactivan)
