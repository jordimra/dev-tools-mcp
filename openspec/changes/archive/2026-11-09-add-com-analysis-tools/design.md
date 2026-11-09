# Design

## Context

Servidor MCP tools-only sobre stdio, Java 21, arquitectura `Main → McpServer → Tool + JsonUtil` (JSON-RPC 2.0 manual). Cada tool es una clase en `com.example.mcp.tools` que implementa `Tool` (`name`, `description`, `inputSchema` como `Map`, `execute(Map)` → `String`), con dispatch por `action` o por parámetros, errores como `IllegalArgumentException` → `isError:true` (R-09), límites de salida por herramienta y fixtures JUnit 5 en `@TempDir` (DEC-5). Ver proposal.md para el porqué y las specs `com-disasm`, `com-cfg`, `com-annotate`, `com-strings`, `protocolo-mcp` y `seguridad-y-limites` para el comportamiento requerido.

Restricciones duras: sin dependencias de RUNTIME nuevas (el decodificador se escribe en Java puro, decisión del usuario); build offline; stdout exclusivo del protocolo, logs a stderr; bucle monohilo y síncrono (los recorridos se acotan por iteraciones); DEC-4 (desarrollo local, sin sandbox ni allow-lists de rutas).

## Goals / Non-Goals

**Goals:**
- Paquete `com.example.mcp.x86` de Java puro: decodificador 16 bits (8086/80186/V20) con ModR/M y prefijos, separado del análisis de flujo; instrucción/operando como `sealed interface` + `records` + pattern matching en `switch`.
- Cuatro herramientas (`disasm_com`, `cfg_com`, `annotate_dos_calls`, `string_scan`) registradas en `Main.java`, con entrada por ruta o base64, límites documentados y errores `isError:true`.
- Tests JUnit 5 por fase: vectores de bytes del decodificador, CFG de un `.COM` sintético (bucle + llamada) escrito a mano y Hello World de DOS (`INT 21h AH=09h` + cadena `$`), con `mvn test` verde tras cada tarea.

**Non-Goals:**
- `pseudo_c` (fase posterior; la arquitectura queda preparada: `Instr`/`Operand` sealed + CFG reutilizables).
- ISA de 32 bits (V30/386), relocalizaciones, símbolos: el `.COM` no los tiene.
- Sandbox/allow-lists de rutas (se mantiene DEC-4, ver D7) y cambios de protocolo.

## Decisions

### D1 — Arquitectura de paquetes: núcleo `x86` separado de las tools
```
com.example.mcp.x86
├── Cpu.java               enum {CPU_8086, CPU_80186, CPU_V20} + parse por nombre ("8086","80186","v20")
├── Operand.java           sealed interface (permits Reg, Imm, Mem)
│   ├── Reg record         (int reg; String name)
│   ├── Imm record         (long value; int sizeBits)
│   └── Mem record         (Reg base, Reg index, int disp16)
├── Instr.java             sealed interface (int offset; int size)
│   ├── Mnemo record       (String mnemo; List<Operand> operands; List<String> prefixes; int offset; int size; byte[] raw)
│   └── Db record          (int offset; byte value)            // opcode no reconocido
├── X86Decoder.java        decode(byte[] code, int pos, Cpu cpu) → Instr   (opcodes, ModR/M, prefijos)
├── ComImage.java          record(byte[] bytes, int origin, int entry, Cpu cpu) + load(args)
├── Disassembler.java      recorrido lineal / recursivo (usa CfgBuilder en modo recursivo)
├── flow/
│   ├── BasicBlock.java    record(start, end, terminator, preds, succs, instructions, unresolved)
│   ├── Unresolved.java    record(offset, mnemo, operand)          // salto/llamada indirecta
│   ├── CfgResult.java     record(blocks, unresolved, stats, truncated)
│   └── CfgBuilder.java    build(ComImage) → CfgResult             (recursive descent)
└── dos/
    ├── DosFunctions.java  meaningOf(vector, fn) → String          (tabla estática)
    └── AhTracker.java     última escritura AH/AX/AL de un bloque → Integer o null

com.example.mcp.tools
├── ComDisasmTool.java     "disasm_com"
├── ComCfgTool.java        "cfg_com"
├── ComAnnotateTool.java   "annotate_dos_calls"
└── ComStringTool.java     "string_scan"

tests (JUnit 5, @TempDir, sin red)
src/test/java/com/example/mcp/x86/X86DecoderTest.java
src/test/java/com/example/mcp/x86/flow/CfgBuilderTest.java
src/test/java/com/example/mcp/x86/dos/DosFunctionsTest.java
src/test/java/com/example/mcp/tools/ComDisasmToolTest.java
src/test/java/com/example/mcp/tools/ComCfgToolTest.java
src/test/java/com/example/mcp/tools/ComAnnotateToolTest.java
src/test/java/com/example/mcp/tools/ComStringToolTest.java
```
Razón: el usuario exige decodificador separado del flujo y las tools siguen la convención `com.example.mcp.tools` (patrón de las 26 existentes). `ComImage.load(args)` centraliza el contrato de entrada (ruta|base64, ≤64 KB) para las cuatro tools (DRY).
**Alternativas descartadas:** (a) todo en un paquete `com` — rompe la convención y acopla núcleo y tools; (b) una sola tool `com` con `action` — las 4 herramientas tienen contratos de parámetros distintos y el usuario las pide como familia separada (patrón `hash`/`hmac` no aplica).

