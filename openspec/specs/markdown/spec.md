# Herramienta Markdown

## Purpose
Define el procesamiento de Markdown a través de la herramienta `markdown` (conversión a HTML y texto plano, extracción de tabla de contenidos y enlaces, y resumen), implementada sin dependencias externas como subconjunto de CommonMark, incluyendo los comportamientos congelados de la línea base.

## Requirements

### Requirement: Conversión a HTML
La acción `to_html` SHALL producir un documento HTML completo (DOCTYPE, metadatos y estilos) con los bloques y elementos inline de la gramática admitida, y los headings SHALL incluir un id generado a partir del texto.

#### Scenario: documento básico
- **WHEN** se convierte un Markdown con heading, párrafo con negrita y lista
- **THEN** el HTML contiene `<h1 id=...>`, `<strong>` y `<ul><li>` dentro del documento completo

### Requirement: Conversión a texto plano
La acción `to_text` SHALL eliminar la sintaxis de negrita, cursiva, código, enlaces, citas y marcadores de lista; los bloques de código SHALL sustituirse por el marcador `[código]` y las tablas SHALL mantenerse como sintaxis literal (comportamiento congelado, Q-02).

#### Scenario: tablas literales
- **WHEN** el documento contiene una tabla
- **THEN** el texto plano conserva la sintaxis `| ... |` de la tabla

### Requirement: Extracción de tabla de contenidos
La acción `extract_toc` SHALL listar los headings con sangría por nivel y anclas generadas en minúsculas; las anclas SHALL omitir los caracteres no alfanuméricos, incluidos los acentos (comportamiento congelado, Q-03).

#### Scenario: ancla con acentos
- **WHEN** el heading es "Raíz"
- **THEN** la ancla generada es `#ra-z`

### Requirement: Extracción de enlaces
La acción `extract_links` SHALL distinguir enlaces `[texto](url)`, imágenes `![alt](url)` y URLs autoenlazadas `<https://...>`, devolviéndolos clasificados como LINK, IMG y URL.

#### Scenario: tres tipos de enlace
- **WHEN** el documento contiene un enlace, una imagen y una URL autoenlazada
- **THEN** la tabla de resultados clasifica cada uno como LINK, IMG y URL

### Requirement: Resumen
La acción `summary` SHALL reportar palabras, líneas, headings, bloques de código y enlaces, más el primer párrafo de texto real del documento.

#### Scenario: resumen de documento
- **WHEN** se resume un documento con headings y párrafos
- **THEN** la respuesta contiene los contadores y el texto del primer párrafo

### Requirement: Origen del contenido
La herramienta SHALL aceptar el contenido por el parámetro `content` o leerlo del fichero indicado por `path`; si no se proporciona ninguno SHALL responder error.

#### Scenario: sin contenido
- **WHEN** la invocación no incluye `content` ni `path`
- **THEN** el resultado es un error indicando los parámetros necesarios

### Requirement: Conversión a PDF (to_pdf)
La acción `to_pdf` SHALL generar un PDF nativo con el contenido formateado del Markdown: headings en negrita con tamaño por nivel (h1 18 pt a h6 12 pt), negrita, cursiva y código inline con sus fuentes, bloques de código monoespaciados sobre fondo gris claro, listas indentadas (viñetas y numeradas), citas indentadas en cursiva, tablas como líneas de texto (cabecera en negrita) y reglas horizontales dibujadas. (Requirement nuevo — propuesta add-markdown-to-pdf; motor DEC-M1; subconjunto DEC-M6.)

#### Scenario: documento formateado
- **WHEN** se invoca `to_pdf` con un Markdown que contiene heading, párrafo con negrita/cursiva/código inline, lista y bloque de código
- **THEN** se guarda un PDF válido cuyo texto completo es extraíble por `pdf extract_text`, con el heading y la negrita en fuente bold y el bloque de código en fuente monoespaciada

#### Scenario: título en metadatos
- **WHEN** se invoca `to_pdf` con `title`
- **THEN** la metadatos del PDF (visibles con `pdf info`) incluyen ese título

#### Scenario: imágenes no dibujadas
- **WHEN** el documento contiene una imagen `![alt](url)`
- **THEN** el PDF no incrusta ninguna imagen y el texto `alt` se emite en el flujo de texto

#### Scenario: documento de varias páginas
- **WHEN** el documento no cabe en una página A4
- **THEN** el PDF resultante tiene las páginas necesarias y conserva todo el texto

#### Scenario: entrada vacía
- **WHEN** el documento está vacío o sin bloques reconocibles
- **THEN** se genera un PDF (con al menos la página inicial) sin error

#### Scenario: entrada demasiado grande
- **WHEN** el documento supera 200 000 caracteres
- **THEN** el resultado es `isError:true` indicando el límite de 200 000 caracteres y no se genera PDF

### Requirement: Destino de salida de to_pdf
La acción `to_pdf` SHALL escribir el PDF en `output_path` cuando se indique; sin `output_path` y con entrada por `path`, en la carpeta del origen con el mismo basename y extensión `.pdf`. Con entrada solo por `content` y sin `output_path` SHALL responder `isError:true` indicando el parámetro faltante. El destino existente se sobrescribe y el guardado es atómico: ante fallo no queda temporal y el destino previo no se altera. (Requirement nuevo — propuesta add-markdown-to-pdf; DEC-M3/DEC-M5.)

#### Scenario: destino por defecto
- **WHEN** se invoca `to_pdf` con `path` de `docs/guia.md` y sin `output_path`
- **THEN** el PDF se guarda en `docs/guia.pdf`

#### Scenario: content sin output_path
- **WHEN** se invoca `to_pdf` con solo `content` y sin `output_path`
- **THEN** el resultado es `isError:true` indicando que se requiere `output_path`

#### Scenario: sobrescritura atómica
- **WHEN** `to_pdf` apunta a un PDF ya existente y la generación termina
- **THEN** el destino queda reemplazado por el PDF nuevo y no queda residuo `.mcp_tmp`

#### Scenario: fallo de guardado
- **WHEN** el destino es un fichero en estado de solo lectura
- **THEN** el resultado es un error, sin residuo `.mcp_tmp` y con el fichero original intacto
