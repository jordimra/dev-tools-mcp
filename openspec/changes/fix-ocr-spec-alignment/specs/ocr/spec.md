# Spec Delta

## MODIFIED Requirements

### Requirement: Disponibilidad del motor
La acción `available` SHALL informar si el motor OCR delegado de Tika Parser OCR está disponible en el sistema y listar los paquetes de idioma instalados consultando al motor externo (`tesseract --list-langs`, con timeout acotado); cuando el motor no pueda cargarse, SHALL responder `isError:true` con un mensaje claro en lugar de lanzar una excepción no controlada. Si el motor está disponible pero no reporta una lista de idiomas, la salida lo indicará explícitamente. (Requirement modificado — propuesta fix-ocr-spec-alignment: la línea base declaraba el listado pero la implementación devolvía siempre el idioma por defecto, `OcrTool.getSupportedLanguages`; se cierra la desviación spec/impl detectada en la revisión 2026-11-15, M03.)

#### Scenario: motor disponible
- **WHEN** el motor OCR nativo está disponible
- **THEN** la respuesta indica la disponibilidad y los idiomas instalados según lo reporta el motor

#### Scenario: motor no disponible
- **WHEN** el motor OCR no puede cargarse
- **THEN** el resultado es `isError:true` con un mensaje indicando que el motor no está disponible

#### Scenario: motor sin lista de idiomas
- **WHEN** el motor está disponible pero `tesseract --list-langs` no devuelve idiomas
- **THEN** la respuesta indica disponibilidad y «(ninguno reportado)»
