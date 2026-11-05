# Especificaciones iniciales — Fase 3

- **Fecha:** 2026-11-05
- **Entradas:** `docs/openspec/diagnostico-inicial.md` (evidencia y decisiones DEC-1…DEC-8),
  `docs/openspec/preparacion.md` (CLI OpenSpec 1.16.0, config), código de `src/main`,
  `openspec/config.yaml`.
- **Resultado:** 10 capacidades especificadas en `openspec/specs/`, **76 requisitos**,
  **10/10 validadas** por `openspec validate --all` sin errores ni warnings.
- **Restricciones cumplidas:** sin cambios de código, sin implementación de funcionalidad,
  sin resolución silenciosa de decisiones de alcance (todas las que hay están etiquetadas
  con su DEC-x o como observación).

---

## 1. Capacidades y rutas creadas

| Capacidad | Ruta | Requisitos |
|-----------|------|-----------|
| Protocolo MCP (stdio) | `openspec/specs/protocolo-mcp/spec.md` | 10 |
| Utilidad JSON (JsonUtil) | `openspec/specs/json-util/spec.md` | 4 |
| Herramienta de ficheros | `openspec/specs/file/spec.md` | 11 |
| Herramienta de shell | `openspec/specs/shell/spec.md` | 7 |
| Herramienta Markdown | `openspec/specs/markdown/spec.md` | 6 |
| Herramienta SQLite | `openspec/specs/sqlite/spec.md` | 8 |
| Herramienta PDF | `openspec/specs/pdf/spec.md` | 7 |
| Herramienta Excel | `openspec/specs/excel/spec.md` | 9 |
| Herramienta Word | `openspec/specs/word/spec.md` | 8 |
| Seguridad, límites y canal | `openspec/specs/seguridad-y-limites/spec.md` | 6 |

Verificación: `openspec validate --all` → "10 passed, 0 failed"; `openspec list --specs`
muestra los 76 requisitos (ver §8 para el desglose por escenario).

## 2. Requisitos y escenarios incluidos

