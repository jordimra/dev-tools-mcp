# com-disasm Specification

## Purpose
Desensamblado de ejecutables `.COM` de DOS (familia 8088/8086/80186/NEC V20-V30) desde una ruta de fichero o bytes base64, en modo lineal o recursivo, con origen, punto de entrada y CPU objetivo configurables, expuesto como herramienta `disasm_com`.

## Requirements

### Requirement: Entrada del binario
La herramienta `disasm_com` SHALL aceptar el binario `.COM` bien por ruta de fichero (`path`) bien por bytes en base64 (`bytes_b64`), exactamente uno de los dos, y SHALL usar un origen de direcciones configurable (defecto `0x100`) y un punto de entrada (defecto: el origen). (Requirement nuevo — propuesta add-com-analysis-tools; convención de entrada `path`/`text` alternativos: spec hash.)

#### Scenario: desensamblado por ruta
- **WHEN** se invoca `disasm_com` con `path` de un `.COM` válido
- **THEN** la respuesta contiene el listado desensamblado comenzando en el punto de entrada

#### Scenario: desensamblado por base64
- **WHEN** se invoca `disasm_com` con `bytes_b64` en lugar de `path`
- **THEN** la respuesta es equivalente a la obtenida con el mismo contenido como fichero

#### Scenario: entrada inválida
- **WHEN** falta la entrada, se dan `path` y `bytes_b64` a la vez, el base64 es corrupto o la entrada supera 64 KB
- **THEN** el resultado es `isError:true` indicando el problema y el servidor sigue sirviendo peticiones

#### Scenario: ruta inexistente
- **WHEN** `path` no existe
- **THEN** el resultado es `isError:true` incluyendo la ruta (convención de línea base: R-09, diagnóstico §4)

### Requirement: Formato del listado
Cada instrucción del listado SHALL incluir la dirección (hexadecimal de 16 bits), los bytes en hexadecimal, el mnemónico en mayúsculas y los operandos, y la salida SHALL ofrecer un listado de texto legible junto a la representación estructurada, en UTF-8. Los destinos de saltos/llamadas relativos SHALL expresarse en el mismo marco de direcciones que la columna de direcciones (`origin + destino`). La entrada de cada instrucción y cadena reportada SHALL distinguir `off` (offset en el fichero, 0-based) de `addr` (dirección absoluta = `origin + off`). (Requirement modificado — propuesta fix-com-x86-decoder-defects; evidencia: D-07 y D-10, batería 2026-11-09.)

#### Scenario: instrucción simple
- **WHEN** la entrada contiene `B4 09` en el offset de entrada
- **THEN** el listado muestra la dirección, `B4 09`, `MOV` y el operando `AH,09h`

#### Scenario: instrucción con desplazamiento relativo
- **WHEN** la entrada contiene `EB xx` (JMP corto) o `E9 xx xx` (JMP cercano)
- **THEN** el listado muestra el destino absoluto calculado con el desplazamiento relativo, en el mismo marco que la columna de direcciones

#### Scenario: destino de Jcc relativo
- **WHEN** la entrada contiene `75 06` en el offset 0 del fichero (origen `0100h`)
- **THEN** el listado muestra `JNE 0108h` (no `JNE 0008h`)

#### Scenario: destino de CALL relativo
- **WHEN** la entrada contiene `E8 02 00` en el offset 0 del fichero (origen `0100h`)
- **THEN** el listado muestra `CALL 0105h` (no `CALL 0005h`)

#### Scenario: semántica de offset y dirección
- **WHEN** se reporta cualquier instrucción o entrada localizada
- **THEN** `off` es el offset en el fichero (0-based) y `addr` es la dirección absoluta (`origin + off`)

### Requirement: Modos de recorrido
El parámetro `mode` SHALL permitir `linear` (desensamblado secuencial desde `start`) y `recursive` (recursive descent desde el punto de entrada, siguiendo saltos y llamadas directos y deteniéndose en terminadores: `RET`, `JMP`, `HLT`, `INT` o fin de entrada). (Requirement nuevo — propuesta add-com-analysis-tools.)

