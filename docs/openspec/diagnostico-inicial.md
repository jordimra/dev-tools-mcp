# Diagnóstico inicial — MCP Server Java (`dev-tools-mcp`)

> Fase 1 de la adaptación a OpenSpec. Este documento es la línea base de comportamiento
> observable. **No es una auditoría exhaustiva** y **no certifica que el comportamiento
> observado sea el deseado**: se distingue explícitamente entre comportamiento observado,
> defecto y requisito pendiente de aprobación.

- **Fecha:** 2026-11-05
- **Alcance:** código fuente completo (`src/main`), `pom.xml`, configuración OpenSpec (`openspec/`),
  artefacto construido (`target/mcp-server.jar`), y ejecución en vivo del servidor para
  observar comportamiento (protocolo + 8 de las 9 herramientas).
- **Entorno de inspección:** Windows 11, JDK 26 (Oracle) compilando con `maven.compiler.release=21`,
  Maven 3.9.16, dependencias resueltas del repositorio local (build offline exitoso).
- **Limitaciones de la inspección:**
  - No existe fixture PDF ni `.doc`: la herramienta `pdf` (6 acciones) y la lectura de `.doc`
    **no se han observado en vivo** (solo lectura de código).
  - No se probó con un cliente MCP real (Claude Desktop, etc.): solo protocolo crudo por stdio.
  - No se evaluó rendimiento, concurrencia multi-hilo, ni despliegue (el servidor es local, stdio).
  - No se revisó código fuera de `src/main` (no existe `src/test`).

---

## 1. Arquitectura y componentes

Servidor MCP (Model Context Protocol) sobre **stdio**, Java 21, sin framework web ni dependencias
de protocolo: JSON-RPC 2.0 línea a línea sobre `stdin`/`stdout`, implementado a mano.

```
Main.java                  Punto de entrada; fuerza UTF-8 en stdout/stderr; registra 9 herramientas
McpServer.java             Bucle principal, dispatch, framing JSON-RPC, negociación de handshake
JsonUtil.java              Parser/serializador JSON propio (sin dependencias)
Tool.java                  Interfaz: name(), description(), inputSchema(), execute(args)
tools/
  EchoTool.java            "echo" — prueba de humo
  SystemInfoTool.java      "system_info" — info de JVM/OS
  FileTool.java            "file" — 13 acciones (read, write, append, delete, move, copy, list_dir,
                           tree, file_info, create_dir, search_content, find_files, replace_in_file)
  ShellTool.java           "shell" — 3 acciones (cmd, powershell, run)
  MarkdownTool.java        "markdown" — 5 acciones (to_html, to_text, extract_toc, extract_links, summary)
  SqliteTool.java          "sqlite" — 5 acciones (query, execute, list_tables, describe_table, list_databases)
  PdfTool.java             "pdf" — 6 acciones (extract_text, extract_page, info, list_pages, search, compare)
  ExcelTool.java           "excel" — 9 acciones (list_sheets, read_sheet, read_range, cell_info,
                           write_cell, write_range, create, info, find)
  WordTool.java            "word" — 8 acciones (extract_text, info, list_sections, read_tables,
                           search, replace_text, append_text, create)
resources/log4j2.xml       Logs SIEMPRE a stderr (stdout es canal exclusivo del protocolo)
```

**Dependencias (`pom.xml`):** `sqlite-jdbc 3.47.0.0`, `poi-ooxml 5.3.0`, `poi-scratchpad 5.3.0`,
`pdfbox 3.0.2`, `log4j-core 2.23.1`. Build: `maven-assembly-plugin` → fat JAR `target/mcp-server.jar`
(≈40 MB), main class `com.example.mcp.Main`.

**Subconjunto de protocolo implementado (Hecho, `McpServer.java:98-104`):**
`initialize`, `notifications/initialized` (se loguea, sin respuesta), `ping`, `tools/list`, `tools/call`.
Versión de protocolo fija `2025-06-18` (`McpServer.java:25`); la respuesta de `initialize` ignora la
versión del cliente (intención documentada en comentario, `McpServer.java:112-114`). Sin `prompts`,
sin `resources`, sin `structuredContent` (solo un ítem `text`).

**Decisiones de diseño observadas en el código (Hecho):**
- stdout exclusivo del protocolo; logs a stderr (`Main.java:15-22`, `log4j2.xml`, `McpServer.java:50`).
- Errores de herramienta → resultado JSON-RPC válido con `isError:true` (no error JSON-RPC),
  conforme al spec MCP (`McpServer.java:155-163`).
- Escrituras Excel/Word vía fichero temporal `<nombre>.mcp_tmp` + `Files.move(REPLACE_EXISTING)`
  (`ExcelTool.java:549-559`, `WordTool.java:669-678`).
- Límites de salida por herramienta: file read 2 MB (`FileTool.java:34`), grep 500 ficheros/200 líneas
  (`FileTool.java:36-37`), shell 30 s por defecto/300 s máx/50 k caracteres (`ShellTool.java:26-28`),
  pdf 100 k chars/200 hits/2000 líneas diff (`PdfTool.java:48-53`), excel 200 filas/256 cols/100 hits
  (`ExcelTool.java:49-51`), word 100 k chars/200 hits (`WordTool.java:58-60`).
- Bucle **monohilo y síncrono**: una `tools/call` bloquea el servidor hasta terminar
  (`McpServer.java:54-60`).

**Elementos del repo no relacionados con el servidor (Hecho, propósito Desconocido):**
- `package.json` + `node_modules/uv` (paquete Node "Ultrafast UTF-8 data validation" v1.4.0):
  no hay código Node en `src`; parece residuo ajeno al proyecto Java.
- `.atl/skill-registry.md`: índice autogenerado por una herramienta de skills ("gentle-pi"); no es
  código del proyecto.
- `.gitignore`: contenido copiado de otro proyecto (entradas de extensión VS Code: `extension/out/`,
  `sandbox/build/`, `*.prefactpro.json`, `windowbuilder`…). Ignora `target/` y `node_modules/`.
- `.vscode/settings.json`: solo `java.configuration.updateBuildConfiguration: interactive`.

**Estado de git (Hecho):** repo local sin ningún commit (`git log`: "No commits yet"); todo el
árbol está untracked. Riesgo de pérdida de trabajo si se toca `.git` o `target/`.

**Estado de OpenSpec (Hecho):** `openspec/config.yaml` = plantilla por defecto (sin `context`,
`rules` ni `operations`); `openspec/specs/` y `openspec/changes/` vacíos (solo `.gitkeep`).

---

## 2. Comportamientos observados (evidencia de ejecución en vivo)

Metodología: se envió a `target/mcp-server.jar` (construido el 2026-11-05) lotes de mensajes
JSON-RPC por stdin, con fixtures sintéticos en `D:\TEMP\Windows\opencode\mcp-diag` (área aislada;
no se tocó ningún dato del usuario). Peticiones en `req-*.jsonl` y stderr en `stderr-*.log` en esa
misma carpeta.

### 2.1 Protocolo MCP (todos verificados)

| # | Caso | Resultado observado |
|---|------|---------------------|
| P1 | `initialize` | `result: {protocolVersion:"2025-06-18", capabilities:{tools:{}}, serverInfo:{name:"dev-tools-mcp", version:"1.0.0"}}` |
| P2 | `tools/list` | 9 herramientas con `name/description/inputSchema` (echo, system_info, file, shell, markdown, sqlite, pdf, excel, word) |
| P3 | `tools/call` echo | `result: {content:[{type:"text",text:"hola mundo"}], isError:false}` |
| P4 | `ping` | `result: {}` |
| P5 | Notificación `notifications/initialized` | Sin respuesta; en stderr: `[MCP] Notificación recibida: ...` |
| P6 | Método desconocido (id presente) | `error: {code:-32601, "Método no soportado: metodo_desconocido"}` |
| P7 | Línea que no es JSON | `error: {code:-32700, "Parse error: ..."}, id:null` (correcto: JSON-RPC exige id null en parse error) |
| P8 | Herramienta inexistente | Resultado válido con `isError:true`, texto "Herramienta no encontrada: no_existe" |
| P9 | Argumento requerido ausente (echo sin `message`) | Resultado válido con `isError:true`, texto "Falta el argumento 'message'"; log en stderr |
| P10 | EOF en stdin | Salida limpia `[MCP] Servidor finalizado.`, exit code 0 |

