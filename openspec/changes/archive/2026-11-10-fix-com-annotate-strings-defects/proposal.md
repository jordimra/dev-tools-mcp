# Proposal

## Why

La batería de 2026-11-10 sobre `MOONBUGS.COM` (46 080 B, x86 real mode 1983, Borland C) expone dos defectos en las herramientas de análisis COM: `annotate_dos_calls` reporta ~90 % de falsos positivos (43 de 46 «INT» son bytes de data leídos como `CD xx`; solo 3 determinables y correctas), haciendo la salida inutilizable como mapa de interrupciones (D-11); y `string_scan` devuelve `refs: []` en las 168 cadenas detectadas, porque solo resuelve referencias directas (LEA/MOV) y este binario referencia sus strings exclusivamente por tablas de punteros de 16 bits (D-12). `disasm_com` y `cfg_com` se verificaron correctos frente a los bytes crudos.

## What Changes

- **D-11 (alta)** — `annotate_dos_calls`: clasificar cada `CD xx`/`CC` detectado contra el mapa de código (CFG de `cfg_com`): las INT dentro de bloques de código figuran en `int_calls` con AH/AX resuelto (`AhTracker` sobre el bloque); las que caen en data figuran en una lista nueva `suspected_data`. **BREAKING**: `int_calls` deja de incluir INTs en data (hoy figuran todas las detecciones en crudo).
- **D-12 (media)** — `string_scan`: resolver referencias **indirectas**: pasada que escanea palabras de 16 bits (tablas de punteros) cuyo valor apunte al offset de una cadena detectada; se reportan en `refs` con `kind:"indirecta"`. Las directas (LEA/MOV) conservan su forma y ganan `kind:"directa"`.
- Registrar D-11/D-12 en `diagnostico-inicial.md`; test de regresión JUnit 5 por defecto; `mvn test` verde y re-ejecución de la batería sobre `MOONBUGS.COM` (regresión D-11: las INT 21h reales del binario deben figurar en `int_calls`).

## Capabilities

### New Capabilities

- Ninguna.

### Modified Capabilities

- `com-annotate`: clasificación código/data de las interrupciones detectadas (`int_calls` limpia + `suspected_data`); la detección por bytes en crudo se mantiene (D-08).
- `com-strings`: resolución de referencias indirectas (tablas de punteros) en `refs`, además de las directas LEA/MOV.

## Fuera de alcance

- ISA de 32 bits (V30/386) y FPU; código auto-modificable; heurísticas código/data más allá del CFG alcanzable desde el punto de entrada (p. ej. desensamblado multi-entrada o heurística estadística sobre data); cambios en `disasm_com`/`cfg_com` (verificadas correctas en la batería); quirks congelados Q-01…Q-06; allow-lists/sandboxes (DEC-4).

## Impact

- **Modificado:** `ComAnnotateTool.java` (clasificación + `suspected_data`), `StringScanner.java`/`ComStringTool.java` (referencias indirectas), specs `com-annotate`/`com-strings`, tests `ComAnnotateToolTest`/`ComStringToolTest`, `diagnostico-inicial.md` (D-11/D-12).
- **Protocolo/dependencias:** sin dependencias nuevas (build offline); sin impacto en stdout (solo JSON-RPC) ni en el bucle monohilo (O(n) sobre buffers ≤64 KB; el CFG reutiliza `CfgBuilder` existente con sus límites ya acotados).