#### Scenario: modo lineal
- **WHEN** `mode:linear` con un máximo de N instrucciones
- **THEN** se desensamblan N instrucciones consecutivas desde `start`, sin saltar por saltos internos

#### Scenario: modo recursivo con salto directo
- **WHEN** `mode:recursive` y un bloque termina en `JMP` directo
- **THEN** el recorrido continúa en el destino del salto y el bloque termina en el `JMP`

#### Scenario: modo recursivo con retornado
- **WHEN** un bloque termina en `RET`
- **THEN** el recorrido del bloque finaliza sin desensamblar más bytes tras el `RET`

### Requirement: Opcode no reconocido
Un opcode no reconocido (o reservado para la CPU objetivo) SHALL producir una línea `DB` con el byte suelto, sin lanzar ninguna excepción ni abortar el resto del recorrido. El fallback a `DB` SHALL aplicar exclusivamente a opcodes efectivamente no definidos en el ISA activo; los opcodes del ISA 8086 de uso corriente (incluidos `8C /r`, `8E /r`, `33 /r`, la familia aritmética/lógica r/m+r/r y los `PUSH`/`POP` de segmento `06h/07h/0Eh/16h/17h/27h`) SHALL desensamblarse como instrucción. (Requirement modificado — propuesta fix-mcp-fijas-11; evidencia: doc 11 Fija 3b, `06`=`PUSH ES` es 8086 válido y el escenario anterior lo citaba como «reservado»; el ejemplo de opcode realmente reservado en 8086 se ilustra con `60`=`PUSHA`.)

#### Scenario: byte desconocido
- **WHEN** el recorrido encuentra un byte que no corresponde a ninguna instrucción del ISA activo
- **THEN** el listado muestra una línea `DB` con ese byte y el recorrido continúa con el byte siguiente

#### Scenario: opcode reservado según CPU
- **WHEN** el byte `60` se desensambla con `cpu:8086` (reservado)
- **THEN** se produce una línea `DB`, mientras que con `cpu:80186` se desensambla como `PUSHA`

#### Scenario: MOV Sreg, r16 en 8086
- **WHEN** la entrada contiene `8E D8` con `cpu:8086`
- **THEN** el listado muestra `MOV DS,AX` (no `DB 8Eh` + `DAA`)

#### Scenario: MOV r/m16, Sreg en 8086
- **WHEN** la entrada contiene `8C CB` con `cpu:8086`
- **THEN** el listado muestra `MOV BX,CS` (reg=CS, rm=BX)

#### Scenario: XOR r16, r/m16 en 8086
- **WHEN** la entrada contiene `33 C0` con `cpu:8086`
- **THEN** el listado muestra `XOR AX,AX` (y `33 DB` → `XOR BX,BX`)

### Requirement: CPU objetivo
El parámetro `cpu` SHALL aceptar `8086`, `80186` y `v20` (defecto `8086`) y determinar el conjunto de opcodes reconocidos: las instrucciones nuevas del 80186/V20 (`ENTER` `C8h`, `LEAVE` `C9h`, familia `60h-6Bh` y los opcodes de dos bytes `0F xx` de 80186) solo se reconocen con `cpu:80186` o `cpu:v20`; V20 se trata con el ISA de 16 bits del 80186. `PUSHF`/`POPF` (`9Ch`/`9Dh`) y los `PUSH`/`POP` de segmento básicos (`06h/07h/0Eh/16h/17h/27h`) son válidos en 8086. (Requirement modificado — propuesta fix-mcp-fijas-11; evidencia: doc 11 Fija 3b, `MOONBUGS.COM` 0x0036 `06`=`PUSH ES` (8086 válido) rechazado como `DB`; el texto anterior citaba `PUSH ES`/`POP ES`/`PUSHF`/`POPF` como exclusivas de 80186, lo cual es incorrecto para 8086.)

