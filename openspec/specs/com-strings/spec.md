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
La herramienta SHALL asociar a cada cadena detectada sus referencias: las directas (`LEA` o `MOV` con inmediato de 16 bits o desplazamiento de memoria que apunten al offset de la cadena) y las indirectas (palabras de 16 bits en regiones de data cuyo valor coincida con la dirección absoluta de la cadena, p. ej. tablas de punteros). Cada referencia SHALL informar su offset y, en el caso directa, el mnemónico y los operandos; todas llevan `kind` (`"directa"` o `"indirecta"`). Las cadenas sin ninguna referencia SHALL marcarse con la lista vacía. (Requirement modificado — propuesta fix-com-annotate-strings-defects; evidencia: D-12, MOONBUGS.COM 2026-11-10: 168 strings con `refs` vacíos, referenciados solo por tablas de punteros.)

#### Scenario: LEA a la cadena
- **WHEN** el binario contiene `LEA DX,012Ch` y la cadena `$` está en `012Ch`
- **THEN** la entrada de la cadena incluye la referencia directa con el offset, el mnemónico `LEA`, los operandos y `kind:"directa"`

#### Scenario: referencia indirecta (tabla de punteros)
- **WHEN** el binario contiene una palabra de 16 bits en una región de data cuyo valor es `012Ch` y la cadena `$` está en `012Ch`
- **THEN** la entrada de la cadena incluye la referencia indirecta con el offset de la palabra y `kind:"indirecta"`

#### Scenario: cadena sin referencia
- **WHEN** ninguna instrucción directa ni palabra de puntero en data apunta al offset de la cadena
- **THEN** la cadena figura con la lista de referencias vacía

### Requirement: Referencias indirectas a mitad de corrida (include_mid_run)
La herramienta `string_scan` SHALL aceptar el parámetro booleano `include_mid_run` (defecto `false`). Con `true`, cualquier palabra de 16 bits en data con valor `P` en el span `[start, start+len)` de una corrida se reportará como referencia indirecta de esa corrida (además de las al inicio), con `access_offset = P - start`. Con `false` (o ausente) solo se reportarán punteros al inicio y no se incluirá `access_offset`. (Requirement nuevo — fix-mcp-fijas-11; doc 11 Fija 2 / D-12.)

#### Scenario: puntero a mitad de corrida con include_mid_run
- **WHEN** una corrida máxima empieza en la dirección absoluta `012Ch` y una palabra de 16 bits en data tiene el valor `012Fh`, y se invoca con `include_mid_run:true`
- **THEN** la corrida figura con una referencia indirecta (`kind:"indirecta"`) en el offset de la palabra, con `access_offset:3`

#### Scenario: puntero a mitad de corrida sin include_mid_run
- **WHEN** la misma situación anterior pero el parámetro falta o es `include_mid_run:false`
- **THEN** la corrida figura con la lista de referencias vacía (comportamiento actual, sin campo `access_offset`)

#### Scenario: puntero al inicio con include_mid_run
- **WHEN** una palabra de 16 bits en data tiene el valor igual al inicio absoluto de la corrida y `include_mid_run:true`
- **THEN** la corrida figura con la referencia indirecta y `access_offset:0`

#### Scenario: puntero fuera de cualquier corrida
- **WHEN** una palabra de 16 bits en data tiene un valor que no cae en el span de ninguna corrida detectada
- **THEN** no genera referencia alguna (con cualquiera de los valores de `include_mid_run`)

### Requirement: Límites y errores
El número de cadenas reportadas SHALL acotarse por `max_strings` (según spec seguridad-y-limites) y faltar la entrada (`path` o `bytes_b64`), superarse 64 KB o un `min_len` no positivo SHALL producir `isError:true` o la salida acotada con aviso, manteniendo el servidor operativo. (Requirement nuevo — propuesta add-com-analysis-tools; convención: spec seguridad-y-limites.)

#### Scenario: límite de cadenas
- **WHEN** el binario contiene más de `max_strings` cadenas
- **THEN** la respuesta contiene las primeras `max_strings` y un aviso de truncamiento

#### Scenario: min_len inválido
- **WHEN** `min_len` es 0 o negativo
- **THEN** el resultado es `isError:true` indicando el valor no válido
