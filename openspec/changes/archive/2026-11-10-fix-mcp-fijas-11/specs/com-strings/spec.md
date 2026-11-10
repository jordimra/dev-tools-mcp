# Spec Delta

## ADDED Requirements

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