#### Scenario: PUSH ES según CPU
- **WHEN** el binario contiene `06` (PUSH ES)
- **THEN** con `cpu:8086` y con `cpu:80186` se desensambla como `PUSH ES` (válido en ambas)

#### Scenario: PUSHA según CPU
- **WHEN** el binario contiene `60` (PUSHA, 80186+)
- **THEN** con `cpu:8086` se produce `DB` y con `cpu:80186` la instrucción `PUSHA`

#### Scenario: valor no soportado
- **WHEN** `cpu` tiene un valor fuera de {8086, 80186, v20}
- **THEN** el resultado es `isError:true` listando los valores admitidos

### Requirement: Instrucciones de bucle relativas E0h-E3h
Los opcodes `E0h` (LOOPNE), `E1h` (LOOPE), `E2h` (LOOP) y `E3h` (JCXZ) SHALL decodificarse como instrucción de 2 bytes: opcode + `rel8` firmado obligatorio, con destino = `ip + 2 + rel8` en el marco de direcciones del listado. `JCXZ` reporta el destino como operando (como las Jcc); decodificar `E3` sin `rel8` está prohibido. (Requirement nuevo — fix-mcp-fijas-11; doc 11 Fija 3a / D-13: `MOONBUGS.COM` 0x0056 `E3 0D` = `JCXZ +0D`; antes se perdía el `rel8` y se desalineaba el recorrido.)

#### Scenario: JCXZ con rel8 en 8086
- **WHEN** la entrada contiene `E3 0D` en el offset 0 del fichero (origen `0100h`)
- **THEN** el listado muestra `JCXZ 010Fh` consumiendo los 2 bytes, y la instrucción siguiente se decodifica en el offset 2

#### Scenario: alineación posterior a JCXZ
- **WHEN** la entrada contiene `E3 0D C6 05 20` en el offset 0 (origen `0100h`)
- **THEN** tras `JCXZ 010Fh` el listado muestra `MOV [DI],20h` en `0102h` (sin desalineación)

#### Scenario: rel8 firmado negativo
- **WHEN** la entrada contiene `E3 FC` en el offset 4 del fichero (origen `0100h`)
- **THEN** el listado muestra `JCXZ 0102h` (salto de retroceso: destino = `ip+2-4`)

### Requirement: PUSH/POP de segmento en 8086
Los opcodes `06h` (PUSH ES), `07h` (POP ES), `0Eh` (PUSH CS), `16h` (PUSH DS), `17h` (POP SS) y `27h` (POP DS) son válidos en 8086 y SHALL desensamblarse con esos mnemónicos exactos en las tres CPUs; `0x0E` es `PUSH CS` (no `PUSH SS`) y `0x16` es `PUSH DS` (no `PUSH CS`). (Requirement nuevo — fix-mcp-fijas-11; doc 11 Fija 3b: `MOONBUGS.COM` 0x0036=`06` en el prólogo Borland, hoy `DB` con `cpu:8086`; el código muestra además `0E`/`16` intercambiados.)

#### Scenario: PUSH ES en 8086
- **WHEN** la entrada contiene `06` con `cpu:8086`
- **THEN** el listado muestra `PUSH ES` (no `DB 06h`) y el recorrido continúa en el byte siguiente

#### Scenario: POP ES / POP SS / POP DS en 8086
- **WHEN** la entrada contiene `07`, `17` o `27` con `cpu:8086`
- **THEN** el listado muestra `POP ES`, `POP SS` y `POP DS` respectivamente (no `DB`)

#### Scenario: mnemónicos de PUSH CS y PUSH DS
- **WHEN** la entrada contiene `0E` y `16` con `cpu:8086`
- **THEN** el listado muestra `PUSH CS` y `PUSH DS` respectivamente

#### Scenario: PUSH ES forma 80186 sigue gateada
- **WHEN** la entrada contiene `62` con `cpu:8086`
- **THEN** se produce una línea `DB`, y con `cpu:80186` la instrucción `PUSH ES`