### D2 — Decodificador 16 bits en Java puro
`X86Decoder.decode` es un bucle que: (1) consume prefijos (`26/2E/36/3E` segmento, `F0` LOCK, `F2/F3` REP) acumulándolos; (2) resuelve opcode (tabla de 1 byte, extenso `0F xx`, y las familias con ModR/M `REX`-free: 16 bits, mod/reg/rm, `SIB` no existe en 16 bits); (3) consume el operando (inmediato 8/16, registro, memoria `disp16`/`base`/`base+index`); (4) devuelve `Mnemo` o `Db`. Opcodes fuera del ISA de la CPU objetivo (ver D3) → `Db`, nunca excepción.
**Alternativas descartadas:** (a) librería Java de desensamblado (p. ej. `x86asm`, `asmj`) — dependencia de RUNTIME nueva, fuera de build offline y el usuario pidió Java puro; (b) binario externo (`ndisasm`, `objdump`) vía `ExternalProcess` — binario del sistema, rechazado («sin dependencias nativas ni binarios externos»).
Alcance del ISA: el conjunto común 16 bits de uso frecuente (~250 opcodes: aritmética, lógica, SHIFT/rotate, `MOV`/`PUSH`/`POP`, `LEA`, `XCHG`, saltos `Jcc`, `JMP`/`CALL`/`RET` directos e indirectos, `INT`/`IRET`/`PUSHF`/`POPF`, cadenas `STOS`/`LODS` con `REP`, `IN`/`OUT`, `LOCK`/prefijos). No se persigue exhaustividad: lo no cubierto es `DB`.

### D3 — CPU objetivo y gating de opcodes
`Cpu` enum; `cpu:8086` es el defecto (el más estricto). Con `80186`/`v20` se activan además: `06`/`07` (`PUSH ES`/`POP ES`), `0F 01 06/07` (`PUSHF`/`POPF`), `C8` (`ENTER`), `C9` (`LEAVE`) y demás opcodes marcados 186+; en `8086` esos bytes → `Db`. `v20` usa el ISA de 16 bits del 80186 (el V30 añade 32 bits: fuera de alcance).
**Alternativa descartada:** un solo ISA indiferenciado — contradice el parámetro `cpu` pedido y el requisito de `DB` para opcodes reservados en 8086.

