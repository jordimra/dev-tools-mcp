# Design

## Context

Servidor MCP tools-only sobre stdio, Java 21, arquitectura `Main → McpServer → Tool + JsonUtil` (JSON-RPC 2.0 a mano). 9 herramientas registradas en `Main.java`; cada tool es una clase en `com.example.mcp.tools` con dispatch por `action` (patrón `FileTool`, `ExcelTool`). Bucle monohilo y síncrono; stdout exclusivo del protocolo, logs a stderr; UTF-8 forzado (diagnóstico §1, §2.1). Restricciones duras: build offline (solo dependencias del repo Maven local), sin dependencias de runtime nuevas sin justificación, tests JUnit 5 (DEC-5, verificado offline) en `src/test/java/com/example/mcp/` con fixtures sintéticos en `@TempDir`, sin red.

Ver proposal.md para el porqué y las specs del change para el comportamiento requerido.

## Goals / Non-Goals

**Goals:**
- 16 herramientas nuevas siguiendo el contrato `Tool` y las convenciones existentes (dispatch por `action`, límites de salida, `isError` con mensajes claros, UTF-8).
- Cero dependencias de runtime nuevas; todo con JDK 21 + binarios de Windows vía `ProcessBuilder`.
- Infraestructura de tests JUnit 5 (scope de test) y fixes D-01/D-02 con tests de regresión (DEC-1/DEC-2, config).
- Código portable: las herramientas puras funcionan en cualquier SO; las de sistema devuelven error claro en SO no soportado.

**Non-Goals:**
- Allow-lists, sandboxes o restricciones de rutas (se mantiene DEC-4, ampliada por la propuesta).
- JSONPath / JSON Schema / Mustache completos: solo el subconjunto documentado en las specs.
- Cambios de protocolo (prompts, resources, structuredContent) o de JsonUtil (D-03/Q-02 quedan congelados).
- Soporte operativo en Unix/macOS para las herramientas de sistema.

## Decisions

### D1 — Cero dependencias de runtime: JDK + binarios externos
| Necesidad | Mecanismo (JDK 21) |
|---|---|
| XML: parse/XPath/XSD/formato | `javax.xml` (DOM, `XPath`, `Validation`) |
| ZIP/JAR | `java.util.zip` (`ZipFile`, `ZipOutputStream`) |
| Hash/HMAC | `java.security` (`MessageDigest`, `Mac`) |
| Fechas | `java.time` |
| Base64/URL/charset | `java.util.Base64`, `URLEncoder/URLDecoder`, `Charset` |
| CSV, JSONPath (subconjunto), JSON Schema (subconjunto), Mustache (subconjunto), diff/patch | Implementación propia, como `JsonUtil` (estilo del proyecto: sin frameworks) |
| git, mvn, reg, sc, tasklist, portapapeles | Binarios de Windows vía `ProcessBuilder` |

**Alternativa descartada:** añadir bibliotecas (Jayway JsonPath, jmustache, commons-csv, JNA para clipboard/registry). Motivo: build offline obligatorio, fat JAR ya ~40 MB, y el estilo del proyecto implementa en JDK (JsonUtil, diff LCS en PdfTool).

### D2 — Helper compartido `ExternalProcess` (paquete `com.example.mcp`)
Clase única (junto a `JsonUtil`) que encapsula `ProcessBuilder` para todas las herramientas que llaman a binarios: argv por lista (sin interpolar por shell → evita inyección vía argumentos), timeout con `destroyForcibly()`, captura separada de stdout/stderr, decodificación **UTF-8 explícita** (lección D-04, mojibake con windows-1252) y reporte de exit code.
**Alternativas descartadas:** cada tool con su `ProcessBuilder` (duplicación, 6+ usos); reutilizar `ShellTool` internamente (acoplamiento circular y semántica de salida distinta).

### D3 — Estructura de herramientas
Una clase por herramienta (`GitTool`, `MavenTool`, `ClipboardTool`, `DiffTool`, `CsvTool`, `XmlTool`, `JsonTool`, `PropertiesTool`, `ProcessTool`, `RegistryTool`, `ServiceTool`, `DateTimeTool`, `EncodingTool`, `HashTool`, `TemplateTool`, `ZipTool`) con dispatch por `action`, `inputSchema` como `Map` (patrón existente) y constantes de límite por tool (patrón `FileTool.MAX_*`). Registro en `Main.java`.

### D4 — Portapapeles vía PowerShell
`powershell.exe -NoProfile -NonInteractive -Command` con `Get-Clipboard -Raw` / `Set-Clipboard`, forzando `[Console]::OutputEncoding=UTF8` en el comando (lección D-04). Solo texto, como la spec. **Alternativa descartada:** JNA (dependencia nueva, prohibida sin justificación; DEC-5 cierra la vía de dependencias).

