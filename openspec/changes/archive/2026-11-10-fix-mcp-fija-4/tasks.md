# Tasks

## 1. Tabla `FF /n` (D-18)

- [x] 1.1 Corregir `X86Decoder.feff()` con la tabla del silicio 8086 de 8 entradas (design D-B: `/0 INC · /1 DEC · /2 CALL · /3 CALL FAR · /4 JMP · /5 JMP FAR · /6 PUSH · /7 POP`; desaparece el `DB` de `/1`; mnemónicos de una sola cadena `"CALL FAR"`/`"JMP FAR"`), actualizar el comentario de la función y, en `X86DecoderTest`, corregir las cuatro expectativas FF existentes (línea 215 `FF 46 00`: `PUSH`→`INC`; línea 216 `FF 56 00`: `JMP`→`CALL`; línea 217 `FF 1D`: `CALL`→`CALL FAR`; línea 218 `FF 25`: `DEC`→`JMP` — `/4` es JMP cercano, no far) y añadir la matriz completa de los 8 subopcodes `/0-7` (forma de registro sobre AX: `FF C0·C8·D0·D8·E0·E8·F0·F8` — el campo reg es el subopcode; y formas de memoria `mod=00`; ModR/M sin cambios, design D-A) → verificar: `mvn test -Dtest=X86DecoderTest` verde.

## 2. Regresiones Fija 4 a nivel de tool (6 casos)

- [x] 2.1 En `ComDisasmToolTest`: fixture `@TempDir` (`.COM` sintético de 0x4000 B a cero con las 6 secuencias Fija 4 en los offsets exactos — nota: `FF 36 4F 08` va en `0x35E8`; `0x35E7` es `40`) + 6 tests de `disasm_com` (`cpu:8086`, `origin:0`, `mode:linear`, `start=<offset>`) que asertan `mnemo`/`operands`/`prefixes` de la primera instrucción según la tabla de design D-C (`0x34CD`→`MOV [BP+2h],0000h`; `0x34E2`→`MOV AX,[SI+829h]`; `0x34EA FF 76 02`→`PUSH [BP+2h]` (`/6`); `0x3538 2E FF A4 27 36`→`JMP [SI+3627h]` con prefijo `CS` (`/4` — no `/2`/`CALL`); `0x359E FF 46 10`→`INC [BP+10h]` (`/0`); `0x35E8 FF 36 4F 08`→`PUSH [84fh]` (`/6`)) → verificar: `mvn test -Dtest=ComDisasmToolTest` verde.

## 3. Suite completa y downstream

- [x] 3.1 Ejecutar `mvn test` completa (368 tests + nuevos) y corregir cualquier expectativa residual que codifique la tabla FF antigua (p. ej. `ComCfgToolTest`, `CodeMapTest`, `CfgBuilderTest`, `ComAnnotateToolTest`) ajustando el test, nunca el decodificador (design D-D/D-E; expectativas ModR/M intactas: D-18a retirada) → verificar: suite completa verde, incluidas las regresiones de Fijas 1-3 (`JCXZ` 2 bytes, `PUSH ES` 8086, `int_calls`, `refs`).
- [x] 3.2 Registrar **D-18** en `docs/openspec/diagnostico-inicial.md` (fila en la tabla de defectos: tabla `FF /n` en `feff()`, evidencia de Fija 4 — 6 vectores + máquina de estados `0x34C7-0x3548` de `MOONBUGS.COM` + PRM 1986 (columna 16) / Table 17-2 + decodificador de DOSBox Staging (D-18a retirada) —, «corregido: `fix-mcp-fija-4`») → verificar: la entrada cita los 6 vectores y el estado coincide con lo implementado.

## 4. Batería fuera de suite (verificación final)

- [x] 4.1 [APROBACIÓN] `mvn -o package` y re-ejecutar la batería sobre `MOONBUGS.COM` (Fijas 1-3: `disasm_com`@`0x0056` alineado tras `JCXZ`, @`0x0036`→`PUSH ES`, `annotate_dos_calls`/`string_scan`); comparar con los valores aprobados en D-17 y, si el re-mapeo `FF /n` (`/1` `DB→DEC`, `/2` `JMP→CALL` terminador con fall-through, `/4` `DEC→JMP` terminador `Unresolved`) desplaza `int_calls`/`suspected_data`/`refs`, documentar el resultado real como desviación registrada (precedente D-17) sin tocar el decodificador → verificar: resumen de resultados en el log del change y sin regresiones en la suite.

## Log batería 4.1 (2026-11-10, fat JAR post-fix, `battery-moonbugs.ps1`)

- `disasm_com` lineal (origin 256, 40 insns): prólogo intacto — `0136h PUSH ES` (D-14), `0156h JCXZ 0165h` + `0158h MOV [DI],20h` (D-13) → idéntico a lo aprobado en D-17.
- `annotate_dos_calls`: `int_calls=31` (las 4 INT reales correctas: `5F46h` AH=0Eh, `5FD9h` AH=01h, `5FE9h` AH=0Eh, `67E1h` `determinable:false` = con origin 0, `0x5E46`/`0x5ED9`/`0x5EE9`/`0x66E1`) y `suspected_data=15` → idénticos a lo aprobado en D-17.
- `string_scan`: 168 cadenas; `MOON BUGS`@`6885h` y `GAME OVER`@`689Eh` (`6785h`/`679Eh` con origin 0) con `refs:[]` (residual D-17) → idéntico.
- `cfg_com`: `blocks=256`, `instructions=1293`, `calls=78`, `unresolved=3`. Los 3 son `JMP` indirectos `FF /4`: `0x5761` (fichero) = `CS:JMP [SI+5844h]` (`2E FF A4 44 58`) y `0x6172` (fichero) = `JMP [BX+DI+1E97h]` (`FF A1 97 1E`, alcanzado por 2 caminos → 2 bloques). Consecuencia de D-E: antes del fix esos bytes eran continuaciones `DEC` y no generaban terminadores; D-17 no aprobó valores de `cfg_com`, por lo que no es regresión sino clasificación nueva y correcta.
- Sin regresiones en la suite (375 tests verdes) y sin desviaciones en las métricas aprobadas → no se registra desviación nueva (no se activa el precedente D-17).

## Workflow follow-up

- Archivar el cambio (`openspec archive`) cuando la revisión y la batería estén aprobadas; comprobar que la spec principal `com-disasm` queda sincronizada (requirement «Decodificación ModR/M de 16 bits» sin cambios; requirements «Grupo FF /n en 16 bits» y «Vectores de referencia Fija 4» añadidos).
