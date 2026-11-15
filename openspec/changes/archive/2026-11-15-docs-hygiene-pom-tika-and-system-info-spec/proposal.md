# Propuesta: Higiene del comentario Tika en `pom.xml` y spec de `system_info`

## Por qué

Dos desviaciones detectadas en la revisión de mejoras 2026-11-15 (M04+M05):

1. **Comentario `pom.xml` contradictorio (M04).** Las líneas 85-104 contienen
   dos bloques de comentario superpuestos sobre la dependencia OCR: el bloque 1
   afirma «`tika-parser-ocr-module` es solo un POM sin clases; se usa
   `tika-parsers` que contiene el código real de OCR», pero la dependencia
   declarada es `org.apache.tika:tika-parser-ocr-module:3.3.0` + `tika-core`
   (bloque 2, el correcto). Residuo de la decisión D1 del cambio archivado
   `cambio-implementacion-ocr-tika-parser`. Un lector podría "corregir" el pom a
   `tika-parsers` y romper el build offline (`mvn -o package`).
2. **`system_info` sin spec (M05).** La herramienta `system_info` no está
   cubierta por ningún requirement; solo figura en la lista de `tools/list`
   (spec `protocolo-mcp`, «Enumeración de herramientas»,
   `protocolo-mcp/spec.md:24`). Hueco de trazabilidad: 30 de las 31
   herramientas tienen spec propia.

## Qué cambios

- `pom.xml`: eliminar el bloque de comentario obsoleto (primer bloque, líneas
  ~85-94) y conservar el bloque correcto que describe
  `tika-parser-ocr-module` + `tika-core`. Sin cambio de dependencias ni
  versiones.
- Nueva spec `system-info` (capacidad nueva): requirement del comportamiento
  observado de la herramienta `system_info` (sin argumentos; salida de texto
  con OS, Java, procesadores y memoria JVM según
  `SystemInfoTool.java:38-53`), con escenarios de caracterización.

## Capacidades

### Nuevas capacidades

- `system-info`: comportamiento y formato de salida observable de la
  herramienta `system_info`.

### Capacidades modificadas

(ninguna)

## Impacto

- `pom.xml` (solo comentario; cero cambio de build).
- `openspec/changes/docs-hygiene-pom-tika-and-system-info-spec/specs/system-info/spec.md`
  (delta ADDED; al archivar se crea `openspec/specs/system-info/spec.md`).
- Sin efecto sobre `src/`, la suite de tests ni el fat JAR.

## Fuera de alcance

- No se modifican dependencias, versiones ni plugin del `pom.xml`.
- No se cambia el comportamiento de `system_info` (sin cambio de código; la
  spec documenta la línea base existente).
- No se tocan otras specs ni la lista de `tools/list` (el recuento de 31
  herramientas ya incluye `system_info`).
