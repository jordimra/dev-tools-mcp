# Tasks

## 1. Comentario de `pom.xml`

- [x] 1.1 Eliminar el primer bloque de comentario obsoleto de `pom.xml` (el que afirma «se usa `tika-parsers` que contiene el código real de OCR», líneas ~86-94), conservando el bloque correcto que describe `tika-parser-ocr-module` + `tika-core` y sin tocar los bloques `<dependency>` ni versiones. Verificación: `mvn -o compile` exit 0 y `Select-String -Path pom.xml -Pattern 'tika-parsers' -SimpleMatch` no devuelve coincidencias.

## 2. Spec `system-info`

- [x] 2.1 Revisar el delta `specs/system-info/spec.md` (2 requirements ADDED: «Información de sistema sin argumentos» y «Salida estable y acotada») frente a `SystemInfoTool.java:38-53` y `SystemInfoToolTest` (etiquetas `OS:`/`Java:`/`Procesadores:`/`Memoria:`, `Procesadores:N` coherente con `Runtime.availableProcessors()`, longitud < 2000) para que los escenarios coincidan con la caracterización. Verificación: `openspec validate "docs-hygiene-pom-tika-and-system-info-spec"` sin errores.

## 3. Verificación final

- [x] 3.1 Comprobar ausencia de impacto sobre la línea base (cambio de documentación pura): `mvn -o test` verde. Verificación: exit code 0.

## Workflow follow-up

- Archivar el cambio tras la revisión; el archive copiará el delta a `openspec/specs/system-info/spec.md` (capacidad nueva).
