# Herramienta PDF

## Purpose
Define la lectura, búsqueda y comparación de PDFs a través de la herramienta `pdf` (PDFBox): extracción de texto por página o rango, metadatos, listado de páginas, búsqueda con contexto y comparación línea a línea. La línea base de esta capacidad es inferida del código (sin fixture PDF disponible, no observada en vivo — diagnóstico §2.8).

## Requirements

### Requirement: Extracción de texto
La acción `extract_text` SHALL extraer el texto del documento completo o del rango `page_from`–`page_to` (1-based, inclusivo), truncado a `max_chars` (por defecto 100 000) con aviso, y SHALL indicar cuando las páginas carecen de capa de texto.

#### Scenario: rango de páginas
- **WHEN** se pide un rango de páginas de un PDF de N páginas
- **THEN** la respuesta indica las páginas extraídas "x–y de N" y el texto

#### Scenario: PDF sin capa de texto
- **WHEN** el PDF es una imagen escaneada sin texto
- **THEN** la respuesta indica que puede ser un PDF escaneado sin capa de texto

### Requirement: Extracción por página
La acción `extract_page` SHALL extraer una página concreta (1-based); una página fuera de rango SHALL responder error indicando el total de páginas del documento.

#### Scenario: página inexistente
- **WHEN** se pide una página mayor que el total
- **THEN** el resultado es un error "Página N no existe (el PDF tiene M páginas)"

### Requirement: Metadatos
La acción `info` SHALL reportar tamaño, páginas, cifrado, título, autor, asunto, creador, productor y fechas; la extracción de un PDF cifrado sin permiso de extracción SHALL responder error.

#### Scenario: PDF cifrado sin permiso
- **WHEN** el PDF es cifrado y no permite extraer contenido
- **THEN** el resultado es un error indicando la protección por contraseña

### Requirement: Listado de páginas
La acción `list_pages` SHALL enumerar todas las páginas con un preview de hasta 100 caracteres (espacios colapsados) o el marcador de página sin texto.

#### Scenario: preview por página
- **WHEN** el PDF tiene varias páginas con texto
- **THEN** cada línea `p.N` muestra el preview acotado a 100 caracteres

### Requirement: Búsqueda de texto
La acción `search` SHALL buscar el patrón (literal o regex) de forma insensible a mayúsculas, devolviendo coincidencias `p<página>:<línea>` con el texto, limitadas a 200.

#### Scenario: sin coincidencias
- **WHEN** el patrón no aparece en ningún texto del PDF
- **THEN** la respuesta indica que no hay coincidencias para el patrón

### Requirement: Comparación de PDFs
La acción `compare` SHALL comparar el texto de dos PDFs línea a línea (LCS), devolviendo líneas comunes, solo en A y solo en B con contadores, acotada por `max_diff_lines` (por defecto 400) y entradas de 2000 líneas, con `ignore_case` true por defecto.

#### Scenario: documentos idénticos
- **WHEN** ambos PDFs tienen el mismo texto normalizado
- **THEN** el resultado indica "texto IDENTICO" con el número de líneas en común

#### Scenario: documentos diferentes
- **WHEN** los textos difieren
- **THEN** el resultado muestra los contadores de líneas comunes, solo en A y solo en B, y las líneas marcadas `- ` / `+ `

### Requirement: Solo lectura
La herramienta `pdf` SHALL ser de lectura por defecto: sus únicas acciones de escritura son `create` (PDF nativo) y `convert` (Office a PDF), y no existe ninguna acción que modifique o edite un PDF existente; las acciones de los requirements de lectura no se modifican. (Requirement modificado — línea base «Solo lectura» de la spec `pdf`; levantamiento declarado en la propuesta add-pdf-create; DEC-P1.)

#### Scenario: sin acciones de escritura
- **WHEN** se enumera la herramienta en `tools/list`
- **THEN** sus acciones son exclusivamente de lectura, búsqueda y comparación, más `create`, `convert` y `available`

#### Scenario: sin edición de PDF existente
- **WHEN** se invoca cualquiera de las acciones de la herramienta
- **THEN** ninguna modifica el contenido de un PDF existente de entrada