### 2.2 Herramienta `file` (verificado)

- `write` crea directorios intermedios: "Escrito: …\sub\filetest.txt (54 B)".
- `read` → cabecera `--- <ruta> (54 B, 4 líneas) ---` + contenido exacto.
- `append` → "Añadido a: … (77 B total)".
- `list_dir` → tabla `tipo|nombre|tamaño|modificado`, directorios primero, orden alfabético case-insensitive.
- `tree` → árbol con `├──/└──`, tamaños, profundidad acotada (`max_depth`).
- `search_content` → formato `<ruta>:<línea>:  <texto>` (literal, case-insensitive).
- `replace_in_file` → "1 sustitución(es) realizadas en …" (literal; cuenta ocurrencias).
- `file_info` → ruta, tipo, tamaño, creado/modificado/leído, oculto, escritura, extensión.
- **`find_files` con glob NO funciona** (defecto D-02, §3): `pattern:"*.txt"` → "Sin resultados"
  mientras que `pattern:"filetest"` → "1 resultado(s)" sobre el mismo árbol con `filetest.txt` presente.

### 2.3 Herramienta `shell` (verificado)

- `action:cmd` ejecuta `cmd.exe /c <command>`; salida: `Exit code: 0  (31 ms)` + `--- stdout ---`.
- `working_dir` respaldado (dir sobre la carpeta de fixtures).
- **Mojibake con el encoding por defecto** (defecto D-04, §3): `dir` produce
  `El nÃºmero de serie del volumen es: ...` — la salida UTF-8 de la consola se decodifica como
  windows-1252 (por defecto en Windows, `ShellTool.java:236-239`).
- Timeout, `merge_stderr`, `env` y `action:run` **no ejecutados en vivo** (código revisado;
  límite 300 s y trunca a 50 k caracteres, `ShellTool.java:152-156,197-201`).

### 2.4 Herramienta `markdown` (verificado)

- `to_text`: elimina negrita/cursiva/enlaces/código (→ `[código]`), bullets → `•`; **las tablas
  quedan como sintaxis literal** en la salida (quirk Q-03, §3).
- `to_html`: documento completo con `<style>`, `h1 id=...`, `strong`, `ul/li`.
- `extract_toc`: jerarquía por sangría con anclas; **los acentos se pierden en la ancla**
  ("Raíz" → `#ra-z`) (quirk Q-04, §3).
- `extract_links`: distingue `LINK` / `IMG` / `URL` (auto-`<https://…>`).
- `summary`: palabras, líneas, headings, bloques de código, enlaces + primer párrafo.

### 2.5 Herramienta `sqlite` (verificado)

- `execute` DDL/DML: "OK — 3 fila(s) afectada(s)."
- `query`: tabla alineada + "2 fila(s)"; con `max_rows` agotado añade "(límite alcanzado; usa max_rows…)".
  Valores REAL se muestran como `"20.0"` (quirk Q-05: `Double.toString`, `SqliteTool.java:110-111`).
- `list_tables`: solo `table`/`view` de `sqlite_master`, ordenado.
- `describe_table`: columnas (tipo, notnull, default, PK) + índices (`PRAGMA index_list`).
- `list_databases`: lista `*.db|*.sqlite|*.sqlite3` del directorio con tamaño.
- Error SQL (`no such table`) → `isError:true`, "Error SQL: [SQLITE_ERROR] …".

### 2.6 Herramienta `excel` (verificado, .xlsx y .xls)

- `create` (.xlsx y .xls): crea libro + hoja + matriz; **"10" y "99" se guardan como numéricos**
  (detección automática, `ExcelTool.java:664-684`), "true/false" → booleanos, `=…` → fórmula.
- `list_sheets`: índice 0-based + "← activa" + filas aprox.
- `read_sheet`: tabla alineada, salto de filas iniciales vacías, truncado a 200 filas por defecto.
- `read_range` A1:B3; `cell_info` (tipo, valor, formato, negrita); `write_cell` persiste (releído OK).
- `find`: case-insensitive (**"beta" encuentra "Beta"**), **pero sensible a acentos
  ("alfa" NO encuentra "Álfa"; "Álfa" sí)** (quirk Q-01, §3 — consistente con `toLowerCase()` sin
  folding, no es defecto de implementación).
- `.xls` (HSSF): create/info/read_sheet/write_cell OK; `info` reporta ".xls (BIFF8)".
- `create` sobre fichero existente sin `overwrite` → error claro (comportamiento previsto).

### 2.7 Herramienta `word` (verificado, .docx)

- `create` (.docx): título como `Heading1` + párrafos con estilo; `overwrite` guardado.
- `extract_text`: texto completo; truncado por `max_chars` (100 k por defecto).
- `list_sections`: índice, estilo (`Heading1`/`Normal`), texto.
- `search`: literal case-insensitive sobre párrafos y tablas, con contexto (80 chars).
- `replace_text`: cuenta sustituciones, persiste; **aplasta los runs del párrafo** conservando solo
  el estilo del primer run (limitación documentada en código, `WordTool.java:534-538`).
- `append_text`: añade párrafos con estilo.
- `.doc`: `create` rechaza con "La creación de documentos solo está soportada para .docx.";
  `read_tables` devuelve mensaje estático de no-soporte; **la ruta de lectura `.doc` (HWPF) no se
  probó en vivo** (sin fixture).

### 2.8 Herramienta `pdf` (NO verificado en vivo)

Sin fixture PDF en el workspace. Solo lectura de código: 6 acciones, límites y manejo de cifrado
revisados (`PdfTool.java`); `compare` usa LCS con `short[][]` (seguro: entradas acotadas a
2000 líneas, `PdfTool.java:480-487`). **Todo el comportamiento de pdf debe considerarse
*inferencia de código* hasta tener fixtures.**

### 2.9 Robustez / parser JSON (verificado; incluye defectos)

- **CRASH DEL SERVIDOR con `arguments` de tipo incorrecto** (defecto D-01, §3):
  `{"id":2,"method":"tools/call","params":{"name":"echo","arguments":["x"]}}` →
  `ClassCastException` no capturada en `McpServer.handleToolsCall(McpServer.java:141)` →
  **el JVM termina (exit 1) y las líneas siguientes de stdin no se procesan**.
  Segundo vector: `params` como array → CCE en `McpServer.java:83` (verificado).
- **Trailing garbage aceptado** (quirk Q-02): `{"jsonrpc":"2.0","id":4,"method":"echo"} trailing garbage`
  → se procesa y responde `-32601 Método no soportado: echo`. El parser (`JsonUtil.parse`)
  no valida que no queden caracteres tras el valor (`JsonUtil.java:68-70`).
- `JsonUtil.parseNumber` acepta `+5` (JSON inválido) por diseño laxo (inferencia de código,
  `JsonUtil.java:154-163`). Claves duplicadas: la última gana (semántica de `LinkedHashMap`).

---

## 3. Defectos observados y quirks

Clasificación: **Bloqueante** = impide usar el servidor con confianza; **Importante** = debe
resolverse antes de congelar specs; **Menor** = documentar y decidir.

