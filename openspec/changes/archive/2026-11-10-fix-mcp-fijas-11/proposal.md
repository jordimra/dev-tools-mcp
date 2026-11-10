# Proposal

## Why

El documento de corrección 11 (11-fijas-mcp.md, batería 2026-11-10 sobre `MOONBUGS.COM`, 46 080 B, SHA-256 verificado) y el defecto D-13 aún pendiente del diagnóstico expone cuatro fallos residuales en las herramientas de análisis COM: `annotate_dos_calls` da `int_calls=0` —las 4 INT reales (`3×INT 10h` @ `0x5E46/0x5ED9/0x5EE9` + `INT 21h` @ `0x66E1`) caen en `suspected_data`— porque el recorrido lineal de `CodeMap` muere en `0x0036` (`PUSH ES`→`DB`) y no alcanza el código de juego (D-11 residual); el decodificador lee `E3` (JCXZ) como instrucción de 1 byte sin el `rel8` obligatorio (D-13), desalineando el recorrido; el gating 8086 rechaza `PUSH ES`/`POP ES`/`POP SS`/`POP DS` (válidos en 8086) y muestra los mnemónicos de `0x0E`/`0x16` intercambiados; y `string_scan` no reporta punteros a la mitad de una corrida (residual de D-12: los 5 punteros `0x67A1` dentro de `GAME OVER`@`0x679E` no generan `refs`).

## What Changes

- **Fija 3a / D-13** — `X86Decoder`: `E3` (JCXZ) consume el `rel8` (instrucción de 2 bytes, destino `ip+2+rel8`); se comprueban los cuatro `E0–E3` (`E0/E1/E2` ya consumen `rel8`). **BREAKING**: el listado de `disasm_com` cambia a partir del primer `E3` (ya no se desalinea).
- **Fija 3b** — Gating 8086: `06` (PUSH ES), `07` (POP ES), `17` (POP SS), `27` (POP DS) se reconocen en 8086 (hoy solo 186+); se corrigen los mnemónicos `0x0E`→`PUSH CS` y `0x16`→`PUSH DS` (hoy intercambiados). **BREAKING**: el byte `06` deja de producir `DB` con `cpu:8086`; se actualizan los escenarios de la spec `com-disasm` («Opcode no reconocido», «CPU objetivo»).
- **Fija 1** — `annotate_dos_calls`: vía de promoción local independiente de `CodeMap`: una `CD xx`/`CC` no marcada como código se promueve a `int_calls` si `xx` ∈ lista curada de vectores DOS/BIOS 1983 `{10h,16h,1Ah,1Ch,1Dh,1Eh,1Fh,20h,21h,22h,2Ah,2Bh,2Ch,2Dh}` y (el vector lleva AH y AH es determinable por dataflow —`MOV AH/AX,inme`— en ventana ≤16 bytes del mismo bloque básico, o el vector no lleva AH, p. ej. `0x20`); el resto → `suspected_data`. `CodeMap` sigue siendo la señal primaria. **BREAKING**: en binarios con código no alcanzable estáticamente, `int_calls` crece y `suspected_data` decrece (falsos negativos actuales corregidos; p. ej. `MOONBUGS.COM`: `int_calls` 0→4, `suspected_data` 46→42).
- **Fija 2** — `string_scan`: nuevo parámetro booleano `include_mid_run` (defecto `false` = comportamiento actual, solo inicio de corrida). Con `true`, un puntero `P` que cae dentro del span `[start, start+len)` de una corrida máxima reporta referencia indirecta a esa corrida con `access_offset = P - start`. No rompedor: aditivo y defecto inalterado.
- **Fija 3c** — `CodeMap` multi-entrada: además de la entrada del .COM, el recorrido se siembra con los destinos directos relativos y absolutos (far) de `JMP`/`CALL`/Jcc y con prólogos de función que siguen a terminadores (`RET`/`RETF`/`HLT`), con tope acotado de siembras para mantener el coste O(n) en el bucle monohilo. Robustez: mitiga el código real (y sus INT y tablas de punteros) que queda en `suspected_data`/sin `refs` por el recorrido de una sola entrada.
- Registros: D-13 pasa a corregido en `diagnostico-inicial.md`; se registran los defectos nuevos (gating 8086, promoción local, mid-run) como D-14/D-15/D-16. Test de regresión JUnit 5 por defecto (fixtures sintéticos en `@TempDir`) + re-ejecución de la batería sobre `MOONBUGS.COM` (binario de referencia en el proyecto `moon-bugs`, solo lectura).

## Capabilities

### New Capabilities

- Ninguna.

### Modified Capabilities

- `com-disasm`: decodificación de la familia `E0h-E3h` (JCXZ/LOOP con `rel8`), conjunto de opcodes de segmento válidos en 8086 (`06/07/0E/16/17/27`) y corrección de mnemónicos.
- `com-annotate`: clasificación código/data de las interrupciones —promoción local por whitelist de vectores + dataflow de AH, `CodeMap` multi-entrada como señal primaria.
- `com-strings`: referencias desde el código —parámetro `include_mid_run` para punteros a mitad de corrida, con `access_offset`.

## Fuera de alcance

- ISA de 32 bits (V30/386), FPU, prefijos `66h`/`67h`; código auto-modificable.
- Heurísticas código/data estadísticas (entropía, firmas) o reutilización del CFG de `cfg_com` como semilla de `CodeMap`; el multi-entrada se limita a destinos directos y prólogos tras terminadores.
- Cambios en `cfg_com`/`CfgBuilder` más allá del efecto directo de D-13 (ya trata `JCXZ` como Jcc con caída); cambios en otras herramientas (file/shell/sqlite/…); quirks congelados Q-01…Q-05; allow-lists/sandboxes (DEC-4); dependencias nuevas (build offline, DEC-5).
- Modificar binarios u otros proyectos: `MOONBUGS.COM` y el documento 11 son solo referencia de verificación (lectura).

## Impact

- **Modificado:** `X86Decoder.java` (E0–E3, gating/mnemónicos de segmento 8086), `CodeMap.java` (multi-entrada acotada), `ComAnnotateTool.java` (promoción local + whitelist), `StringScanner.java`/`ComStringTool.java` (`include_mid_run` + `access_offset`), `Cpu.java`/`CfgBuilder.java` (solo si procede de D-13), specs `com-disasm`/`com-annotate`/`com-strings`, tests (`X86DecoderTest`, `CodeMapTest`, `ComAnnotateToolTest`, `ComStringToolTest`, `ComCfgToolTest`), `diagnostico-inicial.md` (D-13→corregido, D-14/D-15/D-16).
- **Protocolo/dependencias:** sin dependencias nuevas; stdout exclusivo del protocolo (solo JSON-RPC); coste en el bucle monohilo acotado (buffers ≤64 KB, siembras con tope).
