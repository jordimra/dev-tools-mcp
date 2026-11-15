# Spec Delta

## ADDED Requirements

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