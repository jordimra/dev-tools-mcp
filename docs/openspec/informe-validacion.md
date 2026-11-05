# Informe de validación — Fase 5 (cierre)

- **Fecha:** 2026-11-05
- **Alcance:** validación de la adaptación del proyecto `mcp-server` (MCP Server Java) a
  OpenSpec: documentación de las 5 fases, configuración, specs, trazabilidad, pruebas y
  riesgos. **No es una certificación integral de seguridad o calidad del producto.**
- **Veredicto: ADAPTADO CON LIMITACIONES ACEPTADAS** (ver §8).

---

## 1. Revisión de los entregables de las cinco fases

| Fase | Entregable | Estado | Observaciones |
|------|-----------|--------|---------------|
| 1 Diagnóstico | `docs/openspec/diagnostico-inicial.md` | ✅ Existente (510 líneas) | Evidencia de ejecución citada (Anexo A); hechos/inferencias/defectos/quirks/decisiones distinguibles; riesgos R-01…R-11 con probabilidad/impacto; 60+ tests de caracterización inventariados; limitaciones declaradas (pdf/.doc sin fixtures) |
| 2 Preparación | `docs/openspec/preparacion.md` + `openspec/config.yaml` | ✅ Existentes | CLI 1.16.0 verificada; config con contexto/reglas/operaciones; doctor ok; **no se declara línea base ejecutable inexistente** |
| 3 Especificaciones | 10 specs en `openspec/specs/` + `docs/openspec/especificaciones-iniciales.md` | ✅ Existentes | 76 requisitos validados (10/10); observado vs confirmado vs objetivo (D-01/D-02) vs observación (D-03) distinguibles |
| 4 Flujo | `docs/openspec/flujo-de-trabajo.md` | ✅ Existente | 12 pasos, puertas G1…G5, trazabilidad, gestión de diferencias; **declara explícitamente que ningún control está automatizado** |
| 5 Validación | este documento | ✅ Existente | — |

**Coherencia entre documentos:** IDs de defectos (D-x), quirks (Q-x), riesgos (R-x),
decisiones (DEC-x) y tests (P/J/F/S/M/T/E/W/D-0x) son consistentes en los 5 documentos
(revisado por lectura cruzada en esta fase).

## 2. Comprobaciones ejecutadas y resultados

