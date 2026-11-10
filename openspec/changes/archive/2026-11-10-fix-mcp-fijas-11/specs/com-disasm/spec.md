# Spec Delta

## ADDED Requirements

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

## MODIFIED Requirements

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
