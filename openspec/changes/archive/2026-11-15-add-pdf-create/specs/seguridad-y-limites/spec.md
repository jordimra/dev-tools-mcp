# Spec Delta

## ADDED Requirements

### Requirement: Límite temporal de la conversión PDF
El servidor SHALL limitar cada ejecución del convertidor externo LibreOffice (acción `convert` de la herramienta `pdf`) a 120 segundos: al exceder el límite (o el `timeout_ms` indicado, máximo 120 000 ms), el proceso se termina y `convert` responde `isError:true` indicando el timeout, sin interrumpir el proceso del servidor. (Requirement nuevo — propuesta add-pdf-create; convención: requirement «Límite temporal del motor OCR» de esta spec; DEC-P3.)

#### Scenario: el convertidor excede el tiempo límite
- **WHEN** la conversión no termina en 120 segundos
- **THEN** el resultado es `isError:true` indicando el timeout de conversión y el servidor sigue sirviendo peticiones

#### Scenario: timeout_ms por encima del máximo
- **WHEN** se indica `timeout_ms` mayor que 120 000
- **THEN** el resultado es `isError:true` indicando el máximo permitido y no se inicia el proceso