### D4 — CFG por recursive descent
`CfgBuilder.build(ComImage)`: pila de trabajo `(entry, retorno)`, mapa `offset → BasicBlock` (un bloque por offset de inicio). Por bloque: descodifica instrucción a instrucción; al llegar a `RET`/`HLT`/`INT`/fin → terminador; `JMP`/`CALL` directo → arista y (en `CALL`) nuevo bloque en el destino con arista de retorno al siguiente offset; salto/llamada indirecta → `Unresolved` y fin de bloque. Back-edges (bucles) se detectan por el mapa de bloques: no se re-desensambra un bloque ya conocido. Límites: `max_blocks` (def. 256, tope 1024), `max_iterations` (def. 20 000), `max_call_depth` (def. 8, tope 32) — al excederlos, grafo parcial + `truncated:true` + aviso.
**Alternativa descartada:** worklist iterativa — misma complejidad, pero el usuario pidió recursive descent y la profundidad acotada la hace segura (sin recursión infinita: `max_call_depth`).

### D5 — Anotación DOS/BIOS
`DosFunctions`: `Map<long, String>` con clave `(vector << 8) | fn` (vector 21h/10h/16h/2Ah/33h), con las funciones de la spec `com-annotate` (INT 21h: 00h, 01h, 02h, 09h, 25h, 35h, 3Dh, 3Eh, 3Fh, 40h, 4Ch; INT 10h/16h: 00h–03h; INT 2Ah: 00h, 01h, 03h; INT 33h: 00h–02h). Fuera de tabla → «función desconocida» con el número.
`AhTracker`: recorre el bloque hasta la `INT` y conserva la última escritura a AH/AX/AL (`MOV AH,imm8`; `MOV AX,imm16` → AH=`imm16>>8`, válida solo si no hay escritura posterior a AL/AX); cualquier otra escritura de AX entre esa y la `INT` → no determinable. Sin análisis de vivo entre bloques (limitación declarada).
**Alternativa descartada:** análisis de flujo completo de registros (liveness + reaching definitions) — sobreingeniería para el alcance; el requisito dice «determinable por análisis local dentro del mismo bloque».

### D6 — Strings y referencias
Escaneo lineal desde `origin`: corridas de imprimibles ASCII (0x20–0x7E) + tab; las terminadas en `0x24` se marcan `$-terminada`; `min_len` (def. 4) para corridas genéricas. Referencias: sobre el listado completo (recorrido lineal completo del binario, acotado por `max_instructions`), se asocia a cada cadena los `LEA`/`MOV` cuyo inmediato de 16 bits (o desplazamiento de memoria) coincide con el offset de la cadena. Sin referencias → lista vacía.
**Alternativa descartada:** dataflow de registro→registro (`MOV AX,imm` + `MOV DX,AX`) — fuera del alcance «cuando sea posible».

### D7 — Rutas: se mantiene DEC-4 (sin allow-list)
El pedido del usuario incluía «rutas restringidas a un directorio configurable si el servidor ya trabaja con ficheros locales». El proyecto ya trabaja con ficheros locales (26 tools, `file`/`hash`/`shell`…) bajo DEC-4: sin sandbox, sin allow-lists (spec `seguridad-y-limites` «Alcance de desarrollo local», riesgo R-01…R-04 aceptados). **Adaptación al estado existente:** no se añade `allowed_dir`; las nuevas tools heredan el alcance local documentado. Cualquier restricción de rutas requerirá una propuesta explícita posterior (regla del config).

### D8 — Nombres de tools
`disasm_com`, `cfg_com`, `annotate_dos_calls`, `string_scan`. El usuario propuso `flow_analysis / cfg_com`; se elige `cfg_com` por consistencia con `disasm_com` y la convención de nombres cortos (`hash`, `csv`, `ocr`). `pseudo_c` no se registra (fase posterior; registrar una tool que solo falla sería un anti-patrón).

### D9 — Contratos JSON de las tools
Esquemas de entrada (JSON Schema declarado en `inputSchema()`, validación de «exactamente uno de path/bytes_b64» en `execute`, patrón `hash`):

