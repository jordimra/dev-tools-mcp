# com-annotate Specification

## Purpose
Detección de interrupciones DOS/BIOS (`INT`) en un `.COM` y anotación de su función cuando el número de función (AH o AX) es determinable por análisis local del mismo bloque, expuesto como herramienta `annotate_dos_calls`.

## Requirements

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

### Requirement: Determinación local de AH/AX
El número de función SHALL resolverse con la última escritura de AH/AX dentro del mismo bloque básico antes de la `INT` (p. ej. `MOV AH,nn` o `MOV AX,nn` con `nn` conocido); cuando la última escritura sea a AL, exista una instrucción intermedia que escriba AX, o no exista ninguna, el número SHALL marcarse como no determinable (`determinable:false`) sin fallar. (Requirement nuevo — propuesta add-com-analysis-tools.)

#### Scenario: AH inmediato conocido
- **WHEN** el bloque contiene `MOV AH,09h` seguido de `INT 21h` sin escrituras intermedias de AX
- **THEN** la entrada anota la función `09h` con su significado y la referencia a la instrucción que fijó AH

#### Scenario: AH derivado de AX
- **WHEN** el bloque contiene `MOV AX,0900h` seguido de `INT 21h` sin escrituras intermedias de AX
- **THEN** la función se anota con `AH=09h` derivada del inmediato de AX, indicada su procedencia

#### Scenario: AH no determinable
- **WHEN** la `INT` no tiene una escritura previa de AH/AX en el mismo bloque
- **THEN** la entrada figura con `determinable:false` y sin significado asignado

### Requirement: Tabla de funciones inicial
La tabla de anotaciones SHALL cubrir como mínimo: `INT 21h` funciones 00h, 01h, 02h, 03h, 09h, 25h, 35h, 3Dh, 3Eh, 3Fh, 40h y 4Ch; `INT 10h` funciones 00h, 01h, 02h, 03h y 0Eh; `INT 16h` funciones 00h, 01h, 02h y 03h; `INT 2Ah` funciones 00h, 01h y 03h; `INT 33h` funciones 00h, 01h y 02h. Las funciones no incluidas en la tabla SHALL anotar el número con «función desconocida». (Requirement modificado — propuesta fix-com-x86-decoder-defects; evidencia: D-09, `INT 10h/0Eh` → «función desconocida» en `MOONBUGS.COM` 2026-11-09.)

#### Scenario: función de la tabla
- **WHEN** se anota `INT 21h` con `AH=3Dh`
- **THEN** el significado indica la apertura de fichero (DOS function 3Dh)

#### Scenario: teletype de vídeo
- **WHEN** se anota `INT 10h` con `AH=0Eh`
- **THEN** el significado indica la escritura de carácter teletype (DL=carácter, BH=página)

#### Scenario: función no incluida en la tabla
- **WHEN** se anota `INT 21h` con `AH=AAh` (no incluida en la tabla)
- **THEN** la entrada figura con el número `AAh` y el texto «función desconocida»

### Requirement: Errores de entrada
Faltar la entrada (`path` o `bytes_b64`), superarse 64 KB o valores de `cpu` no admitidos SHALL producir `isError:true` con el mensaje correspondiente, manteniendo el servidor operativo. (Requirement nuevo — propuesta add-com-analysis-tools; convención: spec protocolo-mcp «Errores a nivel de herramienta».)

#### Scenario: entrada ausente
- **WHEN** no se indica `path` ni `bytes_b64`
- **THEN** el resultado es `isError:true` indicando la entrada que falta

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
