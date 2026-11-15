package com.example.mcp.tools;

import com.example.mcp.ExternalProcess;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.imageio.ImageIO;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Herramienta ocr (spec ocr) — esqueleto, 'available' y 'image'.
 *
 * <p>Los tests son verdes en cualquier máquina: las rutas de validación y de
 * error no requieren el motor; los happy-paths de OCR están guardados por
 * {@code @EnabledOnOs(WINDOWS)} + {@code assumeTrue(isOcrAvailable())} con
 * fixtures sintéticos en {@code @TempDir} (design D5).
 */
class OcrToolTest {

    private final OcrTool tool = new OcrTool();

    @TempDir
    Path tmp;

    @Test
    @DisplayName("inputSchema: solo expone las acciones de lectura image/pdf/available")
    void inputSchemaSoloAccionesLectura() {
        assertEquals("ocr", tool.name());
        Map<String, Object> schema = tool.inputSchema();
        assertEquals("object", schema.get("type"));

        @SuppressWarnings("unchecked")
        Map<String, Object> props = (Map<String, Object>) schema.get("properties");
        @SuppressWarnings("unchecked")
        Map<String, Object> action = (Map<String, Object>) props.get("action");
        @SuppressWarnings("unchecked")
        List<String> acciones = (List<String>) action.get("enum");

        assertEquals(List.of("image", "pdf", "available"), acciones,
            "solo acciones de lectura (spec ocr «Solo lectura»); propiedades: " + props.keySet());
        assertEquals(List.of("action"), schema.get("required"), "solo 'action' es requerido");
    }

    @Test
    @DisplayName("available: no lanza excepción no controlada aunque el motor no cargue")
    void availableSinExcepcionNoControlada() {
        Object r;
        try {
            r = tool.execute(Map.of("action", "available"));
        } catch (RuntimeException e) {
            // Motor no cargado / SO no soportado: debe ser un error CONTROLADO con
            // mensaje claro (spec ocr «motor no disponible», design D3). Si escapara
            // un Error (p. ej. UnsatisfiedLinkError), este test fallaría.
            assertNotNull(e.getMessage(), "el error debe tener mensaje claro: " + e);
            assertFalse(e.getMessage().isBlank(), "el error debe tener mensaje claro: " + e);
            return;
        }
        // Motor disponible: indica disponibilidad e idiomas (spec ocr «motor disponible»)
        String out = (String) r;
        assertTrue(out.contains("DISPONIBLE"), out);
        assertTrue(out.contains("Idiomas"), out);
    }

    @Test
    @DisplayName("falta 'action' → error claro")
    void faltaAction() {
        var e = assertThrows(IllegalArgumentException.class, () -> tool.execute(Map.of()));
        assertTrue(e.getMessage().contains("action"), e.getMessage());
    }

