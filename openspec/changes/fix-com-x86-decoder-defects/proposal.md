# Proposal

## Why

La batería de pruebas de 2026-11-09 (sobre `MOONBUGS.COM`, 46 080 B, pack ZAX 1985 de Windmill Software, más vectores sintéticos) expone cinco defectos (D-05…D-09, continuación de D-01…D-04 del diagnóstico) en el desensamblador 16 bits y sus herramientas. El decodificador descarta o corrompe opcodes 8086 del núcleo (incluido el prólogo típico de todo `.COM`: `MOV DS,AX`), la tabla ModR/M es errónea en tres casuísticas, los destinos relativos se muestran fuera del marco de direcciones del listado (la spec exige destino absoluto) y `annotate_dos_calls` pierde 8 de 18 `INT 0Bh` reales del binario porque su detección depende de la alineación del desensamblado (ya defectuosa). Consecuencia: la línea base de `add-com-analysis-tools` no se cumple sobre binarios `.COM` reales; el modo lineal se desalinea a partir del primer `8E /r` o `33 /r`.

## What Changes

- **D-06 (importante)** — `X86Decoder.modrm()`: tabla r/m corregida por valor de `mod` (mod=00: r/m=101→`[disp16]`, r/m=110→`[BX]`, r/m=111→`[BP]`; mod=01: r/m=110→`[BX]+disp8`, r/m=111→`[BP]+disp8`; mod=10: r/m=110→`[BX]+disp16`, r/m=111→`[BP+DI]+disp16`; mod=01/10 con r/m=100 → codificación inválida → `DB`).
- **D-05 (importante)** — `X86Decoder.decodeOpcode()`: añadir opcodes 8086 ausentes: familia aritmética/lógica r/m+r/r (`00h-03h`, `08h-0Bh`, `10h-13h`, `18h-1Bh`, `20h-23h`, `28h-2Bh`, `30h-33h`, `38h-3Bh`), `8C /r` (MOV [rm],SP), `8E /r` (MOV Sreg,r16), `8F /1` (POP [rm]), `A8/A9` (TEST AL/AX,imm), `CE` (MOVS Sreg), `CF` (IRET), `DC` (XLAT), `0F B0/B1` (MOV Sreg,r16).
- **D-07 (importante)** — destinos relativos (Jcc/JMP/CALL) en el listado en el mismo marco que la columna `addr` (`origin + destino`); hoy se emite `origin + destino − origin`.
- **D-08 (importante)** — `annotate_dos_calls`: detección de `INT` por escaneo completo de bytes (`CD xx` y `CC`/INT 3) independiente de la alineación del desensamblado; la resolución de AH/AX sigue por desensamblado local (sin cambio de semántica).
- **D-09 (menor)** — ampliar la tabla de anotación con `INT 10h/0Eh` (teletype) y `INT 21h/03h` (hoy «función desconocida» en la llamada de vídeo más habitual).
- **D-10 (menor, [APROBACIÓN])** — desambiguar `off` (offset en el fichero, 0-based) y `addr` (dirección absoluta = `origin + off`) en `disasm_com`, `annotate_dos_calls` y `string_scan` (hoy ambos campos son idénticos).
- Registrar D-05…D-10 en el diagnóstico; test de regresión JUnit 5 por defecto; rebuild completo y re-ejecución de la batería sobre `MOONBUGS.COM`.

## Capabilities

### Modified Capabilities

- `com-disasm`: tabla ModR/M correcta, conjunto de opcodes 8086 completo (en el ámbito 16 bits declarado) y destinos absolutos.
- `com-annotate`: detección de interrupciones independiente de la alineación; tabla de funciones ampliada.
- `com-strings`: semántica `off`/`addr` (D-10).

### New Capabilities

- Ninguna.

## Fuera de alcance

- ISA de 32 bits (V30/386) y FPU (mantenimiento `DB` para esos bytes); extensión del espacio `0F` a opcodes 186+ no listados (SLD/LAR/LSL/IMUL/MOVZX ya cubiertos); código auto-modificable y datos mezclados con código (limitación conocida declarada en `add-com-analysis-tools`); quirks congelados Q-01…Q-05; D-01/D-02 (resueltos en `add-tool-suite`); allow-lists/sandboxes (DEC-4).

## Impact

- **Modificado:** `X86Decoder.java` (ModR/M + mapa de opcodes), `Disassembler.java`/`ComDisasmTool.java` (rebase de destinos), `ComAnnotateTool.java` (detección de INT), `DosFunctions.java` (tabla), salida de las 3 tools (`off`/`addr`, D-10 [APROBACIÓN]).
- **Tests:** `X86DecoderTest`, `ComDisasmToolTest`, `ComAnnotateToolTest`, `DosFunctionsTest` (matriz ModR/M + vectores de la batería).
- **Protocolo/dependencias:** sin cambios; sin dependencias nuevas (build offline); salidas acotadas ya vigentes; sin impacto nuevo en stdout (solo JSON-RPC) ni en el bucle monohilo.
