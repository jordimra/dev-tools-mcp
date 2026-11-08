# ocr Specification

## Purpose
Reconocimiento óptico de caracteres (OCR) sobre imágenes y PDFs, expuesto como herramienta `ocr`, para extraer texto de documentos sin capa de texto; motor nativo Java/JVM (FastOCR), Windows-first y con errores claros cuando el motor, el SO o el idioma no están disponibles.

## Requirements

### Requirement: Reconocimiento de imagen
La acción `image` SHALL devolver el texto reconocido de un fichero de imagen, acotado a `max_chars` (por defecto 100 000) con aviso de truncamiento, y SHALL responder `isError:true` cuando el fichero no existe, no es legible o no es una imagen. (Requirement nuevo — propuesta add-ocr-tool; motor FastOCR, design D1; convención de salidas acotadas: diagnóstico §1.)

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
La acción `pdf` SHALL devolver el texto reconocido de las páginas del PDF (todas por defecto, o el rango `page_from`–`page_to`, 1-based e inclusivo), acotado a `max_chars` con aviso, y SHALL responder `isError:true` cuando una página solicitada no existe o el PDF es ilegible/cifrado sin permiso de extracción. (Requirement nuevo — propuesta add-ocr-tool; PDFBox ya presente para renderizar páginas, design D2; convención: spec pdf «Extracción de texto» y diagnóstico §2.8.)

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
La acción `available` SHALL informar si el motor OCR es disponible en el sistema y listar los paquetes de idioma instalados; cuando el motor no pueda cargarse, SHALL responder `isError:true` con un mensaje claro en lugar de lanzar una excepción no controlada. (Requirement nuevo — propuesta add-ocr-tool; FastOCR depende del motor nativo del SO, design D1/D4.)

#### Scenario: motor disponible
- **WHEN** el motor OCR nativo está disponible
- **THEN** la respuesta indica la disponibilidad y los idiomas instalados

#### Scenario: motor no disponible
- **WHEN** el motor OCR no puede cargarse en el sistema
- **THEN** el resultado es `isError:true` con un mensaje indicando que el motor no está disponible

### Requirement: Portabilidad
En sistemas operativos sin soporte del motor (distintos de Windows 10/11 x86_64), las acciones `image`, `pdf` y `available` SHALL responder `isError:true` indicando que el SO no está soportado, sin interrumpir el proceso del servidor. (Requirement nuevo — propuesta add-ocr-tool; FastOCR 0.1.x es Windows-only; convención: spec registry «Portabilidad».)

#### Scenario: SO no soportado
- **WHEN** se invoca `image` o `pdf` en un sistema sin el motor OCR
- **THEN** el resultado es `isError:true` indicando que el SO no está soportado

### Requirement: Solo lectura
La herramienta `ocr` SHALL ser de solo lectura: no existe ninguna acción de escritura ni de modificación de ficheros. (Requirement nuevo — propuesta add-ocr-tool; convención: spec pdf «Solo lectura».)

#### Scenario: sin acciones de escritura
- **WHEN** se consulta `tools/list`
- **THEN** el `inputSchema` de `ocr` solo expone las acciones de lectura `image`, `pdf` y `available`
