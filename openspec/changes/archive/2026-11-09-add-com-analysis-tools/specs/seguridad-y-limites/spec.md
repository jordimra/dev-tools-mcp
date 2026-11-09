# Spec Delta

## ADDED Requirements

### Requirement: Límite de tamaño de entrada de las herramientas .COM
El servidor SHALL rechazar la entrada de `disasm_com`, `cfg_com`, `annotate_dos_calls` y `string_scan` cuando el binario (por `path` o `bytes_b64`) supere 64 KB (65 536 bytes), respondiendo `isError:true` indicando el tamaño máximo. (Requirement nuevo — propuesta add-com-analysis-tools; convención de límites por herramienta: diagnóstico §1 y spec seguridad-y-limites «Límites de salida por herramienta».)

#### Scenario: binario mayor de 64 KB
- **WHEN** la entrada por `path` o `bytes_b64` supera 65 536 bytes
- **THEN** el resultado es `isError:true` indicando el tamaño máximo de 64 KB

### Requirement: Límites de recorrido de disasm_com y cfg_com
El servidor SHALL acotar `disasm_com` a 2 000 instrucciones por defecto (tope 10 000) y `cfg_com` a 256 bloques por defecto (tope 1 024), 20 000 instrucciones desensambladas y profundidad de llamada 8 (tope 32). El excedente SHALL producir la salida acotada con aviso explícito de truncamiento. (Requirement nuevo — propuesta add-com-analysis-tools; convención: spec seguridad-y-limites «Límites de líneas y entradas de las herramientas de add-tool-suite».)

#### Scenario: más bloques que el máximo
- **WHEN** el grafo de `cfg_com` supera `max_blocks`
- **THEN** la respuesta contiene el grafo parcial con un aviso explícito de truncamiento

### Requirement: Límite de recorrido de string_scan
El servidor SHALL acotar `string_scan` a 500 cadenas por defecto (tope 5 000), produciendo la salida acotada con aviso explícito de truncamiento al excederlo. (Requirement nuevo — propuesta add-com-analysis-tools; convención: spec seguridad-y-limites «Límites de líneas y entradas de las herramientas de add-tool-suite».)

#### Scenario: más cadenas que el máximo
- **WHEN** `string_scan` detecta más de `max_strings` cadenas
- **THEN** la respuesta contiene las primeras `max_strings` con aviso de truncamiento

### Requirement: Límite de salida de las herramientas .COM
El servidor SHALL acotar la salida de texto de `disasm_com` (listado desensamblado) a 100 000 caracteres, devolviendo el contenido acotado con un aviso explícito del límite alcanzado. (Requirement nuevo — propuesta add-com-analysis-tools; convención: spec seguridad-y-limites «Límite de salida de la herramienta ocr».)

#### Scenario: truncado con aviso
- **WHEN** el listado de `disasm_com` supera 100 000 caracteres
- **THEN** se devuelve el contenido acotado con un aviso explícito del límite alcanzado
