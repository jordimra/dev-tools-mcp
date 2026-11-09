# Tasks

> Reglas (config.yaml): tareas ≤2 h con resultado verificable; cada fix lleva su test de regresión JUnit 5 en la misma tarea; `mvn test` verde antes de avanzar.

## 1. Decodificador (`com-disasm`)

- [x] 1.1 Corregir tabla ModR/M por `mod` en `X86Decoder.modrm()` según la tabla Intel 8086 (aprobada): mod=00 rm=110→`[disp16]`, rm=101→`[DI]`, rm=111→`[BX]`; mod=01/10 rm=110→`[BP]+disp8/16`, rm=111→`[BX]+disp8/16`, rm=100→`[SI]+disp`, rm=101→`[DI]+disp`. La tabla del diseño original (rm=101→`[disp16]`, etc.) era errónea: sustituida por la de Intel (verificada contra Intel/AMD/OSDev). [D-06]
- [x] 1.2 `X86DecoderTest`: matriz de regresión ModR/M completa (24 modos de memoria + registros, `modRmFullMatrix`) con los vectores de la batería corregidos a la codificación Intel real; casos válidos ya correctos como invariante.
- [x] 1.3 Añadir opcodes 8086 ausentes en `decodeOpcode()`: familia aritmética/lógica r/m+r/r (`00h-03h`, `08h-0Bh`, `10h-13h`, `18h-1Bh`, `20h-23h`, `28h-2Bh`, `30h-33h`, `38h-3Bh`), `8C /r` (reg 4-7→Db), `8E /r`, `8F /0` (el diseño decía /1: errata), `A8/A9`, `CE` (RETF; el diseño la etiquetó «MOVS Sreg»: errata), `CF`, `DC`, `0F B0/B1`. [D-05]
- [x] 1.4 `X86DecoderTest`: `8E D8`→`MOV DS,AX`; `8E D0`→`MOV SS,AX`; `8C CB`→`MOV BX,CS`; `33 C0`→`XOR AX,AX` / `33 DB`→`XOR BX,BX`; `2B D8`→`SUB BX,AX`; `08 C8`→`OR AL,CL`; `00 00`→`ADD [BX+SI],AL`; (los vectores del diseño `33 C0`→`XOR BX,BX` y `8C CB`→`MOV [BX],SP` eran erróneos: corregidos a la codificación real).
- [x] 1.5 Rebase de destinos relativos (Jcc/JMP/CALL/LOOP*) a `origin` en la capa de listado (`Disassembler.toItem/renderText`); `Operand.Imm` gana componente `relative`; `X86Decoder`/`CfgBuilder` permanecen con offsets 0-based. [D-07]
- [x] 1.6 `ComDisasmToolTest.relativeTargetsRebasedToOrigin`: `75 06` en offset 0 (origin `0100h`)→`JNE 0108h`; `E8 02 00`→`CALL 0105h`; `EB 03` en `0124h`→`JMP 0129h`; coherencia con la columna `addr` + listado de texto.

## 2. Anotación (`com-annotate`)

- [x] 2.1 `ComAnnotateTool`: detección de `INT` por escaneo de bytes en crudo (`CD xx` y `CC`→INT 3), independiente de la alineación; `AhTracker` sin cambios para AH/AX (INT no alineada → `determinable:false` sin fallo). [D-08]
- [x] 2.2 `ComAnnotateToolTest`: `fifteenCd0b` (15×`CD 0B`→15 entradas `0Bh`); `ccInData` (`CC`→`03h`); `swallowedIntDetected` (`C7 06 12 34 CD 0B C3`→INT detectada en offset 4); `batteryLikeVectors` (estilo batería: 3×`CD 0B` con AH propagada + 1×`CC`).
- [x] 2.3 `DosFunctions`: añadir `INT 10h/0Eh` (teletype, DL=carácter, BH=página) y `INT 21h/03h` (leer carácter sin eco) + `DosFunctionsTest.d09Functions` (tabla 25→27 entradas). [D-09]

## 3. API `off`/`addr`

- [x] 3.1 [APROBADA 2026-11-09] Redefinir `off` = offset en el fichero (0-based) y `addr` = `origin + off` en `disasm_com`, `annotate_dos_calls` y `string_scan` (hoy ambos campos son idénticos). `cfg_com` sin cambios (offsets internos, fuera de alcance D-10). [D-10]
- [x] 3.2 Tests de las 3 tools: `ComDisasmToolTest.d10OffAddrSemantics` (entrada de 2 B `CD 21`→`off:0`, `addr:"0100h"`); `ComStringToolTest.d10StringAtOffset0` (cadena en offset 0→`off:0`); assertions `off` actualizadas en `ComAnnotateToolTest`/`ComStringToolTest`/`HelloWorldIntegrationTest`.

