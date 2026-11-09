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

## 4. Cierre

- [x] 4.1 Registrar D-05…D-10 (severidad, evidencia, localización) en `docs/openspec/diagnostico-inicial.md` (tabla de defectos).
- [x] 4.2 `mvn package` verde (41 191 320 B) → re-lanzar servidor → batería completa sobre `MOONBUGS.COM`: lineal (prólogo alineado `MOV DS,AX`/`MOV SS,AX`/`PUSH AX`/`MOV BP,SP`, `off` 0-based/`addr` 01xxh, destinos rebasados), recursivo (1398 ins, grafo parcial), cfg (256 bloques, 0 unresolved), annotate (18×`INT 0Bh` + `INT 10h` AH resuelto incl. `0Eh` teletype + `INT 21h`), strings (168, `Windmill` en `off 26343`→`addr 67E7h`). Cumple `design.md` §Verificación.
