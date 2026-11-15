# Tasks

## 1. `GitTool`: acción `add` (staging)

- [x] 1.1 [APROBACIÓN] Ampliar `GitTool` con la acción `add` (spec `git` "Staging (add)", design DEC-G1): `add` en el enum de `action` y en el dispatch (GitTool.java:48-49 y :70-78); `inputSchema` con `paths` (array de strings) y `all` (booleano); `paths` → `git add -- paths`; sin `paths` ni `all` → `IllegalArgumentException` indicando el uso (`paths` o `all:true`). Verificación: tests en `GitToolTest` (JUnit 5, repo sintético en `@TempDir` con el patrón `newRepo` existente): `add` con `paths` indexa un fichero modificado y la respuesta lo lista; `add` sin parámetros → `isError` con el uso; `mvn -o test` verde.
- [x] 1.2 `all:true` → `git add -A`; precedencia de `paths` sobre `all`; respuesta vía `git status --porcelain` acotada a 200 entradas con aviso de truncamiento (design DEC-G1/DEC-G2, mismo estilo que `diffOrStatus`). Verificación: tests en `GitToolTest`: `all:true` indexa ficheros nuevos, modificados y eliminados; `paths` y `all` a la vez → solo se indexan `paths`; `add` con más de 200 ficheros → 200 entradas con aviso; ruta inexistente en `paths` → `isError` (pathspec); `mvn -o test` verde.

## 2. `GitTool`: acción `commit`

- [x] 2.1 [APROBACIÓN] Implementar `commit` con `message` (spec `git` "Commit local", design DEC-G3/DEC-G5/DEC-G6): `commit` en el enum/dispatch e `inputSchema` (`message` string obligatorio, `paths` array opcional); `git commit --shortstat -m msg` y `git rev-parse HEAD`; respuesta `Commit` + hash completo (40 hex) + shortstat; índice vacío → `isError` sugiriendo `add` (detección "nothing to commit", sin `--allow-empty`). Verificación: tests en `GitToolTest`: commit con fichero indexado → respuesta con hash de 40 caracteres hexadecimales y shortstat (ficheros/líneas); índice vacío → `isError` sugiriendo `add`; `mvn -o test` verde.
- [x] 2.2 `message` de una línea (contiene `\n` o `\r` → `isError`, DEC-G3) y `paths` → `git commit -m msg -- paths` (commit parcial que bypassa el índice, DEC-G4). Verificación: tests en `GitToolTest`: `message` multilinea → `isError` indicando una línea; `commit` sin `message` → `isError` por argumento faltante; `commit` con `paths` sobre un fichero modificado sin indexar → commit creado con el contenido del working tree y hash completo en la respuesta; `mvn -o test` verde.

## 3. Documentación y verificación final

- [x] 3.1 README.md: añadir `add` y `commit` a la lista de acciones de `git` (línea 59) con sus parámetros y la semántica de commit parcial (DEC-G4). Verificación: la fila de `git` del README lista `add`/`commit` con `paths`/`all`/`message`.
- [x] 3.2 Regresión offline completa y smoke: `mvn -o test` verde (caracterización existente + tests nuevos) y `mvn -o package` (fat JAR); smoke estándar con `tools/list` → 31 tools e `inputSchema` de `git` con `add`/`commit` y las propiedades `paths`/`all`/`message`, resto del protocolo invariante. Verificación: salidas de `mvn -o test` y `mvn -o package` con código 0; smoke comparado con la línea base.

## Workflow follow-up

- Archivar el cambio (`openspec archive`) una vez revisados los artefactos y con `mvn test` verde.
- Verificar el archive: la spec `git` incluye los Requirements "Staging (add)" y "Commit local"; `protocolo-mcp` y `seguridad-y-limites` sin cambios (justificados en proposal y design).