Cada requisito sigue la gramática OpenSpec 1.16.0 verificada contra el validador del CLI
(`## Purpose` + `## Requirements`, `### Requirement:` con cuerpo que contiene SHALL/MUST,
`#### Scenario:` con pasos **WHEN**/**THEN**):

- **protocolo-mcp:** handshake, `tools/list` (9 herramientas), `ping`, notificaciones,
  `tools/call` exitoso, errores a nivel de herramienta (isError), métodos no soportados
  (-32601), parse errors (-32700, id null), **params de tipo incorrecto → -32602 sin
  interrumpir la sesión** (requisito que corrige D-01, DEC-1), fin de sesión por EOF.
- **json-util:** serialización con escapes, parsing de la gramática JSON, claves duplicadas
  (última gana), errores de parseo. *(La laxitud D-03 —trailing garbage— se deja como
  observación, no como requisito, §7.)*
- **file:** read (límite 2 MB), write/append, delete (idempotente, recursive), move/copy,
  list_dir (orden), tree (profundidad), file_info, search_content (límites 500/200),
  find_files (literal + **glob** —requisito que corrige D-02, DEC-2— + regex),
  replace_in_file (conteo), semántica de búsqueda (CI, sensible a acentos —Q-01 congelado).
- **shell:** acciones cmd/powershell/run, informe de ejecución, timeout (30/300 s),
  truncado (50 k), working_dir/env, codificación por defecto (cp1252 —D-04 congelado),
  **alcance sin sandbox declarado explícitamente** (DEC-4, R-01).
- **markdown:** to_html, to_text (tablas literales —Q-02 congelado), extract_toc
  (anclas sin acentos —Q-03 congelado), extract_links (LINK/IMG/URL), summary,
  origen content/path.
- **sqlite:** query (max_rows), execute DML/DDL, list_tables, describe_table (PK/índices),
  list_databases, errores SQL (isError), REAL → "20.0" (Q-04 congelado),
  **alcance de escritura sin restricciones declarado** (R-03, DEC-4).
- **pdf:** extract_text (rango, truncado, escaneados), extract_page, info (cifrado),
  list_pages, search, compare (LCS, límites), solo lectura. *(Capacidad inferida del
  código —sin fixture—, señalada en su Purpose.)*
- **excel:** create (overwrite guard, título), list_sheets, read_sheet (200 filas,
  auto-columnas), read_range, cell_info, write_cell/write_range (detección de tipos,
  guardado atómico), info, find (CI, acentos —Q-01—, 100 hits), detección de formato.
- **word:** create .docx (rechazo .doc), extract_text (.docx/.doc), info, list_sections,
  read_tables (.docx; .doc no soportado), search (párrafos+tablas, contexto 80),
  replace_text (conteo; aplastado de runs —Q-05 congelado; .doc no soportado),
  append_text.
- **seguridad-y-limites:** stdout exclusivo, UTF-8, límites por herramienta (tabla única),
  procesamiento secuencial (bucle monohilo —línea base—), alcance de desarrollo local
  (R-01…R-04, DEC-4), mensajes de error con detalles (R-09 —línea base—).

## 3. Fuentes y evidencias utilizadas

- **Ejecución en vivo (Fase 1):** peticiones y respuestas de `D:\TEMP\Windows\opencode\mcp-diag\req-*.jsonl`
  y `stderr-*.log`; extractos citados en el diagnóstico §2 y Anexo A.
- **Lectura de código:** `McpServer.java`, `JsonUtil.java`, `Main.java`, `Tool.java` y los 9
  `tools/*.java` (límites, defaults y comportamientos citados con archivo:línea en el
  diagnóstico §2).
- **Decisiones aprobadas:** DEC-1…DEC-8 (diagnóstico §7).
- **Gramática del validador:** inspección de `@fission-ai/openspec@1.16.0`
  (`validator.js`, `spec-structure.js`, `requirement-text.js`, `constants.js`) para no
  inventar sintaxis.

## 4. Comportamiento observado vs requisito confirmado

| Categoría | Tratamiento en las specs |
|-----------|--------------------------|
| **Comportamiento observado** (verificado en vivo) | Especificado como requisito (línea base) — p. ej. handshake, errores isError, formatos de salida, límites |
| **Quirks congelados** (DEC-3: Q-01…Q-05, D-04) | Especificados como requisitos vigentes con etiqueta explícita del quirk — p. ej. "sensibles a acentos (Q-01)", "tablas literales (Q-02)", "anclas sin acentos (Q-03)", "REAL 20.0 (Q-04)", "cp1252 por defecto (D-04)" |
| **Defectos con decisión de corrección** (D-01, D-02) | Especificados como comportamiento **deseado** (-32602 sin crash; glob funcional) con referencia a DEC-1/DEC-2 — son el objetivo del cambio #1, no la línea base |
| **Requisito declarado de riesgo** (R-01…R-04, R-09, DEC-4) | Especificados para que el alcance sin sandbox y los mensajes de error queden explícitos y no se "arreglen" sin propuesta |
| **Observación sin requisito aprobado** (D-03 laxitud parser, R-06 bucle monohilo como detalle, `+5` en parseNumber) | **No** especificadas; se registran como observaciones/preguntas en §7 |

## 5. Relación con los tests de caracterización

- Los escenarios de las specs corresponden 1:1 con los casos P-01…P-11, J-01…J-05,
  F-01…F-12, S-01…S-09, M-01…M-07, T-01…T-07, E-01…E-10, W-01…W-10, D-01…D-08 del
  diagnóstico §5 (mismos IDs; los que ya se ejecutaron en Fase 1 son la evidencia del
  requisito; el resto se materializarán en el cambio #1 con JUnit 5).
- **Regresión explícita:** `protocolo-mcp` "Parámetros de tipo incorrecto…" → casos P-09/P-10;
  `file` "Búsqueda de ficheros por nombre" (escenario glob) → caso F-06.
- **No se afirma cobertura de tests que no existen:** hasta que el cambio #1 cree la suite
  y `mvn test` sea verde, la cobertura es "evidencia manual de Fase 1" (documentada), no
  automatizada.

## 6. Riesgos y trazabilidad

| Riesgo (diagnóstico §4) | Especificación que lo cubre |
|--------------------------|------------------------------|
| R-01 (comandos arbitrarios) | `shell` → "Alcance sin sandbox (riesgo aceptado)"; `seguridad-y-limites` → "Alcance de desarrollo local" |
| R-02 (ficheros arbitrarios) | `seguridad-y-limites` → "Alcance de desarrollo local" |
| R-03 (SQL arbitrario) | `sqlite` → "Alcance de escritura (riesgo aceptado)" |
| R-04 (inyección de prompt) | `seguridad-y-limites` (alcance) — la mitigación vive en el cliente; se deja explícito |
| R-05 (DoS por crash, D-01) | `protocolo-mcp` → "Parámetros de tipo incorrecto no deben interrumpir la sesión" (objetivo) |
| R-06 (bucle monohilo) | `seguridad-y-limites` → "Procesamiento secuencial" (línea base) |
| R-07 (sin tests) | No especificable como requisito del producto; cubierto por DEC-5 + cambio #1 |
| R-08 (git sin commits) | Mitigado en Fase 1/2 (commits base) |
| R-09 (fugas en errores) | `seguridad-y-limites` → "Mensajes de error" (línea base aceptada) |
| R-10 (parser propio) | `json-util` (requisitos de gramática; bordes en §7) |
| R-11 (residuo npm) | Sin especificar (fuera del producto); DEC-7 |

## 7. Contradicciones, inferencias y decisiones pendientes

**Inferencias (sin ejecutar):** toda la spec `pdf` (7 requisitos) y la lectura `.doc` de
`word` (extracción, info, secciones, búsqueda) — sin fixtures; el Purpose de `pdf` lo
declara. **Pendiente P-1** (fixture `.doc` real) y **D-01…D-08** del diagnóstico §5
(fixtures PDF sintéticos, DEC-6).

**Observaciones sin requisito aprobado (no especificadas a propósito):**
1. **D-03:** el parser acepta trailing garbage tras un mensaje válido y `+5` como número;
   claves duplicadas → última gana (esta sí se especificó). *Pregunta:* ¿se endurece el
   parser en un cambio futuro o se congela? (Actualmente: sin decidir, no bloqueante.)
2. **R-06:** el bucle monohilo se especificó como línea base; la paralelización sería un
   cambio de alcance sin aprobar.
3. **Q-05** (aplastado de runs en `replace_text`): se especificó como limitación
   documentada; el "fix" de preservación de runs sería un cambio futuro.

**Contradicciones detectadas y resueltas:** la intención de `find_files` glob
(documentada en `Main.java`) vs su rotura (D-02) → resuelta por DEC-2: la spec declara
el glob como requerimiento y el cambio #1 lo implementa.

**Decisiones pendientes heredadas (no bloquean):** P-1 (fixture `.doc`), P-2/DEC-7
(residuo npm), y la pregunta D-03 del párrafo anterior.

## 8. Cobertura y limitaciones

- **Cobertura:** las 9 herramientas + protocolo + json-util + transversales: 76 requisitos,
  100+ escenarios (WHEN/THEN) — cada acción de cada herramienta aparece en al menos un
  requisito. Acciones sin escenario dedicado propio (agrupadas con su acción padre):
  `file create_dir` (cubierta por "Escritura y append" implícitamente — *señalado para
  refuerzo en el cambio #1 con test F-xx*), `excel write_range` (agrupada con write_cell),
  `word read_tables` para `.doc` (mensajes de no-soporte).
- **Limitaciones:**
  1. Las specs de `pdf`/`.doc` describen comportamiento inferido del código (no observado);
     el cambio #1 debe validarlas con fixtures antes de tratarlas como línea base firme.
  2. Los requisitos que corrigen D-01/D-02 describen el objetivo, no el estado actual:
     hasta el cambio #1 el código **no** los cumple (desviación conocida y aprobada, DEC-1/2).
  3. No se especificaron requisitos de rendimiento ni de uso con clientes MCP concretos
     (fuera del alcance observado).
- **Comprobaciones:** `openspec validate --all` → 10/10 passed, 0 failed; sin warnings;
  `openspec list --specs` → 76 requisitos; ningún archivo de producto modificado
  (solo `openspec/specs/**` y este documento).

---
*Fin de la Fase 3. Specs generadas y validadas el 2026-11-05. Pendiente de aprobación
humana antes de la Fase 4 (workflow).*
