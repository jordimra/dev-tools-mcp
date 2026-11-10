# Spec Delta

## ADDED Requirements

### Requirement: Promoción local de interrupciones en data
Una interrupción en crudo (`CD xx`, `CC`) que el mapa no marque como código SHALL promoverse a `int_calls` solo si `xx` está en la «Lista curada de vectores DOS/BIOS» y, además, o bien el vector lleva función en AH y AH es determinable por dataflow local (mismo bloque básico, ventana ≤16 bytes anteriores a la `INT`), o el vector no lleva número de función (p. ej. `0x20h`). El resto queda en `suspected_data`. (Requirement nuevo — fix-mcp-fijas-11; doc 11 Fija 1.)

#### Scenario: INT en data promovida por AH en ventana corta
- **WHEN** el binario tiene `RET` en la entrada y, en una región no alcanzable, `MOV AH,0Eh` seguido (a ≤16 bytes, sin terminador intermedio) de `CD 10`
- **THEN** la entrada figura en `int_calls` con el vector `10h`, `determinable:true`, `ah:0Eh` y su significado

#### Scenario: INT en data con vector no curado
- **WHEN** el binario tiene `RET` en la entrada y, en una región no alcanzable, `MOV AH,0Bh` seguido de `CD 0B`
- **THEN** la entrada figura en `suspected_data` con `determinable:false` (vector `0Bh` no curado) y no figura en `int_calls`

#### Scenario: INT en data de vector sin AH
- **WHEN** el binario tiene `RET` en la entrada y, en una región no alcanzable, un par `CD 20` sin `MOV AH` previo
- **THEN** la entrada figura en `int_calls` con el vector `20h` (el vector no lleva número de función) y `determinable:false`

#### Scenario: INT 3 en data no promovida
- **WHEN** el binario contiene el byte `CC` en una región no alcanzable desde la entrada
- **THEN** la entrada figura en `suspected_data` (vector `03h` no curado: breakpoint) y no en `int_calls`

### Requirement: Lista curada de vectores DOS/BIOS
La lista de vectores de la promoción local SHALL contener exactamente `{10h, 16h, 1Ah, 1Ch, 1Dh, 1Eh, 1Fh, 20h, 21h, 22h, 2Ah, 2Bh, 2Ch, 2Dh}` y excluir `{00h, 03h, 0Bh, 33h, 34h, 4Dh, 59h, 74h, 79h}` (curado p/ DOS/BIOS 1983: inexistentes, breakpoint o falsos positivos típicos de data); los vectores con función en AH son los que no pertenecen al subconjunto sin AH `{20h, 22h, 2Ah, 2Bh, 2Ch, 2Dh}`. (Requirement nuevo — fix-mcp-fijas-11; doc 11 Fija 1.)

#### Scenario: exclusión de falsos positivos típicos
- **WHEN** una región no alcanzable contiene `CD 00`, `CC`, `CD 0B` o `CD 33`
- **THEN** ninguna de esas entradas figura en `int_calls`: todas figuran en `suspected_data`

#### Scenario: vector BIOS de vídeo curado
- **WHEN** una región no alcanzable contiene `MOV AH,01h` seguido (≤16 bytes) de `CD 10`
- **THEN** la entrada figura en `int_calls` con `ah:01h` y el significado de la función 01h de `INT 10h` según la tabla

## MODIFIED Requirements

### Requirement: Clasificación código/data de las interrupciones
Las interrupciones detectadas (`CD xx`, `CC`) SHALL clasificarse en dos listas: las en código —alcanzable estáticamente desde el punto de entrada o desde las entradas múltiples del mapa (destinos directos de `JMP`/`CALL`/Jcc y prólogos de función situados inmediatamente tras terminadores `RET`/`RETF`/`HLT`, con número de siembras acotado)— van a `int_calls` con AH/AX resuelto por análisis local del bloque; las no alcanzables van a `suspected_data` con `determinable:false`, salvo las promovidas por la vía local del Requirement «Promoción local de interrupciones en data». (Requirement modificado — propuesta fix-mcp-fijas-11; evidencia: doc 11 Fija 3c — el recorrido de una sola entrada no alcanza el código de juego (`0x5E46`/`0x66E1` quedan en data tras el Borland startup `0x0000-0x0080`); base: D-11, MOONBUGS.COM 2026-11-10.)

#### Scenario: INT en código con AH resuelto
- **WHEN** el binario empieza en la entrada con `MOV AH,09h` seguido de `INT 21h`
- **THEN** la entrada figura en `int_calls` con `determinable:true`, `ah:09h` y su significado

#### Scenario: INT en data (falso positivo)
- **WHEN** el binario contiene `RET` en la entrada y, más adelante, un par `CD 0B` en una región no alcanzable desde la entrada
- **THEN** la entrada del `CD 0B` figura en `suspected_data` con `determinable:false` y no figura en `int_calls`

#### Scenario: varias INTs en secuencia (todas en código)
- **WHEN** el binario contiene `INT 10h` seguido, sin RET intermedio, de `INT 16h` en código alcanzable desde la entrada
- **THEN** ambas figuran en `int_calls` con sus vectores `10h` y `16h`

#### Scenario: función llamada desde la entrada
- **WHEN** el binario empieza en la entrada con `CALL` a un procedimiento que contiene `MOV AH,02h` seguido de `INT 21h`
- **THEN** la `INT 21h` figura en `int_calls` (alcanzable por destino de llamada directa), aunque no siga del camino lineal de la entrada

#### Scenario: función tras un terminador
- **WHEN** un procedimiento en código termina en `RET` y la instrucción siguiente (prólogo de función, p. ej. `PUSH BP`) abre otro procedimiento que contiene `MOV AH,09h` seguido de `INT 21h`
- **THEN** la `INT 21h` figura en `int_calls` (entrada multi-entrada por prólogo tras terminador)
