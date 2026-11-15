# Tareas — fix-excel-word-tmp-cleanup

- [ ] 1.1 `ExcelTool.saveWorkbook`: limpieza del temporal en fallo (D1) +
      regresión `ExcelSaveAtomicityTest` (D2: destino read-only → `isError`,
      sin `.mcp_tmp`, original intacto).
- [ ] 1.2 `WordTool.saveDocx`: limpieza del temporal en fallo (D1) +
      regresión `WordSaveAtomicityTest` (mismo patrón sobre `.docx`).
- [ ] 1.3 `mvn -o test` verde (suite completa; resumen pasados/fallados).