### D5 — Subconjuntos documentados
- **JSONPath:** `$`, `.prop`, `[índice]`, `..prop`, `[?campo==valor]`. Resto → `isError` "no soportado" (spec `json`).
- **JSON Schema:** `type, required, properties, items, enum, minimum, maximum, minLength, maxLength, pattern`. Keywords desconocidas → `isError` (no se ignoran en silencio) (spec `json`).
- **Mustache:** variables (`{{v}}`, `{{a.b}}`), `{{&v}}` crudo, secciones `#`/`^`. Sin partials/lambdas/comentarios; sección sin cerrada → `isError` (spec `template`).

### D6 — Diff/patch
Diferenciación de líneas por LCS (mismo enfoque que `PdfTool.compare`, diagnóstico §2.8: entradas acotadas → `short[][]` seguro). Patch unificado con contexto 3; `apply` exige coincidencia exacta de contexto (sin fuzzy) → si no aplica, error y fichero intacto.

### D7 — Tests de sistema: solo Windows, y solo lecturas
Tests de `git`, `maven`, `process`, `registry`, `service`, `clipboard` marcados con `@EnabledOnOs(OS.WINDOWS)`. Cobertura automatizada: acciones de solo lectura + casos de error (binario ausente no es simulable; se cubre el SO no soportado en el helper). Mutaciones (`process kill`, `service start/stop`): **verificación manual** en smoke (no automatizar: riesgo sobre el sistema de prueba); `process kill` se prueba matando un proceso que el propio test lance (`ping` en Windows).

### D8 — Fix D-01 (crash por params/arguments no-objeto)
En `McpServer.handleMessage`/`handleToolsCall`: validar con `instanceof Map` antes de castear → error JSON-RPC `-32602` (spec `protocolo-mcp`, requirement «Parámetros de tipo incorrecto…»); además, `try/catch` defensivo en el dispatch del bucle para que ninguna excepción mate el proceso (R-05). Tests de regresión P-09/P-10: `arguments:["x"]` → `-32602`, y un `ping` posterior responde.

### D9 — Fix D-02 (glob `find_files`)
`FileTool.findFiles`: sustituir `Pattern.quote(pat).replace(...)` (no-op, FileTool.java:357-358) por un conversor glob→regex carácter a carácter (`*`→`.*`, `?`→`.`, resto escapado), conservando `find()` y `CASE_INSENSITIVE`. Test de regresión F-06: `*.txt` encuentra `filetest.txt`; F-07: regex `.*\.txt` sigue funcionando.

### D10 — Impacto en bucle monohilo y stdout/stderr
- `maven run` y `git`/`shell` existentes pueden bloquear el bucle hasta 300 s: riesgo ya aceptado (R-06); el helper aplica timeout + `destroyForcibly()`.
- Ninguna herramienta escribe en stdout: solo `McpServer` emite JSON-RPC; los binarios hijos capturan su stdout en memoria. Los logs de las herramientas van a stderr (log4j2 ya redirigido).

## Risks / Trade-offs

- [Salida de binarios con codepage errónea (replicar D-04)] → D2 decodifica UTF-8 explícito; si algún binario emite ANSI, se documentará en su spec y se podrá añadir `encoding` en un cambio posterior.
- [Subconjuntos JSONPath/Schema/Mustache divergen de las implementaciones de referencia] → la spec fija el subconjunto y exige `isError` claro ante sintaxis no soportada; tests fijan el comportamiento.
- [`process kill` por nombre termina varios procesos] → la spec exige nombre exacto y la descripción de la tool lo advierte; el PID sigue siendo la vía recomendada.
- [Tests de sistema solo en Windows] → el 100 % de las herramientas puras (csv, xml, json, properties, datetime, encoding, hash, template, zip, diff) es portable y testable en cualquier SO; las de sistema se verifican en el entorno objetivo (Windows-first, config).
- [PowerShell arranca lento (~200 ms) para el portapapeles] → aceptable para herramienta local de desarrollo.
- [Zip slip] → requisito explícito de rechazo de entradas fuera de `dest` (spec `zip`) + test.
- [Fat JAR crece] → clases pequeñas (~16), crecimiento insignificante frente a los ~40 MB actuales.

## Migration Plan

Sin datos ni estado que migrar. Despliegue: `mvn package` genera el nuevo `target/mcp-server.jar`; los clientes MCP no necesitan cambios (tools/call, misma semántica de errores). Rollback: restaurar el JAR anterior; las 16 herramientas desaparecen y D-01/D-02 regresan (regresión conocida y documentada). Los cambios D-01/D-02 son estrictamente menos inestables; el glob de `find_files` pasa a funcionar (comportamiento documentado en la spec `file`).

## Open Questions

1. Comando exacto del portapapeles (`Get-Clipboard -Raw` vs `[Clipboard]::GetText()`): ambas satisfacen la spec; se decide en implementación según la codificación observada en smoke.
2. Si `maven deps` debe aceptar una ruta alternativa de repo local (`repo_path`): la spec solo fija el default `~/.m2`; añadir el argumento es trivial y no cambia el resto.
