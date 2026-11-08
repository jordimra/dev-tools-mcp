# Tasks

> Protocolo (operations/apply de `openspec/config.yaml`): ejecutar `mvn test` tras cada tarea y no avanzar con tests rojos; resúmenes de tests concisos (pasados/fallados + salida relevante). Tests: JUnit 5 en `src/test/java/com/example/mcp/`, fixtures sintéticos en `@TempDir`, sin red, sin datos reales del usuario.

## 1. Dependencia FastOCR y build offline (design D1)

- [x] 1.1 [APROBACIÓN] Validar con el usuario el modo de provisionar FastOCR para el build offline (precachear en el repo Maven local vs. relajar «solo dependencias del repo local») y dejar la decisión registrada en design D1. Verificación: decisión documentada y confirmada por el usuario. ✅ Aprobado (2026-11-08): precachear en el repo local; restricción offline mantenida.
- [x] 1.2 Añadir a `pom.xml` el repositorio JitPack y la dependencia `com.github.andrestubbe:FastOCR:0.1.2`; resolverla una vez (requiere red) para dejarla en el repo local, y verificar que `mvn -o package` (build offline) sigue siendo exitoso con FastOCR resuelto del repo local. Verificación: build offline verde y el artefacto presente en `~/.m2`. ✅ `mvn -o package` BUILD SUCCESS (178 tests / 0 fallos); `FastOCR-0.1.2.jar` (con `fastocr.dll`) en `~/.m2`. Baseline `MavenToolTest.pomOwnProject` actualizada 6→7 dependencias (declarado en design D1).

## 2. Esqueleto de `ocr` y acción `available` (design D3/D4)

- [x] 2.1 Crear `OcrTool implements Tool` (name `ocr`, `inputSchema` con las acciones `image`/`pdf`/`available`, helpers `required`/`num`/`bool`) y registrarla en `Main.java`; implementar `available` con `isOcrAvailable()`/`getSupportedLanguages()` capturando `Throwable` → `isError` claro. Tests: `inputSchema` solo expone `image`/`pdf`/`available` y `available` no lanza excepción no controlada aunque el motor no cargue. Verificación: `mvn test` verde y `tools/list` incluye `ocr` (smoke JSONL). ✅ `mvn test` 182/182 verde; smoke: 26 herramientas incl. `ocr`. Nota: helper `bool` omitido (sin parámetros booleanos en la spec ocr; evitado código muerto).

## 3. Acción `image` (design D2/D3)

- [x] 3.1 Implementar `image` (OCR de un fichero de imagen vía FastOCR `read(File)`, validación de ruta/existe/legible/no-imagen, `lang` opcional, `max_chars` 100 000 con aviso). Tests: ruta inexistente → `isError` con la ruta; entrada no imagen → `isError`; `max_chars` truncado con aviso; y, con `@EnabledOnOs(OS.WINDOWS)` + `assumeTrue(isOcrAvailable())`, imagen sintética renderizada con Java2D con texto conocido → texto reconocido (assert tolerante). Verificación: `mvn test` verde. ✅ 187/187 verde; OCR real validado sobre imagen sintética (motor `en` disponible). Nota: assert tolerante sobre «world»/«1234» (el OCR leyó «Hello» como «Helio»: no determinismo esperado, design D5).

## 4. Acción `pdf` (design D2)

- [x] 4.1 Implementar `pdf` (renderizar cada página a `BufferedImage` con PDFBox `renderImageWithDPI(dpi=300)` y aplicar FastOCR; rango `page_from`/`page_to` 1-based; `checkNotEncrypted`; `max_chars` global sobre el texto concatenado). Tests: rango de páginas; `page_from`/`page_to` fuera de rango → `isError` indicando el total; PDF cifrado sin permiso → `isError`; y, con `@EnabledOnOs(OS.WINDOWS)` + `assumeTrue(isOcrAvailable())`, PDF sintético con texto → texto reconocido (assert tolerante). Verificación: `mvn test` verde. ✅ 194/194 verde; OCR real validado sobre PDF sintético de 2 páginas (rango + numeración). Nota: el PDFBox 3.0.2 del repo local es un build empresarial con layout 1.8.x (`PDPage`/`PDPageContentStream` en `org.apache.pdfbox.pdmodel`, `protect(StandardProtectionPolicy)`, sin `EncryptionAlgorithm`); OcrTool usa solo APIs comunes a ambos layouts; el caso cifrado se cubre vía protección con contraseña (mensaje «protegido con contraseña»).

## 5. Integración y verificación final

- [x] 5.1 Smoke de integración: `mvn package` y sesión JSONL (initialize, `tools/list` con las 26 herramientas y sus `inputSchema`, `ocr available`, `ocr image` sobre una imagen sintética, `ocr pdf` sobre un PDF sintético, y `tools/call` con `arguments` no-objeto → `-32602` y sesión viva), verificando que stdout solo contiene JSON-RPC válido y los logs van a stderr. Verificación: stdout solo JSON-RPC y los casos de error respondidos según las specs. ✅ 7/7 respuestas JSON-RPC válidas: initialize OK; 26 herramientas; `available` DISPONIBLE; `image` → «Zebra Smoke Test 42»; `pdf` → «PDF Smoke 7890» (página 1 de 1); `arguments` no-objeto → -32602; `ping` → sesión viva. Logs solo en stderr. Artefactos: `D:\TEMP\Windows\opencode\smoke-51\` (req.jsonl, stdout.log, stderr.log).
- [x] 5.2 [APROBACIÓN] Verificación manual del OCR real (elegir con el usuario el idioma y los ficheros): ejecutar `ocr image` y `ocr pdf` sobre una imagen y un PDF reales, comprobando que el texto reconocido es coherente con el contenido, que el límite `max_chars` y los errores de SO/idioma se comportan según las specs; registrar el resultado en la rama de revisión. Verificación: resultado de la verificación documentado y aprobado por el usuario. ✅ Aprobado (2026-11-08): idioma `en`, ficheros desde `diagnostico-inicial.md`; OCR real correcto en imagen y PDF, `max_chars` y errores según specs; informe en `verificacion-5.2.md`; registrado en rama `review/add-ocr-tool`.

## Workflow follow-up

- Archivar el change tras la revisión (`openspec archive add-ocr-tool`), aplicando la guía de archive de `openspec/config.yaml`: comprobar que la línea base de caracterización sigue coincidiendo con el código salvo los cambios aprobados por este change, y resumir el resultado.
