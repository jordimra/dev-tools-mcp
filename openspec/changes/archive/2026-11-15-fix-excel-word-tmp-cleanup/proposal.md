# Propuesta: Limpieza del fichero temporal en guardados fallidos de Excel/Word

## Por qué

Quirk Q-06 del diagnóstico inicial (§3, «Menor»): las escrituras de Excel y
Word dejan `<nombre>.mcp_tmp` en disco si el proceso muere a mitad de guardado
(inferido del código: `ExcelTool.saveWorkbook` líneas 549-559 y
`WordTool.saveWorkbook` líneas 669-678 no eliminan el temporal si `wb.write`
o `Files.move` fallan). Q-06 no está entre los quirks congelados por DEC-3
(que solo congeló Q-01…Q-05), así que la corrección no contradice la línea
base.

## Qué

- `ExcelTool.saveWorkbook` y `WordTool.saveWorkbook`: si la escritura del
  temporal o el reemplazo falla, el temporal se elimina y el error se propaga
  (`isError`); el fichero original queda intacto (atomo de siempre, sin
  residuos).
- Deltas de spec: `excel` (MODIFIED «Escritura de celdas y rangos» — añade la
  obligación de no dejar temporales en fallo) y `word` (ADDED «Guardado
  atómico» — requisito nuevo que fija la semántica completa: temporal +
  reemplazo + limpieza en fallo).

## Evidencia

- Diagnóstico §3 Q-06 (con referencias `ExcelTool.java:549-559`,
  `WordTool.java:669-678`).
- `src/main/java/com/example/mcp/tools/ExcelTool.java:549-559`,
  `WordTool.java:669-678` (sin `finally` sobre el temporal).
- `openspec/specs/excel/spec.md` (requirement «Escritura de celdas y rangos»:
  «guardar el libro de forma atómica mediante fichero temporal y reemplazo» —
  sin obligación de limpieza en fallo) y `openspec/specs/word/spec.md` (sin
  requirement de guardado).

## Fuera de alcance

- No se cambia la estrategia de guardado (temporal + reemplazo).
- No se tocan las acciones de solo lectura ni otras herramientas.
- No se modifica el comportamiento de éxito (invariante).