## 4. Correcciones ronda 2 (batería MOONBUGS.COM, 2026-11-09)

> El usuario re-ejecutó la batería: D-05…D-10 corregidos, pero desalineación residual del prólogo (`0143h`) + 3 familias mal codificadas. 5 fixes, cada uno con su test de regresión, verificados contra el mapa 8086 (Intel SDM Apéndice A).

- [x] 4.1 `arithModrm()`: corregir formas `/2` de byte (familia `00h-3Bh`) — `wide=op&1` (0→8b,1→16b) y destino por `op&2` (0→r/m destino, 1→reg destino); antes estaba invertido (`wide=op&2`/destino `op&1`). Tests: `byteFormRegDest` (`32 C0`→`XOR AL,AL`, `2A C0`→`SUB AL,AL`, `02 2B`→`ADD CH,[BP+DI]`, `0A 01`→`OR AL,[BX+DI]`) + invariantes `/0`,`/1`. [D-05]
- [x] 4.2 `decodeOpcode()`: añadir `40h-47h`→INC R16 y `48h-4Fh`→DEC R16 (1 byte; mapa 8086). Test: `incDecReg` (`46`→INC SI, `47`→INC DI, `48`→DEC AX, `4E`→DEC SI, `4F`→DEC DI). [D-05]
- [x] 4.3 `decodeOpcode()`: familia `60h-6Bh` con gate `is186Plus()` (en 8086 undefined→DB): `60` PUSHA · `61` POPA · `62` PUSH ES · `63-67` PUSH R16 · `68` PUSH i16 · `69` IMUL r16 · `6A` PUSH i8 · `6B` IMUL r8; helpers `pushImm16`/`pushImm8`. Tests: `pushFamily80186` (186+ válidas, 8086→DB) + `flagsAndAllRegs` (60/61 DB en 8086). [D-05]
- [x] 4.4 `modrm()`: r/m de 8 bits (mod=11) `rm 0-7`→`AL/CL/DL/BL/AH/CH/DH/BH` (8086 y 80186); antes mapeaba rm 4-7 a `SPL/BPL/SIL/DIL` (gate 186+, incorrecto — en 8086 los códigos 4-7 son AH/CH/DH/BH, igual que el campo `reg`). Causa de la desalineación de `0143h` (`32 ED`→`XOR CH,CH`). Test: `byteRegHigh` (`88 C4`→`MOV AH,AL`, `FE C7`→`INC BH`, `88 E5`→`MOV CH,AH`, `8A E6`→`MOV AH,DH`). [D-06]
- [x] 4.5 `grp1()` (antes `modrmCmpImm`): `80h-83h`=GRP1 r/m,inme con mnemónico por **campo reg** del ModR/M (ADD/OR/ADC/SBB/AND/SUB/XOR/CMP); ancho `80/82`→r/m8, `81/83`→r/m16; inme solo `81` i16, `80/82/83` i8 (signo). Test: `grp1RmImm` (`83 C3 04`→`ADD BX,04h`, `80 C0 05`→`ADD AL,05h`, `81 C0 12 34`→`ADD AX,3412h`, mnemónicos por reg: OR/AND/XOR/CMP). [D-05]
- [x] 4.6 `mvn -o test` verde (339 tests) + `mvn -o -q package` (41 191 399 B) + batería completa sobre `MOONBUGS.COM`: prólogo alineado (`0142h INC SI`/`0143h XOR CH,CH`/`0147h ADD BX,04h`/`0155h INC DI`), annotate 18×`INT 0Bh` + `INT 10h`/`21h`/`79h`, strings Windmill (`off 26343`)+`MOON BUGS` (`off 26501`), cfg 256 bloques 0 unresolved. Cumple `design.md` §Verificación.

## 5. Cierre

- [x] 5.1 Registrar D-05…D-10 (severidad, evidencia, localización) en `docs/openspec/diagnostico-inicial.md` (tabla de defectos).
- [x] 5.2 `mvn package` verde + batería completa sobre `MOONBUGS.COM` (ver tarea 4.6 de la ronda 2, última ejecución). Cumple `design.md` §Verificación.
