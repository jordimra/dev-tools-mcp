# Design

## Contexto

El paquete `com.example.mcp.x86` (Java puro, sin dependencias) desensambula `.COM` de la familia 8088/8086/80186/NEC V20: `X86Decoder` (opcodes + ModR/M), `Disassembler` (recorrido lineal/recursivo con `origin`), `ComImage`, y las tools `disasm_com`/`cfg_com`/`annotate_dos_calls`/`string_scan` (paquete `tools`). La batería de pruebas de 2026-11-09 (`MOONBUGS.COM` 46 080 B + vectores sintéticos vía `bytes_b64`) reveló defectos de decodificación con evidencia reproducible.

## Causa raíz (evidencia en código, HEAD 1f861d7)

- **D-06 (tabla ModR/M)** — `X86Decoder.modrm()` (líneas 476-499):
  - `else if (rm == 4) extra = 2;` da `[disp16]` solo a r/m=100; r/m=101 (que en 16 bits también es `[disp16]`) no consume desplazamiento.
  - El `switch (rm)` no depende de `mod`: `case 5 -> base = BX` (con mod=00 debe ser `[disp16]`), `case 6 -> base = BP` (con mod=00 debe ser `[BX]`), `case 7 -> index = DI` (con mod=00 debe ser `[BP]`; con mod=01 debe ser `[BP]+disp8`, no `[DI]+disp8`).
  - Evidencia observada: `C6 05 41 00 55`→`MOV [BX],41h`+`DB 00h`+`PUSH BP` (debe ser `MOV [0041h],55h`); `8B 1E`→`MOV BX,[BP]` (debe ser `MOV CX,[BX]`); `8B 1F`→`MOV BX,[DI]` (debe ser `MOV CX,[BP]`); `C6 0F 41`→`MOV [DI],41h` (debe ser `MOV [BP],41h`); `C6 86 41 00 55`→`MOV [BP+41h],55h` (debe ser `MOV [BX+41h],55h`).
- **D-05 (opcodes ausentes)** — `X86Decoder.decodeOpcode()` (switch, líneas 103-238): no figuran la familia aritmética/lógica r/m+r/r (`00h-03h`, `08h-0Bh`, `10h-13h`, `18h-1Bh`, `20h-23h`, `28h-2Bh`, `30h-33h`, `38h-3Bh`), `8C /r`, `8E /r`, `8F /1`, `A8/A9`, `CE`, `CF`, `DC`, `0F B0/B1` → caen a `default` → `DB` y desalinean el recorrido.
  - Verificado con vectores: `8E D8`→`DB 8Eh`+`DAA`; `8C CB`→2×`DB`; `33 C0`→`DB 33h`+desalineación. El resto se infiere del switch (ausente explícitamente).
  - Impacto en `MOONBUGS.COM`: el prólogo real (`… 8E D8 8E D0 26 8B 1E 02 00 2B D8 …`) se desensambila mal desde `010Fh`.
- **D-07 (destinos relativos)** — `X86Decoder.relTarget()` (líneas 373-386) devuelve `p + immLen + rel`, un offset dentro del buffer (0-based); ninguna capa añade `origin` al mostrarlo. Observado: `75 06` en `0100h`→`JNE 0008h` (debe ser `0108h`); `E8 02 00`→`CALL 0005h` (debe ser `0105h`). Spec `com-disasm` «Formato del listado»: «el listado muestra el destino absoluto».
- **D-08 (annotate)** — `ComAnnotateTool` detecta `INT` sobre la secuencia de instrucciones desensambladas (paso lineal); hereda D-05/D-06. En `MOONBUGS.COM`: 8 de 18 secuencias `CD 0B` perdidas (offsets de fichero `0x0BCD, 0x2850, 0x4BB1, 0x4C5B, 0x4EC1, 0x4ED3, 0x4EE5, 0x4EF7`) y 4 `INT 03h` reportados donde solo hay bytes `CC` dentro de datos comprimidos (verificado por hexdump: no existe `CD 03` en el fichero).
- **D-10 (off/addr)** — las tres tools emiten `off = origin + offset_fichero`, idéntico a `addr` (verificado: `off:26599`/`addr:"67E7h"` en `string_scan`; `off:256`/`addr:"0100h"` en `disasm_com`). El campo `off` sugiere offset de fichero; hoy no lo es.
- **D-09 (tabla)** — `DosFunctions` cubre `INT 10h` 00h-03h; `0Eh` (teletype) → «función desconocida» (observado en `MOONBUGS.COM` en `5F46h` y `5FE9h`).