| ID | Severidad | Defecto/quirk | Evidencia | Referencia |
|----|-----------|---------------|-----------|------------|
| **D-01** | **Importante** (Bloqueante si se usa con clientes no controlados) | Una única `tools/call` malformada (`arguments` o `params` no-objeto) lanza `ClassCastException` no capturada → **muere el proceso** (exit 1); mensajes posteriores se pierden. El JSON-RPC 2.0 exige responder `-32602 Invalid params`. | Ejecución en vivo: `arguments:["x"]` → CCE + exit 1 + `id:3` jamás respondido (stderr-robust.log) | `McpServer.java:83,141` |
| **D-02** | **Importante** | `file find_files` con glob (`*`, `?`) **no funciona**: `Pattern.quote(pat).replace("\\*",".*")` es una no-op porque `quote()` envuelve en `\Q…\E` (no existe la secuencia `\*`). Los patrones se buscan como literales. El comentario de `Main.java:32` documenta la intención de "glob o regex". | `pattern:"*.txt"` → "Sin resultados" con `filetest.txt` presente; `pattern:"filetest"` → 1 resultado (req-find.jsonl) | `FileTool.java:357-358` |
| **D-03** | Menor | Parser JSON laxo: acepta trailing garbage tras el mensaje (P10/Q-02) y `+5` como número; claves duplicadas → última gana. | Verificado (trailing garbage) / inferencia (`+5`) | `JsonUtil.java:68-70,154-163` |
| **D-04** | Menor (impacto medio en calidad de salida) | `shell` con encoding por defecto en Windows (windows-1252) **mojibake** de salidas UTF-8 de la consola (`dir` → "nÃºmero"). El parámetro `encoding` lo soluciona, pero no es el default. | Verificado (req-batch2 id 16) | `ShellTool.java:226-241` |
| **D-05** | **Importante** | `X86Decoder.decodeOpcode()`: opcodes 8086 ausentes → `default`→`DB` y desalineación del recorrido desde el primer `8E /r` o `33 /r` (el prólogo típico de todo `.COM`: `MOV DS,AX`). Ausentes: familia aritmética/lógica r/m+r/r (`00h-3Bh`), `8C /r`, `8E /r`, `8F /0`, `A8/A9`, `CE`, `CF`, `DC`, `0F B0/B1`. | Batería 2026-11-09 (`MOONBUGS.COM` 46 080 B): `8E D8`→`DB 8Eh`+`DAA`; `8C CB`→2×`DB`; `33 C0`→`DB 33h`+desalineación; prólogo mal desde `010Fh` (`… 8E D8 8E D0 26 8B 1E 02 00 2B D8 …`) | `X86Decoder.decodeOpcode()` (switch de opcodes) |
| **D-06** | **Importante** | Tabla ModR/M de 16 bits errónea (r/m no dependía de `mod`): `C6 05 41 00 55`→`MOV [BX],41h`+`DB 00h`+`PUSH BP` (debe ser `MOV [0041h],55h`); `8B 1E`, `8B 1F`, `C6 0F 41`, `C6 86 41 00 55` incorrectos. Nota: la tabla «corregida» del diseño original también era errónea; se implementó la tabla Intel 8086 (mod=00: rm=110→`[disp16]`, rm=111→`[BX]`, rm=101→`[DI]`; mod=01/10: rm=110→`[BP]+disp`, rm=111→`[BX]+disp`), aprobada en la revisión. | Batería 2026-11-09 (vectores m1-m10, r1-r3) | `X86Decoder.modrm()` |
| **D-07** | **Importante** | Destinos relativos de salto/llamada (Jcc/JMP/CALL) mostrados en el marco del buffer (0-based) en vez del marco de direcciones del listado: `75 06` en `0100h`→`JNE 0008h` (debe ser `0108h`); `E8 02 00`→`CALL 0005h` (debe ser `0105h`). | Batería 2026-11-09 (vectores sintéticos vía `bytes_b64`) | `X86Decoder.relTarget()` (fix: rebase en `Disassembler.toItem` vía `Operand.Imm.relative`; `X86Decoder`/`CfgBuilder` permanecen 0-based) |
| **D-08** | **Importante** | `annotate_dos_calls` detectaba `INT` sobre la secuencia desensamblada (dependiente de la alineación): pierde `CD xx` «tragados» por instrucciones mal decodificadas. En `MOONBUGS.COM`: 8 de 18 secuencias `CD 0B` perdidas (offsets de fichero `0x0BCD, 0x2850, 0x4BB1, 0x4C5B, 0x4EC1, 0x4ED3, 0x4EE5, 0x4EF7`) y `INT 03h` reportados sobre bytes `CC` de datos comprimidos (limitación conocida, sin heurística código/datos). | Batería 2026-11-09 (hexdump: no existe `CD 03` en el fichero) | `ComAnnotateTool.execute()` (fix: escaneo de bytes en crudo `CD xx`/`CC`, independiente de la alineación; `AhTracker` sin cambios) |
| **D-09** | Menor | Tabla de anotación incompleta: `INT 10h/0Eh` (teletype; la llamada de vídeo más habitual) → «función desconocida»; `INT 21h/03h` (leer carácter sin eco) fuera de la tabla. | Batería 2026-11-09: `INT 10h/0Eh` en `MOONBUGS.COM` (`5F46h`, `5FE9h`) | `DosFunctions.TABLE` |
| **D-10** | Menor (**[APROBACIÓN]**; aprobada 2026-11-09) | `off` == `addr` en la salida de `disasm_com`, `annotate_dos_calls` y `string_scan` (ambos = `origin + offset_fichero`): el campo `off` no era un offset de fichero. Cambio rompedor declarado; `cfg_com` fuera de alcance. | Batería 2026-11-09: `off:26599`/`addr:"67E7h"` (`string_scan`); `off:256`/`addr:"0100h"` (`disasm_com`) | `ComDisasmTool.instructions()`, `ComAnnotateTool.annotation()`, `ComStringTool` (strings + refs) |
| **D-11** | **Alta** | `annotate_dos_calls` reporta ~90 % de falsos positivos: cada par `CD xx`/byte `CC` detectado figura en `int_calls` aunque sea data (sin clasificación código/data). En `MOONBUGS.COM`: 43 de 46 «INT» detectadas son bytes de data (18×`CD 0B`, 12×`CC` de datos comprimidos, 5×`CD 00`, …). | Batería 2026-11-10 (`MOONBUGS.COM`, 46 080 B, origin 0): 46 pares CD/CC → 46 en `int_calls` (build anterior); distribución 18×0Bh, 12×03h, 5×00h, 3×10h (0x5E46/0x5ED9/0x5EE9, código real), 1×21h (thunk 0x66C0-0x66E4), 7 sueltos (1Bh/24h/33h/4Dh/59h/74h/79h). | `ComAnnotateTool.execute()` (fix: clasificador código/data `x86.flow.CodeMap` — reachability desde la entrada; código → `int_calls` con AH/AX, data → `suspected_data` con `determinable:false`; **BREAKING** declarado en la propuesta) |
| **D-12** | Media | `string_scan`: `refs` siempre vacío para cadenas referenciadas solo por tablas de punteros (referencias indirectas): 168 strings de `MOONBUGS.COM` con `refs` vacíos, entre ellas las apuntadas por 5 palabras puntero (0x07D7/0x1481/0x14E6/0x1F25/0x1F4E, cada una `A1 67` = 0x67A1). | Batería 2026-11-10: región 0x679E-0x67BF (`HIGH\0SCORE\0GAME OVER\0GAME\0OVER\0COMBAT\0ROUND\0`); los punteros apuntan al medio de la corrida «GAME OVER»@0x679E (0x67A1 ≠ 0x679E, sin ref según spec); la fix se verifica con 11 refs correctas (palabra == addr de cadena: 0x75E8@0x1882/0x2F51/0x3ECE, 0x75C9@0x627E, 0x7520@0x5589/0x5591, 0x17D8@0x4A6C, 0x3111@0x2FB6, 0x3783@0x1D4B, 0x3DF5@0x9578, 0x601D@0x31D9). | `StringScanner.findRefs()` (fix: `findIndirectRefs()` — palabras 16 bits LE en data con valor == addr absoluta de la cadena; `ComStringTool.refs()` con `kind:"directa"`/`"indirecta"`) |
| **D-13** | **Importante** (corregido: `fix-mcp-fijas-11` tarea 1.1, 2026-11-10; hallazgo batería 2026-11-10) | `JCXZ` (`E3`) decodificada como instrucción de 1 byte sin operando; en x86 exige rel8 obligatorio (2 bytes): se pierde el destino del salto y se desalinea 1 byte el recorrido. `CfgBuilder` la trata como Jcc con destino (inutilizable sin operando). | Batería 2026-11-10: `MOONBUGS.COM` 0x0056 `E3 0D` (JCXZ +13); `X86DecoderTest:600` fijaba el comportamiento actual (mnemónico a 1 byte) | `X86Decoder.java:223` (fix: `E3` → `JCXZ` con `rel8` de 2 bytes; `CfgBuilder` revisado en tarea 1.2; `X86DecoderTest` actualizado) |
| **D-14** | **Importante** (corregido: `fix-mcp-fijas-11` tarea 2.1, 2026-11-10; hallazgo batería 2026-11-10, doc 11 Fija 3b) | Gating 8086 de las instrucciones de segmento: `06` (PUSH ES), `07` (POP ES), `17` (POP SS), `27` (POP DS) son válidas en 8086 pero se clasificaban como `DB` con `cpu:8086` (gate de 80186+); además los mnemónicos `0x0E`/`0x16` salían intercambiados (`0E` mostraba «PUSH SS» siendo `PUSH CS`; `16` mostraba «PUSH CS» siendo `PUSH DS`; `PUSH SS` no existe como opcode en x86). Consecuencia: el prólogo Borland muere en `0x0036` → `CodeMap`/`annotate_dos_calls` pierden todo el código de juego (ver D-15). | Batería 2026-11-10: `MOONBUGS.COM` 0x0036 = `06` dentro del prólogo real (`B8 F0 4C A3 02 00 06 33 C0 50 8B EC BE 80 00` = `MOV AX,4CF0h; MOV [0002h],AX; PUSH ES; XOR AX,AX; PUSH AX; MOV BP,SP; MOV SI,0080h`), bytes verificados en el fichero | `X86Decoder.java:176-187` (fix: des-gate de 06/07/17/27 en 8086 + corrección de mnemónicos; **BREAKING**: `06` deja de dar `DB` en 8086; lista `fix-mcp-fijas-11`) |
| **D-15** | **Importante** (corregido: `fix-mcp-fijas-11` tarea 3.1, 2026-11-10; hallazgo batería 2026-11-10, doc 11 Fija 1) | Falsos negativos de `int_calls`: la promoción exigía que la INT cayera en región de código según `CodeMap`, cuyo recorrido de **una sola entrada** muere pronto (D-13/D-14 en `MOONBUGS.COM`), dejando las 4 INT reales (`3×INT 10h` @ `0x5E46/0x5ED9/0x5EE9` + `INT 21h` @ `0x66E1`) en `suspected_data` → `int_calls=0`. | Batería 2026-11-10 (doc 11): `annotate_dos_calls` → `int_calls=0`, `suspected_data=46`; esperado tras fix: `int_calls=4`, `suspected_data=42` | `ComAnnotateTool.execute()` (fix: vía local independiente de CodeMap — whitelist curada de vectores DOS/BIOS 1983 + AH determinable por dataflow en ventana ≤16 B del mismo bloque, o vector sin AH; **BREAKING**: `int_calls` crece en binarios con código no alcanzable estáticamente; lista `fix-mcp-fijas-11`) |
| **D-16** | Media (corregido: `fix-mcp-fijas-11` tarea 4.1, 2026-11-10; hallazgo batería 2026-11-10, doc 11 Fija 2; residual de D-12; el ejemplo motivador en `MOONBUGS.COM` queda reinterpretado en **D-17**) | `string_scan`: las referencias indirectas de la fix D-12 (`findIndirectRefs`) solo emparejan palabras cuyo valor coincide con la **dirección de inicio** de la cadena: en `MOONBUGS.COM`, las 5 palabras puntero `A1 67` (0x67A1, offsets 0x07D7/0x1481/0x14E6/0x1F25/0x1F4E) apuntan a la **mitad** de la corrida `GAME OVER`@0x679E (0x67A1 = 0x679E+3) → la cadena figura con `refs:[]` (igual `MOON BUGS`@0x6785). | Batería 2026-11-10 (doc 11): `string_scan` → `GAME OVER`@0x679E y `MOON BUGS`@0x6785 con `refs:[]` pese a los 5 punteros a 0x67A1; tras la fix: con `include_mid_run:true`, 5 refs indirectas con `access_offset:3` (y sin la bandera, salida invariante) | `StringScanner.findMidRunRefs()` + parámetro `include_mid_run` en `ComStringTool` (defecto `false`: salida idéntica a la previa; `true`: indirectas a cualquier punto de la corrida máxima, con `access_offset`; limitación: sin rebobinado 16 bits en spans junto a `0x10000`; lista `fix-mcp-fijas-11`) |
| **D-17** | Media (hallazgo batería 2026-11-10, `fix-mcp-fijas-11` tarea 5.3; **desviación aprobada por el usuario 2026-11-10**) | Desviación del objetivo de batería del doc 11 (`int_calls=4`/`suspected_data=42`) y reinterpretación de premisas de Fija 2/3c: (a) el objetivo se calculó con el walker antiguo (muerto en `0x0036`/`0x0075`, ~120 B de código); con el walker corregido (D-13/D-14 + multi-entrada D-E) la mayor parte del fichero se clasifica como código coherente (funciones Borland C con grafo de llamadas válido) y cada `CD xx` en código pasa a `int_calls`: las 27 entradas además de las 4 INT reales son bytes `CD` dentro de desplazamientos de operandos de instrucciones reales (p. ej. `0x0BC5`/`0x0BCD` en los disp16 de `PUSH [0BCDh]`/`MOV AX,[0BCDh]`; `0x0DDA` byte alto del `rel16` de `CALL 29A9h`) — limitación intrínseca del escaneo crudo `CD` (D-08/D-11). (b) Las «5 palabras puntero `A1 67`» de D-12/D-16 en `0x07D7/0x1481/0x14E6/0x1F25/0x1F4E` quedan clasificadas como **código** por el walker corregido (`0x07D7` es destino del `JMP 07D7h`@`0x03DC` de una función legítima): los bytes `A1 67` se decodifican como `MOV AX,[1D67h]` (`[1D67h]` es variable real del juego, usada en decenas de sitios), no como data puntero → el ejemplo mid-run del doc 11 no se materializa y `GAME OVER`@`0x679E`/`MOON BUGS`@`0x6785` siguen con `refs:[]` (residual: posiblemente referenciadas por mecanismos que `findRefs` no cubre; el mecanismo mid-run sí está verificado por unit tests, D-16). (c) Baches del decodificador (candidatos a cambio futuro, fuera de alcance): `CB` (RETF, válido en 8086; el arranque Borland termina con `RETF` en `0x0075`/`0x007E` → el camino muere allí; enmascarado por la resiembra por prólogo de la tarea 5.2), `C9` en 8086 (RETF; el gate de `LEAVE` lo envía a `DB`), `CA` (RETF imm16 de 3 bytes decodificado como RETF de 1 byte). | Batería 2026-11-10 (aprobada): `annotate_dos_calls` → `int_calls=31` (las 4 reales correctas: `0x5E46` AH=0Eh, `0x5ED9` AH=01h, `0x5EE9` AH=0Eh, `0x66E1` `determinable:false`), `suspected_data=15`; `string_scan` → 168 cadenas, `GAME OVER`/`MOON BUGS` `refs:[]`; `disasm_com`@`0x0036` continúa con `PUSH ES`, @`0x0056` `JCXZ 0065h` + `MOV [DI],20h`@`0x0058`. Experimento: `SEED_CAP=0` → 30 falsos persistentes + pérdida del `0x66E1` real (knobs baratos descartados) | `CodeMap.java` (multi-entrada D-E, mantenida como diseñada), `X86Decoder` (baches `CB`/`C9`/`CA` de RETF — candidato a cambio futuro), lista `fix-mcp-fijas-11` |
| **D-18** | **Importante** (corregido: `fix-mcp-fija-4` tareas 1.1/2.1, 2026-11-10; hallazgo doc Fija 4) | Tabla `FF /n` de `X86Decoder.feff()` permutada respecto al silicio 8086 (antes: `/0=PUSH · /2=JMP · /3=CALL · /4-7=DEC · /1=DB`; silicio 8086, invariante en la línea x86: `/0=INC · /1=DEC · /2=CALL · /3=CALL FAR · /4=JMP · /5=JMP FAR · /6=PUSH · /7=POP` — `/7` es alias de `8F /0`, desvía del doc de Fija 4 `7=undef`: el `undef` provenía de la página POP del PRM 1986, que omite el alias). Consecuencia: la máquina de estados `0x34C7-0x3548` de `MOONBUGS.COM` se listaba incorrecta (p. ej. `0x34EA FF 76 02` salía `DEC [BP+2h]` siendo `PUSH [BP+2h]` = argumento `j` del handler; `0x3538 2E FF A4 27 36` salía `DEC` siendo `CS:JMP [SI+3627h]` — `FF /4`, no `/2`). **D-18a retirada**: la supuesta tabla ModR/M errónea del doc original es falsa — `modrm()` se re-verificó silicio-correcta (Table 17-2 del 386 PRM 1986 textual p. 243 + `table_ea.h` de DOSBox Staging + round-trip byte-exacto NASM 2.16.03 en 16 bits). | 6 vectores re-verificados byte a byte en `MOONBUGS.COM` (origin=0, 2026-11-10): `0x34CD C7 46 02 00 00`=`MOV [BP+2h],0000h` · `0x34E2 8B 84 29 08`=`MOV AX,[SI+829h]` · `0x34EA FF 76 02`=`PUSH [BP+2h]` · `0x3538 2E FF A4 27 36`=`CS:JMP [SI+3627h]` · `0x359E FF 46 10`=`INC [BP+10h]` · `0x35E8 FF 36 4F 08`=`PUSH [84fh]`; tabla FF: columna 16 bits del 386 PRM 1986 (p. 275 `/2 CALL`, p. 293 `/1 DEC`, p. 303 `/0 INC`, p. 319 `/4 JMP`, p. 367 `/6 PUSH`; autocoherente — la única errata del documento está en la columna 32) + `prefix_none.h` de DOSBox Staging (`CASE_W(0xff)`: `0=INC…6=PUSH`) + NASM 2.16.03 en 32 bits | `X86Decoder.feff()` (tabla de 8 entradas + mnemónicos `"CALL FAR"`/`"JMP FAR"`; **BREAKING**: `/1` `DB→DEC`, `/2` `JMP→CALL` (con fall-through), `/4` `DEC→JMP` (terminador `Unresolved`); `CALL FAR`/`JMP FAR` no son terminadores en `CfgBuilder` — design D-E); 6 regresiones de `disasm_com` (fixture sintético 0x4000 B) + matriz de 8 subopcodes en `X86DecoderTest`; expectativas existentes ajustadas (test, nunca decodificador) |
| Q-01 | Menor | Búsquedas (excel find, file search_content, word search) case-insensitive pero **sensibles a acentos**: "alfa" ∤ "Álfa". | Verificado (req-exfind.jsonl) | `ExcelTool.java:486,499`, `FileTool.java:310-312`, `WordTool.java:680-688` |
| Q-02 | Menor | `markdown to_text` deja la sintaxis de tablas sin convertir (las muestra literales). | Verificado (req-batch1 id 2) | `MarkdownTool.java:263-292` |
| Q-03 | Menor | `extract_toc`/`to_html`: anclas pierden acentos ("Raíz" → `#ra-z`). | Verificado (req-batch1 id 4) | `MarkdownTool.java:166,306` |
| Q-04 | Menor | `sqlite query` muestra REAL como `"20.0"` (no `"20"`). | Verificado (req-batch1 id 18) | `SqliteTool.java:110-111` |
| Q-05 | Menor | `word replace_text` aplasta runs del párrafo (pierde formateo mixto dentro del párrafo). Limitación documentada en código. | Código (no probado con párrafo multi-run) | `WordTool.java:540-574` |
| Q-06 | Menor | Escrituras Excel/Word dejan `<nombre>.mcp_tmp` si el proceso muere a mitad de guardado. | Inferencia de código | `ExcelTool.java:549-559`, `WordTool.java:669-678` |

