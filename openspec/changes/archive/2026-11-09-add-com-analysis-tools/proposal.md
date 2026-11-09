# Proposal

## Why

El servidor expone 26 herramientas de desarrollo (diagnóstico §2.1) pero ninguna para analizar ejecutables `.COM` de DOS de la familia 8088/8086/80186/NEC V20-V30: no existe forma de desensamblarlos, recuperar su grafo de control, anotar sus interrupciones DOS/BIOS ni localizar sus cadenas sin recurrir a ensambladores externos. Este cambio añade esa familia de herramientas sobre un desensamblador de 16 bits escrito en Java puro, sin dependencias nuevas.

## What Changes

- **Nuevo paquete `com.example.mcp.x86`** (Java puro, sin dependencias, separado del análisis de flujo): decodificador 8086/80186/V20 con ModR/M, prefijos de segmento (ES/CS/SS/DS) y REP/LOCK, representando instrucciones y operandos con `records` + `sealed interfaces` + pattern matching en `switch`. Opcode no reconocido → instrucción `DB` (byte suelto), nunca excepción que aborte el análisis.
- **Cuatro herramientas nuevas** en `com.example.mcp.tools`, registradas en `Main.java`:
  - `disasm_com`: listado (dirección, bytes hex, mnemónico, operandos); entrada por ruta o bytes base64; parámetros `origin` (def. 0x100), `entry`, `cpu` (8086/80186/V20) y modo lineal o recursivo.
  - `cfg_com`: bloques básicos y grafo de control por recursive descent desde la entrada; predecesores/sucesores por bloque y marca de destinos no resueltos (saltos/llamadas indirectos).
  - `annotate_dos_calls`: detecta `INT 21h/10h/16h/2Ah/33h` y anota la función cuando AH/AX es determinable localmente en el mismo bloque (tabla inicial: 00h, 01h, 02h, 09h, 35h, 3Dh, 3Eh, 3Fh, 40h, 4Ch, ...).
  - `string_scan`: cadenas terminadas en `$` (convención `INT 21h/09h`) y corridas ASCII, con referencias desde `LEA`/`MOV` cuando el offset es conocido.
- **Límites de seguridad**: entrada ≤ 64 KB, `max_instructions`, `max_blocks`, `max_call_depth`, salida acotada a 100 000 caracteres (convención de salidas acotadas, diagnóstico §1).
- **Tests** JUnit 5 (DEC-5) con vectores de bytes conocidos, un `.COM` sintético (bucle + llamada) y un Hello World de DOS de integración: debe detectarse `INT 21h` con `AH=09h` y la cadena terminada en `$`.

## Capabilities

### New Capabilities
- `com-disasm`: desensamblado de `.COM` (8086/80186/V20) en modo lineal y recursivo, entrada por ruta o base64, origen/entrada/CPU configurables y `DB` para opcodes no reconocidos.
- `com-cfg`: bloques básicos y grafo de control por recursive descent desde el punto de entrada, con predecesores, sucesores y destinos no resueltos.
- `com-annotate`: anotación de interrupciones DOS/BIOS (`INT`) con su función cuando el número (AH/AX) es determinable por análisis local del bloque.
- `com-strings`: detección de cadenas terminadas en `$` y corridas ASCII, con referencias desde código cuando el offset es conocido.

### Modified Capabilities
- `protocolo-mcp`: el requirement «Enumeración de herramientas» pasa de 26 a 30 herramientas (se añaden las cuatro).
- `seguridad-y-limites`: se añaden requirements de límites de entrada (64 KB, bloques, instrucciones, profundidad de llamada) y de salida (100 000 caracteres) para las herramientas nuevas, siguiendo la convención de añadir requirements por lote (specs ocr, add-tool-suite).

## Fuera de alcance

- `pseudo_c`: se deja la arquitectura preparada (sealed `Instr`/`Operand` + CFG reutilizables) pero NO se implementa la generación de pseudo-C (fase posterior explícita del usuario).
- Instrucciones de 32 bits (V30/386): V20/V30 se tratan con el ISA de 16 bits del 80186.
- Código auto-modificable y datos mezclados con código: el modo lineal asume código continuo y el recursivo sigue el flujo explícito; ambos lo reportan como limitación conocida.
- Allow-lists, sandboxes ni restricción de rutas: se mantiene el alcance DEC-4 (desarrollo local, riesgo documentado) sin añadir restricciones nuevas.
- No se tocan quirks congelados (Q-01…Q-05) ni defectos D-01/D-02 (resueltos en `add-tool-suite`).
- Sin dependencias de RUNTIME nuevas: todo en Java estándar + JUnit 5 (ya presente); el build offline (config) se conserva.

## Impact

- **Nuevo:** paquete `com.example.mcp.x86` (CPU, `Operand`/`Instr` sealed, `X86Decoder`, `ComImage`, `Disassembler`, flujo: `BasicBlock`/`CfgBuilder`, DOS: `DosFunctions`), cuatro classes de tools, tests JUnit 5 con fixtures sintéticos en `@TempDir`.
- **Modificado:** `Main.java` (registro de las 4 herramientas), specs `protocolo-mcp` y `seguridad-y-limites`.
- **Protocolo/dependencias:** sin cambios; stdout solo JSON-RPC, errores como `isError:true` con mensaje claro (R-09, specs protocolo-mcp y seguridad-y-limites).
