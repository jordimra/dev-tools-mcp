# Design

## Context

`GitTool` (src/main/java/com/example/mcp/tools/GitTool.java) implementa 6 acciones (log, blame, diff, status, branch, stash) sobre el helper `git(List, args)` (:200-225), que resuelve `path` con `git -C` (defecto: directorio del servidor), aplica timeout de 30 s (`TIMEOUT_MS`, :29) y convierte los fallos (no-repo, binario ausente, exit != 0) en `IllegalArgumentException`, que `ToolAdapter` rinde como `isError:true`. Límites existentes: `MAX_ENTRIES_HARD=200` (:30) y 2000 líneas en diff/status (`diffOrStatus`, :228-238). Tests: `GitToolTest` crea repos sintéticos en `@TempDir` (`git init` + identidad determinista `test@test`/`Test`, :30-39), solo Windows, sin red. Motivación: ver proposal.md (Why).

## Goals / Non-Goals

**Goals:**
- Acciones `add` y `commit` nativas en `git`, con salida estructurada, errores claros y salidas acotadas, reutilizando el helper existente.
- Cero dependencias nuevas (build offline) y cero cambios de línea base (límites, timeout, `path`, errores).

**Non-Goals:**
- Operaciones de red/remotos (`push`/`pull`/`fetch`/`clone`), `amend`, `rebase`/`merge`/`cherry-pick`, GPG, editores interactivos, mensajes multilinea, `--allow-empty` (proposal.md, Fuera de alcance).
- Sandboxes, allow-lists ni cambio de identidad: DEC-4 (riesgo aceptado para desarrollo local; ningún cambio de alcance).

## Decisions

**DEC-G1 — Semántica de `add`.** `paths` (array) → `git add -- <paths...>`; `all:true` → `git add -A`; sin ninguno → `isError:true` con el uso; con ambos → `paths` prevalece y `all` se ignora.
- Por qué no defecto `-A`: indexar el árbol entero como efecto colateral de una llamada sin argumentos es un riesgo alto para el agente; el `isError` explícito obliga a una elección consciente. Alternativas: defecto `-A` (rechazado: efecto silencioso) o exigir siempre `paths` (rechazado: pierde el atajo `all` útil).
- Precedencia: lo específico (lista explícita) sobre lo general (`-A`).

**DEC-G2 — Respuesta de `add`.** Tras `git add` exitoso, ejecutar `git status --porcelain` acotado a 200 líneas con aviso explícito (mismo estilo que `diffOrStatus`). Se elige 200 por coherencia con el tope duro de entradas de la tool (`MAX_ENTRIES_HARD=200`, log/blame) y por mantener un resumen compacto; la salida nunca supera el límite genérico de 2000 líneas de `git` (spec `seguridad-y-limites`). Alternativa: solo un contador (rechazada: el agente no sabría qué ficheros quedaron indexados).

**DEC-G3 — Mensaje de `commit` de una línea.** `message` obligatorio; si contiene `\n` o `\r` → `isError:true`.
- Motivos: (1) la acción `log` muestra solo el subject (`%s`, :89), así que un cuerpo sería invisible para la propia `log` de la tool; (2) el flujo del agente usa resúmenes cortos de una línea; (3) contrato mínimo sin concatenación de varios `-m` ni editor. Alternativa: multilinea vía varios `-m` (rechazada: MVP; si hace falta, parámetro propio en el futuro).

**DEC-G4 — Commit parcial con `paths`.** `paths` → `git commit -m msg -- <paths...>`. Semántica nativa de git: se commitea el contenido del working tree de esas rutas, bypass del índice (si hay cambios staged de la misma ruta, la versión usada es la del working tree).
- Por qué permitirlo: el agente ya puede hacerlo con `shell`; hacerlo nativo aporta validación y salida estructurada a un flujo frecuente (commitear ficheros concretos sin indexar todo). Coherente con el `paths` de `add`. Alternativa: restringirse al commit de índice (rechazada: obligaría a un `add` previo de ida y vuelta en el caso común).
- La semántica nativa queda documentada en la spec (scenario "commit parcial con paths") y en el README.

**DEC-G5 — Respuesta de `commit`.** Ejecutar `git commit --shortstat -m msg [-- paths]` (confirmación y resumen en una sola llamada) y después `git rev-parse HEAD` (hash completo). Dos llamadas cortas y síncronas, patrón ya existente (`stash pop` comprueba la lista antes de actuar, :174-178).
- Formato de respuesta: línea `Commit <hash completo>` más la línea shortstat de git (ficheros cambiados, inserciones, eliminaciones).

**DEC-G6 — Índice vacío.** Sin `--allow-empty` (fuera de alcance). Si git reporta "nothing to commit" (exit 1), responder `isError:true` sugiriendo la acción `add`. Detección: substring "nothing to commit" en stderr; si el locale difiere, el error genérico del helper (primera línea de stderr) sigue reportando el fallo.

## Seguridad y riesgos (documentados, aceptados)

- Mutaciones locales y reversibles (`git reset`/`checkout`): coherentes con DEC-4 y con el requirement de línea base "Mutaciones de branch y stash" (la spec ya admite mutar localmente ramas y stashes).
- Identidad de autor heredada del git config del usuario; no se fija `--author`. Sin identidad, git falla de forma nativa y el helper lo convierte en `isError` claro.
- Sin red: `add`/`commit` no tocan remotos (los remotos están fuera de alcance por diseño).
- Hooks: los hooks del usuario (`pre-commit`, `commit-msg`, `post-commit`) se ejecutan con comportamiento nativo de git; si un hook falla, el commit falla y se responde `isError:true`. No se desactivan (spec: scenario "hook de usuario falla").

## Impacto en el bucle monohilo y stdout/stderr

- Cada acción ejecuta 1-2 llamadas git cortas con el timeout existente de 30 s; el peor bloqueo de una `tools/call` está acotado (sin polling, a diferencia de `wait_for`).
- Sin nueva salida a stdout/stderr: el resultado sale solo por el result de la tool (canal de protocolo) y los errores por la vía `isError:true` existente; stderr conserva únicamente los logs ya presentes (request log).

## Risks / Trade-offs

- [Defecto `-A` silencioso] → evitado por diseño: `add` sin argumentos responde `isError` (DEC-G1).
- [Commit parcial que bypassa el índice puede sorprender al agente (contenidos staged de una ruta se ignoran si el working tree difiere)] → semántica nativa documentada en la spec y el README (DEC-G4).
- ["nothing to commit" dependiente del locale] → peor caso: el mensaje genérico del helper (primera línea de stderr) reporta igualmente el fallo (DEC-G6).
- [`add` masivo en repositorio enorme] → tope de 200 entradas con aviso (DEC-G2); coherente con el límite genérico de 2000 líneas.
- [Hooks del usuario ralentizan o bloquean el commit] → acotados por el timeout de 30 s (línea base); el fallo se reporta con `isError:true`.

## Open Questions

(ninguno)