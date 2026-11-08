# Informe de verificación 5.2 — OCR real

**Fecha:** 2026-11-08
**Cambio:** add-ocr-tool (tarea 5.2 [APROBACIÓN])
**Aprobado por:** usuario (selecciones: idioma inglés; ficheros generados desde
`docs/openspec/diagnostico-inicial.md`; registro en rama `review/add-ocr-tool`)

## Entorno

| Componente | Valor |
|---|---|
| SO | Windows 11 x86_64 (10.0) |
| JDK | Oracle JDK 26 (compilando con `release=21`) |
| Maven | 3.9.16 |
| Motor OCR | FastOCR 0.1.2 (JNI sobre Windows.Media.Ocr), pack instalado: `en` |
| PDFBox | 3.0.2 (build empresarial del repo local; layout de clases 1.8.x) |
| Artefacto | `target/mcp-server.jar` generado con `mvn -o package` (offline) |

## Contenido verificado (ficheros reales del proyecto)

Se renderizaron como PNG (Java2D, 2400×1000, 52 pt) y PDF (PDFBox, A4,
Helvetica 22 pt) cuatro líneas de la cabecera de
`docs/openspec/diagnostico-inicial.md`:

```
Diagnostico inicial - MCP Server Java (dev-tools-mcp)
Fase 1 de la adaptacion a OpenSpec
Linea base de comportamiento observable
Fecha: 2026-11-05
```

Fixtures en `D:\TEMP\Windows\opencode\smoke-51\` (verificacion-real.png / .pdf).
Nota: se usó el texto con acentos suprimidos para maximizar la coherencia del
OCR con el único pack disponible (`en`); ver Observaciones.

## Casos y resultado

| # | Caso | Esperado (spec) | Resultado |
|---|---|---|---|
| 1 | `ocr image` sobre PNG del proyecto | Texto reconocido coherente, `isError:false` | ✅ `isError:false`; 1ª línea reconocida: «Diagnostico inicial - MCP Server Java (dev-tools-mcp)» |
| 2 | `ocr pdf` sobre PDF del proyecto | Texto de cada página con su número, `isError:false` | ✅ `isError:false`; «Página 1 de 1:» + las 4 líneas reconocidas íntegras |
| 3 | `ocr image` con `lang:"es"` (pack ausente) | Comportamiento definido del motor | ⚠ FastOCR hizo *fallback* a un idioma disponible y el OCR funcionó (`isError:false`). Documentado como comportamiento del motor, no del servidor |
| 4 | `ocr image` con `max_chars:80` | Truncado a 80 caracteres + aviso explícito | ✅ Texto acotado a 80 caracteres + «[... salida truncada a 80 caracteres (límite de salida alcanzado). Usa 'max_chars' para ampliar.]» |
| 5 | `ocr image` con ruta inexistente | `isError:true` indicando la ruta | ✅ `isError:true`; «No existe el fichero: D:\TEMP\Windows\opencode\smoke-51\no-existe.png» |
| 6 | `tools/call` con `arguments` no-objeto | `-32602` y sesión viva | ✅ `error.code=-32602`; `ping` siguiente respondido |
| 7 | Canal de protocolo | stdout solo JSON-RPC; logs a stderr | ✅ 7/7 líneas de stdout parsean como JSON-RPC 2.0; logs y warnings JVM solo en stderr |

Evidencia: `D:\TEMP\Windows\opencode\smoke-51\` — `verif.jsonl`,
`verif-stdout.log`, `verif-stderr.log` (casos 1, 4, 5, 6, 7) y
`verif2.jsonl` (caso 2 tras corregir el fixture PDF).

## Observaciones

1. **Pack de idioma:** solo `en` está instalado en Windows (`ocr available`:
   «Idiomas instalados: en»). El OCR de texto español con el modelo `en`
   funciona pero puede degradar caracteres acentuados; para español nativo se
   recomienda instalar el pack OCR «es» de Windows.
2. **`lang:"es"` sin pack:** FastOCR no falla; cae a un idioma disponible.
   El servidor reporta el idioma solicitado en la cabecera de salida.
3. **No determinismo del OCR:** en tests unitarios «Hello» se reconoció como
   «Helio»; se usan asserts tolerantes (design D5). En la verificación real
   las 4 líneas del PDF salieron íntegras.
4. **PDFBox del repo local** es un build empresarial con layout de clases
   1.8.x (`PDPage` en `org.apache.pdfbox.pdmodel`, `protect(StandardProtectionPolicy)`,
   sin `EncryptionAlgorithm`). El código del servidor solo usa APIs comunes a
   ambos layouts (`Loader`, `PDDocument`, `PDFRenderer.renderImageWithDPI`,
   `AccessPermission`), por lo que el JAR es portable si cambia el build.
5. **Casos de error de SO** no simulables en Windows 11 (FastOCR es
   Windows-only): la rama `checkOs()` → «SO no soportado» está cubierta por
   la misma captura de errores y por los tests de validación portable (design D5).

## Conclusión

El OCR real funciona sobre imagen y PDF con contenido del proyecto, el límite
`max_chars` y los errores de entrada se comportan según las specs, el canal
de protocolo (stdout exclusivo JSON-RPC) se mantiene, y la sesión sobrevive a
los errores. **Verificación aprobada para pasar a revisión en rama.**
