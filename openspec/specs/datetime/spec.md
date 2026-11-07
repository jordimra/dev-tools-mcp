# Herramienta Fecha y Hora (datetime)

## Purpose
Operaciones de fecha y hora (fecha actual, conversiones entre zonas horarias, formateo y cálculo de diferencias) expuestas como herramienta `datetime`.

## Requirements

### Requirement: Fecha y hora actuales
La acción `now` SHALL devolver la fecha y hora actuales en la zona indicada por `zone` (por defecto, la zona del sistema) en formato ISO-8601 o con un `pattern` personalizado. (Requirement nuevo — propuesta add-tool-suite.)

#### Scenario: now en zona concreta
- **WHEN** se invoca `now` con `zone:Europe/Madrid`
- **THEN** la respuesta es la hora actual en esa zona en formato ISO-8601

#### Scenario: zona inválida
- **WHEN** `zone` no es una zona IANA válida
- **THEN** el resultado es `isError:true` indicando la zona inválida

### Requirement: Conversión entre zonas
La acción `convert` SHALL convertir un instante expresado en `from_zone` a `to_zone`, aceptando fechas y horas ISO-8601 y los formatos habituales (yyyy-MM-dd, yyyy-MM-dd HH:mm[:ss]), y SHALL reportar los formatos aceptados cuando la entrada no se pueda parsear. (Requirement nuevo — propuesta add-tool-suite.)

#### Scenario: conversión válida
- **WHEN** se invoca `convert` con `input:2026-11-05T10:00, from_zone:Europe/Madrid, to_zone:America/Mexico_City`
- **THEN** la respuesta es el instante equivalente en la zona de destino

#### Scenario: entrada no parseable
- **WHEN** `input` no coincide con ninguno de los formatos aceptados
- **THEN** el resultado es `isError:true` listando los formatos aceptados

### Requirement: Formateo y diferencias
La acción `format` SHALL aplicar un `pattern` (sintaxis java.time) a una fecha y hora dada, y la acción `diff` SHALL devolver la diferencia entre dos fechas y horas en la unidad solicitada (por defecto, desglose en días, horas y minutos). (Requirement nuevo — propuesta add-tool-suite.)

#### Scenario: formato personalizado
- **WHEN** se invoca `format` con `pattern:dd/MM/yyyy`
- **THEN** la respuesta es la fecha en el formato solicitado

#### Scenario: diferencia
- **WHEN** se invoca `diff` entre `2026-11-05T00:00` y `2026-11-08T06:30`
- **THEN** la respuesta es 3 días, 6 horas y 30 minutos
