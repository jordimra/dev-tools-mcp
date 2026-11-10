# Design

## Context

El paquete `com.example.mcp.x86` (Java puro, sin dependencias de runtime) desensambula `.COM` 16 bits: `X86Decoder` (opcodes + ModR/M), `Disassembler`, `ComImage`, `Instr`/`Operand`, y las tools `disasm_com`/`cfg_com`/`annotate_dos_calls`/`string_scan`. El cambio previo `fix-com-x86-decoder-defects` corrigió el decodificador y cambió `annotate_dos_calls` a detección por bytes en crudo (D-08), **dejando explícitamente fuera de alcance la heurística código/data** (ver javadoc de `ComAnnotateTool` y design D-08 de ese cambio). La batería de 2026-11-10 sobre `MOONBUGS.COM` (46 080 B) materializa esa limitación como defecto D-11 y expone D-12.

**Evidencia en bytes (verificada contra el fichero, 2026-11-10):**
- Distribución exacta de los 46 «INT» detectados hoy: `CD 0B`×18, `CC`×12, `CD 00`×5, `CD 10`×3, y uno c/u de `CD 21/24/33/4D/59/74/79/1B`. Solo las 3× `CD 10` (0x5E46, 0x5ED9, 0x5EE9) son código real (AH=14h/01h/14h, correctas). El resto son bytes de tablas/sprites leídos como `CD xx`.
- **Existe exactamente UNA `CD 21`** (0x66E1). Su contexto (`55 8B EC 8B 46 04 8A E0 8B 56 06 CD 21 32 E4 5D C3` = `PUSH BP; MOV BP,SP; …; INT 21h; XOR AH,AH; POP BP; RET`) es la cola de una función real de Borland C, **no data**. (El reporte decía "varias INT 21h reales"; los bytes refutan: hay 1.)
- El puntero a la región de strings `0x67A1` (`E OVER\0GAME\0OVER\0COMBAT\0`) aparece como palabra `A1 67` en **5** offsets de tablas de data: 0x07D7, 0x1481, 0x14E6, 0x1F25, 0x1F4E (no solo 0x07D1).
- `StringScanner.findRefs()` (líneas 75-98) solo resuelve directas (LEA/MOV inme16 o `Mem` sin base/índice); no hay pasada de punteros → D-12.

## Goals / Non-Goals

**Goals:**
- `int_calls` solo con INTs en código (usables como mapa de interrupciones); INTs en data aisladas en `suspected_data`.
- `refs` de `string_scan` con referencias directas **y** indirectas (tablas de punteros), distinguidas por `kind`.
- Un clasificador código/data reutilizado por ambas tools.

**Non-Goals:**
- Cambiar `disasm_com`/`cfg_com` (verificadas correctas). No introducir heurísticas estadísticas o multi-entrada. No añadir dependencias.

## Decisions

### D1 — Clasificador código/data compartido (`CodeMap`)
Nueva clase `com.example.mcp.x86.flow.CodeMap` que, dadas una `ComImage`, calcula el conjunto de offsets de buffer que son **código** (alcanzables desde el punto de entrada).

- **Algoritmo (swept reachability):** worklist iniciada en `entryOffset()`. Por cada camino se desensambra linealmente con `X86Decoder`:
  - instrucción válida → se marcan sus offsets como código;
  - `RET`/`RETF`/`HLT` → fin del camino;
  - **`INT` → fall-through** (la ejecución continúa en la instrucción siguiente; no es terminador);
  - `JMP`/`CALL`/Jcc con destino absoluto → el destino entra en la worklist; `JMP` adicionalmente termina el camino; `CALL`/Jcc continúan por caída;
  - `Instr.Db` (byte desconocido) → fin del camino (se alcanzó data).
- **Decisión clave: `INT` como fall-through, no terminador.** `CfgBuilder` trata `INT` como terminador sin sucesores (semántica de `cfg_com`, spec com-cfg). Reutilizar `CfgBuilder` tal cual **rompería** la clasificación: el código tras la primera `INT` de un bloque quedaría «no alcanzable» y se marcaría data (rompería p. ej. `biosVectors`: `INT 10h; …; INT 16h`). Por tanto el clasificador no reutiliza `CfgBuilder`, sino que implementa su propio barrido con `INT` en fall-through. *Alternativa descartada:* reutilizar los bloques de `CfgBuilder` (rechazada por el problema del terminador `INT`).
- **Convención de offsets:** los destinos de salto se tratan como offsets de buffer (0-based) igual que `CfgBuilder` (`imm.value() & 0xFFFF`), con chequeo de rango `[0, len)` antes de añadirlos a la worklist.
- **Coste:** O(n) sobre el buffer (≤64 KB) con una barrera por instrucción; encaja en el bucle monohilo y sin impacto en stdout.

