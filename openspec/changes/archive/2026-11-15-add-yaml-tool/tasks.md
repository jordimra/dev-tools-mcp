# Tasks

## 1. Dependencias

- [x] 1.1 Añadir `org.yaml:snakeyaml:2.3` al `pom.xml` con comentario de justificación (design D1: jar + pom ya presentes en el repo Maven local, investigación registrada; build offline garantizado, sin fetch con red) y verificar la resolución offline con `mvn -o -q validate` y `mvn -o -q dependency:resolve`

## 2. YamlTool

- [x] 2.1 Implementar el esqueleto de `YamlTool` (interfaz `Tool`: name `yaml`, description, `inputSchema` con `action` enum `parse|format|query|validate` y parámetros `yaml`/`file`/`route`) y registrarla en `McpServerFactory`; verificar con `mvn -o -q compile`
- [x] 2.2 Implementar las acciones `parse` y `format` (design D2: YAML a JSON canónico / YAML a YAML, indentación de 2 espacios, orden de claves preservado, documento vacío a `null`, errores de sintaxis como `isError` con línea/columna y mensaje acotado a 500 caracteres) con su suite `YamlToolTest` (JUnit 5, fixtures sintéticos en `@TempDir`, sin red) cubriendo los requirements «Parseo de YAML a JSON» y «Formateo YAML normalizado»; verificar con `mvn -o test -Dtest=YamlToolTest`
- [x] 2.3 Implementar la acción `query` (design D2: ruta por puntos, segmentos enteros indexan listas, array vacío sin coincidencias, acotada a 200 resultados y 100 000 caracteres de salida) y ampliar `YamlToolTest` con el requirement «Consulta por ruta de claves»; verificar con `mvn -o test -Dtest=YamlToolTest`
- [x] 2.4 Implementar la acción `validate` (design D2: parseable + informe de sintaxis con línea/columna; multipágina usa el primer documento; validación por esquema fuera de alcance) y ampliar `YamlToolTest` con los requirements «Validación de sintaxis» y «Características soportadas del parser» (anclas/alias, escalares en bloque, tag desconocido); verificar con `mvn -o test -Dtest=YamlToolTest`

## 3. Límites e integración

- [x] 3.1 Implementar el límite de entrada de 512 KB (design D3: `isError` indicando el tamaño máximo; `codePointLimit` de snakeyaml fijado a 524 288) y ampliar `YamlToolTest` con los tres escenarios del requirement «Límites de la herramienta yaml»; verificar con `mvn -o test -Dtest=YamlToolTest`
- [x] 3.2 Suite completa `mvn -o test` verde (tools + protocolo) y smoke del fat JAR (`mvn -o package`) con una sesión que invoque `yaml parse`, `yaml query` y `yaml validate` sobre fixtures sintéticos, verificando que `tools/list` expone la tool y que stdout solo contiene protocolo
  - Resultado: PASA (2026-11-15) — suite 688/688 verde; `scripts\smoke.ps1` actualizado (sesión de 8 líneas: ids 4/5/6 = `yaml parse`/`query`/`validate` sobre fixture inline; ping id 7) → **15/15 checks PASS** (33 tools, inputSchema de `yaml` parse/format/query/validate + yaml/file/route, resultados de parse/query/validate, ping, cierre limpio).
- [x] 3.3 Actualizar el README (tabla de herramientas y sección de dependencias) y cotejar cada scenario de los deltas de specs (`specs/yaml`, `specs/protocolo-mcp`, `specs/seguridad-y-limites`) con su prueba; anotar discrepancias en el resumen del cambio
  - **README**: recuento 31→33 (cabecera + sección «Herramientas»); añadida la línea `yaml` tras `xml`; añadida la mención de `snakeyaml` 2.3 en «Restricciones de diseño» (build offline). **Discrepancia corregida**: faltaba la línea `http` (omisión de `add-http-tool`) — la tabla tenía 31 líneas contra 32 tools reales; añadida junto a `browser`.
  - **Cotejo scenario→prueba** (18 + 4 + 3 scenarios):
    - `specs/yaml` (18): parse→`parseValidoJsonCanónico`/`parseErrorSintaxisLineaColumna`/`parseDocumentoVacio`/`parseSalidaTruncada`; format→`formatIndentacionIrregular`/`formatJsonValidoComoEntrada`/`formatInvalidoIsError` (+`parsePorFichero`, `parseSinParametros`, `formatDocumentoVacio` de soporte); query→`queryRutaAnidada`/`queryResuelveAColeccion`/`querySinCoincidencias`/`queryResultadosAcotados`/`queryIndiceNegativo` (+`querySinRoute`); validate→`validateDocumentoValido`/`validateErrorSintaxis`/`validateMultipagina` (multipágina: `loadAll` cuenta y procesa el primero); parser→`parserAnclasYAlias`/`parserEscalarMultilinea`/`parserTagDesconocido`. **Discrepancia corregida**: el scenario «escalar multilinea» exige `|` **y** `>`; `parserEscalarMultilinea` solo cubría `|` → extendido con el escalar plegado `>`.
    - `specs/protocolo-mcp` (4): «tools/list tras el handshake» y «gateo: tools/list tras el handshake completo»→`McpServerProtocolTest.toolsListTrasHandshake` (33 tools + asserts `http`/`yaml` + inputSchema de todas) y smoke (33); «gateo: tools/list antes del handshake»→tests de gateo existentes (sin cambio); «ping tras el handshake»→`McpServerProtocolTest` (ping `{}`) y smoke (id 7).
    - `specs/seguridad-y-limites` (3): «documento mayor de 512 KB»→`limiteEntradaTextoSobre512KB` + `limiteEntradaFicheroSobre512KB` (ambas vías de entrada); «salida truncada»→`parseSalidaTruncada` + `formatSalidaTruncada` (ambas acciones); «query acotado»→`queryResultadosAcotados` (200 + aviso).
  - Suite final tras la extensión del test: 688/688 verde; `YamlTool`/`YamlToolTest` convertidos a CRLF sin BOM (higiene de racha).

## Workflow follow-up

- Archivar el cambio tras la revisión del usuario (con `openspec archive`), aplicando la guía de `archive` de `openspec/config.yaml`.
- Orden de archivo (design D5): archivar `add-http-tool` ANTES que `add-yaml-tool` o reconciliar el delta de `protocolo-mcp` en el momento del archive.