## Correcciones aprobadas durante la implementación (revisión contra el ISA 8086)

La tabla ModR/M original de este diseño era **errónea** (contradecía Intel ASM86 / AMD A-33 / OSDev). Aprobada en la revisión, la implementación usa la **tabla Intel**: `mod=00`: rm=100→`[SI]`, rm=101→`[DI]`, rm=110→`[disp16]`, rm=111→`[BX]`; `mod=01`/`mod=10`: rm=100→`[SI]+disp`, rm=101→`[DI]+disp`, rm=110→`[BP]+disp`, rm=111→`[BX]+disp` (rm=100 **es válido**, no inválido). Correcciones de opcodes/vectores: `8F /0`→POP r/m16 (no /1); `CE`→`RETF` (no «MOVS Sreg»); `8C /r`→MOV r/m16,**Sreg** con reg 4-7 inválido→DB (SP no es segmento); vectores: `33 C0`→`XOR AX,AX` (`33 DB`→`XOR BX,BX`), `2B D8`→`SUB BX,AX`, `8C CB`→`MOV BX,CS`, `8B 1E`→`MOV BX,[disp16]`. La spec delta y los tests se corrigieron en consecuencia.

## Correcciones ronda 2 (batería MOONBUGS.COM, 2026-11-09)

El usuario re-ejecutó la batería: los defectos D-05…D-10 quedaron corregidos, pero la desalineación residual del prólogo (`0143h`) y 3 familias mal codificadas exigieron 5 correcciones adicionales, todas verificadas contra el mapa 8086 (Intel SDM Apéndice A, vía `mlsite.net/8086`):

1. **Formas `/2` de byte (familia `00h-3Bh`)** — `arithModrm()` usaba `wide=op&2` y destino por `op&1` (invertido). ISA: `wide=op&1` (0→8b, 1→16b) y destino por `op&2` (0→r/m destino, 1→reg destino). Así `02 2B`→`ADD CH,[BP+DI]`, `32 C0`→`XOR AL,AL`, `2A C0`→`SUB AL,AL` (antes se decodificaban como formas `/0` de 16 bits).
2. **`40h-4Fh` (INC/DEC r16)** — ausentes. Mapa 8086: `40-47`=INC R16, `48-4F`=DEC R16 (1 byte). Añadidas. (El INC/DEC de 8 bits `40-4F+ModR/M` es 80186+; no se implementa — intrínsecamente ambiguo en flujo crudo; limitación documentada.)
3. **`60h-6Bh` (familia PUSH/IMUL)** — son **80186+**; en 8086 están **undefined** (alias de Jcc; celdas vacías en el mapa SDM). El código las tenía **sin gate** (`60→PUSHA`/`61→POPA` incorrecto en 8086). Ahora con gate `is186Plus()`: `60` PUSHA · `61` POPA · `62` PUSH ES · `63-67` PUSH R16 · `68` PUSH i16 · `69` IMUL r16 · `6A` PUSH i8 · `6B` IMUL r8; en 8086 → DB.
4. **ModR/M de 8 bits, r/m 4-7** — `modrm()` mapeaba rm 4-7 a `SPL/BPL/SIL/DIL` (gate 80186+), pero en 8086 los códigos 4-7 son **AH/CH/DH/BH** (válidos; el propio campo `reg` ya usaba esa codificación). Era la causa de la desalineación de `0143h` (`32 ED`→`XOR CH,CH` caía a DB). Ahora `rm 0-7`→`AL/CL/DL/BL/AH/CH/DH/BH` (8086 y 80186).
5. **GRP1 `80h-83h` (r/m, inme)** — el código los mapeaba a `CMP/TEST`. El mapa 8086: `80/81/82/83 = GRP1 r/m,inme` con **mnemónico por el campo reg** del ModR/M (ADD/OR/ADC/SBB/AND/SUB/XOR/CMP); ancho: `80/82`→r/m8, `81/83`→r/m16; inme: solo `81` usa i16, `80/82/83` i8 (signo). Corregido (`grp1()`); ej. `83 C3 04`→`ADD BX,04h` (antes `TEST BX,8104h`).

