# Spec Delta

## ADDED Requirements

### Requirement: Límite de entrada de la herramienta markdown
El servidor SHALL rechazar la entrada de `markdown to_pdf` cuando el documento (por `content` o `path`) supere 200 000 caracteres, respondiendo `isError:true` indicando el máximo permitido y sin generar PDF, sin interrumpir el proceso del servidor. (Requirement nuevo — propuesta add-markdown-to-pdf; convención: límites por herramienta de esta spec; DEC-M4.)

#### Scenario: documento mayor de 200 000 caracteres
- **WHEN** `to_pdf` recibe un documento de más de 200 000 caracteres
- **THEN** el resultado es `isError:true` indicando el máximo de 200 000 caracteres y el servidor sigue sirviendo peticiones

#### Scenario: documento dentro del límite
- **WHEN** `to_pdf` recibe un documento de menos de 200 000 caracteres
- **THEN** la generación se procesa normalmente
