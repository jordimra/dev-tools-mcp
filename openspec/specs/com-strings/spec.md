# com-strings Specification

## Purpose
Localización de cadenas terminadas en `$` (convención de `INT 21h/09h`) y de corridas ASCII en un `.COM`, con referencia desde el código que las usa cuando el offset es conocido, expuesto como herramienta `string_scan`.

## Requirements

### Requirement: Cadenas terminadas en $
La herramienta `string_scan` SHALL detectar, desde el origen hasta el final del binario, las secuencias de caracteres imprimibles terminadas en `$` (0x24) y reportar su offset, longitud, contenido (UTF-8) y la marca de tipo `$-terminada`. Cada entrada localizada SHALL distinguir `off` (offset en el fichero, 0-based) de `addr` (dirección absoluta = `origin + off`). (Requirement modificado — propuesta fix-com-x86-decoder-defects; evidencia: D-10, `off`/`addr` idénticos en la salida actual.)

#### Scenario: cadena $ de Hello World
- **WHEN** el binario contiene la cadena `Hello, world$`
- **THEN** la respuesta incluye una entrada con el offset de la cadena, su longitud, el texto y el tipo `$-terminada`

#### Scenario: varios bytes no imprimibles antes de la cadena
- **WHEN** la cadena `$` viene precedida de bytes no imprimibles
- **THEN** solo se reporta la secuencia imprimible hasta el `$`, sin incluir los bytes no imprimibles

#### Scenario: semántica de offset y dirección
- **WHEN** se reporta una cadena en el offset 0 del fichero (origen `0100h`)
- **THEN** la entrada figura con `off:0` y `addr:"0100h"`

### Requirement: Corridas ASCII
La herramienta SHALL detectar corridas de caracteres imprimibles ASCII de longitud mínima configurable `min_len` (defecto 4) y reportar offset, longitud y contenido, sin duplicar cadenas ya detectadas como `$-terminadas` cuando solapen. (Requirement nuevo — propuesta add-com-analysis-tools.)

#### Scenario: corrida corta descartada
- **WHEN** una corrida de caracteres imprimibles tiene longitud menor que `min_len`
- **THEN** no se reporta como cadena

#### Scenario: min_len explícito
- **WHEN** se indica `min_len:2`
- **THEN** se reportan corridas de 2 o más caracteres imprimibles

### Requirement: Referencias desde el código
Cuando una instrucción `LEA` o `MOV` con inmediato de 16 bits apunte al offset de una cadena detectada, la herramienta SHALL asociar dicha instrucción (offset y mnemónico) como referencia de la cadena; las cadenas sin referencia conocida SHALL marcarse como sin referencias. (Requirement nuevo — propuesta add-com-analysis-tools; limitación conocida: saltos indirectos y datos mezclados con código, ver proposal «Fuera de alcance».)

#### Scenario: LEA a la cadena
- **WHEN** el binario contiene `LEA DX,012Ch` y la cadena `$` está en `012Ch`
- **THEN** la entrada de la cadena incluye la referencia con el offset y el mnemónico `LEA`

#### Scenario: cadena sin referencia
- **WHEN** ninguna instrucción conocida apunta al offset de una cadena
- **THEN** la cadena figura con la lista de referencias vacía

### Requirement: Límites y errores
El número de cadenas reportadas SHALL acotarse por `max_strings` (según spec seguridad-y-limites) y faltar la entrada (`path` o `bytes_b64`), superarse 64 KB o un `min_len` no positivo SHALL producir `isError:true` o la salida acotada con aviso, manteniendo el servidor operativo. (Requirement nuevo — propuesta add-com-analysis-tools; convención: spec seguridad-y-limites.)

#### Scenario: límite de cadenas
- **WHEN** el binario contiene más de `max_strings` cadenas
- **THEN** la respuesta contiene las primeras `max_strings` y un aviso de truncamiento

#### Scenario: min_len inválido
- **WHEN** `min_len` es 0 o negativo
- **THEN** el resultado es `isError:true` indicando el valor no válido
