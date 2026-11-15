# Spec Delta

## ADDED Requirements

### Requirement: Límite temporal del motor OCR
El servidor SHALL limitar cada ejecución del motor OCR externo (`tesseract`) a 120 segundos: al exceder el límite, el proceso se terminará y la acción `image` o `pdf` responderá `isError:true` indicando el timeout, sin interrumpir el proceso del servidor. (Requirement nuevo — propuesta fix-ocr-spec-alignment; convención: límites por herramienta de esta spec y diagnóstico §4 R-06. La línea base ejecutaba `tesseract` con `waitFor()` sin timeout, `OcrTool.ocrReadImage`.)

#### Scenario: el motor excede el tiempo límite
- **WHEN** `tesseract` no termina en 120 segundos durante `image` o `pdf`
- **THEN** el resultado es `isError:true` indicando el timeout de OCR y el servidor sigue sirviendo peticiones

#### Scenario: limpieza del temporal
- **WHEN** el OCR de una página de PDF completa (con éxito o con timeout)
- **THEN** el PNG temporal de esa página no queda en el sistema de ficheros
