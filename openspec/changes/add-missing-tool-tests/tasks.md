# Tareas — add-missing-tool-tests

- [ ] 1.1 `SqliteToolTest`: query/execute/list_tables/describe_table/
      list_databases, `max_rows` (límite y aviso), errores SQL (`isError`),
      Q-04 (REAL `20` → `"20.0"`). Fixture `.db` en `@TempDir`.
- [ ] 1.2 `ShellToolTest`: `cmd`/`powershell`/`run` (exit code + stdout),
      timeout (`isError`), truncado a 50 000 caracteres, `merge_stderr`,
      `env`, `working_dir` (inexistente → error). Solo scratch.
- [ ] 1.3 `MarkdownToolTest`: `to_html`, `to_text` (Q-02: sintaxis de tablas
      literal), `extract_toc` (Q-03: anclas sin acentos), `extract_links`,
      `summary`. Fixture `.md` sintético.
- [ ] 1.4 `WordToolTest`: `.docx` (create con título/párrafos, extract_text,
      info, list_sections, read_tables, search, replace_text con conteo —
      línea base Q-05, append_text) y rechazos `.doc` (create/replace/append
      → error no soportado; DEC-6).
- [ ] 1.5 `ExcelToolTest`: create `.xlsx` y `.xls`, list_sheets, read_sheet
      (límite/aviso), read_range, cell_info, write_cell (numérico y fórmula),
      find (Q-01: `beta`→`Beta` sí; `alfa`→`Álfa` no), info, detección de
      formato (extensión no soportada → error).
- [ ] 1.6 `PdfToolTest`: fixture sintético PDFBox (DEC-6): extract_text,
      extract_page, info, list_pages, search, solo lectura (sin acciones de
      escritura), errores (no existe, no es PDF).
- [ ] 1.7 `SystemInfoToolTest`: salida no vacía, acotada, sin `isError`.
- [ ] 1.8 `mvn -o test` verde completo (suite previa 445 `@Test` + nuevos;
      resumen pasados/fallados).
