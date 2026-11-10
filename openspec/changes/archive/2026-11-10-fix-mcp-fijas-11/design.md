# Design

## Context

Arquitectura actual (sin cambios de patrón; ver `proposal.md` para la motivación): `X86Decoder` (switch de opcodes + ModR/M, gating por `Cpu.is186Plus()`), `CodeMap.compute()` (worklist partiendo **solo** de `ComImage.entryOffset()`, barrido lineal por instrucción que se detiene en `Instr.Db`, `INT` con fall-through, `RET`/`RETF`/`HLT` terminan el camino; encolan solo los destinos **relativos** de `JMP`/`CALL`/Jcc), `ComAnnotateTool` (escaneo crudo `CD xx`/`CC` → clasificación contra `CodeMap` → anotación AH vía `AhTracker` sobre el bloque, con lista `decodeAll` completa para la alineación) y `StringScanner.findIndirectRefs` (palabra de 16 bits en data cuyo valor == dirección **de inicio** de la cadena). Restricciones: bucle monohilo, stdout exclusivo del protocolo, build offline, buffers ≤64 KB.

Evidencia de bytes verificada sobre `MOONBUGS.COM` (SHA-256 `3034b70d…e779e`, binario de referencia en `rea/moon-bugs`, solo lectura): `0x0036`=`06` dentro del prólogo Borland real (`B8 F0 4C A3 02 00 06 33 C0 50 8B EC BE 80 00`); `0x0056`=`E3 0D` seguido de `C6 05 20` (`MOV [BP],20h` @ `0x0058`); `CD 10` en `0x5E46/0x5ED9/0x5EE9` (precedidas de `B4 0E`/`B4 01`/`B4 0E`); `CD 21` en `0x66E1` dentro de un thunk (`8A E0` = `MOV AH,AL` → AH **no** determinable por inmediatos: `AhTracker` devuelve `unknown`).

Contraste detectado con el documento 11 (se hace explícito, no se resuelve en silencio): el doc lista «`0x07`=`PUSH SS`» como opcode 8086; el ISA real (Intel SDM, mapa 8086) es `0x07`=`POP ES` y los cuatro `PUSH` de segmento del 8086 son `06`/`0E`/`16`/`8F /7`. Este diseño sigue el ISA de Intel: `06/07/0E/16/17/27` = `PUSH ES`/`POP ES`/`PUSH CS`/`PUSH DS`/`POP SS`/`POP DS`, todos válidos en 8086. Adicional, el código actual (`X86Decoder.java:186-187`) muestra `0x0E` como «PUSH SS» y `0x16` como «PUSH CS» (mnemónicos intercambiados): se corrigen a `PUSH CS`/`PUSH DS`.

## Goals / Non-Goals

**Goals:**
- `disasm_com` alineado y fiel al ISA 8086 en la familia `E0-E3` y en los `PUSH`/`POP` de segmento (Fijas 3a/3b).
- `annotate_dos_calls` sin falsos negativos de `int_calls` para INTs en código no alcanzable por el recorrido de una sola entrada (Fija 1 + 3c).
- `string_scan` recupera en `refs` los punteros a mitad de corrida, opt-in (Fija 2).
- `mvn test` verde + batería `MOONBUGS.COM` cumpliendo la tabla de verificación global del doc 11.

**Non-Goals:** reutilizar el CFG de `cfg_com`/`CfgBuilder` como semilla de `CodeMap` (acoplamiento a sus límites de recorrido); heurísticas estadísticas código/data; cambios en `CfgBuilder` salvo lo que implique la corrección de `E3`; herramientas ajenas al dominio COM.

## Decisions

### D-A · Fija 3a — `E3` consume `rel8` (comprobando `E0-E3`)
`X86Decoder.decodeOpcode`: `case 0xE3 -> relTarget(code, p, 1, "JCXZ", prefixes, start)` (el helper existente ya calcula destino `ip+2+rel8`, signo, longitud 2 y operandos `Imm(relative=true)`; es el mismo camino de las Jcc). `E0/E1/E2` ya usan `relTarget(code,p,1,…)` — se verifica en el test, no se toca. Alternativa descartada: un caso a medida para `E3` (duplicaría la lógica de destino relativo). Efectos: el operando de `JCXZ` pasa de «sin operandos» a «destino relativo», que es exactamente lo que `CfgBuilder` ya espera (constante `CONDC` incluye `JCXZ`: sucesor destino + caída) — `CfgBuilder` queda así operativo con `E3`; se revisa/ajusta `CfgBuilderTest` si fijaba el comportamiento viejo. `X86DecoderTest:600` (asegura `E3` a 1 byte) se actualiza: `E3 0D` → `JCXZ 000Fh` (origen 0, destino `2+13=15`), y el recorrido `E3 0D C6 05 20` da `MOV [BP],20h` en el offset 2.

