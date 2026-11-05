# Preparación de OpenSpec — Fase 2

- **Fecha:** 2026-11-05
- **Entradas:** `docs/openspec/diagnostico-inicial.md` (Fase 1, cerrada con aprobación),
  decisiones DEC-1…DEC-8 (diagnóstico §7), estado del repo (commits `fb814e2` + `d4ab5b9`,
  árbol limpio).
- **Resultado:** OpenSpec operable en el proyecto, configuración de contexto/reglas aplicada y
  verificada, condiciones de la línea base documentadas. **Sin cambios de funcionalidad** en el
  producto (solo `openspec/config.yaml` y documentación).

---

## 1. Versión de OpenSpec y verificación

- **CLI instalada:** `@fission-ai/openspec` **1.16.0** (npm global, Fission-AI/OpenSpec,
  publicada 2026-10-30).
  - Evidencia: `openspec --version` → `1.16.0`; `npm install -g @fission-ai/openspec@1.16.0`
    → "added 57 packages", exit 0.
- **HALLAZGO importante:** existía ya un paquete global `openspec@0.0.0` (autor "akerust",
  2019) que era un **stub sin binario** (solo `package.json`); ocupaba el nombre npm `openspec`
  y hacía que `npx openspec` fallara. No interfiere con el binario real (el paquete real
  expone el shim `openspec.cmd`), pero se documenta para no reinstalarlo ni confundirlo.
- **Verificación del root:** `openspec list --json` →
  `root: <ruta-mcp-server> (source: nearest)`, `changes: []`.
  `openspec context --json` → root resuelto, `role: openspec_root`.
- **Schema disponible:** `spec-driven` (único; "proposal → specs → design → tasks"),
  verificado con `openspec schemas --json`.
- **Superficie de comandos verificada** (`openspec --help`): `init, update, install, list,
  view, change, archive, spec, config, schema, store, doctor, context, workset, validate,
  show, feedback, completion, status, instructions, templates, schemas, new`.

## 2. Configuración e instrucciones creadas o modificadas

**Único archivo de configuración modificado: `openspec/config.yaml`** (era la plantilla por
defecto con todo comentado). Ahora contiene:

- `context:` restricciones no inferibles del código —
  idioma español para artefactos; el diagnóstico como línea base obligatoria; quirks
  Q-01…Q-05 congelados; D-01/D-02 como trabajo del primer cambio con tests de regresión;
  riesgos de seguridad aceptados (DEC-4); stdout exclusivo del protocolo / logs a stderr;
  prohibición de dependencias de runtime nuevas sin justificación; **build offline
  obligatorio** con JUnit 5 (jupiter 5.11.0) + surefire 3.2.5 verificados en repo Maven
  local; comandos de build/test/smoke; tests en `src/test` con fixtures en `@TempDir`.
- `rules:` por artefacto (proposal ≤ 500 palabras + "Fuera de alcance" + citas de evidencia;
  specs con fuente citada por requirement; design mínimo respetando arquitectura y offline;
  tasks ≤ 2 h con test de regresión por fix y marcador `[APROBACIÓN]`).
- `operations:` guía de apply (`mvn test` verde tras cada tarea, sin tocar fuera de alcance,
  resúmenes concisos) y de archive (comprobar línea base + resumen).

**Verificación de la configuración:**
- `openspec doctor` → "OpenSpec root: ok", sin warnings (exit 0).
  - *Nota:* la primera versión del YAML tenía un escalar plano con `: ` interno
    (`fuente: evidencia…`) que rompía el parsing (doctor lo detectó); corregido citando la
    cadena. Queda documentado como comprobación real del flujo de validación.
- `openspec validate` → "Nothing to validate" (correcto: aún no existen specs ni cambios).
- `openspec list --specs` → "No specs found" (correcto).
- El campo `context` (~3 KB) está muy por debajo del límite de 51 200 bytes que impone el CLI.

**No se crearon** instrucciones de agente adicionales, stores ni schemas a medida: la
superficie `spec-driven` + config cubre el flujo de las fases 3-5 y los comandos `opsx-*`
existentes en `.opencode/commands` (que asumen exactamente esta CLI).

## 3. Decisiones aprobadas y pendientes