**D-05…D-10:** corregidos en el cambio `fix-com-x86-decoder-defects` (2026-11-09):
test de regresión JUnit 5 por defecto (`mvn test` verde), D-10 aprobada como cambio rompedor
de salida (`off`/`addr` en `disasm_com`/`annotate_dos_calls`/`string_scan`). La evidencia de
D-05…D-09 procede de la batería de 2026-11-09 sobre `MOONBUGS.COM` (pack ZAX 1985 de
Windmill Software, 46 080 B) más vectores sintéticos vía `bytes_b64`.

**D-11/D-12:** corregidos en el cambio `fix-com-annotate-strings-defects` (2026-11-10):
test de regresión JUnit 5 por fix (`mvn -o test` verde, 348 tests), D-11 declarada como cambio
rompedor de salida (`int_calls` limpia + `suspected_data`). Batería 2026-11-10 sobre `MOONBUGS.COM`:
las esperanzas de batería de `annotate_dos_calls`/`string_scan` no son alcanzables con el diseño
D1 aprobado (reachability estricta desde la entrada) — verificado con hexdumps y simulación en
4 configuraciones (ver corrección de la tarea 4.2 en
`openspec/changes/fix-com-annotate-strings-defects/tasks.md`); el comportamiento real es
conforme al spec aprobado.