**`disasm_com`**
```json
{"type":"object","properties":{
  "path":{"type":"string","description":"Ruta del .COM (alternativa a bytes_b64)"},
  "bytes_b64":{"type":"string","description":"Bytes del .COM en base64 (alternativa a path)"},
  "origin":{"type":"integer","description":"Origen de carga (defecto 256 = 0x100)"},
  "entry":{"type":"integer","description":"Punto de entrada (defecto: origin)"},
  "cpu":{"type":"string","enum":["8086","80186","v20"],"description":"CPU objetivo (defecto 8086)"},
  "mode":{"type":"string","enum":["linear","recursive"],"description":"Recorrido (defecto recursive)"},
  "start":{"type":"integer","description":"Offset de inicio en modo lineal (defecto: entry)"},
  "max_instructions":{"type":"integer","description":"Máx. instrucciones (defecto 2000, tope 10000)"}
}}
```
Salida (JSON + texto), ejemplo:
```json
{"mode":"recursive","origin":256,"entry":256,"cpu":"8086","truncated":false,
 "instructions":[{"off":256,"addr":"0100h","bytes":"B4 09","mnemo":"MOV","operands":["AH","09h"],"prefixes":[]},
                 {"off":258,"addr":"0102h","bytes":"CD 21","mnemo":"INT","operands":["21h"],"prefixes":[]}],
 "text":"0100: B4 09      MOV AH,09h\n0102: CD 21      INT 21h"}
```

**`cfg_com`**
```json
{"type":"object","properties":{
  "path":{"type":"string"},"bytes_b64":{"type":"string"},
  "origin":{"type":"integer","description":"Defecto 256"},"entry":{"type":"integer","description":"Defecto: origin"},
  "cpu":{"type":"string","enum":["8086","80186","v20"],"description":"Defecto 8086"},
  "max_blocks":{"type":"integer","description":"Defecto 256, tope 1024"},
  "max_iterations":{"type":"integer","description":"Defecto 20000"},
  "max_call_depth":{"type":"integer","description":"Defecto 8, tope 32"}
}}
```
Salida:
```json
{"entry":256,"truncated":false,
 "blocks":[{"start":256,"end":263,"terminator":"RET","instructions":6,"preds":[],"succs":[264]},
           {"start":264,"end":270,"terminator":"JMP","instructions":4,"preds":[262,268],"succs":[264]}],
 "unresolved":[],
 "stats":{"blocks":2,"instructions":10,"calls":1,"unresolved":0}}
```

**`annotate_dos_calls`**
```json
{"type":"object","properties":{
  "path":{"type":"string"},"bytes_b64":{"type":"string"},
  "origin":{"type":"integer","description":"Defecto 256"},"cpu":{"type":"string","enum":["8086","80186","v20"],"description":"Defecto 8086"}
}}
```
Salida:
```json
{"int_calls":[{"off":258,"addr":"0102h","vector":"21h","function":"09h",
               "meaning":"Escribe cadena terminada en $ (DX=dir. de cadena)","ah":9,
               "ah_source":"MOV AH,09h @0100h","determinable":true}]}
```

**`string_scan`**
```json
{"type":"object","properties":{
  "path":{"type":"string"},"bytes_b64":{"type":"string"},
  "origin":{"type":"integer","description":"Defecto 256"},
  "min_len":{"type":"integer","description":"Longitud mínima de corrida ASCII (defecto 4)"},
  "max_strings":{"type":"integer","description":"Defecto 500, tope 5000"}
}}
```
Salida:
```json
{"strings":[{"off":284,"addr":"0124h","kind":"$-terminada","length":14,"text":"Hello, world$","refs":[{"off":257,"addr":"0101h","mnemo":"LEA","operands":["DX","0124h"]}]}]}
```

Salida estructurada siempre en JSON (serializada con `JsonUtil.toJson` sobre `Map`/`List`, patrón existente); `disasm_com` añade además `text` (listado) acotado a 100 000 caracteres con aviso de truncado (spec `seguridad-y-limites`).

### D10 — Errores y robustez
Entrada inválida (falta `path`/`bytes_b64`, base64 corrupto, >64 KB, `origin`/`entry` fuera de 64 KB, `cpu` inválida, `min_len` ≤ 0) → `IllegalArgumentException` → `isError:true` con mensaje (patrón `hash`, R-09). Opcode desconocido → `Db`, nunca excepción (spec `com-disasm`). El bucle monohilo queda acotado: ≤64 KB de entrada, ≤20 000 iteraciones de decodificación y ≤10 000 instrucciones por llamada.

