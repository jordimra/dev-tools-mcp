# Spec Delta

## ADDED Requirements

### Requirement: Límite de salida de la herramienta ocr
El servidor SHALL acotar la salida de la herramienta `ocr` (acciones `image` y `pdf`) a 100 000 caracteres, devolviendo el contenido acotado con un aviso explícito del límite alcanzado. (Requirement nuevo — propuesta add-ocr-tool; convención de salidas acotadas: diagnóstico §1 y spec seguridad-y-limites «Límites de salida por herramienta».)

#### Scenario: truncado con aviso
- **WHEN** el texto reconocido de `image` o `pdf` supera los 100 000 caracteres
- **THEN** se devuelve el contenido acotado con un aviso explícito del límite alcanzado