### Requirement: Límites del recorrido
El número de instrucciones desensambladas SHALL acotarse por `max_instructions` (defecto y tope según spec seguridad-y-limites) y la salida de texto por 100 000 caracteres; al alcanzar un límite, la salida SHALL ser el contenido acotado con aviso explícito y una marca de truncamiento. (Requirement nuevo — propuesta add-com-analysis-tools; convención de salidas acotadas: diagnóstico §1 y spec seguridad-y-limites.)

#### Scenario: truncamiento por instrucciones
- **WHEN** el binario contiene más instrucciones que `max_instructions`
- **THEN** la respuesta contiene solo las primeras `max_instructions` y un aviso de truncamiento

#### Scenario: truncamiento de texto
- **WHEN** el listado de texto supera 100 000 caracteres
- **THEN** se devuelve el texto acotado con un aviso explícito del límite alcanzado

### Requirement: Decodificación ModR/M de 16 bits
La decodificación del ModR/M de 16 bits (sin SIB) SHALL seguir la tabla de modos de direccionamiento del 8086 (Intel/ASM86): `mod=00`: r/m=000-011 → `[BX+SI]`/`[BX+DI]`/`[BP+SI]`/`[BP+DI]`, r/m=100 → `[SI]`, r/m=101 → `[DI]`, r/m=110 → `[disp16]`, r/m=111 → `[BX]`; `mod=01`: las mismas bases con `disp8`, r/m=110 → `[BP]+disp8`, r/m=111 → `[BX]+disp8`; `mod=10`: las mismas bases con `disp16`, r/m=110 → `[BP]+disp16`, r/m=111 → `[BX]+disp16`; `mod=11`: registro. (Requirement nuevo — propuesta fix-com-x86-decoder-defects; evidencia: D-06, matriz de pruebas 2026-11-09; la tabla original del diseño era errónea y se corrigió a la de Intel, aprobada en la revisión.)

#### Scenario: mod=00 r/m=110 (desplazamiento absoluto)
- **WHEN** la entrada contiene `C6 06 41 00 55`
- **THEN** el listado muestra `MOV [0041h],55h` consumiendo los 5 bytes

#### Scenario: mod=00 r/m=111
- **WHEN** la entrada contiene `8B 1F`
- **THEN** el listado muestra `MOV CX,[BX]`

#### Scenario: mod=00 r/m=101
- **WHEN** la entrada contiene `8B 1D`
- **THEN** el listado muestra `MOV CX,[DI]`

#### Scenario: mod=01 r/m=110
- **WHEN** la entrada contiene `C6 46 00 41`
- **THEN** el listado muestra `MOV [BP],41h`

#### Scenario: mod=01 r/m=111
- **WHEN** la entrada contiene `C6 47 04 41`
- **THEN** el listado muestra `MOV [BX+4h],41h`

#### Scenario: mod=10 r/m=111
- **WHEN** la entrada contiene `C6 87 41 00 55`
- **THEN** el listado muestra `MOV [BX+0041h],55h`

#### Scenario: mod=01 r/m=100 (válido: [SI]+disp8)
- **WHEN** la entrada contiene `C6 44 04 41` (`mod=01`, r/m=100)
- **THEN** el listado muestra `MOV [SI+4h],41h`

### Requirement: Registros de 8 bits en ModR/M (AH/CH/DH/BH)
En `mod=11` (registro), el operando de 8 bits del campo r/m SHALL mapear los códigos 0-7 a `AL/CL/DL/BL/AH/CH/DH/BH`, válidos en 8086 y posteriores (la misma codificación que el campo `reg`). Los registros `SPL/BPL/SIL/DIL` **no** se codifican en este campo (los códigos 4-7 son `AH/CH/DH/BH` también en 80186+). (Requirement nuevo — ronda 2, batería MOONBUGS.COM 2026-11-09; evidencia: `32 ED`→`XOR CH,CH` desalineaba el prólogo al caer a `DB`.)

