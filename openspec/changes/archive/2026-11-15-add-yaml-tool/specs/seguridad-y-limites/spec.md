# Spec Delta

## ADDED Requirements

### Requirement: Límites de la herramienta yaml
El servidor SHALL rechazar la entrada de `yaml` si el documento (por `yaml`
o `file`) supera 512 KB (524 288 caracteres), respondiendo `isError:true`
indicando el máximo; las salidas de `parse`, `format` y `query` SHALL
acotarse a 100 000 caracteres y `query` a 200 resultados, con aviso
explícito de truncamiento. (Requirement nuevo — propuesta add-yaml-tool;
convención: límites por herramienta de esta spec; cifras en design D3.)

#### Scenario: documento mayor de 512 KB
- **WHEN** la entrada por `yaml` o `file` supera 524 288 caracteres
- **THEN** el resultado es `isError:true` indicando el tamaño máximo de 512 KB

#### Scenario: salida truncada
- **WHEN** la salida de `parse` o `format` supera los 100 000 caracteres
- **THEN** se devuelve el contenido acotado con un aviso explícito del límite alcanzado

#### Scenario: query acotado
- **WHEN** `query` resuelve más de 200 resultados
- **THEN** la respuesta contiene los 200 primeros con un aviso de truncamiento