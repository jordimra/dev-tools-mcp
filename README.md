# dev-tools-mcp

Servidor **MCP (Model Context Protocol) tools-only** sobre **stdio** escrito en
**Java 21**. Expone 33 herramientas al cliente MCP (un LLM) mediante JSON-RPC
2.0 línea a línea. Artefacto: fat JAR `target/dev-tools-mcp.jar` (Maven, build
offline contra repositorio local).

## Requisitos

- JDK 21
- Maven (build offline: `mvn -o`; todas las dependencias están en el
  repositorio Maven local)
- Windows-first (el código mantiene portabilidad Java)
- Para la herramienta `browser`: navegadores Chrome/Edge/Firefox instalados
  y sus drivers WebDriver (sección siguiente)

## Drivers WebDriver (`browser`)

El directorio `driver/` **no está versionado en git** (`.gitignore`); en un
clone limpio no hay drivers y `browser` responde `isError:true` hasta
instalarlos. Ejecutables necesarios (`.exe` en Windows), en el directorio
`driver/` junto al workDir del servidor o en `PATH`:

| Navegador | Driver | Origen |
|-----------|--------|--------|
| Chrome | `chromedriver` | [Chrome for Testing](https://googlechromelabs.github.io/chrome-for-testing/) — debe coincidir con la versión mayor del Chrome instalado |
| Edge | `msedgedriver` | [Microsoft Edge WebDriver](https://developer.microsoft.com/en-us/microsoft-edge/tools/edgedriver/) — debe coincidir con la versión mayor de Edge instalado |
| Firefox | `geckodriver` | [Releases de geckodriver (Mozilla)](https://github.com/mozilla/geckodriver/releases) |

Orden de resolución (spec `openspec/specs/browser`): `driver_path` explícito
en `start` → `driver/` junto al directorio de trabajo del servidor → `PATH`.
Si no se resuelve, `start` responde `isError:true` listando las ubicaciones
probadas.

## Construcción y pruebas

```powershell
mvn -o package     # genera target/dev-tools-mcp.jar
mvn -o test        # suite JUnit 5 (tests de caracterización de la línea base)
```

Smoke:

```powershell
powershell -NoProfile -File scripts/smoke.ps1
# o manualmente:
Get-Content req.jsonl -Encoding UTF8 | java -jar target\dev-tools-mcp.jar
```

## Registro en un cliente MCP

```json
{
  "mcpServers": {
    "dev-tools-mcp": {
      "command": "java",
      "args": ["-jar", "B:\\ruta\\dev-tools-mcp\\target\\dev-tools-mcp.jar"]
    }
  }
}
```

## Herramientas (33)

| Herramienta | Acciones |
|-------------|----------|
| `echo` | `echo` (verificación de canal) |
| `system_info` | información del sistema |
| `datetime` | `now`, `convert`, `format`, `diff` |
| `encoding` | `base64`, `url`, `hex`, `charset` |
| `hash` | hash MD5/SHA-1/SHA-256, `hmac` |
| `csv` | `read`, `filter`, `write` |
| `json` | `parse`, `format`, `jsonpath`, `validate` |
| `xml` | `parse`, `format`, `xpath`, `validate` (XSD) |
| `yaml` | `parse` (JSON canónico), `format`, `query` (ruta `a.b.0.c`), `validate` (snakeyaml 2.3) |
| `properties` | `.properties`/`.ini`/`.env`: `read`, `set`, `delete` |
| `diff` | `compare`, `patch`, `apply` (LCS) |
| `template` | `render` (Mustache, subconjunto) |
| `zip` | `create`, `list`, `extract` (zip-slip safe) |
| `git` | `log`, `blame`, `diff`, `status`, `branch`, `stash`, `add` (staging: `paths` o `all`), `commit` (`message` de una línea; `paths` opcional: commit parcial del contenido del working tree de esas rutas) |
| `maven` | `run`, `pom`, `deps` |
| `clipboard` | `get`, `set` |
| `process` | `list`, `kill`, `ports` |
| `registry` | `list`, `get` (solo lectura) |
| `service` | `list`, `start`, `stop` |
| `file` | `read`, `write`, `append`, `delete`, `move`, `copy`, `list_dir`, `tree`, `file_info`, `create_dir`, `search_content`, `find_files`, `replace_in_file` |
| `shell` | `cmd`, `powershell`, `run` (con timeout y captura de stderr) |
| `browser` | Chrome/Edge/Firefox vía WebDriver W3C: `start`, `close`, `status`, `open`, `back`, `forward`, `refresh`, `url`, `title`, `source`, `find`, `click`, `fill`, `text`, `attribute`, `screenshot`, `script`, `wait_for` |
| `http` | `request`, `download` (HTTP no interactivo; JDK `java.net.http`) |
| `markdown` | `to_html`, `to_text`, `to_pdf` (MD a PDF nativo formateado vía PDFBox; `content`/`path`, `output_path` opcional — defecto: carpeta y basename del origen con `.pdf` — y `title` opcional), `extract_toc`, `extract_links`, `summary` |
| `sqlite` | `query`, `execute`, `list_tables`, `describe_table`, `list_databases` |
| `pdf` | `extract_text`, `extract_page`, `info`, `list_pages`, `search`, `compare`, `create` (PDF nativo, `output_path`/`title`/`sections`), `convert` (Office a PDF, LibreOffice headless; `path`/`output`/`timeout_ms`), `available` |
| `excel` | `list_sheets`, `read_sheet`, `read_range`, `cell_info`, `write_cell`, `write_range`, `create`, `info`, `find` |
| `word` | `extract_text`, `info`, `list_sections`, `read_tables`, `search`, `replace_text`, `append_text`, `create` |
| `ocr` | `image`, `pdf`, `available` (Tika Parser OCR delega en Tesseract; solo lectura) |
| `disasm_com` | desensamblado de `.COM` DOS (8086/80186/V20) |
| `cfg_com` | bloques básicos y grafo de control de `.COM` |
| `annotate_dos_calls` | anotación de interrupciones INT DOS/BIOS |
| `string_scan` | escaneo de cadenas `$`/ASCII y referencias en `.COM` |

## Arquitectura

```
Main → McpServerFactory → StdioProtocolGuard (pre-filtro de línea base)
     → transporte stdio del SDK oficial MCP (mcp-core 2.1.0)
     → ToolAdapter (serializa, convierte errores a isError)
     → Tool (interfaz; una clase por herramienta en com.example.mcp.tools)
```

- `StdioProtocolGuard`: conserva las semánticas de línea base ante líneas que
  el transporte del SDK rechazaría (-32700/-32600/-32602 con sesión viva,
  hold de EOF).
- Paquete `com.example.mcp.browser`: cliente W3C WebDriver sobre
  `java.net.http.HttpClient` (drivers en `driver/`).
- Paquete `com.example.mcp.x86`: desensamblador 16 bits, grafo de control y
  tablas DOS para los 4 tools de análisis de `.COM`.

## Restricciones de diseño (no violar)

- **stdout es exclusivo del protocolo MCP**; logs y errores **solo a stderr**.
- **Build offline obligatorio**: no añadir dependencias de runtime sin
  justificación en el design de un cambio OpenSpec. Las dependencias actuales
  (SDK MCP, POI, PDFBox, Tika OCR, `snakeyaml` 2.3 para `YamlTool`, SQLite
  JDBC, log4j) están todas en el repositorio Maven local; la justificación de
  cada una figura en el comentario del `pom.xml`.
- **Alcance local de desarrollo (DEC-4)**: `shell`, `file`, `sqlite`,
  `browser`, etc. operan sin sandbox ni allow-lists, con los permisos del
  usuario del servidor (riesgo documentado en `openspec/specs/seguridad-y-limites`).
- Bucle monohilo: las `tools/call` se procesan de forma serializada
  (línea base).

## Documentación

- `openspec/`: especificaciones y cambios (flujo OpenSpec, esquema
  `spec-driven`).
- `docs/openspec/diagnostico-inicial.md`: línea base de comportamiento
  (referencia obligatoria; quirks Q-01…Q-05 congelados por DEC-3).