#### Scenario: MOV r/m8, r8 con AH
- **WHEN** la entrada contiene `88 C4` con `cpu:8086`
- **THEN** el listado muestra `MOV AH,AL` (rm=4=AH, reg=0=AL), no `DB 88h`

#### Scenario: INC r/m8 con BH
- **WHEN** la entrada contiene `FE C7` con `cpu:8086`
- **THEN** el listado muestra `INC BH` (rm=7=BH)

#### Scenario: misma codificación en 80186
- **WHEN** la entrada contiene `88 E5` con `cpu:80186`
- **THEN** el listado muestra `MOV CH,AH` (rm=5=CH, reg=4=AH), no `MOV BPL,…`

### Requirement: Formas de byte de la familia aritmética/lógica (00h-3Bh)
En la familia `00h-3Bh` (r/m+r/r), el ancho del operando SHALL darse por `op&1` (0→8 bits, 1→16 bits) y el operando destino por `op&2` (0→r/m es destino: `mnemo r/m, reg`; 1→reg es destino: `mnemo reg, r/m`). El mnemónico lo da `op/8` (ADD/OR/ADC/SBB/AND/SUB/XOR/CMP). (Requirement modificado — ronda 2; evidencia: `32 C0`→`XOR AL,AL`, `02 2B`→`ADD CH,[BP+DI]`; antes se decodificaban como formas `/0` de 16 bits.)

#### Scenario: XOR r8, r/m8
- **WHEN** la entrada contiene `32 C0` con `cpu:8086`
- **THEN** el listado muestra `XOR AL,AL` (no `XOR AX,AX`)

#### Scenario: ADD r8, r/m8 (memoria)
- **WHEN** la entrada contiene `02 2B` con `cpu:8086`
- **THEN** el listado muestra `ADD CH,[BP+DI]` (reg=5=CH destino)

### Requirement: GRP1 r/m, inme (80h-83h)
Los opcodes `80h-83h` SHALL desensamblarse como GRP1 `r/m, inme`: el mnemónico lo da el **campo reg** del ModR/M (ADD/OR/ADC/SBB/AND/SUB/XOR/CMP), no el opcode; el ancho del r/m es 8 bits para `80h`/`82h` y 16 bits para `81h`/`83h`; el inmediato es de 16 bits solo en `81h` y de 8 bits (con extensión de signo) en `80h`/`82h`/`83h`. (Requirement modificado — ronda 2; evidencia: `83 C3 04`→`ADD BX,04h` en el prólogo de `MOONBUGS.COM`; antes se decodificaba como `TEST BX,8104h`.)

#### Scenario: ADD r/m16, inme8
- **WHEN** la entrada contiene `83 C3 04` con `cpu:8086`
- **THEN** el listado muestra `ADD BX,04h` (reg=0→ADD, rm=3→BX, inme8=4) consumiendo 3 bytes

#### Scenario: mnemónico por campo reg
- **WHEN** la entrada contiene `80 F0 02` con `cpu:8086`
- **THEN** el listado muestra `XOR AL,02h` (reg=6→XOR), no `CMP AL,02h`

### Requirement: INC/DEC registro de 16 bits (40h-4Fh)
Los opcodes `40h-47h` SHALL desensamblarse como `INC` del registro de 16 bits correspondiente y `48h-4Fh` como `DEC` (1 byte cada uno; mapa 8086). (Requirement nuevo — ronda 2; evidencia: `46`→`INC SI`, `47`→`INC DI` en el prólogo de `MOONBUGS.COM`; antes caían a `DB`.)

#### Scenario: INC SI
- **WHEN** la entrada contiene `46` con `cpu:8086`
- **THEN** el listado muestra `INC SI`

#### Scenario: DEC DI
- **WHEN** la entrada contiene `4F` con `cpu:8086`
- **THEN** el listado muestra `DEC DI`