**Aclaraciones de alcance (verificadas, sin cambio):**
- **`8C /r`** es **correcto**: reg 0-3 = ES/CS/SS/DS (selecciona *segmento*); SP/BP/SI/DI son GPR y no son operandos válidos de `8C`. El punto 4 del informe del usuario parte de un malentendido del encoding.
- **Falsos positivos `annotate` en payload**: limitación documentada (escaneo crudo de bytes `CC`/`CD xx` dentro de datos comprimidos); no se añade heurística código/datos en este cambio.

## Enfoque

1. **`modrm()`**: tabla por `mod` según la sección «Correcciones aprobadas» (tabla Intel 8086). mod=11 sin cambios.
2. **`decodeOpcode()`**: añadir los opcodes D-05 reutilizando los helpers existentes (`arithModrm` para la familia r/m+r/r con 8/16 bits por `op&2` y destino por `op&1`; `8C /r`→MOV r/m16,Sreg (reg 0-3) y `8E /r`→MOV Sreg,r/m16; `8F /0`→POP r/m16; `A8/A9` como `alImm8`/`axImm16` con `TEST`; `CF`→IRET; `CE`→RETF; `DC`→XLAT; `0F B0/B1`→MOV Sreg,r16 / MOV r16,Sreg en `decode0F`).
3. **D-07**: rebase en la capa de listado (`Disassembler`/`ComDisasmTool`), que conoce `origin`; `X86Decoder` permanece puro (offsets 0-based). `cfg_com` usa offsets internos para predecesores/sucesores (sin cambio); solo la vista de texto/JSON de destinos se rebase.
4. **D-08**: `ComAnnotateTool` escanea bytes en crudo: `i` en `0..len-2`: `b[i]==0xCD`→INT `b[i+1]`; `b[i]==0xCC`→INT 3. `AhTracker` se mantiene sobre el desensamblado local (si la alineación no permite resolver AH/AX → `determinable:false`, sin fallo).
5. **D-09/D-10**: `DosFunctions` (2 entradas) y semántica `off`/`addr` (cambio de API [APROBACIÓN]).

## Riesgos y compatibilidad

- **Ruptura de salida:** D-07 cambia el valor mostrado de destinos (`00xx h`→`01xx h` con `origin 0x100`); D-10 redefine `off` (hoy = `addr`). Ambos declarados aquí; D-10 requiere [APROBACIÓN].
- **Sin dependencias nuevas**; build offline intacto; salidas acotadas (100 000 caracteres) ya vigentes; sin impacto en stdout (solo JSON-RPC) ni en el bucle monohilo (operaciones O(n) sobre buffers ≤64 KB).
- **Quirks congelados Q-01…Q-05:** sin cambios.
- **Limitación conocida (sin cambio):** datos mezclados con código — la detección por bytes de `annotate_dos_calls` puede reportar `INT` dentro de datos (p. ej. `CC` de payload comprimido); se documenta como limitación en la spec (no se añade heurística de clasificación código/datos en este cambio).

## Verificación

- `mvn test`: matriz ModR/M (12 vectores de la batería), vectores de opcodes ausentes, destinos absolutos, annotate (15×`CD 0B`, `CC` en datos, caso tragado), tabla `DosFunctions`.
- `mvn package` + re-lanzar el servidor y re-ejecutar la batería sobre `MOONBUGS.COM`: `disasm_com` lineal (prólogo `0100h-013Fh` debe mostrar `MOV DS,AX`, `MOV SS,AX`, `XOR BX,BX`, `PUSH AX`, `MOV BP,SP`), `annotate_dos_calls` (18×`INT 0Bh` + `INT 10h` con AH resuelto + `INT 21h`), `string_scan` (cadenas de Windmill), `cfg_com` (coherencia de bloques).