**D-13…D-17:** corregidos/registrados en el cambio `fix-mcp-fijas-11` (2026-11-10):
D-13 (tarea 1.1: `JCXZ` consume `rel8`), D-14 (tarea 2.1: des-gate 8086 de segmento +
mnemónicos `0E`/`16`), D-15 (tarea 3.1: promoción local en `annotate_dos_calls`),
D-16 (tarea 4.1: `include_mid_run` en `string_scan`) y D-17 (tarea 5.3: desviación
aprobada de la batería del doc 11 + baches de decodificación `CB`/`C9`/`CA` de RETF).
Batería final sobre `MOONBUGS.COM` (origin=0, 8086): `annotate_dos_calls` →
`int_calls=31` (las 4 INT reales correctas: `0x5E46`/`0x5ED9`/`0x5EE9` con AH resuelto
y `0x66E1` `determinable:false`; las 27 entradas adicionales son bytes `CD` dentro de
desplazamientos de instrucciones reales — limitación del escaneo crudo, ver D-17),
`suspected_data=15`; `string_scan` → 168 cadenas, `GAME OVER`/`MOON BUGS` con `refs:[]`
(residual documentado en D-17); `disasm_com`@`0x0036` → `PUSH ES` y continúa,
@`0x0056` → `JCXZ 0065h` + `MOV [DI],20h`. Suite: 368 tests verdes + fat JAR.

**D-18:** corregido en el cambio `fix-mcp-fija-4` (2026-11-10, tareas 1.1-3.1): tabla `FF /n` de
`feff()` conforme al silicio 8086 (evidencia: columna 16 bits del 386 PRM 1986 + decodificador de
DOSBox Staging + NASM 2.16.03 en 32 bits + 6 vectores de `MOONBUGS.COM`), **BREAKING** `/1` `DB→DEC`,
`/2` `JMP→CALL`, `/4` `DEC→JMP` (downstream `CfgBuilder`/`CodeMap`); D-18a retirada (`modrm()`
silicio-correcta, ver Table 17-2 + `table_ea.h` de DOSBox). Suite completa: 375 tests verdes.
Batería fuera de suite sobre `MOONBUGS.COM`: tarea 4.1 del mismo change (desviaciones, si las hay,
documentadas con el resultado real, precedente D-17).

**Sin defectos observados** en: handshake, `tools/list`, errores de herramienta, echo, system_info,
file (excepto D-02), markdown, sqlite, excel, word (docx), .xls.

---

## 4. Riesgos

No existe matriz de severidad aprobada para el proyecto → se documentan **probabilidad** e
**impacto** por separado (baja/media/alta) sin asignar un único score.

