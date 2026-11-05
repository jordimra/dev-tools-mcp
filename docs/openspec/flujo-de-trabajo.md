# Flujo de trabajo — Fase 4

- **Fecha:** 2026-11-05
- **Entradas:** diagnóstico (§7 decisiones, §5 tests), preparación (CLI 1.16.0, config),
  especificaciones (10 capacidades, 76 requisitos validados), `openspec/config.yaml`
  (reglas y operaciones), commits base `fb814e2…7c27c8e`.
- **Resultado:** ciclo de cambio definido con puertas de aprobación, trazabilidad y
  gestión de tests. **Ningún control está automatizado** (no hay CI ni hooks): todos son
  disciplina documentada de agente+usuario, y se dice explícitamente donde aplica.

---

## 1. Ciclo de cambio y responsabilidades

**Rol Usuario:** decide (alcances, quirks, riesgos), aprueba antes de implementar, aprueba
el archive, resuelve los `[APROBACIÓN]` de las tareas.

**Rol Agente:** planifica (proposal/specs/design/tasks), ejecuta la implementación
aprobada, ejecuta y compara tests, documenta evidencias, propone el archive (no lo decide).

**Ciclo (12 pasos, adaptado a este proyecto):**

1. **Explorar:** `git status` (árbol limpio), `openspec list` (cambios activos),
   `openspec list --specs`, código y documentación relevante; `docs/openspec/*` como contexto.
2. **Proponer:** `openspec new change "<nombre-kebab>"` → `proposal.md` (qué y por qué,
   ≤ 500 palabras, "Fuera de alcance" siempre, citas D-x/Q-x/DEC-x).
3. **Deltas:** `specs/<capacidad>/spec.md` bajo el cambio, con secciones
   `## ADDED/MODIFIED/REMOVED/RENAMED Requirements`; cada requirement con SHALL/MUST
   en el cuerpo y ≥1 `#### Scenario:` (WHEN/THEN). Un MODIFIED reescribe el bloque
   completo: **debe repetir todos los escenarios vigentes** (el validador lo exige,
   `findScenarioLossIssues`).
4. **Diseñar:** `design.md` (decisiones, alternativas, riesgos; ninguna dependencia de
   runtime nueva sin justificar — build offline).
5. **Tareas:** `tasks.md` (≤ 2 h cada una, verificable; fix ⇒ test de regresión en la
   misma tarea; `[APROBACIÓN]` donde toque).
6. **Aprobación humana** del paquete de artefactos **antes** de tocar código.
7. **Línea base de tests previa:** ejecutar la suite pertinente (ver §4) y registrar
   resultados **antes** de implementar (para cambios de comportamiento: los tests de
   regresión del defecto deben **fallar antes** y pasar después).
8. **Implementar** solo el alcance aprobado; `mvn test` tras cada tarea.
9. **Volver a ejecutar** los tests y comparar antes/después.
10. **Investigar** cualquier diferencia; corregir regresiones; si el cambio de
    comportamiento es intencional, exigir delta aprobada + actualización explícita del test.
11. **Verificar:** `openspec validate --all` en verde; requisitos, riesgos y diff
    revisados; nada fuera de alcance tocado.
12. **Archive** solo con autorización expresa: `openspec archive "<nombre>"` — esto
    fusiona las deltas en `openspec/specs/` y mueve el cambio a `changes/archive/`.

**Herramientas del ciclo (todas verificadas, §9):** CLI `openspec` 1.16.0, comandos
`opsx-*` de `.opencode/commands`, `mvn`, `git`.

## 2. Aprobaciones necesarias (puertas)

| Puerta | Cuándo | Quién |
|--------|--------|-------|
| G1 | Antes de implementar (artefactos listos) | Usuario |
| G2 | Tareas marcadas `[APROBACIÓN]` | Usuario |
| G3 | Cambio de quirk congelado (Q-01…Q-05, D-04) o de riesgo aceptado (DEC-4) | Usuario (siempre) |
| G4 | Antes de `openspec archive` | Usuario (autorización expresa) |
| G5 | Decisión nueva de alcance/seguridad/compatibilidad | Usuario |

## 3. Artefactos requeridos por cambio

- `openspec/changes/<nombre>/proposal.md`
- `openspec/changes/<nombre>/specs/<capacidad>/spec.md` (deltas) — salvo `skip_specs`
  declarado en `.openspec.yaml` (solo para cambios sin impacto en specs, p. ej. refactors)
- `openspec/changes/<nombre>/design.md` (condicional en el esquema; se omite solo si
  `instructions` lo marca opcional)
- `openspec/changes/<nombre>/tasks.md` (con checkboxes `[ ]`/`[x]`; el progreso se mide
  por checkboxes)
- Evidencia: resultados de tests (antes/después), salida de `openspec validate --all`.

**Trazabilidad obligatoria por cambio (registro en `tasks.md` o informe del change):**
requisitos/escenarios afectados · proposal+delta+design · tests de caracterización
afectados (IDs del diagnóstico §5) · resultados antes/después · riesgos y mitigaciones ·
evidencia de validación · diff revisado.

## 4. Cuándo ejecutar tests de caracterización y suite ordinaria

- **Siempre antes y después** de un cambio que toque comportamiento cubierto por specs
  (las 10 capacidades) o por los tests del diagnóstico §5.
