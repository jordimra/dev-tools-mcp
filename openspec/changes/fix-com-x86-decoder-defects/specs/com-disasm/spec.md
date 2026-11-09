# Spec Delta

## Purpose

Desensamblado de ejecutables `.COM` de DOS (familia 8088/8086/80186/NEC V20-V30) desde una ruta de fichero o bytes base64, en modo lineal o recursivo, con origen, punto de entrada y CPU objetivo configurables, expuesto como herramienta `disasm_com`.

## ADDED Requirements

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

## MODIFIED Requirements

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

### Requirement: Opcode no reconocido
Un opcode no reconocido (o reservado para la CPU objetivo) SHALL producir una línea `DB` con el byte suelto, sin lanzar ninguna excepción ni abortar el resto del recorrido. El fallback a `DB` SHALL aplicar exclusivamente a opcodes efectivamente no definidos en el ISA activo; los opcodes del ISA 8086 de uso corriente (incluidos `8C /r`, `8E /r`, `33 /r` y la familia aritmética/lógica r/m+r/r) SHALL desensamblarse como instrucción. (Requirement modificado — propuesta fix-com-x86-decoder-defects; evidencia: D-05, vectores `8E D8`/`8C CB`/`33 C0`.)

#### Scenario: byte desconocido
- **WHEN** el recorrido encuentra un byte que no corresponde a ninguna instrucción del ISA activo
- **THEN** el listado muestra una línea `DB` con ese byte y el recorrido continúa con el byte siguiente

#### Scenario: opcode reservado según CPU
- **WHEN** el byte `06` se desensambla con `cpu:8086` (reservado)
- **THEN** se produce una línea `DB`, mientras que con `cpu:80186` se desensambla como `PUSH ES`

#### Scenario: MOV Sreg, r16 en 8086
- **WHEN** la entrada contiene `8E D8` con `cpu:8086`
- **THEN** el listado muestra `MOV DS,AX` (no `DB 8Eh` + `DAA`)

#### Scenario: MOV r/m16, Sreg en 8086
- **WHEN** la entrada contiene `8C CB` con `cpu:8086`
- **THEN** el listado muestra `MOV BX,CS` (reg=CS, rm=BX)

#### Scenario: XOR r16, r/m16 en 8086
- **WHEN** la entrada contiene `33 C0` con `cpu:8086`
- **THEN** el listado muestra `XOR AX,AX` (y `33 DB` → `XOR BX,BX`)