| ID | Escenario | Componente | Evidencia | Prob. | Impacto | Mitigación propuesta | Verificación |
|----|-----------|-----------|-----------|-------|---------|----------------------|--------------|
| R-01 | Ejecución de comandos arbitrarios (RCE) por diseño; si el cliente/LLM o un inyectado lo dispara, opera con los permisos del usuario | ShellTool | `ShellTool.java:11-23` (advertencia en el propio código, sin allow-list) | Media | **Alto** | Definir alcance: (a) solo desarrollo local (aceptar y documentar) o (b) allow-list de comandos + directorios permitidos | Spec de `shell` aprobada; test con comando bloqueado (si se aplica allow-list) |
| R-02 | Lectura/escritura/borrado de ficheros arbitrarios (incl. `delete recursive`): exfiltración o pérdida de datos si el LLM es engañado | FileTool | `FileTool.java:143-172,383-421` (sin sandbox de rutas) | Media | **Alto** | Mismo criterio que R-01; si se expone, restringir raíces de trabajo | Spec de `file`; test de borrado solo en scratch |
| R-03 | SQL arbitrario (`execute` permite `DROP`/`DELETE` sin `WHERE`) | SqliteTool | `SqliteTool.java:124-136` | Baja-Media | Medio-Alto | Documentar; opcionalmente solo lectura por defecto con flag explícito para DML | Spec de `sqlite` |
| R-04 | **Cadena de inyección de prompt:** el contenido de ficheros/PDF/Excel/BD vuelve al LLM como texto; instrucciones maliciosas incrustadas en un documento pueden inducir el uso de R-01/R-02 | Todas las herramientas de lectura + R-01/R-02 | Diseño: `McpServer.java:156-158` devuelve el contenido crudo en `content[].text` | Media | **Alto** | Documentar el riesgo; el cliente (harness) es quien mitiga; opcionalmente marcar salidas como no confiables | Decisión humana (fuera de scope del servidor) |
| R-05 | DoS de disponibilidad: un único mensaje malformado mata el proceso (D-01) | McpServer | §2.9, stderr-robust.log | Media (cualquier cliente con bug) | Medio | Capturar errores de dispatch → `-32602` / `-32700` y seguir sirviendo | Test de regresión D-01 (ver §5) |
| R-06 | Bucle monohilo: `shell` (hasta 300 s) o un PDF/Excel grande bloquean todas las peticiones | McpServer | `McpServer.java:54-60` | Media | Bajo-Medio | Aceptable si es single-client (stdio); documentar; o paralelizar dispatch | Medir latencia de una llamada mientras otra espera (opcional) |
| R-07 | Sin tests automatizados: cualquier cambio (incl. los fixes D-01/D-02) es ciego | Todo | No existe `src/test`; `pom.xml` sin JUnit | Alta (en cada cambio) | Medio | Fase 2/3: suite de caracterización JUnit5 + fixtures sintéticos (§5) | `mvn test` verde en CI/local |
| R-08 | Git sin commits: todo el trabajo es untracked; un `git clean -fd` o reset lo perdería | Repo | `git status`: "No commits yet" | Baja | **Alto** (pérdida total) | Primer commit del estado actual antes de empezar cambios | `git log` con commit base |
| R-09 | Mensajes de error filtran rutas absolutas y detalles internos al cliente (p.ej. "Error SQL: …", CCE en stderr) | Todos los tools | Respuestas observadas (§2) | Baja | Bajo (local) | Documentar; opcionalmente sanitizar | Revisión de spec |
| R-10 | Parser JSON propio: bugs de borde posibles (overflow de Long → parse error; laxitud D-03) | JsonUtil | `JsonUtil.java:154-163` | Baja | Bajo-Medio | Testeo de bordes (§5-B) o sustitución por un parser probado | Suite JsonUtil |
| R-11 | `node_modules/uv` + `package.json`: propósito desconocido; riesgo de confundir tooling (npm vs maven) | Raíz del repo | `package.json` solo declara `uv` | Baja | Bajo | Confirmar si es residuo (decisión pendiente) y eliminar o justificar | Revisión de repo |

> **Nota:** la ausencia de evidencia de un ataque no descarta R-01…R-04: el riesgo es inherente
> a la superficie de ataque (LLM + herramientas con permisos de usuario), no a un incidente observado.

---

## 5. Inventario priorizado de tests de caracterización

**Definición:** estos tests capturan el comportamiento del programa **tal como se observa hoy**;
no certifican corrección ni cumplimiento de requisitos. Pueden congelar quirks/defectos; eso se
señala en cada fila. Los marcados ✅ **se ejecutaron durante esta fase** como evidencia del
diagnóstico (peticiones en `D:\TEMP\Windows\opencode\mcp-diag\req-*.jsonl`); el resto **solo están
propuestos** (no existe suite automatizada: ni `src/test` ni framework de tests en `pom.xml`).

Aislar dependencias: todos los tests de ESO usarán un directorio scratch (p.ej. `D:\TEMP\Windows\opencode\mcp-diag-*`)
creado por el test, sin tocar datos reales; sin reloj ni aleatoriedad relevantes; sin red.

### P — Protocolo (prioridad 1)
| ID | Comportamiento | Entrada | Salida observada hoy | Estado |
|----|----------------|---------|----------------------|--------|
| P-01 | Handshake `initialize` | params vacíos | `protocolVersion:"2025-06-18"`, `capabilities.tools`, `serverInfo dev-tools-mcp 1.0.0` | ✅ observado |
| P-02 | `tools/list` devuelve las 9 herramientas con schemas | — | Lista completa (capturada) | ✅ observado |
| P-03 | `ping` → `{}` | — | `result:{}` | ✅ observado |
| P-04 | Notificaciones: sin respuesta, log en stderr | `notifications/initialized` | Sin respuesta | ✅ observado |
| P-05 | Método desconocido → `-32601` | `metodo_desconocido` | `-32601` | ✅ observado |
| P-06 | Parse error → `-32700` con `id:null` | `not json` | `-32700`, `id:null` | ✅ observado |
| P-07 | Herramienta inexistente → resultado `isError:true` | `no_existe` | `isError:true` | ✅ observado |
| P-08 | Argumento requerido ausente → `isError:true` | echo sin `message` | `isError:true` | ✅ observado |
| P-09 | **REGRESIÓN D-01:** `arguments` no-objeto debe responder `-32602` y **no** crash | `arguments:["x"]` | Hoy: CCE + **crash (exit 1)** — el test debe capturar esto y fallar tras el fix | ✅ observado (defecto) |
| P-10 | **REGRESIÓN D-01:** `params` no-objeto → `-32602`, sin crash | `params:[1]` | Hoy: CCE + crash | ✅ observado (defecto) |
| P-11 | Trailing garbage tras el JSON | `…} trailing` | Hoy: aceptado (quirk Q-02/D-03) | ✅ observado |

### J — JsonUtil (prioridad 1)
| ID | Comportamiento | Estado |
|----|----------------|--------|
| J-01 | Round-trip: escapes `\"`, `\\`, `\n`, `\r`, `\t`, `\u0000`, Unicode `á/ñ/emoji`, `"` anidadas | Propuesto |
| J-02 | Estructuras anidadas (objetos en arrays en objetos), arrays vacíos, objeto vacío, `null` | Propuesto |
| J-03 | Números: int, negativo, decimal, exponente; **entero > Long.MAX → error** (borde R-10) | Propuesto |
| J-04 | Claves duplicadas → última gana (documentar) | Propuesto |
| J-05 | `+5` (JSON inválido) hoy parseado (documentar/quitar) | Propuesto (inferencia) |