### Requirement: Creación de PDF nativo
La acción `create` SHALL generar un PDF nativo desde texto estructurado: `output_path` (obligatorio), `title` (opcional; se guarda como metadatos del documento) y `sections` (array no vacío; cada sección con `heading` opcional y `lines` obligatorio, no vacío). Página A4, fuentes base 14; el texto se reparte en las páginas necesarias. Entrada total acotada a 200 000 caracteres. (Requirement nuevo — propuesta add-pdf-create; modelo de entrada DEC-P2; PDFBox 3.0.2 ya en `pom.xml`.)

#### Scenario: PDF con título y secciones
- **WHEN** se invoca `create` con `title` y dos secciones (una con `heading`)
- **THEN** se guarda un PDF válido en `output_path` con el título en metadatos y todo el texto extraíble por `extract_text`

#### Scenario: texto que supera una página
- **WHEN** `create` recibe texto que no cabe en una página A4
- **THEN** el PDF resultante tiene tantas páginas como sean necesarias y conserva todo el texto

#### Scenario: entrada vacía
- **WHEN** `create` se invoca con `sections` vacío o una sección sin `lines`
- **THEN** el resultado es `isError:true` indicando el argumento inválido

#### Scenario: entrada demasiado grande
- **WHEN** el texto total de `sections` supera 200 000 caracteres
- **THEN** el resultado es `isError:true` indicando el límite de entrada

### Requirement: Conversión Office a PDF
La acción `convert` SHALL convertir un documento Office (`path` con extensión `.docx`, `.xlsx`, `.doc` o `.xls`) a PDF mediante LibreOffice headless. `output` opcional; defecto: misma carpeta y basename del origen con extensión `.pdf`. `timeout_ms` opcional: defecto 30 000, máximo 120 000; valor por encima del máximo: `isError:true` (DEC-P3). (Requirement nuevo — propuesta add-pdf-create; patrón de motor externo: spec `ocr`, `OcrTool`.)

#### Scenario: conversión de un docx
- **WHEN** se invoca `convert` con `path` de un `.docx` existente
- **THEN** el PDF queda guardado en `output` (o el destino por defecto) y la respuesta incluye la ruta y el tamaño

#### Scenario: destino por defecto
- **WHEN** se invoca `convert` sin `output` sobre `docs/informe.docx`
- **THEN** el PDF se guarda en `docs/informe.pdf`

#### Scenario: extensión no aceptada
- **WHEN** se invoca `convert` con un fichero `.odt`
- **THEN** el resultado es `isError:true` listando las extensiones aceptadas

#### Scenario: timeout excesivo
- **WHEN** se indica `timeout_ms` por encima de 120 000
- **THEN** el resultado es `isError:true` indicando el máximo permitido

#### Scenario: conversión fallida
- **WHEN** el convertidor falla sobre el origen
- **THEN** el resultado es `isError:true` con el mensaje del convertidor acotado a 500 caracteres

#### Scenario: timeout de conversión
- **WHEN** la conversión no termina dentro de `timeout_ms`
- **THEN** el proceso se termina y el resultado es `isError:true` indicando el timeout

### Requirement: Disponibilidad del convertidor
La acción `available` SHALL informar si la generación nativa (`create`, vía PDFBox) y la conversión externa (`convert`, vía LibreOffice) están disponibles, con sondeo acotado del binario (patrón `ocr`). Sin LibreOffice detectado, `available` y `convert` SHALL responder `isError:true` indicando qué instalar (LibreOffice, con `soffice` en el PATH), sin interrumpir el servidor. (Requirement nuevo — propuesta add-pdf-create; patrón: spec `ocr` «Disponibilidad del motor», `OcrTool`.)

#### Scenario: convertidor disponible
- **WHEN** se invoca `available` con LibreOffice instalado
- **THEN** la respuesta indica disponible para `create` y `convert`

#### Scenario: convertidor ausente
- **WHEN** se invoca `available` sin LibreOffice en el sistema
- **THEN** el resultado es `isError:true` indicando que falta el convertidor y qué instalar

#### Scenario: convert sin convertidor
- **WHEN** se invoca `convert` sin LibreOffice detectado
- **THEN** el resultado es `isError:true` indicando que hay que instalar LibreOffice
