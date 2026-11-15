# Proposal

## Why

El proyecto consume configs YAML con frecuencia (GitHub Actions, docker-compose, Spring Boot), pero la familia de formatos estructurados solo cubre `json` y `xml` (README «Herramientas (31)», sin `yaml`; specs `json`/`xml`). El LLM no puede parsear, formatear, consultar ni validar YAML. Este cambio añade la tool `yaml` con paridad funcional básica frente a `json`/`xml` (patrón: `JsonTool`/`XmlTool`).

## What Changes

- Nueva tool `yaml` (clase `YamlTool` en `com.example.mcp.tools`, registrada en `McpServerFactory`), solo lectura de datos. Acciones:
  - `parse`: YAML — JSON canónico (pretty-print, indentación 2).
  - `format`: YAML — YAML normalizado (indentación estable de 2 espacios, estilo block).
  - `query`: consulta por ruta de claves (`a.b.0.c`); si la ruta resuelve a colección, lista de resultados; sin coincidencias, array vacío.
  - `validate`: parseable + informe de sintaxis con línea/columna (sin validación por esquema).
- Nueva dependencia de runtime: `org.yaml:snakeyaml:2.3` (parser YAML explícito; Jackson no incluye YAML nativo). Verificada presente en el repositorio Maven local (jar + pom) — build offline garantizado, sin fetch con red.
- Recuento de tools: esta tool suma +1 sobre el estado resultante de los cambios activos (`add-http-tool` añade `http` sobre la línea base de 31) — el delta de `protocolo-mcp` declara 33 (diseño D5).
- Límites: entrada máx. 512 KB por documento; salida acotada a 100 000 caracteres (paridad `json`/`xml`); `query` acotado a 200 resultados.
- Errores: YAML inválido — `isError:true` con mensaje de sintaxis acotado (patrón `ToolAdapter`).

## Capabilities

### New Capabilities
- `yaml`: parseo, formateo, consulta por ruta de claves y validación de sintaxis de documentos YAML, expuestos como tool `yaml`.

### Modified Capabilities
- `protocolo-mcp`: requirements «Enumeración de herramientas» y «Gateo de operaciones tras el handshake» (recuento de tools en `tools/list` y menciones del recuento).
- `seguridad-y-limites`: nuevo requirement de límites de la tool `yaml` (entrada 512 KB; salida 100 000 caracteres; `query` 200 resultados).

## Fuera de alcance

- Escritura o edición de ficheros YAML (se cubre con `file` + `yaml parse`/`format`).
- Validación por esquema (el subconjunto de `json validate` no se duplica para YAML).
- Conversión YAML — otros formatos distintos del JSON canónico de `parse`.
- Modificación de quirks congelados Q-01…Q-05 ni del comportamiento de línea base de otras tools.

## Impact

- Código: `YamlTool.java` (nueva), registro en `McpServerFactory`, suite de tests JUnit 5 (`src/test/java/com/example/mcp/`), tabla del README.
- `pom.xml`: +1 dependencia de runtime (snakeyaml 2.3, sin transitivas de terceros).
- Protocolo: `tools/list` expone 33 tools asumiendo el cambio activo `add-http-tool` (línea base actual: 31).
- Evidencia: README (31 tools, sin `yaml`), specs `json`/`xml`, `JsonTool.java`/`XmlTool.java`, `pom.xml` (runtime deps), investigación del repositorio Maven local (snakeyaml 1.29/2.2/2.3 y jackson-dataformat-yaml 2.13.1/2.16.1/2.18.4 presentes con jar y pom; sin `settings.xml` de usuario).