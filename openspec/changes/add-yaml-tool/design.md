# Design

## Context

Nueva tool `yaml` para la familia de formatos estructurados (`json`, `xml`). La arquitectura
(Main — McpServerFactory — StdioProtocolGuard — SDK mcp-core 2.1.0 — ToolAdapter — Tool) no cambia:
una clase por tool (`YamlTool`), errores convertidos a `isError` por `ToolAdapter`, registro en
`McpServerFactory`. El proyecto consume configs YAML (GitHub Actions, docker-compose, Spring Boot)
sin tool disponible (README «Herramientas (31)»).

## Decisiones

### D1 — Dependencia: `org.yaml:snakeyaml:2.3` (directa, sin fetch)

Investigación del repositorio Maven local (solo lectura; repo por defecto
`%USERPROFILE%\.m2\repository`; NO existe `%USERPROFILE%\.m2\settings.xml` ni
`MAVEN_HOME` — no hay mirror/repo empresarial alternativo):

| Artefacto | Versiones presentes (jar + pom) |
|---|---|
| `org.yaml:snakeyaml` | 1.29, 2.2, **2.3** |
| `com.fasterxml.jackson.dataformat:jackson-dataformat-yaml` | 2.13.1, 2.16.1, 2.18.4 |

Decisión: `org.yaml:snakeyaml:2.3` (máxima disponible offline).
- Justificación frente a `jackson-dataformat-yaml`: este arrastraría Jackson 2.18.4 a la
  classpath junto con el Jackson 2.21.1 ya presente (transitivo de `mcp-json-jackson2`) —
  mezcla de versiones menores; snakeyaml es un artefacto único, sin transitivas de terceros,
  sin riesgo de alineación.
- snakeyaml 2.x: `LoaderOptions` obligatorio (permite fijar `codePointLimit`), API sin los
  atajos inseguros de 1.x, licencia Apache 2.0 (coherente con el ecosistema actual).
- Build offline garantizado: jar + pom ya están en el repo local; NO se requiere fetch con red
  y, por tanto, NO hay tarea [APROBACIÓN] de fetch. La elección de librería queda documentada
  aquí como decisión de diseño verifiable contra el repo local (sin impacto en red ni riesgo
  offline nuevo).

### D2 — Modelo de acciones (paridad con `json`/`xml`)

Parametros de entrada: `action` (requerido: `parse|format|query|validate`), `yaml` (texto) o
`file` (ruta a fichero YAML; mismo patron de `path` de `json`/`xml`), `route` (ruta de claves,
solo `query`).

- `parse`: snakeyaml — grafo de objetos Java (mapas con orden de documento preservado)
  — JSON canónico pretty-print con indentacion de 2 espacios (mismo estilo de salida que
  `JsonTool.pretty`). El cliente MCP ya trabaja con JSON: salida unica y canonica.
- `format`: YAML — YAML normalizado: estilo block, indentacion de 2 espacios
  (`DumperOptions` explicito), `allowUnicode` activo, orden de claves preservado
  (`sortKeys` inactivo). Decision: entrada YAML — YAML; no se añade modo JSON — YAML
  explicito, pero el JSON valido es YAML valido (subconjunto 1.2) y se normaliza a YAML como
  efecto documentado, no como feature.
- `query`: ruta `a.b.0.c` sin prefijo `$` (simplificacion documentada frente a `jsonpath`):
  segmentos por `.`, segmentos enteros indexan listas (indice negativo — `isError`). Si la
  ruta resuelve a coleccion, la respuesta lista los nodos resueltos (paridad de semantica con
  `jsonpath`); sin coincidencias — array vacio (no es error). Acotado a 200 resultados con
  aviso y a 100 000 caracteres de salida (paridad con los limites de salida existentes).
- `validate`: comprobacion de parseabilidad; sintaxis invalida — `isError` con
  linea/columna (marcas del parser) y mensaje acotado a 500 caracteres. Documentos
  multipage: se procesa el primer documento (`load`), comportamiento documentado.
  Validacion por esquema: fuera de alcance (el subconjunto de `json validate` no se duplica).
- Entrada vacia o solo espacios: documento YAML vacio (nulo). `parse` — `null`;
  `format` — `null`; `query` — array vacio; `validate` — valido.
- Caracteristicas del parser: escalares multilinea (`|`/`>`), anclas y alias soportados;
  tags estandar resueltos por el parser; tag desconocido — `isError` con mensaje del
  parser. Resolucion de tipos segun snakeyaml (superyuego YAML 1.1 — p. ej. `y`/`n`
  pueden resolverse como booleanos); se documenta como comportamiento del parser.

### D3 — Limites (cifras)

- Entrada: documento YAML de hasta 512 KB (524 288 caracteres); por encima — `isError`
  indicando el tamano maximo. Justificacion: protege el bucle monohilo de parses patologico
  (alias/expansion); por debajo del limite de linea de transporte (16 MB); 8x el limite de
  64 KB de los binarios .COM (entrada binaria, menos estructurada). Adicionalmente,
  `codePointLimit` de snakeyaml fijado a 524 288 (defensa en profundidad).
- Salida: 100 000 caracteres con aviso de truncado (paridad `json`/`xml`/`template`).
- `query`: 200 resultados maximo con aviso (convencion de 200 entradas de
  seguridad-y-limites) + limite de salida anterior.

### D4 — Bucle monohilo y stdout/stderr

Herramienta de computo puro sincrono sobre texto (solo I/O opcional: lectura del `file`), sin
red ni procesos; el limite de entrada de 512 KB acota el caso peor de parse. No escribe en
stdout (canal exclusivo del protocolo) y no añade logging propio (el registro de peticiones en
stderr ya lo hace `ToolAdapter`).

### D5 — Delta de `protocolo-mcp` y recuento de tools (supuesto documentado)

- Linea base actual: `openspec/specs/protocolo-mcp/spec.md` declara 31 tools.
- El cambio vecino activo `add-http-tool` (in-progress) declara 32 (linea base + `http`).
- Supuesto: ambos cambios activos; estado resultante = 33 tools. El delta de este cambio
  declara 33 tools (31 + `http` + `yaml`): el incremento propio es +1 (`yaml`) y el texto del
  requirement es coherente con el estado resultante de ambos deltas.
- Riesgo operativo: si este cambio se archiva ANTES que `add-http-tool`, su delta (escrito
  contra la linea base de 31) perderia `yaml` al aplicar el texto completo. Mitigacion:
  archivar `add-http-tool` primero o reconciliar el delta en el momento del archive.

### D6 — Tests

Suite `YamlToolTest` (JUnit 5 en `src/test/java/com/example/mcp/`): fixture sinteticos en
`@TempDir`, sin red; una prueba por escenario de cada requirement de la spec delta
(`parse`/`format`/`query`/`validate`, limites, errores, entrada vacia).

## Riesgos y alternativas

- Alternativa descartada: `jackson-dataformat-yaml` (mezcla de versiones de Jackson; ver D1).
- Riesgo: divergencias YAML 1.1/1.2 (resolucion de tipos) — mitigado documentando el
  comportamiento y fijando la version de snakeyaml en el pom.
- Riesgo: documentos patologico/alias (DoS de parse) — mitigado por el limite de entrada
  de 512 KB + `codePointLimit` (D3).