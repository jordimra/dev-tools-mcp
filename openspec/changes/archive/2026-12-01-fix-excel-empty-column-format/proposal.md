# Proposal

## Why

Las acciones `read_sheet` y `read_range` de la herramienta `excel` fallan con un error opaco `%-0s` (`isError:true`) siempre que la tabla leída contiene una columna completamente vacía (p. ej. la hoja empieza en la columna B, o el rango incluye columnas en blanco). Causa raíz: `ExcelTool.formatTable()` construye la especificación de formato Java como `"%-" + widths[c] + "s"`; cuando todas las celdas de una columna son vacías, el ancho calculado es `0` y la spec `%-0s` es inválida para la conversión `s` en Java: lanza `MissingFormatWidthException` cuyo mensaje es literalmente `%-0s`, que `ToolAdapter` devuelve como contenido del resultado con `isError:true`. Verificado en el JDK del proyecto: `String.format("%-0s", "x")` lanza `java.util.MissingFormatWidthException` con mensaje `%-0s`.

El defecto no fue capturado en el diagnóstico de línea base (E-04/E-05, §3, solo observaron hojas donde la primera columna tenía datos); se detecta en uso real con libros que tienen columnas iniciales vacías.

## What Changes

- Corregir `ExcelTool.formatTable()` para que la anchura de cada columna en la spec de formato sea ≥ 1, de modo que las columnas de ancho 0 (completamente vacías) no generen la spec inválida `%-0s`.
- Comportamiento resultante: `read_sheet` y `read_range` con columnas vacías (iniciales o interiores) devuelven la tabla alineada con normalidad en lugar de `isError:true` con `%-0s`.
- Tests de regresión (JUnit 5): libro con datos desde la columna B (`read_sheet`) y rango con columna vacía interior (`read_range`).

## Capabilities

### New Capabilities

(Ninguna)

### Modified Capabilities

- `excel`: se modifican los requirements «Lectura de hojas» y «Lectura de rangos» para exigir que una tabla con columnas de ancho 0 (vacías por completo) se devuelva correctamente, sin error de formateo.

## Impact

- Código: `src/main/java/com/example/mcp/tools/ExcelTool.java` (solo `formatTable`); tests en `src/test/java/com/example/mcp/tools/ExcelToolTest.java`.
- Sin dependencias nuevas, sin cambios de protocolo MCP, de schema de herramienta, ni de stdout/stderr.
- El formato de alineación de las tablas no vacías no cambia; los tests de caracterización existentes (E-04/E-05) siguen siendo válidos.

## Fuera de alcance

- Otras acciones de lectura (`cell_info`, `find`, `info`): no usan `formatTable`.
- Cambio de la semántica de truncado a 40 caracteres por celda ni de `max_rows`.
- No se modifica ningún quirk congelado Q-01…Q-05 de la línea base.
