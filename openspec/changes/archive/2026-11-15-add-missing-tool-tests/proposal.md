# Propuesta: Tests de las siete herramientas sin cobertura

## Por qué

Siete herramientas no tienen ningún test en `src/test` (verificado: 0
referencias a las clases en la suite actual, 445 `@Test`): `sqlite`, `shell`,
`markdown`, `word`, `excel`, `pdf` y `system_info`.

El diagnóstico inicial (`docs/openspec/diagnostico-inicial.md`) las incluyó en
el inventario de tests de caracterización priorizado §5 (familias S, M, T, E,
W, D) y el riesgo R-07 («sin tests automatizados: cualquier cambio es ciego»)
quedó resuelto solo a medias: el núcleo (protocolo, JsonUtil, file, x86,
browser, add-tool-suite) está cubierto, pero las herramientas de mayor uso de
la línea base original (documentos, BD, shell) siguen sin pruebas. Los
quirks congelados Q-01…Q-05 (DEC-3) solo están protegidos si existen tests
que los capturen; hoy ninguno lo hace para estas herramientas.

Decisiones previas que habilitan el cambio: DEC-5 (JUnit 5 5.11.0 +
surefire 3.2.5, offline OK) y DEC-6 (fixtures PDF sintéticos con PDFBox;
`.doc` no automatizable sin fichero real).

## Qué

Nuevos tests JUnit 5 (sin cambios de comportamiento; capturan la línea base
observada, quirks incluidos):

- `SqliteToolTest`: query/execute/list_tables/describe_table/list_databases,
  límite `max_rows`, errores SQL, quirk Q-04 (REAL → `"20.0"`).
- `ShellToolTest`: cmd/powershell/run, timeout, truncado a 50 000 caracteres,
  `merge_stderr`, `env`, `working_dir`; solo en directorios scratch `@TempDir`.
- `MarkdownToolTest`: to_html, to_text (quirk Q-02: tablas literales),
  extract_toc (quirk Q-03: anclas sin acentos), extract_links, summary.
- `WordToolTest`: .docx create/extract_text/info/list_sections/read_tables/
  search/replace_text/append_text (línea base de Q-05) y rechazos `.doc`
  (DEC-6: sin fixture real, solo verificación de errores).
- `ExcelToolTest`: create .xlsx/.xls, list_sheets, read_sheet, read_range,
  cell_info, write_cell, find (quirk Q-01: acentos no normalizados), info,
  detección de formato.
- `PdfToolTest`: fixtures sintéticos PDFBox (DEC-6): extract_text,
  extract_page, info, list_pages, search, solo lectura, errores de entrada.
- `SystemInfoToolTest`: salida básica y acotada.

Fixture: datos sintéticos generados en `@TempDir`; sin datos reales, sin red.

## Evidencia

- `src/test/**`: ausencia de tests para las 7 clases (revisión 2026-11-15).
- Diagnóstico §5 (inventario S/M/T/E/W/D), §3 Q-01…Q-05, §4 R-07, §7 DEC-3/DEC-5/DEC-6.
- Specs existentes: `sqlite`, `shell`, `markdown`, `word`, `excel`, `pdf`
  (los tests las verifican; no se modifica ninguna spec).

## Fuera de alcance

- No se modifica ninguna herramienta, spec ni configuración.
- No se automatiza la lectura de `.doc` real (DEC-6: W-09, verificación manual).
- No se añaden dependencias (build offline; solo JUnit 5 y librerías ya presentes).
