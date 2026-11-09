# com-cfg Specification

## Purpose
Recuperación de bloques básicos y del grafo de control de un ejecutable `.COM` por recursive descent desde el punto de entrada, con predecesores y sucesores por bloque y marcado de destinos no resueltos (saltos y llamadas indirectos), expuesto como herramienta `cfg_com`.

## Requirements

### Requirement: Construcción de bloques básicos
La herramienta `cfg_com` SHALL construir bloques básicos partiendo del punto de entrada (defecto: origen `0x100`), desensamblando cada bloque hasta un terminador (`RET`, `JMP`, `HLT`, `INT`, fin de entrada o destino no resuelto), y cada bloque SHALL reportar su offset de inicio, fin, mnemónico del terminador, número de instrucciones, predecesores y sucesores. (Requirement nuevo — propuesta add-com-analysis-tools; entrada y límites: spec com-disasm y seguridad-y-limites.)

#### Scenario: binario con bucle y llamada
- **WHEN** se analiza un `.COM` sintético con un bucle y una llamada directa (fixture de test)
- **THEN** los bloques, sus predecesores y sucesores coinciden con el grafo esperado escrito a mano en el test

#### Scenario: arista de retroceso del bucle
- **WHEN** un bloque termina en `JMP` a su propio inicio (bucle)
- **THEN** el bloque figura como sucesor de sí mismo y no se desensambla de nuevo (el bloque no se duplica)

#### Scenario: llamada directa
- **WHEN** un bloque contiene `CALL` directa
- **THEN** se genera el bloque del procedimiento llamado y el bloque llamador incluye la arista de retorno

### Requirement: Destinos no resueltos
Los saltos y llamadas indirectos (por registro o por memoria, p. ej. `JMP BX`, `CALL [DI]`) SHALL marcar el terminador del bloque como destino no resuelto, con el offset de la instrucción, el mnemónico y el operando, y el recorrido SHALL continuar con el resto de bloques alcanzables sin abortar. (Requirement nuevo — propuesta add-com-analysis-tools.)

#### Scenario: salto indirecto por registro
- **WHEN** un bloque termina en `JMP BX`
- **THEN** la respuesta incluye una entrada de destinos no resueltos con el offset, `JMP` y `BX`, y el bloque termina ahí

#### Scenario: llamada indirecta por memoria
- **WHEN** un bloque termina en `CALL [DI]`
- **THEN** se marca como no resuelta y el servidor responde con el resto del grafo intacto

### Requirement: Límites del recorrido
El recorrido SHALL acotarse por `max_blocks`, `max_iterations` (instrucciones desensambladas) y `max_call_depth` (profundidad de llamadas), según los valores de spec seguridad-y-limites; al alcanzar cualquiera de ellos la respuesta SHALL ser el grafo parcial con aviso de truncamiento y marca de truncado, sin interrumpir el servidor. (Requirement nuevo — propuesta add-com-analysis-tools; convención: spec seguridad-y-limites «Límites de líneas y entradas de las herramientas de add-tool-suite».)

#### Scenario: límite de bloques
- **WHEN** el grafo supera `max_blocks`
- **THEN** la respuesta contiene los primeros bloques generados, un aviso de truncamiento y la marca de truncado

#### Scenario: límite de profundidad de llamadas
- **WHEN** la profundidad de llamadas supera `max_call_depth`
- **THEN** se deja de descender en las llamadas anidadas y se indica el recorte

### Requirement: Errores de entrada
Faltar la entrada (`path` o `bytes_b64`), superarse 64 KB, un punto de entrada fuera del rango del segmento o valores de `cpu` no admitidos SHALL producir `isError:true` con el mensaje correspondiente, manteniendo el servidor operativo. (Requirement nuevo — propuesta add-com-analysis-tools; convención de errores: spec protocolo-mcp «Errores a nivel de herramienta».)

#### Scenario: entrada fuera de rango
- **WHEN** `entry` apunta fuera del segmento de 64 KB
- **THEN** el resultado es `isError:true` indicando el rango válido

#### Scenario: cpu no admitida
- **WHEN** `cpu` no está en {8086, 80186, v20}
- **THEN** el resultado es `isError:true` listando los valores admitidos
