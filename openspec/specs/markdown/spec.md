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
