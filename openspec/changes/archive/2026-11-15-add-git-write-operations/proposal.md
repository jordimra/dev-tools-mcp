# Proposal

## Why

La tool `git` no ofrece staging ni commit: para indexar (`git add`) o commitear (`git commit`) el agente debe caer en la tool `shell`, perdiendo la validación y la salida estructurada que el resto de acciones de `git` ofrecen (errores claros, salidas acotadas, parámetro `path` con defecto). Evidencia: el enum de `action` de `GitTool` solo acepta `log, blame, diff, status, branch, stash` (GitTool.java:48-49) y la lista de acciones del README coincide (README.md:59). El cambio es una extensión coherente del alcance ya aceptado: la spec `git` ya admite mutaciones locales (Requirement "Mutaciones de branch y stash"; DEC-4 extendido a repositorios locales).

## What Changes

- Nueva acción `add` (staging): `paths` (array opcional de rutas relativas al repo) y/o `all:true` (`git add -A`). Sin `paths` ni `all` → `isError:true` con las opciones de uso (evita el defecto `-A` silencioso); si se pasan ambos, `paths` prevalece (DEC-G1). Respuesta: `git status --porcelain` acotado a 200 entradas con aviso (DEC-G2).
- Nueva acción `commit`: `message` obligatorio de línea única (DEC-G3) y `paths` opcional → `git commit -m msg -- paths` (commit parcial, DEC-G4). Respuesta: hash completo del nuevo HEAD + shortstat (ficheros y ± líneas, DEC-G5). Index vacío sin `paths` → `isError:true` sugiriendo `add` (sin `--allow-empty` por defecto, DEC-G6).
- Spec `git`: dos Requirements nuevos ("Staging (add)" y "Commit local"); ningún requirement de línea base se modifica.
- Línea base intacta: parámetro `path` (defecto: directorio del servidor), errores claros no-repo/binario ausente, timeout 30 s, límites log/blame 20/200 y diff 2000 líneas.

## Capabilities

### New Capabilities

(ninguna)

### Modified Capabilities

- `git`: añade los Requirements "Staging (add)" y "Commit local".

## Impact

- `src/main/java/com/example/mcp/tools/GitTool.java`: enum `action` y dispatch con `add`/`commit`; propiedades `paths`, `all` y `message` en el `inputSchema`; helpers reutilizando el helper `git(List, args)` existente (ExternalProcess; sin dependencias nuevas, build offline).
- Tests: extensión de `src/test/java/com/example/mcp/tools/GitToolTest.java` con el patrón existente (repo sintético en @TempDir, `git init` + identidad determinista, sin red).
- README.md: `add` y `commit` en la lista de acciones de `git` (:59).
- `protocolo-mcp`: sin delta (no se añade tool; la lista de 31 tools no cambia).
- `seguridad-y-limites`: sin delta (el límite genérico de 2000 líneas de `git` cubre las salidas nuevas; el tope de 200 entradas de `add` y el shortstat de `commit` se declaran en la spec `git`; justificación en design).
- Bucle monohilo y stdout/stderr: cada acción ejecuta 1-2 comandos git cortos y síncronos (timeout 30 s de línea base); sin nueva salida a stdout/stderr (resultado de tool y `isError:true` por el canal de protocolo).

## Fuera de alcance

- Operaciones de red y sobre remotos: `push`, `pull`, `fetch`, `clone`.
- `amend`, `rebase`, `merge`, `cherry-pick`; firma GPG; editores interactivos.
- Mensajes multilinea (DEC-G3); `--allow-empty` (DEC-G6).
- Fijar identidad de autor (`--author`): se hereda del git config del usuario.
- Límites de línea base (log/blame 20/200, diff 2000) ni el timeout de 30 s.