### F — FileTool (prioridad 2)
| ID | Comportamiento | Salida observada hoy | Estado |
|----|----------------|----------------------|--------|
| F-01 | write→read round-trip UTF-8 con acentos; creación de directorios intermedios | "Escrito…(54 B)"; lectura idéntica | ✅ observado |
| F-02 | append conserva contenido previo | "77 B total" | ✅ observado |
| F-03 | list_dir: directorios primero, orden alfabético CI, tamaños | Tabla observada | ✅ observado |
| F-04 | tree con `max_depth` (límite 8 interno, default 4) | Árbol observado | ✅ observado |
| F-05 | search_content literal + `regex:true`, recursivo, límites 500/200 | `ruta:2:  texto` | ✅ observado (literal) |
| F-06 | **REGRESIÓN D-02:** find_files con `*.txt` debe encontrar `filetest.txt` | Hoy: "Sin resultados" (defecto) | ✅ observado (defecto) |
| F-07 | find_files regex válida (`.*\.txt`) funciona | No probado (propuesto) | Propuesto |
| F-08 | replace_in_file: cuenta exacta, `regex` con grupos `$1` | "1 sustitución(es)" | ✅ observado (literal) |
| F-09 | file_info campos (incl. "Oculto/Escritura") | Observado | ✅ observado |
| F-10 | delete: fichero y directorio vacío; **directorio no vacío sin `recursive` → error** (no probado) | Propuesto (no ejecutar sobre datos reales) | Propuesto |
| F-11 | move/copy con `REPLACE_EXISTING` | Propuesto | Propuesto |
| F-12 | read > 2 MB → error "Fichero demasiado grande" | Propuesto | Propuesto |

### S — ShellTool (prioridad 2; ejecutar solo en scratch)
| ID | Comportamiento | Salida observada hoy | Estado |
|----|----------------|----------------------|--------|
| S-01 | `cmd` con exit 0 y stdout capturado | "Exit code: 0 (31 ms)" + stdout | ✅ observado |
| S-02 | `working_dir` respaldado | `dir` en scratch | ✅ observado |
| S-03 | exit ≠ 0 → `Exit code: 1` (no `isError`) | Observado | ✅ observado |
| S-04 | **Mojibake por encoding default** (D-04): `dir` → "nÃºmero"; con `encoding:"UTF-8"` → correcto | ✅ observado (defecto) |
| S-05 | `timeout` → "Timeout: el proceso no terminó…" + salida parcial; proceso terminado | Propuesto (`timeout:1` + `ping -n 5`) | Propuesto |
| S-06 | `merge_stderr:false` → secciones `--- stdout ---` / `--- stderr ---` separadas | Propuesto | Propuesto |
| S-07 | `env` inyectado visible por el comando | Propuesto | Propuesto |
| S-08 | `action:run` sin shell (ej. `java -version`) | Propuesto | Propuesto |
| S-09 | `action:powershell` (`-NoProfile -NonInteractive`) | Propuesto | Propuesto |

### M — MarkdownTool (prioridad 3)
| ID | Comportamiento | Salida observada hoy | Estado |
|----|----------------|----------------------|--------|
| M-01 | to_html: h1 con id, strong, ul, p; plantilla completa con `<style>` | Observado | ✅ observado |
| M-02 | to_text: strips de sintaxis; **tablas quedan literales (Q-02)** | Observado | ✅ observado |
| M-03 | extract_toc: sangría por nivel; **anclas sin acentos (Q-03)** | `#ra-z` | ✅ observado |
| M-04 | extract_links: LINK/IMG/URL | 3 enlaces clasificados | ✅ observado |
| M-05 | summary: contadores + primer párrafo | Observado | ✅ observado |
| M-06 | to_html: tablas, blockquote, `~~~`, hr, imágenes, tachado | Propuesto (parcial) | Propuesto |
| M-07 | `path` (fichero) vs `content` (string) | Propuesto | Propuesto |

### T — SqliteTool (prioridad 3)
| ID | Comportamiento | Salida observada hoy | Estado |
|----|----------------|----------------------|--------|
| T-01 | DDL + INSERT + SELECT con ordenación/filtro | Tabla + "2 fila(s)" | ✅ observado |
| T-02 | `max_rows` agotado → aviso "(límite alcanzado…)" | Propuesto | Propuesto |
| T-03 | list_tables (tablas + vistas) | "productos table" | ✅ observado |
| T-04 | describe_table: PK, notnull, default, índices | Observado | ✅ observado |
| T-05 | list_databases (`.db/.sqlite/.sqlite3`) | "diag.db 8,0 KB" | ✅ observado |
| T-06 | Error SQL → `isError:true` con mensaje del driver | Observado | ✅ observado |
| T-07 | **REAL → "20.0" (Q-04)** — capturar como comportamiento | Observado | ✅ observado |

### E — ExcelTool (prioridad 3)
| ID | Comportamiento | Salida observada hoy | Estado |
|----|----------------|----------------------|--------|
| E-01 | create .xlsx + matriz; "10"→numérico, "true"→bool, "=A1"→fórmula | 6 celdas; B2 "numérico 10" | ✅ observado |
| E-02 | create .xls (HSSF) + lectura | Observado | ✅ observado |
| E-03 | list_sheets con "← activa" | Observado | ✅ observado |
| E-04 | read_sheet: filas iniciales vacías saltadas, truncado 200 | Observado | ✅ observado |
| E-05 | read_range A1:B3; cell_info (tipo/estilo); write_cell + releído | Observado | ✅ observado |
| E-06 | find: CI sí ("beta"∋"Beta"), **acentos NO (Q-01)** | Observado | ✅ observado |
| E-07 | create sobre existente sin `overwrite` → error claro | Observado | ✅ observado |
| E-08 | write_range; info (metadatos core); include_formulas | Propuesto | Propuesto |
| E-09 | Celda con fórmula: valor calculado vs `include_formulas:true` | Propuesto | Propuesto |
| E-10 | `max_rows` truncado en hoja grande | Propuesto | Propuesto |

### W — WordTool (prioridad 3)
| ID | Comportamiento | Salida observada hoy | Estado |
|----|----------------|----------------------|--------|
| W-01 | create .docx: título Heading1 + párrafos | Observado | ✅ observado |
| W-02 | extract_text completo/truncado (max_chars) | Observado | ✅ observado |
| W-03 | list_sections con estilos | "1 Heading1 / 2 Normal…" | ✅ observado |
| W-04 | search en párrafos (CI, contexto 80) | "párr.2 …" | ✅ observado |
| W-05 | replace_text: cuenta + persistencia | "1 sustitución(es)" | ✅ observado |
| W-06 | append_text con estilo | "Añadidos 1 párrafo(s)" | ✅ observado |
| W-07 | create .doc → `UnsupportedOperationException` | Observado | ✅ observado |
| W-08 | read_tables (.docx) con celdas truncadas a 40 | Propuesto | Propuesto |
| W-09 | **Lectura `.doc` (HWPF): extract_text/info/list_sections/search** — sin fixture | No observado | Propuesto (requiere fixture .doc) |
| W-10 | replace_text en párrafo multi-run → aplasta runs (Q-05) | Propuesto | Propuesto |

### D — PdfTool (prioridad 3 — **bloqueado por falta de fixtures**)
| ID | Comportamiento | Estado |
|----|----------------|--------|
| D-01 | extract_text completo + rango `page_from/page_to` + truncado `max_chars` | Propuesto (requiere fixture PDF) |
| D-02 | extract_page 1-based; página inexistente → error | Propuesto |
| D-03 | info: metadatos, cifrado, páginas | Propuesto |
| D-04 | list_pages con preview de 100 chars | Propuesto |
| D-05 | search literal/regex + contexto `p.N:M` + límite 200 | Propuesto |
| D-06 | compare: idénticos / diferentes / uno sin texto; `max_diff_lines`; `ignore_case` | Propuesto |
| D-07 | PDF cifrado sin permiso de extracción → error claro | Propuesto |
| D-08 | PDF escaneado (sin capa de texto) → mensaje "posiblemente imagen escaneada" | Propuesto |

> **Dependencias para D-0x y W-09:** fixtures PDF (p.ej. generar con PDFBox en una util de test
> o proveer documentos propios) y un `.doc` antiguo. **Decisión pendiente** sobre su origen.

---

## 6. Cómo se construye y ejecuta

- **Build:** `mvn package` (offline OK: `mvn -o compile` exit 0; dependencias ya en repo local).
  Genera `target/mcp-server.jar` (fat JAR). No hay etapa de tests (`mvn test` no hace nada:
  no existen tests).
- **Ejecutar:** `java -jar target\mcp-server.jar` — bloquea leyendo stdin; termina con EOF.
- **Smoke manual (usado en esta fase):**
  `Get-Content req.jsonl -Encoding UTF8 | java -jar target\mcp-server.jar 2> stderr.log`