### D-B · Fija 3b — gating 8086 de segmento y mnemónicos
`X86Decoder`: quitar el gate `cpu.is186Plus()` de `0x06`/`0x07`/`0x17`/`0x27` (decs condicionales → decs directos `PUSH ES`/`POP ES`/`POP SS`/`POP DS`); corregir labels `0x0E`→`PUSH CS`, `0x16`→`PUSH DS` (hoy intercambiados). El comentario de clase de `Cpu` (que cita `PUSH ES`/`POP ES` como exclusivos de 186+) se corrige: exclusivos 186+ son `C8`/`C9`, `60-6B` y el subconjunto `0F xx` correspondiente; `9C/9D` y los seis opcodes de segmento son 8086. Alternativa descartada: dejar los mnemónicos «históricos» (0E→PUSH SS) por compatibilidad — rechazar: es un error de decodificación (mismos bytes, mnemónico erróneo), el cambio es declarado BREAKING y las specs se actualizan.

### D-C · Fija 1 — promoción local en `annotate_dos_calls`
En `ComAnnotateTool`:
- Constante `KNOWN_DOS_BIOS_VECTORS` = `{0x10,0x16,0x1A,0x1C,0x1D,0x1E,0x1F,0x20,0x21,0x22,0x2A,0x2B,0x2C,0x2D}` (doc 11) y constante `NO_AH_VECTORS` = `{0x20,0x22,0x2A,0x2B,0x2C,0x2D}` (decisione **DEC-6** del diseño: el doc solo ejemplifica `0x20`; el resto se definen como llamadas DOS sin número de función; `0x1C`/`0x2D` se tratan como vectores que llevan AH — comportamiento conservador: sin AH determinable no se promueven).
- Clasificación en `execute()`: `cm.isCode(i)` → `int_calls` (camin actual, señal primaria). Si no: `promoteLocal(image, all, alignedIdx, i, vector)`:
  1. `vector ∉ WHITELIST` → `suspected_data`.
  2. `vector ∈ NO_AH` → promovida (anotación con `determinable:false` si no hay alineación/AH).
  3. Vector con AH: se reutiliza `decodeAll`/`AhTracker`, pero la ventana se **recorta** a «mismo bloque básico (desde el último terminador, como hoy) **y** offset ≥ `i - 16`» (la ventana ≤16 bytes del doc); si `AhTracker.trace(ventana).determinable()` → `int_calls` con anotación completa; si no → `suspected_data`. `alignedIdx == null` con vector con AH → no promueve (sin alineación no hay dataflow).
- Rationale de la ventana corta: en regiones de data un `MOV AH,xx` seguido de bytes de data y luego un `CD xx` sería una promoción falsa si se usara el bloque entero; los casos reales del doc 11 tienen el `MOV AH` a 2-3 bytes de la INT. Alternativa descartada: exigir alineación + `CodeMap` (es el estado actual y da `int_calls=0` en el caso real).

### D-D · Fija 2 — `include_mid_run` en `string_scan`
- `StringScanner`: nueva función `findMidRunRefs(byte[] code, int origin, List<Hit> hits, CodeMap cm)` (el parámetro `origin` es necesario para el span absoluto `[origin+start, …)`) — **una sola pasada** por todas las palabras de data (offsets con `!cm.isCode(off)`, alineadas e impares como hoy): para cada valor `P16 = palabra & 0xFFFF`, localiza por búsqueda binaria (corridas ordenadas por `offset`) la corrida cuyo span absoluto `[origin+start, origin+start+len)` contiene `P16`, y emite `(hit, off, accessOffset = P16 - (origin+start))`. Coste O(palabras_data · log corridas + nº_refs), frente a O(corridas × palabras) de una reutilización ingenua de `findIndirectRefs`. `findIndirectRefs(code, addr, cm)` (solo inicio) no se toca: es el camino del defecto `false`.
- `ComStringTool`: nuevo parámetro `include_mid_run` (booleano, defecto `false`; parsing tipo `optBool` junto a `optInt`). Salida: con `true`, cada referencia **indirecta** (inicio o media) incluye `access_offset` (0 = inicio); las directas no lo llevan; con `false` la salida es idéntica a la actual (compatibilidad estricta). Alternativa descartada: activar siempre (rompería la línea base de D-12 y las salidas comparadas en baterías previas).
- Limitación aceptada: sin manejo de rebobinado de 16 bits en spans junto a `0x10000` (en un `.COM` `origin+len ≤ 64 KB` el caso es degenerado; se documenta en el Javadoc).