### D11 — Tests
- `X86DecoderTest`: vectores de bytes — `B4 09` (`MOV AH,09h`), `CD 21` (`INT 21h`), `E9 xx xx` (JMP con destino absoluto), `E8 xx xx` (CALL), `EB` (JMP corto), `90` (NOP), `50`/`58` (PUSH/POP AX), ModR/M en los 8 modos (mod=00/01/10/11 × base/idx), prefijos (`26` ES, `F3 REP` sobre `AA`/`AB`), `06` según CPU (8086→`DB`, 80186→`PUSH ES`), opcode inexistente (p. ej. `0F FA`) → `DB`.
- `CfgBuilderTest`: `.COM` sintético con bucle (`JMP` de retroceso) + `CALL` directa + `RET`, grafo esperado escrito a mano (bloques, aristas, back-edge, arista de retorno).
- `DosFunctionsTest`: tabla + `AhTracker` (AH inmediato, AH de AX, AH no determinable).
- `ComAnnotateToolTest` / `ComStringToolTest`: Hello World de DOS — `B4 09 / BA xx xx / CD 21 / C3 / db "Hello, world$"`: debe anotarse `INT 21h AH=09h` y detectarse la cadena `$` referenciada por `MOV DX`.
- `ComDisasmToolTest`: entrada por ruta y por base64, >64 KB → `isError`, `max_instructions` con aviso, `cpu` inválida → `isError`.
- `ComCfgToolTest`: `max_blocks` excedido → grafo parcial + aviso; `JMP BX` → `unresolved`.
- Ejecución: `mvn test` tras cada tarea (operations/apply del config); fixtures en `@TempDir`, sin red, sin datos reales (DEC-5).

## Risks / Trade-offs

- [El decodificador 16 bits tiene superficie grande (~250 opcodes)] → D2: se cubre el conjunto común; lo no cubierto → `DB` sin abortar; tests de vectores conocidos; no se persigue exhaustividad.
- [`.COM` con datos mezclados con código (limitación declarada)] → el modo `linear` asume código continuo y el `recursive` sigue el flujo explícito; ambos lo documentan en `Fuera de alcance` y el resumen final.
- [AH tracking puede ser falso (ej. `MOV AL,xx` tras `MOV AX,yy`)] → `AhTracker` lo marca no determinable cuando hay duda (`determinable:false`); nunca inventa significado.
- [Bucle monohilo: llamadas anidadas profundas] → `max_call_depth` (def. 8) + `max_iterations` (20 000) acotan el caso peor a fracciones de segundo.
- [Las 4 tools comparten el núcleo `x86`: un bug del decodificador afecta a las 4] → tests de vectores del decodificador en su propia clase (`X86DecoderTest`) antes de construir las tools (orden de tareas).
- [Salida JSON grande en stdout] → límites de salida (100 000 caracteres, bloques, cadenas) con aviso de truncado (spec `seguridad-y-limites`).
- [Contaminación de stdout] → las tools no escriben en `System.out` (patrón de las 26 existentes); se verifica en el smoke final.

## Migration Plan

Sin estado que migrar. Despliegue: `mvn package` genera `target/mcp-server.jar` con las 30 herramientas; los clientes MCP no requieren cambios (mismo `tools/call`, misma semántica de errores). Rollback: eliminar el registro en `Main.java` y el paquete `x86`/tools; las 26 herramientas existentes quedan intactas. Sin impacto en el protocolo ni en `McpServer`/`JsonUtil`.

## Open Questions

1. Defecto por defecto de `mode` en `disasm_com`: se propone `recursive` (más útil) aunque `linear` es el defecto natural de un desensamblador; se decide en implementación si el smoke muestra ruido.
2. Tope de `max_instructions` (10 000) y de `max_blocks` (1 024): ajustar en el smoke si los `.COM` reales lo exigen, sin tocar las specs (los valores por defecto no cambian).