- **Suite ordinaria:** `mvn test` (desde el cambio #1; hoy no existe — ver §9).
- **Caracterización:** la suite JUnit 5 que materialice §5 del diagnóstico (P/J/F/S/M/T/E/W/D).
- **Smoke de protocolo** (cualquier cambio en `McpServer`/`JsonUtil`):
  `Get-Content <req>.jsonl -Encoding UTF8 | java -jar target\mcp-server.jar 2> stderr.log`
  con el lote de peticiones correspondiente (patrón de los `req-*.jsonl` de Fase 1).
- **Orden para el cambio #1 (regresión D-01/D-02):**
  1. Añadir JUnit 5.11.0 + surefire 3.2.5 (offline).
  2. Escribir tests P-09/P-10/F-06 → **deben fallar contra el código actual** (prueba de
     que capturan el defecto).
  3. Implementar fix → tests pasan; `mvn test` verde; smoke de protocolo completo.
- **Entorno de tests:** siempre `@TempDir`/scratch, fixtures sintéticos, sin red, sin
  datos reales. Nunca reproducir efectos irreversibles sobre el entorno del usuario.

## 5. Comparación de resultados y gestión de diferencias

- Registrar salida de `mvn test` (resumen + fallos) **antes** de implementar y
  **después**.
- Diferencia no esperada → **investigar la causa antes de tocar nada**: ¿regresión?
  ¿cambio intencional no cubierto por delta? ¿test frágil?
- **Prohibido** ajustar el expected de un test solo para que pase el código nuevo.
- Cambio intencional de comportamiento → exige: delta aprobada (G1/G3) + criterios de
  aceptación + actualización **explícita** del test (con referencia a la delta en el
  commit/registro).
- Comportamiento observado que parece defecto → documentar el conflicto (no convertirlo
  automáticamente en requisito ni en fix) y solicitar decisión (G5).

## 6. Criterios para actualizar tests

1. Hay delta de spec aprobada que cambia el comportamiento cubierto.
2. El test se actualiza **tras** implementar el cambio, citando el ID de la delta.
3. Si el test no es repetible (p. ej. W-09 `.doc` sin fixture; D-0x sin PDF) → registrar
   la limitación y el método alternativo (verificación manual documentada, como en
   `preparacion.md` §7).
4. Los tests de defecto (P-09/P-10/F-06) se invierten de "falla" a "pasa" solo con el
   fix aprobado; nunca se eliminan sin decisión (G5).

## 7. Gestión de fallos, riesgos y bloqueos

| Situación | Acción |
|-----------|--------|
| Test rojo tras un cambio | Detener; investigar; corregir o escalar (G5). No avanzar con rojos (config `operations.apply`) |
| Riesgo nuevo detectado | Registrar en el design del change con escenario/evidencia/prob/impacto; si es de seguridad o alcance → G5 |
| Verificación no disponible (fixture, herramienta) | Registrar como pendiente con método alternativo; no afirmar cobertura inexistente |
| Cambios locales del usuario (trabajo en curso) | **Nunca sobrescribir**; `git status` antes de cada paso; si hay conflicto, detener y preguntar |
| Validador `openspec` en error | Corregir el artefacto (no el validador); si el error es de la herramienta, registrar y trabajar con `instructions` manuales |
| Bloqueo de decisión | Detener solo el trabajo afectado; continuar lo independiente si existe |

## 8. Verificación, revisión del diff y archive

**Checklist de cierre de cada cambio (antes de G4):**
- [ ] `openspec validate --all` → 0 errores (y sin warnings nuevas)
- [ ] `mvn test` verde; resumen antes/después registrado
- [ ] Todas las tareas `[x]` con evidencia; ninguna `[!]` sin resolver
- [ ] Diff revisado: solo archivos del alcance; sin cambios de funcionalidad fuera de delta
- [ ] Riesgos del design revisados contra el resultado
- [ ] Autorización expresa del usuario → `openspec archive "<nombre>"`
- [ ] Tras archive: `openspec validate --all` de nuevo (las specs principales absorbieron
      las deltas) + commit del resultado

## 9. Comandos comprobados y limitaciones conocidas

**Comandos verificados en este entorno (2026-11-05):**
| Comando | Uso | Estado |
|---------|-----|--------|
| `openspec list [--specs] [--json]` | Cambios/specs, root | ✅ exit 0 |
| `openspec context --json` | Root + contexto | ✅ exit 0 |
| `openspec schemas --json` | Schemas disponibles | ✅ `spec-driven` |
| `openspec doctor` | Salud del root | ✅ ok |
| `openspec validate --all` | Validar specs+cambios | ✅ 10/10 passed |
| `openspec new change "<n>"` / `status --change "<n>" --json` / `instructions <artifact> --change "<n>" --json` | Crear/planificar | Superficie confirmada por `--help` y `opsx-*`; ejecución concreta en el cambio #1 |
| `openspec archive "<n>"` | Archivar + fusionar specs | Superficie confirmada; **no ejecutado** (requiere G4) |
| `mvn -o compile` / `mvn package` | Build offline | ✅ exit 0 (Fase 1/2) |
| `mvn test` | Suite | ⚠️ aún sin tests; operativo desde el cambio #1 |
| Smoke stdio | Protocolo | ✅ usado en Fase 1 (patrón `req-*.jsonl`) |

**Limitaciones conocidas:**
1. **Ningún control está automatizado**: no hay CI, pre-commit hooks ni runners; las
   puertas G1…G5 y los checklists son disciplina documentada (agente+usuario).
2. `openspec archive` no se ha ejecutado aún: su comportamiento de fusión (MODIFIED
   reemplaza el bloque completo, pérdida de escenarios → error) se conoce por el
   validador, no por ejecución.
3. W-09 (`.doc`) y D-0x (PDF) sin fixtures → verificación manual o fixtures futuros
   (pendientes P-1, DEC-6).
4. El flujo asume un solo autor activo (usuario+agente); sin coordinación multi-agente
   concurrente definida.

---
*Fin de la Fase 4. Flujo definido y verificado el 2026-11-05. Pendiente de aprobación
humana antes de la Fase 5 (validación).*
