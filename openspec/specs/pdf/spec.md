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
La herramienta SHALL ser de solo lectura: no existe ninguna acción de escritura ni modificación de PDFs.

#### Scenario: sin acciones de escritura
- **WHEN** se enumera la herramienta en `tools/list`
- **THEN** sus acciones son exclusivamente de lectura, búsqueda y comparación