| Comprobación | Comando/medio | Resultado |
|--------------|---------------|-----------|
| Validación de specs y cambios | `openspec validate --all` | ✅ 10 passed, 0 failed (Fases 3, 4 y 5) |
| Salud del root | `openspec doctor` | ✅ "OpenSpec root: ok", sin warnings |
| Cambios activos | `openspec list --json` | ✅ `changes: []` (correcto: la adaptación crea solo specs principales; ningún change archivado sin autorización) |
| Diff de la adaptación | `git diff fb814e2..HEAD --stat` | ✅ 15 archivos: 4 docs + config + 10 specs; **`src/` y `pom.xml` intactos** (verificado por separado: 0 cambios de producto) |
| Árbol de trabajo | `git status` | ✅ clean; 5 commits (baseline + 4 fases) |
| Build offline | `mvn -o compile` (Fase 1/2) | ✅ exit 0; `pom.xml` sin cambios desde entonces |
| **Smoke de línea base (Fase 5)** | `req-fase5.jsonl` → `java -jar target\mcp-server.jar` | ✅ 3/3: initialize idéntico al de Fase 1; `tools/list` = 9 herramientas; echo round-trip OK |
| **D-01 sigue vigente (esperado)** | `arguments:["x"]` → java | ✅ **EXIT=1 (crash)** — el requisito de la spec (-32602 sin crash) NO se cumple aún; desviación conocida y aprobada (DEC-1, cambio #1) |
| **D-02 sigue vigente (esperado)** | `find_files *.jsonl` sobre dir con `req-*.jsonl` | ✅ "Sin resultados" — el requisito de glob NO se cumple aún; desviación conocida (DEC-2, cambio #1) |
| Suite automatizada | `mvn test` | ⚠️ **No existe suite** (sin `src/test`, sin JUnit en pom). Limitación documentada (Fase 2 §6); **no se declara ejecución de tests que no hay** |

## 3. Comparación de tests de caracterización antes/después

- **Antes (Fase 1, 2026-11-05 ~19:00-20:10):** batería `req-batch1/2`, `req-find`,
  `req-exfind`, `req-xls`, `req-robust*` — resultados registrados en el diagnóstico §2/Anexo A.
- **Después (Fase 5, ~20:45):** re-smoke `req-fase5` + re-ejecución de los 2 defectos.
- **Comparación:** comportamiento **idéntico** en todos los puntos verificados (handshake,
  tools/list, echo, D-01 crash, D-02 glob). **Cero diferencias**: es coherente porque el
  diff de la adaptación no toca `src/` ni `pom.xml` (evidencia §2). No hay regresiones
  que investigar.
- **Limitación:** no existe línea base *ejecutable* automatizada; la comparación se hizo
  contra evidencia manual registrada (permitido por la Fase 2 §3; la suite materializa en
  el cambio #1).

## 4. Diferencias investigadas, regresiones y cambios intencionales

| Ítem | Tipo | Evidencia | Tratamiento |
|------|------|-----------|-------------|
| `protocolo-mcp` "Parámetros de tipo incorrecto…" (spec) vs crash actual (código) | **Desviación intencional aprobada** | D-01 (crash, EXIT=1, Fase 1 y Fase 5) | DEC-1: corrección en cambio #1 con regresiones P-09/P-10 (deben fallar antes, pasar después — flujo §4) |
| `file` "Búsqueda de ficheros por nombre/glob" (spec) vs literal-rotado (código) | **Desviación intencional aprobada** | D-02 ("Sin resultados" para `*.txt`/`*.jsonl` con ficheros presentes) | DEC-2: corrección en cambio #1 con regresión F-06 |
| Quirks Q-01…Q-05, D-04 en specs vs código | **Coincidentes** (specs congelan el comportamiento) | Fase 1 §2.6-2.9 | DEC-3: línea base; cambios solo por delta futura |
| `pdf`/`.doc` specs vs sin observación en vivo | **Inferencia del código** (no defecto) | Diagnóstico §2.8 | Señalada en el Purpose de `pdf`; fixtures pendientes (P-1, DEC-6) |

**Sin regresiones ni fallos ocultos.** No se modificó ningún test para "hacer pasar" nada
(no existen tests automatizados).

## 5. Trazabilidad requisitos ↔ evidencia ↔ tests ↔ riesgos

| Capacidad (spec) | Evidencia (diagnóstico) | Tests (IDs) | Riesgos ligados |
|------------------|-------------------------|-------------|-----------------|
| protocolo-mcp (10 req) | §2.1 + Anexo A (crash) | P-01…P-11 | R-05 (D-01) |
| json-util (4 req) | §2.9 | J-01…J-05 | R-10, D-03 (obs.) |
| file (11 req) | §2.2 | F-01…F-12 | R-02, D-02 (DEC-2) |
| shell (7 req) | §2.3 | S-01…S-09 | R-01 (DEC-4) |
| markdown (6 req) | §2.4 | M-01…M-07 | — |
| sqlite (8 req) | §2.5 | T-01…T-07 | R-03 (DEC-4) |
| pdf (7 req) | §2.8 (inferido) | D-01…D-08 (prop.) | — (solo lectura) |
| excel (9 req) | §2.6 | E-01…E-10 | — |
| word (8 req) | §2.7 | W-01…W-10 | — |
| seguridad-y-limites (6 req) | §4 (riesgos), DEC-4 | transversal | R-01…R-04, R-06, R-09 |

Cada requisito cita su fuente (evidencia/DEC/quirk) dentro de la spec; los IDs de tests
apuntan al inventario del diagnóstico §5 (única fuente de la suite futura).

## 6. Riesgos residuales y controles verificados

| Riesgo | Estado tras adaptación | Evidencia |
|--------|------------------------|-----------|
| R-01…R-04 (alto privilegio) | **Aceptados explícitamente** (DEC-4, delegación del usuario 2026-11-05); ahora también explícitos en specs (`shell`, `sqlite`, `seguridad-y-limites`) | specs citadas; sin allow-list por decisión |
| R-05 (DoS, D-01) | **Abierto** hasta cambio #1; spec define el objetivo | crash re-verificado en Fase 5 (EXIT=1) |
| R-06 (monohilo) | Abierto (línea base especificada) | spec `seguridad-y-limites` |
| R-07 (sin tests) | **Abierto**; mitigación planificada (cambio #1, JUnit 5.11.0 offline verificado) | `pom.xml` sin deps de test; `mvn test` no ejecuta nada |
| R-08 (git sin commits) | **Mitigado** | 5 commits (fb814e2…HEAD), árbol clean |
| R-09 (fugas en errores) | Aceptado (línea base) | spec `seguridad-y-limites` |
| R-10 (parser propio) | Abierto (grammar especificada; bordes pendientes) | spec `json-util` |
| R-11 (residuo npm) | Abierto (DEC-7: mantener por ahora) | `package.json` sin cambios |
| **N-1 (nuevo)** | Paquete global `openspec@0.0.0` (stub 2019, sin bin) puede confundir con el CLI real (`@fission-ai/openspec`) | Fase 2 §1 | **Menor**; documentado; no bloquea |
| **N-2 (nuevo)** | `openspec archive` no ejecutado aún (comportamiento de fusión conocido por el validador, no por uso) | Flujo §9.3 | **Menor**; primera ejecución será el cierre del cambio #1 (G4) |

**Matriz de severidad:** no existe matriz aprobada → se mantienen probabilidad/impacto
separados; sin severidad única calculada.

## 7. Hallazgos clasificados

| ID | Clase | Hallazgo | Evidencia | Corrección propuesta | Estado |
|----|-------|----------|-----------|----------------------|--------|
| H-1 | **Importante** | Desviación spec vs código D-01 (crash) — objetivo definido, fix pendiente | §2 (EXIT=1), DEC-1 | Cambio #1: catch en dispatch → -32602 + regresiones P-09/P-10 (fallan antes) | Planificado (cambio #1, requiere G1) |
| H-2 | **Importante** | Desviación spec vs código D-02 (glob) — objetivo definido, fix pendiente | §2 ("Sin resultados"), DEC-2 | Cambio #1: fix `FileTool.java:357-358` + regresión F-06 | Planificado (cambio #1, requiere G1) |
| H-3 | **Importante** | Sin suite automatizada (R-07): la línea base es evidencia manual | Fase 2 §6 | Cambio #1: JUnit 5 + suite P/J (y base F/S/M/T/E/W) | Planificado (DEC-5) |
| H-4 | Menor | `pdf` (7 req) y lectura `.doc` no observados en vivo | Diagnóstico §2.8 | Fixtures sintéticos PDF (PDFBox) + `.doc` real (P-1) al materializar tests | Pendiente P-1 |
| H-5 | Menor | D-03 (laxitud del parser) sin decisión: congelar o endurecer | Diagnóstico §2.9 | Decisión G5 en el momento del primer cambio que toque `JsonUtil` | Pendiente |
| H-6 | Menor | Ningún control de flujo automatizado (sin CI/hooks) | Flujo §9.1 | Aceptado para proyecto local; opcional: `pre-commit` simple si se desea | Aceptado implícitamente (delegación) |
| H-7 | Menor | Stub npm `openspec@0.0.0` global (N-1) | Fase 2 §1 | Opcional: `npm rm -g openspec` (no toca el CLI real) | Pendiente (no bloquea) |
| H-8 | Menor | `package.json`/`node_modules/uv` sin justificar (DEC-7) | Fase 1 §1 | Confirmar con usuario si es residuo y eliminar | Pendiente (no bloquea) |

**Sin hallazgos bloqueantes.**

## 8. Veredicto y limitaciones aceptadas

**Veredicto: ADAPTADO CON LIMITACIONES ACEPTADAS**

Justificación (evidencia, no opinión):
- Los 5 entregables existen, citan evidencia, distinguen hecho/inferencia/requisito y
  son coherentes entre sí (§1).
- Config y specs validados con la CLI instalada: `openspec validate --all` 10/10,
  `doctor` ok, sin cambios activos (§2).
- La adaptación no alteró el producto (diff §2); la línea base re-observada en Fase 5 es
  idéntica a la de Fase 1 (§3).
- Ninguna decisión crítica está pendiente: DEC-1…DEC-8 resueltas (diagnóstico §7); los
  pendientes restantes (H-4…H-8) **no bloquean** el uso de la adaptación.
- Las limitaciones siguientes están **aceptadas** (delegación explícita del usuario:
  "Haz lo que consideres correcto antes de continuar", 2026-11-05):
  1. H-1/H-2: specs con objetivo D-01/D-02 que el código aún no cumple (fix aprobado,
     cambio #1).
  2. H-3: línea base no automatizada hasta el cambio #1.
  3. H-4: capacidades pdf/.doc especificadas por inferencia de código.
  4. H-6: controles de flujo documentados, no automatizados.

**Una limitación aceptada no convierte una prueba fallida en superada**: los requisitos
D-01/D-02 quedan **no cumplidos por el código actual** hasta el cierre del cambio #1.

## 9. Archivos afectados y acciones correctivas recomendadas

**Archivos de la adaptación (todos commitados, HEAD):**
`docs/openspec/{diagnostico-inicial,preparacion,especificaciones-iniciales,flujo-de-trabajo,informe-validacion}.md`,
`openspec/config.yaml`, `openspec/specs/*/spec.md` (10). Entorno global: `@fission-ai/openspec@1.16.0`.

**Acciones recomendadas (orden):**
1. **Cambio #1** (requiere G1): infraestructura JUnit 5.11.0 + surefire 3.2.5; regresiones
   P-09/P-10 (D-01) y F-06 (D-02) — que fallen contra el código actual; fixes; suite
   protocolo/JsonUtil (P-01…P-11, J-01…J-05); `mvn test` verde.
2. Suite por herramientas (F/S/M/T/E/W) + fixtures PDF sintéticos (D-0x) y `.doc` (W-09,
   si se aporta — P-1).
3. Decidir H-5 (parser laxo) al tocar `JsonUtil`.
4. Opcional: H-7 (`npm rm -g openspec`) y H-8 (residuo npm) cuando el usuario confirme.

**Conservación:** el diagnóstico inicial se conserva como referencia histórica; este
informe no lo sustituye.

---
*Fin de la validación. Fase 5 completada el 2026-11-05. La adaptación está lista para su
primer uso: el siguiente paso es el cambio #1 (propuesta + G1). Ningún cambio se ha
archivado; no se solicita archive sin autorización expresa.*