### Requirement: Familia PUSH/IMUL 60h-6Bh (80186+)
Los opcodes `60h-6Bh` (PUSHA/POPA/PUSH ES/PUSH r16/PUSH i16/IMUL r16/PUSH i8/IMUL r8) son de **80186 y posteriores**; en 8086 están undefined (alias de Jcc) y SHALL producir una línea `DB`. Con `cpu:80186`/`V20` SHALL desensamblarse como la familia correspondiente. (Requirement nuevo — ronda 2; evidencia: mapa 8086 muestra `60h-6Fh` como undefined; antes `60`/`61` se decodificaban como PUSHA/POPA sin gate.)

#### Scenario: 60h en 8086
- **WHEN** la entrada contiene `60` con `cpu:8086`
- **THEN** se produce una línea `DB` (undefined en 8086)

#### Scenario: 60h en 80186
- **WHEN** la entrada contiene `60` con `cpu:80186`
- **THEN** el listado muestra `PUSHA`

### Requirement: Grupo FF /n en 16 bits
Los subopcodes `FF /n` en 16 bits SHALL seguir el mapa del silicio 8086 (invariante en la línea x86): `/0` INC m16 · `/1` DEC m16 · `/2` CALL m16 · `/3` CALL m16:16 (renderizado `CALL FAR`) · `/4` JMP m16 · `/5` JMP m16:16 (renderizado `JMP FAR`) · `/6` PUSH m16 · `/7` POP m16 (alias de `8F /0`); el operando `m16` se toma del ModR/M de 16 bits y los prefijos de segmento se preservan en la salida. (Requirement nuevo — fix-mcp-fija-4 / D-18; evidencia: columna 16 bits del 386 PRM 1986 + decodificador de DOSBox Staging, diagnóstico D-18.)

#### Scenario: FF /6 PUSH sobre [BP]+disp8 (vector 0x34EA)
- **WHEN** la entrada contiene `FF 76 02` con `cpu:8086`
- **THEN** el listado muestra `PUSH [BP+2h]` (mrm=76: mod=01, reg=110→`/6`, rm=110→`[BP]+disp8`), no `DEC`

#### Scenario: FF /4 JMP cercano con prefijo CS (vector 0x3538)
- **WHEN** la entrada contiene `2E FF A4 27 36` con `cpu:8086`
- **THEN** el listado muestra `JMP [SI+3627h]` con el prefijo `CS` preservado (mrm=A4: mod=10, reg=100→`/4`, rm=100→`[SI]+disp16`), no `DEC` ni `CALL`

#### Scenario: FF /6 PUSH sobre [disp16] absoluto (vector 0x35E8)
- **WHEN** la entrada contiene `FF 36 4F 08` con `cpu:8086`
- **THEN** el listado muestra `PUSH [84fh]` (mrm=36: mod=00, reg=110→`/6`, rm=110→`[disp16]`), no `DEC`

#### Scenario: FF /0 INC sobre [BP]+disp8 (vector 0x359E)
- **WHEN** la entrada contiene `FF 46 10` con `cpu:8086`
- **THEN** el listado muestra `INC [BP+10h]` (mrm=46: mod=01, reg=000→`/0`, rm=110→`[BP]+disp8`), no `PUSH`

#### Scenario: FF /1 DEC (antes undefined/DB)
- **WHEN** la entrada contiene `FF 0F` con `cpu:8086`
- **THEN** el listado muestra `DEC [BX]` (mod=00, reg=001, rm=111→`[BX]`), no una línea `DB`

#### Scenario: FF /3 CALL FAR
- **WHEN** la entrada contiene `FF 1D` con `cpu:8086`
- **THEN** el listado muestra `CALL FAR [DI]` (mod=00 rm=101→`[DI]`)

#### Scenario: FF /5 JMP FAR
- **WHEN** la entrada contiene `FF 2D` con `cpu:8086`
- **THEN** el listado muestra `JMP FAR [DI]` (mod=00, reg=101, rm=101→`[DI]`)

