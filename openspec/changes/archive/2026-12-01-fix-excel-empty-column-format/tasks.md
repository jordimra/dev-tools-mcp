# Tasks

## 1. Fix de formatTable con tests de regresión

- [x] 1.1 Añadir a `src/test/java/com/example/mcp/tools/ExcelToolTest.java` dos tests JUnit 5 de regresión (design D2): `read_sheet` sobre un `.xlsx` de `@TempDir` cuyos datos empiezan en la columna B (columna A vacía, creada con `create` pasando `null`/`""` en la columna A) y `read_range` sobre `A1:C3` con la columna B vacía; ambos aserden los valores de la tabla y la ausencia del error `%-0s`. Verificación: ejecutarlos contra el código actual y confirmar que fallan con `MissingFormatWidthException`/`%-0s` (rojo).
- [x] 1.2 Aplicar el fix en `ExcelTool.formatTable()` (design D1): acotar la anchura de la spec con `Math.max(1, widths[c])` antes de `String.format("%-" + w + "s", val)`. Verificación: `mvn test -Dtest=ExcelToolTest` verde, incluidos los tests de 1.1.

## 2. Verificación de línea base

- [x] 2.1 Ejecutar `mvn test` completo. Verificación: toda la suite verde sin cambios en los tests de caracterización existentes (E-04/E-05: read_sheet/read_range); la salida de tablas no vacías es idéntica (los tests existentes no se modifican).
- [x] 2.2 Ejecutar `mvn package`. Verificación: build verde y `target/dev-tools-mcp.jar` generado.