### D-E · Fija 3c — `CodeMap` multi-entrada con presupuesto
Extensión de `CodeMap.compute()` (misma API pública, sin parámetros nuevos):
1. **Destinos absolutos far**: además de los relativos, encolar como siembra los `Imm` no relativos (16 bits) de `JMP`/`CALL` (casos `EA`/`9A` y `FF /2`/`FF /3` con `[disp16]`): `off = (valor & 0xFFFF) - origin`, acotado a `[0, len)`. En un `.COM` (un segmento) el destino absoluto es el IP dentro de la imagen.
2. **Prólogos tras terminadores**: cuando un camino se detiene en `RET`/`RETF`/`HLT`, el candidato es la instrucción siguiente; si se decodifica como `Mnemo` de mnemónico en `PROLOGUE_MNEMOS = {PUSH, MOV, LEA}` (patrón de prólogo de función Borland: `55 8B EC` = `PUSH BP; MOV BP,SP`) y no está visitado, se siembra. El caso real (`thunk` @ `0x66D0` = `55 8B EC … CD 21 C3`) encaja.
3. **Presupuesto**: `SEED_CAP = 512` siembras heurísticas máximas (los destinos estructurales no cuentan) + presupuesto global de `4 × len` instrucciones decodificadas entre todos los caminos; al agotarse, se dejan de sacar nuevos items de la worklist (los caminos en curso se completan). Peor caso O(4n) decodificaciones ≈ O(n): apto para el bucle monohilo (≈ ≤ 30 ms para 64 KB).
- Alternativas descartadas: (a) reutilizar `CfgBuilder` como semilla — acopla `CodeMap` a los límites `max_blocks`/`max_call_depth` del tool `cfg_com` y duplica el recorrido; (b) sin presupuesto — un binario con muchas funciones cortas podría multiplicar el trabajo por nº_fuciones × n.
- La vía local (D-C) se mantiene aunque 3c cubra el caso real: es la mitigación declarada del doc 11 para código que quede fuera del mapa (p. ej. `INT 21h`@`0x66E1` con AH de thunk: si 3c no la alcanza, la vía local tampoco la promueve — AH no determinable — y solo 3c la cubre; ambas vías son complementarias).
- **Verificación de batería (aprobada 2026-11-10, tarea 5.3; desviación D-17)**: el objetivo del doc 11 (`int_calls=4`/`suspected=42`) no se reprodujo y se determinó **incorrecto**: se calculó con el walker antiguo (muerto en `0x0036`/`0x0075`); el walker corregido clasifica la mayor parte de `MOONBUGS.COM` como código coherente, y las 27 entradas adicionales son bytes `CD` dentro de desplazamientos de operandos de instrucciones reales (limitación D-08/D-11, no falacia de `CodeMap`). Los knobs baratos quedaron descartados por experimento (`SEED_CAP=0` → 30 falsos persistentes + pérdida del `0x66E1` real, que depende de la siembra por prólogo). La implementación se mantuvo como diseñada; desviación aprobada por el usuario y registrada como D-17, que incluye los baches de decodificación RETF observados (`CB` en el arranque Borland @`0x0075`/`0x007E` → el camino muere allí, enmascarado por la resiembra de D-E.2; `C9` en 8086 enviado a `DB` por el gate de `LEAVE`; `CA` de 3 bytes decodificado como RETF de 1 byte) — candidatos a cambio futuro, fuera de alcance.

### D-F · Evidencia y verificación
- Tests JUnit 5 sintéticos (`@TempDir`, sin binarios reales, según config):
  - `X86DecoderTest`: `E3 0D` (destino + longitud 2), secuencia `E3 0D C6 05 20` alineada; `06/07/0E/16/17/27` en 8086 con mnemónicos correctos; `62` sigue gateado.
  - `CodeMapTest`: siembra por destino far (`EA`), siembra por prólogo tras `RET`, respeto del presupuesto (imagen con muchas funciones → no desborda).
  - `ComAnnotateToolTest`: promoción local (data + `B4 0E CD 10`), no-promoción (`CD 0B`/`CC` en data), vector sin AH (`CD 20` en data), `int_calls` por función llamada/tras `RET`.
  - `ComStringToolTest`: `include_mid_run` true/false con puntero a mitad de corrida (`access_offset:3`), puntero al inicio (`access_offset:0`), salida invariante con `false`.