#### Scenario: FF /7 POP (alias de 8F /0; antes DEC)
- **WHEN** la entrada contiene `FF 3F` con `cpu:8086`
- **THEN** el listado muestra `POP [BX]` (mod=00, reg=111, rm=111→`[BX]`), no `DEC`

#### Scenario: FF /0 INC de registro y FF /2 CALL
- **WHEN** la entrada contiene `FF C0` y `FF D0` con `cpu:8086`
- **THEN** el listado muestra `INC AX` (mod=11, reg=000, rm=000→AX) y `CALL AX` (mod=11, reg=010, rm=000→AX)

#### Scenario: Matriz completa /0-7 en forma de registro
- **WHEN** la entrada contiene las 8 formas `FF C0` · `FF C8` · `FF D0` · `FF D8` · `FF E0` · `FF E8` · `FF F0` · `FF F8` con `cpu:8086`
- **THEN** el listado muestra, en orden, `INC AX` · `DEC AX` · `CALL AX` · `CALL FAR AX` · `JMP AX` · `JMP FAR AX` · `PUSH AX` · `POP AX` (sin líneas `DB`; una sucesión como `FF D0`…`FF D7` varía el campo rm con reg fijo 000 → 8× `INC` sobre `AX`…`DI` y NO barre los subopcodes)

### Requirement: Vectores de referencia Fija 4 (disasm_com 16 bits)
`disasm_com` (`cpu:8086`, `origin:0`, `mode:linear`) sobre un `.COM` sintético con las secuencias Fija 4 en sus offsets exactos SHALL devolver, como primera instrucción de cada offset, los `mnemo`/`operands`/`prefixes` de cada escenario. Bytes re-verificados contra `MOONBUGS.COM` (2026-11-10); el vector `0x3538` es `FF /4` (`JMP` indirecto cercano con `CS`), no `/2` (`CALL`). (Requirement nuevo — propuesta fix-mcp-fija-4; evidencia: D-18, diagnóstico §3.)

#### Scenario: 0x34CD — MOV [BP]+disp8, imm16
- **WHEN** `disasm_com` con `start:0x34CD` y bytes `C7 46 02 00 00`
- **THEN** la primera instrucción es `mnemo:MOV`, `operands:["[BP+2h]","0000h"]`, `prefixes:[]`

#### Scenario: 0x34E2 — MOV r16, [SI]+disp16
- **WHEN** `disasm_com` con `start:0x34E2` y bytes `8B 84 29 08`
- **THEN** la primera instrucción es `mnemo:MOV`, `operands:["AX","[SI+829h]"]`, `prefixes:[]`

#### Scenario: 0x34EA — FF /6 PUSH [BP]+disp8
- **WHEN** `disasm_com` con `start:0x34EA` y bytes `FF 76 02`
- **THEN** `mnemo:PUSH`, `operands:["[BP+2h]"]`, `prefixes:[]` (antes de la corrección: `DEC`)

#### Scenario: 0x3538 — FF /4 JMP [SI]+disp16 con CS
- **WHEN** `disasm_com` con `start:0x3538` y bytes `2E FF A4 27 36`
- **THEN** `mnemo:JMP`, `operands:["[SI+3627h]"]`, `prefixes:["CS"]` (antes de la corrección: `DEC`)

#### Scenario: 0x359E — FF /0 INC [BP]+disp8
- **WHEN** `disasm_com` con `start:0x359E` y bytes `FF 46 10`
- **THEN** `mnemo:INC`, `operands:["[BP+10h]"]`, `prefixes:[]` (antes de la corrección: `PUSH`)

#### Scenario: 0x35E8 — FF /6 PUSH [disp16] absoluto
- **WHEN** `disasm_com` con `start:0x35E8` y bytes `FF 36 4F 08`
- **THEN** `mnemo:PUSH`, `operands:["[84fh]"]`, `prefixes:[]` (antes de la corrección: `DEC`)
