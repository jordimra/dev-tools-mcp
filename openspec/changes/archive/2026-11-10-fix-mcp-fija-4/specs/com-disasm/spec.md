# Spec Delta

## ADDED Requirements

### Requirement: Grupo FF /n en 16 bits

Los subopcodes `FF /n` en 16 bits SHALL seguir el mapa del silicio 8086 (invariante en la línea x86): `/0` INC m16 · `/1` DEC m16 · `/2` CALL m16 · `/3` CALL m16:16 (renderizado `CALL FAR`) · `/4` JMP m16 · `/5` JMP m16:16 (renderizado `JMP FAR`) · `/6` PUSH m16 · `/7` POP m16 (alias de `8F /0`); el operando `m16` se toma del ModR/M de 16 bits y los prefijos de segmento se preservan en la salida. (Requirement nuevo — fix-mcp-fija-4 / D-18.)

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

`disasm_com` (`cpu:8086`, `origin:0`, `mode:linear`) sobre un `.COM` sintético con las secuencias Fija 4 en sus offsets exactos SHALL devolver, como primera instrucción de cada offset, los `mnemo`/`operands`/`prefixes` de cada escenario. Bytes re-verificados contra `MOONBUGS.COM` (2026-11-10); el vector `0x3538` es `FF /4` (`JMP` indirecto cercano con `CS`), no `/2` (`CALL`). (Requirement nuevo — propuesta fix-mcp-fija-4.)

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