    @Test
    @DisplayName("acción desconocida → error claro con las acciones válidas")
    void accionDesconocida() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "borrar")));
        assertTrue(e.getMessage().contains("image") && e.getMessage().contains("available"), e.getMessage());
    }

    // -------------------------------------------------------------------------
    // Acción 'image' (tarea 3.1)
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("image: ruta inexistente → isError indicando la ruta")
    void imageRutaInexistente() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "image", "path", tmp.resolve("no-existe.png").toString())));
        assertTrue(e.getMessage().contains("no-existe.png"), e.getMessage());
    }

    @Test
    @DisplayName("image: entrada no imagen → isError indicando que no es una imagen válida")
    void imageEntradaNoImagen() throws IOException {
        Path p = tmp.resolve("no-imagen.txt");
        Files.writeString(p, "esto no es una imagen");
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "image", "path", p.toString())));
        assertTrue(e.getMessage().contains("no es una imagen válida"), e.getMessage());
    }

    @Test
    @DisplayName("image: 'max_chars' < 1 → error claro")
    void imageMaxCharsInvalido() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "image", "path", "x.png", "max_chars", 0)));
        assertTrue(e.getMessage().contains("max_chars"), e.getMessage());
    }

    @EnabledOnOs(OS.WINDOWS)
    @Test
    @DisplayName("image: imagen sintética (Java2D, texto conocido) → texto reconocido (assert tolerante)")
    void imageReconoceTexto() throws IOException {
        assumeTrue(isOcrAvailable(), "motor OCR no disponible en esta máquina");
        Path img = tmp.resolve("texto.png");
        writeTextImage(img, "Hello OCR World 1234", 1400, 320, 90);

        String out = tool.execute(Map.of("action", "image", "path", img.toString()));
        String lower = out.toLowerCase(Locale.ROOT);
        // Asserts tolerantes (design D5): el OCR es no determinista; se valida la parte
        // estable del texto (p. ej. "Hello" puede reconocerse como "Helio").
        assertTrue(lower.contains("world"), "texto reconocido (tolerante): " + out);
        assertTrue(lower.contains("1234"), "texto reconocido (tolerante): " + out);
    }

    @EnabledOnOs(OS.WINDOWS)
    @Test
    @DisplayName("image: texto reconocido > max_chars → salida truncada con aviso explícito")
    void imageTruncadoConAviso() throws IOException {
        assumeTrue(isOcrAvailable(), "motor OCR no disponible en esta máquina");
        StringBuilder frase = new StringBuilder();
        for (int i = 1; i <= 12; i++)
            frase.append("Linea ").append(i).append(": reconocimiento optico de caracteres numero ").append(i).append(" ");
        Path img = tmp.resolve("larga.png");
        writeTextLinesImage(img, frase.toString().strip(), 1800, 1600, 44);

        String out = tool.execute(Map.of(
            "action", "image", "path", img.toString(), "max_chars", 100));
        assertTrue(out.contains("truncad"), "aviso explícito del límite: " + out);
        assertFalse(out.toLowerCase(Locale.ROOT).contains("linea 12"),
            "la cola del texto no debe aparecer tras el truncado: " + out);
    }

    // -------------------------------------------------------------------------
    // Acción 'pdf' (tarea 4.1)
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("pdf: ruta inexistente → isError indicando la ruta")
    void pdfRutaInexistente() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "pdf", "path", tmp.resolve("no-existe.pdf").toString())));
        assertTrue(e.getMessage().contains("no-existe.pdf"), e.getMessage());
    }

    @Test
    @DisplayName("pdf: page_from fuera de rango → isError indicando el total de páginas")
    void pdfPageFromFueraDeRango() throws IOException {
        Path p = tmp.resolve("3pag.pdf");
        writePdfWithText(p, "pagina uno", "pagina dos", "pagina tres");
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "pdf", "path", p.toString(), "page_from", 5)));
        assertTrue(e.getMessage().contains("3 páginas"), e.getMessage());
    }

    @Test
    @DisplayName("pdf: page_to fuera de rango → isError indicando el total de páginas")
    void pdfPageToFueraDeRango() throws IOException {
        Path p = tmp.resolve("2pag.pdf");
        writePdfWithText(p, "pagina uno", "pagina dos");
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "pdf", "path", p.toString(), "page_to", 9)));
        assertTrue(e.getMessage().contains("2 páginas"), e.getMessage());
    }

    @Test
    @DisplayName("pdf: page_from > page_to → error claro")
    void pdfRangoInvertido() throws IOException {
        Path p = tmp.resolve("2pag-bis.pdf");
        writePdfWithText(p, "pagina uno", "pagina dos");
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of(
                "action", "pdf", "path", p.toString(),
                "page_from", 2, "page_to", 1)));
        assertTrue(e.getMessage().contains("page_from"), e.getMessage());
    }

    @Test
    @DisplayName("pdf: PDF cifrado sin permiso de extracción → isError indicando la protección")
    void pdfCifradoSinPermiso() throws IOException {
        Path p = tmp.resolve("protegido.pdf");
        try (PDDocument doc = new PDDocument()) {
            doc.addPage(new PDPage());
            // protegido con contraseña y sin permiso de extraer contenido
            AccessPermission perms = new AccessPermission();
            perms.setCanPrint(true);
            doc.protect(new StandardProtectionPolicy("user", "owner", perms));
            doc.save(p.toString());
        }
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "pdf", "path", p.toString())));
        assertTrue(e.getMessage().toLowerCase(Locale.ROOT).contains("contraseña"), e.getMessage());
    }

    @EnabledOnOs(OS.WINDOWS)
    @Test
    @DisplayName("pdf: PDF sintético de 2 páginas → texto de cada página con su número (assert tolerante)")
    void pdfReconoceTexto() throws IOException {
        assumeTrue(isOcrAvailable(), "motor OCR no disponible en esta máquina");
        Path p = tmp.resolve("texto.pdf");
        writePdfWithText(p, "Zebra Quick 9876", "Fox Trot 555");

        String out = tool.execute(Map.of("action", "pdf", "path", p.toString()));
        String lower = out.toLowerCase(Locale.ROOT);
        assertTrue(lower.contains("página 1 de 2"), "número de página 1: " + out);
        assertTrue(lower.contains("página 2 de 2"), "número de página 2: " + out);
        assertTrue(lower.contains("quick"), "texto reconocido (tolerante): " + out);
        assertTrue(lower.contains("9876"), "texto reconocido (tolerante): " + out);
    }

    @EnabledOnOs(OS.WINDOWS)
    @Test
    @DisplayName("pdf: rango page_from/page_to → solo se devuelven esas páginas")
    void pdfRangoPaginas() throws IOException {
        assumeTrue(isOcrAvailable(), "motor OCR no disponible en esta máquina");
        Path p = tmp.resolve("rango.pdf");
        writePdfWithText(p, "Alfa Romeo 111", "Bravo Hotel 222");

        String out = tool.execute(Map.of(
            "action", "pdf", "path", p.toString(), "page_from", 2, "page_to", 2));
        String lower = out.toLowerCase(Locale.ROOT);
        assertTrue(lower.contains("página 2 de 2"), out);
        assertFalse(lower.contains("página 1 de 2"), "la pág. 1 no debe aparecer: " + out);
        assertFalse(lower.contains("alfa"), "el texto de la pág. 1 no debe aparecer: " + out);
        assertTrue(lower.contains("bravo") || lower.contains("222"), "texto de la pág. 2 (tolerante): " + out);
    }

    // -------------------------------------------------------------------------
    // Seama ocrRunner (fix-ocr-spec-alignment): idiomas reales, timeout y limpieza
    // -------------------------------------------------------------------------

    @AfterEach
    void restauraOcrRunner() {
        OcrTool.ocrRunner = (argv, timeoutMs) -> ExternalProcess.run(argv, timeoutMs, null);
    }

    @Test
    @DisplayName("available (seama): --list-langs → lista los idiomas instalados (eng, spa)")
    void availableListaIdiomasReales() {
        OcrTool.ocrRunner = mockRunner(
            "tesseract v5.3.4",
            "List of available languages in \"C:\\tessdata\":\neng\nspa\n");
        String out = tool.execute(Map.of("action", "available"));
        assertTrue(out.contains("DISPONIBLE"), out);
        assertTrue(out.contains("eng"), out);
        assertTrue(out.contains("spa"), out);
        assertFalse(out.contains("(ninguno reportado)"), out);
    }

    @Test
    @DisplayName("available (seama): --list-langs sin idiomas → «(ninguno reportado)»")
    void availableSinIdiomasReportados() {
        OcrTool.ocrRunner = mockRunner(
            "tesseract v5.3.4",
            "List of available languages in \"C:\\tessdata\":\n");
        String out = tool.execute(Map.of("action", "available"));
        assertTrue(out.contains("DISPONIBLE"), out);
        assertTrue(out.contains("(ninguno reportado)"), out);
    }

    @Test
    @DisplayName("available (seama): binario ausente (IOException) → error claro invariable")
    void availableMotorAusenteSeama() {
        OcrTool.ocrRunner = (argv, timeoutMs) -> {
            throw new IOException("tesseract no encontrado");
        };
        var e = assertThrows(IllegalStateException.class,
            () -> tool.execute(Map.of("action", "available")));
        assertTrue(e.getMessage().contains("Motor OCR no disponible"), e.getMessage());
    }

    @Test
    @DisplayName("image (seama): timeout del motor → isError «Timeout de OCR (120 s)»")
    void imageTimeoutMotor() throws IOException {
        Path img = tmp.resolve("timeout.png");
        writeTextImage(img, "Hello OCR World 1234", 800, 200, 60);
        OcrTool.ocrRunner = (argv, timeoutMs) -> {
            assertEquals(OcrTool.OCR_TIMEOUT_S * 1000L, timeoutMs,
                "el OCR debe ejecutarse con el timeout acotado OCR_TIMEOUT_S");
            return new ExternalProcess.Result(-1, "", "", true);
        };
        var e = assertThrows(IllegalStateException.class,
            () -> tool.execute(Map.of("action", "image", "path", img.toString())));
        assertTrue(e.getMessage().contains("Timeout de OCR (120 s)"), e.getMessage());
    }

    @Test
    @DisplayName("pdf (seama): éxito → sin ficheros ocr-*.png nuevos en el temp (D5)")
    void pdfExitoLimpiaTemporal() throws IOException {
        Path p = tmp.resolve("exito.pdf");
        writePdfWithText(p, "Zebra Quick 9876", "Fox Trot 555");
        List<Path> antes = ocrTemporales();
        OcrTool.ocrRunner = (argv, timeoutMs) ->
            new ExternalProcess.Result(0, "texto de la página\n", "", false);
        String out = tool.execute(Map.of("action", "pdf", "path", p.toString()));
        String lower = out.toLowerCase(Locale.ROOT);
        assertTrue(lower.contains("página 1 de 2"), out);
        assertTrue(lower.contains("página 2 de 2"), out);
        assertEquals(antes, ocrTemporales(), "no debe quedar ningún PNG temporal de OCR");
    }

    @Test
    @DisplayName("pdf (seama): timeout del motor → isError y el PNG temporal se elimina igualmente")
    void pdfTimeoutLimpiaTemporal() throws IOException {
        Path p = tmp.resolve("timeout.pdf");
        writePdfWithText(p, "Zebra Quick 9876");
        List<Path> antes = ocrTemporales();
        OcrTool.ocrRunner = (argv, timeoutMs) -> new ExternalProcess.Result(-1, "", "", true);
        var e = assertThrows(IllegalStateException.class,
            () -> tool.execute(Map.of("action", "pdf", "path", p.toString())));
        assertTrue(e.getMessage().contains("Timeout de OCR (120 s)"), e.getMessage());
        assertEquals(antes, ocrTemporales(), "el PNG temporal debe eliminarse incluso con timeout");
    }

    // -------------------------------------------------------------------------
    // Fixtures sintéticos (Java2D / PDFBox) en @TempDir — sin red, sin datos reales
    // -------------------------------------------------------------------------

    /** Runner falso: --version responde disponible; --list-langs devuelve la lista dada. */
    private static OcrTool.OcrRunner mockRunner(String versionOut, String listLangsOut) {
        return (argv, timeoutMs) -> argv.size() > 1 && argv.get(1).equals("--list-langs")
            ? new ExternalProcess.Result(0, listLangsOut, "", false)
            : new ExternalProcess.Result(0, versionOut, "", false);
    }

    /** Ficheros ocr-*.png del directorio temporal del sistema (afirma la limpieza, D5). */
    private static List<Path> ocrTemporales() throws IOException {
        Path dir = Path.of(System.getProperty("java.io.tmpdir"));
        try (var s = Files.list(dir)) {
            return s.filter(f -> {
                String n = f.getFileName().toString();
                return n.startsWith("ocr-") && n.endsWith(".png");
            }).sorted().toList();
        }
    }

    /** Crea un PDF (PDFBox) con una página por texto, fuente Helvetica 40 pt. */
    private static void writePdfWithText(Path p, String... pageTexts) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            for (String text : pageTexts) {
                PDPage page = new PDPage(PDRectangle.A4);
                doc.addPage(page);
                PDPageContentStream cs = new PDPageContentStream(doc, page);
                cs.beginText();
                cs.setFont(font, 40);
                cs.newLineAtOffset(80, 750);
                cs.showText(text);
                cs.endText();
                cs.close();
            }
            doc.save(p.toString());
        }
    }

    /** Renderiza un texto de una línea en blanco sobre fondo negro (alta legibilidad OCR). */
    private static void writeTextImage(Path img, String text, int w, int h, int fontSize) throws IOException {
        BufferedImage b = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = b.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, w, h);
        g.setColor(Color.BLACK);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, fontSize));
        g.drawString(text, 40, h / 2 + fontSize / 3);
        g.dispose();
        ImageIO.write(b, "png", img.toFile());
    }

    /** Renderiza un texto largo en varias líneas (para probar el truncado por max_chars). */
    private static void writeTextLinesImage(Path img, String text, int w, int h, int fontSize) throws IOException {
        BufferedImage b = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = b.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, w, h);
        g.setColor(Color.BLACK);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, fontSize));
        var fm = g.getFontMetrics();
        int maxW = w - 100, y = 60, gap = (int) (fontSize * 1.7);
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            if (line.length() > 0 && fm.stringWidth(line + " " + word) > maxW) {
                g.drawString(line.toString(), 50, y);
                y += gap;
                line.setLength(0);
            }
            line.append(line.length() > 0 ? " " + word : word);
        }
        if (line.length() > 0) g.drawString(line.toString(), 50, y);
        g.dispose();
        ImageIO.write(b, "png", img.toFile());
    }

    /** Verifica si el motor OCR delegado (tesseract) está disponible en el PATH. */
    private static boolean isOcrAvailable() {
        try {
            ProcessBuilder pb = new ProcessBuilder("tesseract", "--version");
            pb.redirectErrorStream(true);
            Process proc = pb.start();
            proc.waitFor();
            return proc.exitValue() == 0;
        } catch (Throwable t) {
            return false;
        }
    }
}
