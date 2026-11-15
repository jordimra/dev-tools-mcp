# ocr Specification

## Purpose
Reconocimiento óptico de caracteres (OCR) sobre imágenes y PDFs, expuesto como herramienta `ocr`, para extraer texto de documentos sin capa de texto; motor delegado Apache Tika Parser OCR 3.3.0 y errores claros cuando el motor, el SO o el idioma no están disponibles.

## Requirements

### Requirement: Reconocimiento de imagen
La acción `image` SHALL devolver el texto reconocido de un fichero de imagen mediante Apache Tika Parser OCR 3.3.0 (motor OCR delegado, ej. Tesseract), acotado a `max_chars` (por defecto 100 000) con aviso de truncamiento, y SHALL responder `isError:true` cuando el fichero no existe, no es legible o no es una imagen. (Requisito modificado — propuesta cambio-implementacion-ocr-tika-parser; motor Tika Parser OCR 3.3.0, design D1/D2; fuente: spec ocr «Reconocimiento de imagen» y cambio-implementacion-ocr-tika-parser.)

#### Scenario: imagen con texto
- **WHEN** se invoca `image` sobre una imagen que contiene texto legible
- **THEN** la respuesta contiene el texto reconocido

#### Scenario: límite de caracteres
- **WHEN** el texto reconocido supera `max_chars` y no se indica otro valor
- **THEN** se devuelve el texto truncado a 100 000 caracteres con un aviso explícito del límite

#### Scenario: fichero inexistente
- **WHEN** `image` indica una ruta que no existe
- **THEN** el resultado es `isError:true` indicando la ruta consultada

#### Scenario: entrada no imagen
- **WHEN** `image` indica un fichero que no es una imagen
- **THEN** el resultado es `isError:true` indicando que la entrada no es una imagen válida

### Requirement: Reconocimiento de PDF
La acción `pdf` SHALL devolver el texto reconocido de las páginas del PDF (todas por defecto, o el rango `page_from`–`page_to`, 1-based e inclusivo), acotado a `max_chars` con aviso, y SHALL responder `isError:true` cuando una página solicitada no existe o el PDF es ilegible/cifrado sin permiso de extracción. (Requisito modificado — propuesta cambio-implementacion-ocr-tika-parser; motor Tika Parser OCR 3.3.0, design D2; fuente: spec ocr «Reconocimiento de PDF» y cambio-implementacion-ocr-tika-parser.)

#### Scenario: PDF de varias páginas
- **WHEN** se invoca `pdf` sobre un PDF de N páginas sin rango
- **THEN** la respuesta incluye el texto de cada página, indicado el número de página

#### Scenario: rango de páginas
- **WHEN** se indica `page_from` y `page_to` dentro del rango válido
- **THEN** solo se procesan y devuelven esas páginas

#### Scenario: página inexistente
- **WHEN** `page_from` o `page_to` supera el total de páginas
- **THEN** el resultado es `isError:true` indicando el total de páginas del documento

#### Scenario: PDF cifrado sin permiso
- **WHEN** el PDF está protegido y no permite extraer contenido
- **THEN** el resultado es `isError:true` indicando la protección por contraseña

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

### Requirement: Portabilidad
En sistemas operativos sin soporte del motor OCR delegado (ej. sin Tesseract instalado), las acciones `image`, `pdf` y `available` SHALL responder `isError:true` indicando que el motor OCR no está disponible, sin interrumpir el proceso del servidor. (Requisito modificado — propuesta cambio-implementacion-ocr-tika-parser; Tika Parser OCR delega en motor externo, fuente: spec ocr «Portabilidad» y cambio-implementacion-ocr-tika-parser.)

#### Scenario: SO no soportado
- **WHEN** se invoca `image` o `pdf` en un sistema sin el motor OCR
- **THEN** el resultado es `isError:true` indicando que el SO no está soportado

### Requirement: Solo lectura
La herramienta `ocr` SHALL ser de solo lectura: no existe ninguna acción de escritura ni de modificación de ficheros. (Requirement nuevo — propuesta add-ocr-tool; convención: spec pdf «Solo lectura».)

#### Scenario: sin acciones de escritura
- **WHEN** se consulta `tools/list`
- **THEN** el `inputSchema` de `ocr` solo expone las acciones de lectura `image`, `pdf` y `available`
