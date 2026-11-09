# Spec Delta

## Purpose

Localización de cadenas terminadas en `$` (convención de `INT 21h/09h`) y de corridas ASCII en un `.COM`, con referencia desde el código que las usa cuando el offset es conocido, expuesto como herramienta `string_scan`.

## MODIFIED Requirements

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
