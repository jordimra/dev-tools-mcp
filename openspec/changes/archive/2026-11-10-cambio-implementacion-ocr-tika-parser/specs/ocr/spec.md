# Spec Delta

## MODIFIED Requirements

### Requirement: Reconocimiento de imagen (modificado)

La acción `image` SHALL devolver el texto reconocido de un fichero de imagen mediante Apache Tika Parser OCR 3.3.0 (motor OCR delegado, ej. Tesseract), acotado a `max_chars` (por defecto 100 000) con aviso de truncamiento, y SHALL responder `isError:true` cuando el fichero no existe, no es legible o no es una imagen. (Requisito modificado — propuesta cambio-implementacion-ocr-tika-parser; motor Tika Parser OCR 3.3.0, design D1/D2; fuente: propuesta add-ocr-tool original y spec ocr «Reconocimiento de imagen».)

#### Scenario: imagen con texto
- **WHEN** se invoca `image` sobre una imagen que contiene texto legible y Tika Parser OCR tiene un motor OCR disponible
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

### Requirement: Reconocimiento de PDF (modificado)

La acción `pdf` SHALL devolver el texto reconocido de las páginas del PDF (todas por defecto, o el rango `page_from`–`page_to`, 1-based e inclusivo), acotado a `max_chars` con aviso, y SHALL responder `isError:true` cuando una página solicitada no existe o el PDF es ilegible/cifrado sin permiso de extracción. (Requisito modificado — propuesta cambio-implementacion-ocr-tika-parser; motor Tika Parser OCR 3.3.0, design D2; fuente: propuesta add-ocr-tool original y spec ocr «Reconocimiento de PDF».)

#### Scenario: PDF de varias páginas
- **WHEN** se invoca `pdf` sobre un PDF de N páginas sin rango y Tika Parser OCR tiene un motor OCR disponible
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

### Requirement: Disponibilidad del motor (modificado)

La acción `available` SHALL informar si el motor OCR delegado de Tika Parser OCR está disponible en el sistema y listar los paquetes de idioma instalados; cuando el motor no pueda cargarse, SHALL responder `isError:true` con un mensaje claro en lugar de lanzar una excepción no controlada. (Requisito modificado — propuesta cambio-implementacion-ocr-tika-parser; Tika Parser OCR delega en motores externos, design D1/D4; fuente: propuesta add-ocr-tool original y spec ocr «Disponibilidad del motor».)

#### Scenario: motor disponible
- **WHEN** el motor OCR delegado de Tika Parser OCR está disponible
- **THEN** la respuesta indica la disponibilidad y los idiomas instalados

#### Scenario: motor no disponible
- **WHEN** el motor OCR delegado no puede cargarse en el sistema
- **THEN** el resultado es `isError:true` con un mensaje indicando que el motor no está disponible

### Requirement: Portabilidad (modificado)

En sistemas operativos sin soporte del motor OCR delegado (ej. sin Tesseract instalado o en SO distinto de Windows 10/11 x86_64 si Tika no provee motor nativo), las acciones `image`, `pdf` y `available` SHALL responder `isError:true` indicando que el motor OCR no está disponible, sin interrumpir el proceso del servidor. (Requisito modificado — propuesta cambio-implementacion-ocr-tika-parser; Tika Parser OCR delega en motor externo y puede no estar presente en todos los SO; fuente: spec ocr «Portabilidad».)

#### Scenario: motor OCR no disponible
- **WHEN** se invoca `image` o `pdf` en un sistema sin el motor OCR delegado de Tika Parser OCR
- **THEN** el resultado es `isError:true` indicando que el motor OCR no está disponible

### Requirement: Solo lectura (sin cambios)

La herramienta `ocr` SHALL ser de solo lectura: no existe ninguna acción de escritura ni de modificación de ficheros. (Requisito sin cambios — proposal add-ocr-tool; convención: spec pdf «Solo lectura».)

#### Scenario: sin acciones de escritura
- **WHEN** se consulta `tools/list`
- **THEN** el `inputSchema` de `ocr` solo expone las acciones de lectura `image`, `pdf` y `available`
