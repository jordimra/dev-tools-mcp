# com-annotate Specification

## Purpose
Detección de interrupciones DOS/BIOS (`INT`) en un `.COM` y anotación de su función cuando el número de función (AH o AX) es determinable por análisis local del mismo bloque, expuesto como herramienta `annotate_dos_calls`.

## Requirements

### Requirement: Detección de interrupciones
La herramienta `annotate_dos_calls` SHALL localizar todas las instrucciones `INT` del binario (desde el origen, recorrido completo) y, para cada una, SHALL informar el offset, el vector de interrupción y, cuando el número de función sea determinable, el número y su significado según la tabla de funciones soportada. (Requirement nuevo — propuesta add-com-analysis-tools.)

#### Scenario: INT 21h detectada
- **WHEN** el binario contiene `CD 21`
- **THEN** la respuesta incluye una entrada con el offset de la instrucción y el vector `21h`

#### Scenario: varios vectores
- **WHEN** el binario contiene `INT 21h`, `INT 10h` y `INT 16h`
- **THEN** cada interrupción figura como una entrada independiente con su vector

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
La tabla de anotaciones SHALL cubrir como mínimo: `INT 21h` funciones 00h, 01h, 02h, 09h, 25h, 35h, 3Dh, 3Eh, 3Fh, 40h y 4Ch; `INT 10h` funciones 00h, 01h, 02h y 03h; `INT 16h` funciones 00h, 01h, 02h y 03h; `INT 2Ah` funciones 00h, 01h y 03h; `INT 33h` funciones 00h, 01h y 02h. Las funciones no incluidas en la tabla SHALL anotar el número con «función desconocida». (Requirement nuevo — propuesta add-com-analysis-tools.)

#### Scenario: función de la tabla
- **WHEN** se anota `INT 21h` con `AH=3Dh`
- **THEN** el significado indica la apertura de fichero (DOS function 3Dh)

#### Scenario: función no incluida en la tabla
- **WHEN** se anota `INT 21h` con `AH=AAh` (no incluida en la tabla)
- **THEN** la entrada figura con el número `AAh` y el texto «función desconocida»

### Requirement: Errores de entrada
Faltar la entrada (`path` o `bytes_b64`), superarse 64 KB o valores de `cpu` no admitidos SHALL producir `isError:true` con el mensaje correspondiente, manteniendo el servidor operativo. (Requirement nuevo — propuesta add-com-analysis-tools; convención: spec protocolo-mcp «Errores a nivel de herramienta».)

#### Scenario: entrada ausente
- **WHEN** no se indica `path` ni `bytes_b64`
- **THEN** el resultado es `isError:true` indicando la entrada que falta