**Aprobadas (Fase 1, §7 del diagnóstico, 2026-11-05):**
DEC-1 (fix D-01 en cambio #1), DEC-2 (fix D-02 en cambio #1), DEC-3 (quirks congelados),
DEC-4 (shell dev-only documentado), DEC-5 (JUnit 5 + surefire, offline), DEC-6 (PDF sintético
con PDFBox; `.doc` solo con fichero real), DEC-7 (mantener `package.json`/`node_modules` por
ahora), DEC-8 (commit base — realizado: `fb814e2` código + `d4ab5b9` diagnóstico).

**Pendientes (no bloquean Fase 3):**
| # | Pendiente | Bloquea |
|---|-----------|---------|
| P-1 | Fixture `.doc` real para W-09 (DEC-6): si no se aporta, W-09 queda "verificación manual" | Solo la spec `word` (parcial) |
| P-2 | Confirmar si `package.json`/`node_modules/uv` es residuo (DEC-7) | Nada (se mantiene) |

## 4. Archivos afectados

| Archivo | Cambio |
|---------|--------|
| `openspec/config.yaml` | Plantilla por defecto → contexto + reglas + operaciones del proyecto |
| `docs/openspec/preparacion.md` | Nuevo (este documento) |
| `docs/openspec/diagnostico-inicial.md` | Actualizado en Fase 1 (decisiones §7, orden §8) — ya commitado |
| Entorno global (fuera del repo) | `npm i -g @fission-ai/openspec@1.16.0` |

**No se ha modificado** `pom.xml`, `src/`, ni nada de la funcionalidad del producto.

## 5. Comandos de validación ejecutados y resultados

| Comando | Resultado |
|---------|-----------|
| `openspec --version` | `1.16.0` ✅ |
| `openspec list --json` | root resuelto, `changes: []`, exit 0 ✅ |
| `openspec context --json` | root + role OK, exit 0 ✅ |
| `openspec schemas --json` | `spec-driven` (proposal/specs/design/tasks) ✅ |
| `openspec doctor` | "OpenSpec root: ok", sin warnings, exit 0 ✅ |
| `openspec validate` | "Nothing to validate" (no hay objetos aún) — esperado ✅ |
| `openspec list --specs` | "No specs found" — esperado ✅ |
| `mvn -o compile` (Fase 1) | exit 0 — build offline intacto ✅ |
| `git status` | clean; commits `fb814e2`, `d4ab5b9` ✅ |

**Pendientes (no ejecutados):** `openspec validate --all` con contenido (se ejecutará al
existir la primera spec, Fase 3); `mvn test` (no existe suite — ver §6).

## 6. Cómo se ejecutan las pruebas existentes y la línea base

**Hecho (no se sobredeclara): NO existe suite de tests ejecutable.**
- No hay `src/test/`, ni dependencias de test en `pom.xml`, ni configuración de surefire.
- `mvn test` compila y no ejecuta nada (no hay tests).

**Línea base actual (estado real):**
- **Documentada y observable:** el inventario de 60+ casos del diagnóstico §5, de los cuales
  ~35 se **ejecutaron en vivo** contra `target/mcp-server.jar` como evidencia (peticiones
  `D:\TEMP\Windows\opencode\mcp-diag\req-*.jsonl` + stderr capturado). Esto es evidencia de
  comportamiento, **no** una suite automatizada.
- **Ejecutable:** se establecerá en el **cambio #1** (OpenSpec): infraestructura JUnit 5
  (jupiter 5.11.0 + maven-surefire-plugin 3.2.5, ambos verificados en el repo Maven local,
  build offline) + suite de protocolo/JsonUtil con las regresiones P-09/P-10 (D-01) y
  F-06 (D-02). Hasta que `mvn test` exista y sea verde, **no se declara línea base ejecutable**.

**Comandos (estado futuro, tras cambio #1):**
- Tests: `mvn test` (reportes en `target/surefire-reports/`).
- Build: `mvn package` → `target/mcp-server.jar`.
- Smoke manual: `Get-Content req.jsonl -Encoding UTF8 | java -jar target\mcp-server.jar 2> stderr.log`.

## 7. Ubicación y estado de tests, fixtures y resultados

| Elemento | Ubicación | Estado |
|----------|-----------|--------|
| Tests de caracterización | `src/test/java/com/example/mcp/…` (espejo de `src/main`) | **Propuesto** (cambio #1); no existe aún |
| Fixtures | Generados en runtime con JUnit `@TempDir` (directorio temporal del SO); datos 100% sintéticos | **Propuesto**; los fixtures de Fase 1 quedaron en `D:\TEMP\Windows\opencode\mcp-diag` (evidencia, no suite) |
| Resultados | `target/surefire-reports/` (gitignored vía `target/`) | **Propuesto** |
| Evidencia de Fase 1 (no automatizada) | `D:\TEMP\Windows\opencode\mcp-diag\req-*.jsonl`, `stderr-*.log` | Existente (referenciada en el diagnóstico) |
| Fixture PDF (D-0x) | Sintético generado con PDFBox dentro del test (DEC-6) | **Propuesto** |
| Fixture `.doc` (W-09) | Fichero real aportado por el usuario; POI no puede crear `.doc` | **Pendiente P-1**; si no se aporta: verificación manual documentada |

## 8. Limitaciones, riesgos y condiciones para la Fase 3

**Limitaciones:**
1. Sin línea base ejecutable hasta el cambio #1 (restricción de la Fase 2 cumplida: no se
   declara existencia de tests que no hay).
2. Comportamiento de `pdf` (8 casos D-0x) y lectura `.doc` (W-09) solo inferidos de código —
   las specs de estas capacidades deben marcarlo explícitamente.
3. El stub npm `openspec@0.0.0` sigue instalado globalmente (inofensivo pero fuente
   potencial de confusión).

**Riesgos de esta fase:** ninguno nuevo. Los riesgos del proyecto siguen siendo los del
diagnóstico §4 (R-01…R-11); R-07 (sin tests) y R-08 (git) quedan mitigadas por DEC-5/DEC-8
(pendiente solo su materialización en el cambio #1).

**Condiciones para la Fase 3 (specs):**
- Toda spec debe citar evidencia (secciones 2.x del diagnóstico) o decisión (DEC-x) por
  requirement, según `config.yaml`.
- Los quirks Q-01…Q-05 se especifican como comportamiento vigente (congelados); cualquier
  requirement que los altere requiere declaración explícita en la propuesta.
- Las specs `protocolo-mcp` y `json-util` deben incluir los defectos D-01/D-02 como
  comportamiento actual, y el cambio #1 debe corregirlos con regresiones P-09/P-10/F-06.
- No se toca código de producto en la Fase 3 (solo artefactos de planificación).

---
*Fin de la preparación. Fase 2 completada el 2026-11-05. Espera aprobación antes de la Fase 3.*
