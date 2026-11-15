# Tareas — fix-ocr-spec-alignment

- [ ] 1.1 Idiomas reales: `available` consulta `tesseract --list-langs` vía
      `ExternalProcess` (seama `ocrRunner`, D3) y lista los instalados
      (parsing D4); sin lista → «(ninguno reportado)». Test en
      `OcrToolTest` (lista eng/spa; lista vacía; motor ausente → `isError`
      invariable).
- [ ] 1.2 Timeout de OCR: ejecución de `tesseract` (imagen y PDF) limitada a
      `OCR_TIMEOUT_S` (120 s) con `isError` claro al exceder. Test: `ocrRunner`
      que devuelve `timedOut:true` → mensaje de timeout y servidor intacto.
- [ ] 1.3 Limpieza del temporal: el PNG de cada página se elimina en `finally`
      (D5). Test: PDF sintético PDFBox + `ocrRunner` de éxito → sin ficheros
      `ocr-*.png` nuevos en el temp.
- [ ] 1.4 `mvn -o test` verde (suite completa; resumen pasados/fallados). Si
      `tesseract` está instalado en la máquina, verificación manual de
      `ocr available` (opcional; se documenta el resultado).
