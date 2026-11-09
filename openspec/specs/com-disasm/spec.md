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
Cada instrucción del listado SHALL incluir la dirección (hexadecimal de 16 bits), los bytes en hexadecimal, el mnemónico en mayúsculas y los operandos, y la salida SHALL ofrecer un listado de texto legible junto a la representación estructurada, en UTF-8. (Requirement nuevo — propuesta add-com-analysis-tools.)

#### Scenario: instrucción simple
- **WHEN** la entrada contiene `B4 09` en el offset de entrada
- **THEN** el listado muestra la dirección, `B4 09`, `MOV` y el operando `AH,09h`

#### Scenario: instrucción con desplazamiento relativo
- **WHEN** la entrada contiene `E9 xx xx` (JMP corto)
- **THEN** el listado muestra el destino absoluto calculado con el desplazamiento relativo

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
Un opcode no reconocido (o reservado para la CPU objetivo) SHALL producir una línea `DB` con el byte suelto, sin lanzar ninguna excepción ni abortar el resto del recorrido. (Requirement nuevo — propuesta add-com-analysis-tools.)

#### Scenario: byte desconocido
- **WHEN** el recorrido encuentra un byte que no corresponde a ninguna instrucción del ISA activo
- **THEN** el listado muestra una línea `DB` con ese byte y el recorrido continúa con el byte siguiente

#### Scenario: opcode reservado según CPU
- **WHEN** el byte `06` se desensambla con `cpu:8086` (reservado)
- **THEN** se produce una línea `DB`, mientras que con `cpu:80186` se desensambla como `PUSH ES`

### Requirement: CPU objetivo
El parámetro `cpu` SHALL aceptar `8086`, `80186` y `v20` (defecto `8086`) y determinar el conjunto de opcodes reconocidos: las instrucciones de 16 bits del 80186 (p. ej. `PUSH ES`, `POP ES`, `PUSHF`, `POPF`) solo se reconocen con `cpu:80186` o `cpu:v20`; V20 se trata con el ISA de 16 bits del 80186. (Requirement nuevo — propuesta add-com-analysis-tools; fuera de alcance: ISA de 32 bits, ver proposal.)

#### Scenario: PUSH ES según CPU
- **WHEN** el binario contiene `06` (PUSH ES)
- **THEN** con `cpu:8086` se produce `DB` y con `cpu:80186` la instrucción `PUSH ES`

#### Scenario: valor no soportado
- **WHEN** `cpu` tiene un valor fuera de {8086, 80186, v20}
- **THEN** el resultado es `isError:true` listando los valores admitidos

### Requirement: Límites del recorrido
El número de instrucciones desensambladas SHALL acotarse por `max_instructions` (defecto y tope según spec seguridad-y-limites) y la salida de texto por 100 000 caracteres; al alcanzar un límite, la salida SHALL ser el contenido acotado con aviso explícito y una marca de truncamiento. (Requirement nuevo — propuesta add-com-analysis-tools; convención de salidas acotadas: diagnóstico §1 y spec seguridad-y-limites.)

#### Scenario: truncamiento por instrucciones
- **WHEN** el binario contiene más instrucciones que `max_instructions`
- **THEN** la respuesta contiene solo las primeras `max_instructions` y un aviso de truncamiento

#### Scenario: truncamiento de texto
- **WHEN** el listado de texto supera 100 000 caracteres
- **THEN** se devuelve el texto acotado con un aviso explícito del límite alcanzado