- Batería fuera de test sobre `MOONBUGS.COM` (lectura desde `rea/moon-bugs`; `mvn package` + `req.jsonl` smoke), objetivos del doc 11: `annotate_dos_calls` → `int_calls=4` (`0x5E46/0x5ED9/0x5EE9/0x66E1`), `suspected_data=42`, sin `0Bh/00h/03h` en `int_calls`; `disasm_com` lineal @`0x0050` alineado tras `JCXZ`; @`0x0036` = `PUSH ES` y continúa; `string_scan` con `include_mid_run:true` → `GAME OVER`@`0x679E` con 5 refs `0x67A1` (`access_offset:3`). **Resultado real (aprobado 2026-11-10, tarea 5.3, D-17)**: `int_calls=31` (las 4 INT reales correctas: `0x5E46` AH=0Eh, `0x5ED9` AH=01h, `0x5EE9` AH=0Eh, `0x66E1` `determinable:false`) / `suspected_data=15`; `disasm_com` @`0x0036` → `PUSH ES` y continúa ✓, @`0x0056` → `JCXZ 0065h` + `MOV [DI],20h`@`0x0058` ✓; `string_scan` → 168 cadenas, `GAME OVER`/`MOON BUGS` con `refs:[]` (residual D-17: las palabras `A1 67` en `0x07D7/0x1481/0x14E6/0x1F25/0x1F4E` quedan clasificadas como código — destino del `JMP 07D7h`@`0x03DC`, decodifican `MOV AX,[1D67h]` — y no entran en el escaneo de data; el mecanismo mid-run queda verificado por unit tests).
- `diagnostico-inicial.md`: D-13 → corregido (citar este cambio); registrar D-14 (gating 8086 de segmento + mnemónicos 0E/16), D-15 (promoción local / CodeMap de una sola entrada), D-16 (residual mid-run de D-12).

## Risks / Trade-offs

- [La heurística de prólogos (D-E.2) marca data como código → falsas promociones de `int_calls` y `refs` indirectas perdidas (palabras que dejan de contar como data)] → el presupuesto limita el daño; la whitelist de la vía local (D-C) y la batería `MOONBUGS.COM` actúan como puerta de aceptación; el conjunto `PROLOGUE_MNEMOS` y `SEED_CAP` son constantes revisables (tarea marcada `[APROBACIÓN]` si la batería no encaja). **Materializado y resuelto (aprobación 2026-11-10, D-17)**: la desviación de la batería se atribuyó a la premisa de layout del doc 11 (walker antiguo + «data ZAX»), no a la heurística: los knobs baratos no corrigen (experimento `SEED_CAP=0`), la implementación se mantuvo y la desviación se documentó como D-17.
- [«`0x07`=`PUSH SS`» del doc 11 contradice el ISA (real: `POP ES`)] → decisión D-B sigue el Intel SDM y se documenta aquí; si el usuario prefiere seguir el doc literal, hay que repasar este diseño antes del apply.
- [Ventana ≤16 bytes de la vía local (D-C): un `MOV AH` a más de 16 bytes de la INT no promueve (falso negativo residual)] → tradeoff declarado: prefijar falsos negativos a falsos positivos en data; 3c cubre los casos alcanzables.
- [BREAKING declarado: `06` en 8086 ya no es `DB`; `E3` cambia tamaño; labels `0E/16` corregidas → listados y snapshots de baterías previas cambian] → documentado en proposal; sin impacto en protocolo/errores.
- [Mid-run sin manejo de rebobinado 16 bits (D-D) en spans junto a `0x10000`] → caso degenerado en `.COM`; documentado.
- [`E3` corregido cambia el comportamiento de `CfgBuilder` sobre binarios con `E3` (antes lo trataba como Jcc sin destino)] → `CfgBuilder` ya espera un destino (código preparado para el operando); se verifica con `CfgBuilderTest`/`ComCfgToolTest`.

## Migration Plan

Un solo rebuild (`mvn -o package`); despliegue = sustituir `target/mcp-server.jar`. Rollback = revertir el commit (no hay cambios de esquema ni de estado; el único parámetro nuevo tiene defecto compatible, `include_mid_run:false`). Orden de aplicación recomendado (doc 11): 3a → 3b → 1 → 2 → 3c, que es el mismo orden de las tareas.

## Open Questions

- Ninguna bloqueante: las constantes de `CodeMap` (`SEED_CAP`, presupuesto 4×n, `PROLOGUE_MNEMOS`) se afinan en apply con la batería `MOONBUGS.COM` (marcadas `[APROBACIÓN]` en tasks) sin cambiar specs.