- **Entorno requerido:** JDK ≥ 21 (compilado con release 21; probado con JDK 26), Maven 3.9.x,
  Windows 11 (el servidor es portable; varias herramientas asumen Windows en defaults).
- **Datos/entornos:** los tests de ESO solo necesitan un directorio scratch escribible
  (p.ej. `D:\TEMP\Windows\opencode\mcp-diag`) y fixtures sintéticos. Sin servicios externos,
  sin red, sin reloj/aleatoriedad relevantes.

---

## 7. Incertidumbres, contradicciones y decisiones pendientes

### Contradicciones / inconsistencias observadas
1. `Main.java:32` documenta `find_files` como "glob o regex", pero el glob está roto (D-02).
2. `package.json`/`node_modules/uv` no guardan relación aparente con un servidor Java (R-11).
3. El `.gitignore` pertenece a otro proyecto (entradas de extensión VS Code).

### Incertidumbres (Desconocido)
- Propósito de `node_modules/uv`.
- Comportamiento real de `pdf` y de lectura `.doc` (sin fixtures).
- Si el servidor se usa **solo** con un cliente de confianza (harness local) o se expone a
  terceros — condiciona R-01…R-04 y D-01.
- Si el target Java 21 es una decisión firmada o heredada.

### Decisiones tomadas (2026-11-05, bajo discreción delegada por el usuario)

| # | Decisión | Resolución | Justificación |
|---|----------|------------|---------------|
| **DEC-1** | D-01 (crash por params malformados) | **Corregir en el cambio #1**, inmediatamente después de congelar specs, con tests de regresión P-09/P-10 | Es robustez del núcleo (DoS trivial); corregirse fuera del flujo OpenSpec saltaría el proceso que estamos adoptando |
| **DEC-2** | D-02 (glob `find_files`) | **Corregir en el cambio #1** (mismo fix, test F-06) | La intención de glob está documentada en `Main.java:32`; el fix es de 2 líneas y reduce la superficie de defectos antes de escribir specs |
| **DEC-3** | Quirks Q-01…Q-05 | **Congelar como comportamiento actual** en las specs | Son semánticas legítimas (case-insensitive sin folding de acentos, etc.); cambiarlas es una decisión de producto que se hará en cambios posteriores explícitos, no por defecto |
| **DEC-4** | Alcance de `shell` | **Dev-only, riesgo documentado en la spec** (sin allow-list) | Herramienta de desarrollo local del usuario; añadir allow-list ahora añade complejidad sin amenaza concreta; la spec dejará explícito el riesgo R-01/R-04 |
| **DEC-5** | Estrategia de tests | **JUnit 5 (jupiter 5.11.0) + maven-surefire-plugin 3.2.5** | Ambos verificados presentes en el repositorio Maven local (build offline OK); alternativa stdio descartada por no ser mantenible |
| **DEC-6** | Fixtures PDF / .doc | **PDF: sintéticos generados con PDFBox** (ya es dependencia). **.doc: no se puede crear con POI** (HWPF es solo lectura); si el usuario aporta un `.doc` real se cubre W-09; si no, W-09 queda "no automatizable, verificación manual" | Sintéticos = reproducibles y sin datos reales; POI no soporta escritura de `.doc` |
| **DEC-7** | `node_modules/uv` + `package.json` | **Mantener por ahora; no eliminar sin más información** | La eliminación es destructiva y de valor cero (ya está gitignored); se revisará si el usuario confirma que es residuo |
| **DEC-8** | Commit base | **Sí: commit del estado actual antes de cualquier cambio** | Mitiga R-08 (todo el árbol estaba untracked) |

> Las specs de la fase 3 distinguirán "comportamiento observado" (línea base) de "requisito
> aprobado" (decisiones anteriores + aprobaciones futuras). Los fixes DEC-1/DEC-2 son el **cambio #1**
> del flujo OpenSpec, no una excepción al proceso.

---

## 8. Plan para las fases siguientes

1. **Fase 2 (setup):** definir en `openspec/config.yaml` el `context` (Windows-first, Java 21,
   stdio, logs solo en stderr, fixtures sintéticos en scratch) y convenciones de artifacts
   (español, IDs de specs por herramienta). Documentar cómo ejecutar la línea base de tests.
2. **Fase 3 (specs):** crear specs iniciales desde este diagnóstico, una por capacidad:
   `protocolo-mcp`, `json-util`, `file`, `shell`, `markdown`, `sqlite`, `pdf`, `excel`, `word`,
   `seguridad-y-limites`. Cada requirement cita evidencia (sección 2) y señala quirks congelados
   (sección 3) vs requisitos pendientes de aprobación (§7).
3. **Fase 4 (workflow):** definir el flujo de cambios: aprobación previa, tests de caracterización
   antes/después, análisis de diff, verificación por evidencia (p.ej. los tests P-09/P-10/F-06
   como puerta de salida de los fixes D-01/D-02).
4. **Fase 5 (validación):** comprobar entregables, riesgos cubiertos, y que los tests de
   caracterización ejecutados contra el código final coincidan con la línea base (salvo los
   cambios aprobados).

**Orden de trabajo (confirmado con las decisiones §7):**
1. **Commit base** (DEC-8) — hecho 2026-11-05.
2. **Fase 2 (setup):** config, convenciones, línea base de tests.
3. **Fase 3 (specs):** capacidades del §8 con evidencia y quirks congelados.
4. **Cambio #1 (OpenSpec):** infraestructura de tests JUnit 5 + fixes D-01/D-02 con
   regresiones P-09/P-10/F-06 + suite de protocolo/JsonUtil (§5-P, §5-J).
5. **Suite completa §5** por herramientas (F, S, M, T, E, W, D), con fixtures sintéticos.
6. **Fase 4 (workflow) y Fase 5 (validación).**

---

## Anexo A — Evidencia de la ejecución (extractos)

**Crash D-01 (stderr-robust.log):**
```
Exception in thread "main" java.lang.ClassCastException:
  class java.util.ArrayList cannot be cast to class java.util.Map
  at com.example.mcp.McpServer.handleToolsCall(McpServer.java:141)
  at com.example.mcp.McpServer.handleMessage(McpServer.java:102)
  at com.example.mcp.McpServer.run(McpServer.java:59)
  at com.example.mcp.Main.main(Main.java:46)
```
Exit code 1; los mensajes `id:3,4,5` de la misma sesión no recibieron respuesta.

**D-02 glob (req-find.jsonl):**
```
ID 1  pattern="filetest" → "1 resultado(s)"  (FILE  …\sub\filetest.txt)
ID 2  pattern="*.txt"    → "Sin resultados para «*.txt»"
ID 3  pattern="*"        → "Sin resultados para «*»"
ID 4  regex="*.txt"      → isError:true "Dangling meta character '*' near index 0"
```

**D-04 mojibake (req-batch2 ID 16, `action:cmd, command:"dir"`):**
```
 El volumen de la unidad D es Datos
 El nÃºmero de serie del volumen es: 5BED-29E0
```

**Q-01 acentos (req-exfind.jsonl):**
```
pattern="Álfa" → 1 coincidencia(s)  (A2  Álfa)
pattern="alfa" → Sin coincidencias
pattern="beta" → 1 coincidencia(s)  (A3  Beta)   ← case-insensitive sí
```

**Q-03 anclas (req-batch1 ID 4):**
```
- [Raíz](#ra-z)
  - [Sección A](#secci-n-a)
```

**P10 trailing garbage (req-robust2.jsonl):**
```
ID 4  `{"jsonrpc":"2.0","id":4,"method":"echo"} trailing garbage`
      → error -32601 "Método no soportado: echo"  (aceptado, no rechazado)
```

**Q-04 sqlite REAL (req-batch1 ID 18):**
```
id  nombre  precio
3   Gamma   30.25
2   Beta    20.0
```

*Fin del diagnóstico. Fase 1 cerrada el 2026-11-05 con aprobación (discreción delegada
para las decisiones §7).*
