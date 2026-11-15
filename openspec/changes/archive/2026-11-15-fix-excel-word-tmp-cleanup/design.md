# Design — fix-excel-word-tmp-cleanup

## Decisiones

- **D1 — Estructura de limpieza.** En `ExcelTool.saveWorkbook` y
  `WordTool.saveDocx`, el par «escribir temporal + `Files.move`» se envuelve
  en `try { … } catch (Exception e) { Files.deleteIfExists(tmp.toPath()); throw e; }`.
  El error se propaga sin modificar el mensaje (la línea base lo convierte en
  `isError` en el adaptador). El caso «el proceso muere a mitad de guardado»
  (matado por fuera) no es cubrible por software y queda como limitación
  documentada; la corrección cubre todos los fallos por excepción (el caso
  realista).

- **D2 — Estrategia de test (Windows-first).** Para forzar el fallo del
  reemplazo: destino existente con `setReadOnly(true)` → `Files.move` con
  `REPLACE_EXISTING` lanza `AccessDeniedException` en Windows. Aserciones:
  `isError` (excepción con mensaje), ausencia de `<nombre>.mcp_tmp` y
  original legible con su contenido previo. Tests en ficheros propios
  (`ExcelSaveAtomicityTest`, `WordSaveAtomicityTest`) para no colisionar con
  los tests generales que crea `add-missing-tool-tests`.

- **D3 — Sin dependencias ni cambios de comportamiento de éxito.**

## Impacto

- Bucle monohilo: sin impacto.
- stdout/stderr: sin cambios.
- Riesgo: bajo; dos métodos pequeños con test de regresión dedicado.