### D2 — `annotate_dos_calls`: clasificación (D-11)
`ComAnnotateTool.execute()` conserva la detección por bytes en crudo (D-08, sin cambios) y añade:
1. `CodeMap cm = CodeMap.compute(image);`
2. Para cada `CD xx`/`CC` detectado en el offset `off`:
   - si `cm.isCode(off)` → entrada en `int_calls` (AH/AX resueltos por el mecanismo existente `AhTracker` sobre `decodeAll`, sin cambios);
   - si no → entrada mínima en `suspected_data` (`off`/`addr`/`vector`, `function/meaning/ah/ah_source = null`, `determinable:false`).
3. La salida añade la lista `suspected_data` (vacía si no hay). **BREAKING**: `int_calls` deja de incluir INTs en data.

*Alcance de AH:* la resolución de AH/AX no cambia de mecanismo (se sigue apoyando en `decodeAll` + `AhTracker`); solo se aplica a las INTs clasificadas como código. Si la alineación de `decodeAll` no cubre la INT, figura `determinable:false` (comportamiento actual, sin fallo).

### D3 — `string_scan`: referencias indirectas (D-12)
`StringScanner` gana `findIndirectRefs(byte[] code, int absoluteAddr, CodeMap cm)`:
- Construye (o recibe) un mapa `valor16 -> lista de offsets` de **palabras de 16 bits en data** (offset de inicio `!cm.isCode(off)`), recorriendo todos los offsets `0..len-2` (alineadas **y** no alineadas: el caso real 0x07D7 es impar).
- Para cada cadena, devuelve los offsets de palabra cuyo valor (little-endian) coincide con `absoluteAddr & 0xFFFF`.
- `ComStringTool.refs()` combina directas (existente `findRefs`, ahora con `kind:"directa"`) e indirectas (con `kind:"indirecta"`). Las indirectas no llevan `mnemo`/`operands` (son palabras de data, no instrucciones).

*Por qué restringir a data:* evita que el inme16 de una `LEA`/`MOV` (que ya es referencia **directa**) se reporte además como indirecta (duplicado; p. ej. el fixture Hello World). El caso real (tablas 0x07D7/0x1481/…) está en data, por lo que se captura.

## Risks / Trade-offs

- **Código no alcanzable desde la entrada (handlers instalados en runtime, código tras `INT` no seguido)** → se clasifica como data y figura en `suspected_data` (falso negativo de código). *Mitigación:* documentado como limitación; el clasificador ya trata `INT` en fall-through para minimizarlo.
- **Falsos positivos indirectos:** una palabra de data cuyo valor coincida *por azar* con el offset de una cadena se reporta como referencia indirecta. *Mitigación:* se restringe a data y se documenta; el usuario puede descartar por contexto (el caso real de MOONBUGS.COM es legítimo).
- **Ruptura de salida (D-11):** `int_calls` cambia de contenido (ya no incluye INTs de data); se añade `suspected_data`. *Mitigación:* marcado BREAKING en proposal; los tests de regresión actualizados cubren ambas listas.
- **`CodeMap` duplica parte de `CfgBuilder`:** hay solapamiento en el barrido. *Mitigación:* se mantiene la semántica distinta (`INT` fall-through vs terminador) explícita en el javadoc; no se fuerza una refactorización de `CfgBuilder` (fuera de alcance).

## Migration Plan

Sin migración de datos. Es un cambio de comportamiento de dos tools; se aplica al deployar el nuevo JAR. Rollback = revertir el cambio (las specs deltas se revierten). No hay estado persistente.

## Open Questions

- Ninguno que impida avanzar: la decisión `INT` fall-through y la restricción de indirectas-a-data quedan resueltas aquí; el resto son detalles de implementación cubiertos por los tests de regresión.
