# Spec Delta

## ADDED Requirements

### Requirement: Clasificación código/data de las interrupciones
Las interrupciones detectadas (`CD xx`, `CC`) SHALL clasificarse en dos listas: las alcanzables desde el punto de entrada (código) van a `int_calls` con AH/AX resuelto por análisis local del bloque; las no alcanzables (data) van a `suspected_data` con `determinable:false`. (Requirement nuevo — propuesta fix-com-annotate-strings-defects; evidencia: D-11, MOONBUGS.COM 2026-11-10: 43 de 46 «INT» eran bytes de data.)

#### Scenario: INT en código con AH resuelto
- **WHEN** el binario empieza en la entrada con `MOV AH,09h` seguido de `INT 21h`
- **THEN** la entrada figura en `int_calls` con `determinable:true`, `ah:09h` y su significado

#### Scenario: INT en data (falso positivo)
- **WHEN** el binario contiene `RET` en la entrada y, más adelante, un par `CD 0B` en una región no alcanzable desde la entrada
- **THEN** la entrada del `CD 0B` figura en `suspected_data` con `determinable:false` y no figura en `int_calls`

#### Scenario: varias INTs en secuencia (todas en código)
- **WHEN** el binario contiene `INT 10h` seguido, sin RET intermedio, de `INT 16h` en código alcanzable desde la entrada
- **THEN** ambas figuran en `int_calls` con sus vectores `10h` y `16h`

## MODIFIED Requirements

### Requirement: Detección de interrupciones
La herramienta `annotate_dos_calls` SHALL localizar todas las instrucciones `INT` del binario (desde el origen, recorrido completo) mediante escaneo de bytes en crudo —pares `CD xx` y el byte `CC` (INT 3)—, de forma independiente de la alineación del desensamblado, y, para cada una, SHALL informar el offset, el vector de interrupción y, cuando el número de función sea determinable, el número y su significado según la tabla de funciones soportada. La resolución de AH/AX seguirá realizándose por desensamblado local del bloque; si la alineación no permite resolverla, la entrada figurará con `determinable:false` sin fallar. (Requirement modificado — propuesta fix-com-x86-decoder-defects; evidencia: D-08, `MOONBUGS.COM` 2026-11-09: 8 de 18 `CD 0B` perdidos con detección dependiente de alineación.)

#### Scenario: INT 21h detectada
- **WHEN** el binario contiene `CD 21`
- **THEN** la respuesta incluye una entrada con el offset de la instrucción y el vector `21h`

#### Scenario: varios vectores
- **WHEN** el binario contiene `INT 21h`, `INT 10h` y `INT 16h`
- **THEN** cada interrupción figura como una entrada independiente con su vector

#### Scenario: detección independiente de la alineación
- **WHEN** el binario contiene 15 pares consecutivos `CD 0B`
- **THEN** las 15 interrupciones figuran como entradas `0Bh`

#### Scenario: INT 3
- **WHEN** el binario contiene el byte `CC` en código alcanzable desde la entrada
- **THEN** figura una entrada con el vector `03h` (un `CC` en data figura en `suspected_data`; ver requisito «Clasificación código/data de las interrupciones»)
