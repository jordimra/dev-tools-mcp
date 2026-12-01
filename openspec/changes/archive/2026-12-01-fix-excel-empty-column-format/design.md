# Design

## Context

`ExcelTool.formatTable()` (usada por `read_sheet` y `read_range`) calcula el ancho de cada columna como el máximo largo de celda (acotado a 40) y formatea con `String.format("%-" + widths[c] + "s", val)`. Cuando una columna está completamente vacía, `widths[c] == 0` y la spec `%-0s` es inválida para la conversión `s` en Java: lanza `MissingFormatWidthException` cuyo mensaje es literalmente `%-0s`, que `ToolAdapter` convierte en resultado `isError:true`. Verificado en el JDK del proyecto: `String.format("%-0s", "x")` lanza `java.util.MissingFormatWidthException` con mensaje `%-0s`; `String.format("%-1s", "x")` funciona.

Restricciones aplicables (config de proyecto): build offline, sin dependencias nuevas de runtime, sin impacto en el bucle monohilo ni en stdout/stderr (el error se propagaba solo por el resultado de la herramienta).

## Goals / Non-Goals

**Goals:**
- `read_sheet`/`read_range` devuelven la tabla alineada aunque el rango leído incluya columnas de ancho 0.
- La salida de tablas no vacías permanece idéntica byte a byte (los tests de caracterización E-04/E-05 siguen pasando sin cambios).

**Non-Goals:**
- Cambios en el truncado a 40 caracteres por celda, en `max_rows` o en otras acciones de la herramienta.

## Decisions

- **D1 — Ancho mínimo de 1 en `formatTable`**: acotar la anchura usada en la spec con `int w = Math.max(1, widths[c])` y formatear `String.format("%-" + w + "s", val)`.
  - Justificación: cambio de una línea en el único sitio donde se construye la spec de forma dinámica; el ancho 1 en una columna vacía produce un carácter en blanco que conserva los separadores de columna (dos espacios) y la alineación del resto.
  - Alternativas descartadas: (a) prefiltrar columnas vacías antes de formatear — cambia la salida observable (aparecerían menos columnas) y contradice el spec delta; (b) capturar `IllegalFormatException` en `ToolAdapter` — ocultaría el error sin resolver el defecto; (c) sustituir `String.format` por `formatted`/`indent` — mismo defecto con `%-0s` y mayor ruido de diff.
- **D2 — Tests de regresión en `ExcelToolTest`** (JUnit 5, `@TempDir`, fixtures sintéticos): (1) `read_sheet` de un `.xlsx` cuyos datos empiezan en la columna B (columna A vacía, creada con `create` pasando celdas null/`""` en la columna A, que `setCellValue` convierte en celdas en blanco); (2) `read_range` sobre un rango con una columna interior vacía. Ambos aserden la tabla resultante (valores presentes) y la ausencia de `isError`.
- **D3 — No tocar las specs estáticas de `info`/`find`** (`%-30s`, `%-20s`): su ancho es fijo ≥ 1 y no están afectadas.

## Risks / Trade-offs

- [El carácter en blanco de la columna vacía añade una columna "invisible" a la salida] → Aceptado: es el comportamiento más fiel (la columna existe en el libro) y la salida de columnas con datos no cambia.
- [El fixture con celdas null depende de `setCellValue` (`""` → `setBlank`)] → Comportamiento ya probado por tests existentes de `write_range`/`create`; no se modifica.
