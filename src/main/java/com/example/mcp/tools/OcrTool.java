package com.example.mcp.tools;

import com.example.mcp.Tool;
import fastocr.FastOCR;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Herramienta de OCR (reconocimiento óptico de caracteres) sobre FastOCR
 * (com.github.andrestubbe:FastOCR — motor nativo Java/JVM, JNI sobre
 * Windows.Media.Ocr; Windows 10/11 x86_64).
 *
 * <p>Operaciones disponibles (campo "action"):
 * <ul>
 *   <li>{@code image}     — OCR de un fichero de imagen</li>
 *   <li>{@code pdf}       — OCR de un PDF renderizando páginas con PDFBox</li>
 *   <li>{@code available} — disponibilidad del motor e idiomas instalados</li>
 * </ul>
 *
 * <p>Solo lectura: no existe ninguna acción de escritura ni de modificación
 * de ficheros (spec ocr «Solo lectura»).
 *
 * <p>Fallos del motor nativo (SO no soportado, DLL ausente, pack de idioma
 * no instalado) se capturan como {@code Throwable} y se convierten en error
 * claro (isError del servidor) sin interrumpir el proceso del servidor
 * (design D3, R-05). Esta herramienta no escribe en stdout (design D3).
 */
public class OcrTool implements Tool {

    private static final int DEFAULT_MAX_CHARS = 100_000;
    /** Idioma por defecto (design D4): 'en' es el más seguro (pack casi siempre presente). */
    private static final String DEFAULT_LANG = "en";
    /** DPI de renderizado PDF→imagen (design D2; 300 por defecto, Open Question 2). */
    private static final int DEFAULT_DPI = 300;
    /** Extensiones de imagen válidas para la acción 'image' (decodificables por Windows OCR). */
    private static final Set<String> IMAGE_EXTS = Set.of(
        "png", "jpg", "jpeg", "bmp", "gif", "tiff", "tif", "webp", "heif", "heic");

    @Override
    public String name() {
        return "ocr";
    }

    @Override
    public String description() {
        return "OCR (reconocimiento óptico de caracteres) sobre imágenes y PDFs: reconoce el " +
               "texto de un fichero de imagen (image) o de un PDF página a página (pdf), con la " +
               "salida acotada por 'max_chars' (por defecto 100000) y error claro si el motor, " +
               "el SO o el idioma no están disponibles. La acción 'available' informa si el motor " +
               "OCR está disponible y los idiomas instalados. Parámetro 'action': image | pdf | " +
               "available. Solo lectura.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("action", Map.of(
            "type", "string",
            "enum", List.of("image", "pdf", "available"),
            "description", "Operación a realizar (solo lectura)"
        ));
        props.put("path", Map.of(
            "type", "string",
            "description", "Ruta al fichero de imagen (image) o al PDF (pdf)"
        ));
        props.put("lang", Map.of(
            "type", "string",
            "description", "Idioma de reconocimiento (por defecto 'en'; p. ej. 'es' requiere el pack de idioma de Windows instalado)"
        ));
        props.put("page_from", Map.of(
            "type", "integer",
            "description", "Página inicial del rango, 1-based (pdf)"
        ));
        props.put("page_to", Map.of(
            "type", "integer",
            "description", "Página final del rango, 1-based inclusivo (pdf)"
        ));
        props.put("max_chars", Map.of(
            "type", "integer",
            "description", "Límite de caracteres en la salida (por defecto 100000)"
        ));

        return Map.of(
            "type", "object",
            "properties", props,
            "required", List.of("action")
        );
    }

    @Override
    public String execute(Map<String, Object> args) {
        String action = required(args, "action");
        return switch (action) {
            case "image" -> image(args);
            case "pdf"   -> pdf(args);
            case "available" -> available();
            default -> throw new IllegalArgumentException("Acción desconocida: " + action
                + " (acciones disponibles: image, pdf, available — solo lectura)");
        };
    }

    // -------------------------------------------------------------------------
    // Acciones
    // -------------------------------------------------------------------------

    /** image — OCR de un fichero de imagen (spec ocr «Reconocimiento de imagen»). */
    private String image(Map<String, Object> args) {
        String path = required(args, "path");
        String lang = langOrDefault(args);
        int maxChars = maxCharsOrDefault(args);

        File file = new File(path);
        if (!file.exists())  throw new IllegalArgumentException("No existe el fichero: " + path);
        if (!file.isFile())  throw new IllegalArgumentException("No es un fichero: " + path);
        if (!file.canRead()) throw new IllegalArgumentException("Sin permiso de lectura: " + path);
        if (!isImageFile(file))
            throw new IllegalArgumentException("La entrada no es una imagen válida: " + path);

        checkOs(); // el motor se necesita desde aquí (design D4); la validación es portable (design D5)
        String text = ocrRead(file, lang);

        StringBuilder sb = new StringBuilder();
        sb.append("OCR de imagen: ").append(file.getAbsolutePath())
          .append("  |  idioma: ").append(lang).append('\n');
        sb.append("─".repeat(60)).append('\n');
        if (text == null || text.isBlank()) {
            sb.append("[Sin texto reconocido en la imagen.]");
        } else if (text.length() > maxChars) {
            sb.append(text, 0, maxChars);
            sb.append("\n[... salida truncada a ").append(maxChars)
              .append(" caracteres (límite de salida alcanzado). Usa 'max_chars' para ampliar.]");
        } else {
            sb.append(text);
        }
        return sb.toString().stripTrailing();
    }

    /** pdf — OCR de un PDF página a página (spec ocr «Reconocimiento de PDF», design D2). */
    private String pdf(Map<String, Object> args) {
        String path = required(args, "path");
        String lang = langOrDefault(args);
        int maxChars = maxCharsOrDefault(args);

        File file = new File(path);
        if (!file.exists())  throw new IllegalArgumentException("No existe el fichero: " + path);
        if (!file.isFile())  throw new IllegalArgumentException("No es un fichero: " + path);
        if (!file.canRead()) throw new IllegalArgumentException("Sin permiso de lectura: " + path);

        StringBuilder pages = new StringBuilder();
        int from, to, total;
        try (PDDocument doc = Loader.loadPDF(file)) {
            checkNotEncrypted(doc, file);

            total = doc.getNumberOfPages();
            from = num(args, "page_from", 1);
            to   = num(args, "page_to", total);
            if (from < 1) throw new IllegalArgumentException("'page_from' debe ser >= 1");
            if (to < 1)   throw new IllegalArgumentException("'page_to' debe ser >= 1");
            if (from > total)
                throw new IllegalArgumentException("page_from " + from + " no existe (el PDF tiene " + total + " páginas)");
            if (to > total)
                throw new IllegalArgumentException("page_to " + to + " no existe (el PDF tiene " + total + " páginas)");
            if (from > to)
                throw new IllegalArgumentException("'page_from' (" + from + ") no puede superar 'page_to' (" + to + ")");

            checkOs(); // el motor se necesita desde aquí (design D4); la validación es portable (design D5)

            var renderer = new PDFRenderer(doc);
            for (int p = from; p <= to; p++) {
                BufferedImage img;
                try {
                    img = renderer.renderImageWithDPI(p - 1, DEFAULT_DPI, ImageType.RGB);
                } catch (IOException e) {
                    throw new IllegalStateException("Error renderizando la página " + p + ": " + e.getMessage(), e);
                }
                String pageText = ocrRead(img, lang);
                pages.append("Página ").append(p).append(" de ").append(total).append(":\n");
                pages.append((pageText == null || pageText.isBlank())
                    ? "[Sin texto reconocido en la página.]" : pageText.strip());
                pages.append("\n\n");
            }
        } catch (IOException e) {
            String msg = String.valueOf(e.getMessage()).toLowerCase(Locale.ROOT);
            if (msg.contains("password") || msg.contains("decrypt") || msg.contains("cifrado")) {
                // PDF protegido con contraseña (spec ocr «PDF cifrado sin permiso»)
                throw new IllegalArgumentException(
                    "El PDF está protegido con contraseña y no permite extraer contenido: "
                        + file.getName() + " — " + e.getMessage(), e);
            }
            throw new IllegalStateException("Error leyendo PDF: " + e.getMessage(), e);
        }

        String text = pages.toString().strip();
        StringBuilder sb = new StringBuilder();
        sb.append("OCR de PDF: ").append(file.getAbsolutePath())
          .append("  |  idioma: ").append(lang)
          .append("  |  páginas: ").append(from).append("–").append(to).append(" de ").append(total).append('\n');
        sb.append("─".repeat(60)).append('\n');
        if (text.isBlank()) {
            sb.append("[Sin texto reconocido en el PDF.]");
        } else if (text.length() > maxChars) {
            sb.append(text, 0, maxChars);
            sb.append("\n[... salida truncada a ").append(maxChars)
              .append(" caracteres (límite de salida alcanzado). Usa 'max_chars' para ampliar " +
                      "o acota el rango con 'page_from'/'page_to'.]");
        } else {
            sb.append(text);
        }
        return sb.toString().stripTrailing();
    }

    /** available — disponibilidad del motor e idiomas instalados (design D3/D4). */
    private String available() {
        checkOs();

        boolean ok;
        try {
            ok = fastocr.FastOCR.isOcrAvailable();
        } catch (Throwable t) {
            // La carga nativa puede lanzar Error (p. ej. UnsatisfiedLinkError):
            // se convierte en error claro sin matar el proceso (design D3, R-05).
            throw new IllegalStateException("Motor OCR no disponible: no se pudo cargar el motor nativo (FastOCR) — "
                + describe(t));
        }
        if (!ok) {
            throw new IllegalStateException("Motor OCR no disponible en este sistema " +
                "(FastOCR requiere Windows 10/11 x86_64 con el motor OCR nativo de Windows)");
        }

        String[] langs;
        try {
            langs = fastocr.FastOCR.getSupportedLanguages();
        } catch (Throwable t) {
            throw new IllegalStateException("Motor OCR disponible, pero no se pudo obtener la lista de idiomas — "
                + describe(t));
        }

        StringBuilder sb = new StringBuilder();
        sb.append("Motor OCR (FastOCR): DISPONIBLE\n");
        sb.append("Idiomas instalados: ")
          .append((langs == null || langs.length == 0) ? "(ninguno reportado)" : String.join(", ", langs))
          .append('\n');
        sb.append("Idioma por defecto de la herramienta: ").append(DEFAULT_LANG);
        return sb.toString().stripTrailing();
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    /**
     * OCR de una imagen ({@link File} o {@link BufferedImage}) con ciclo de vida
     * del motor por llamada (design D3): {@code new FastOCR(lang)} → {@code read} →
     * {@code close()}. Captura {@code Throwable} (la JNI puede lanzar
     * {@code Error}) y lo convierte en error claro sin matar el servidor (R-05).
     */
    private static String ocrRead(Object source, String lang) {
        FastOCR ocr = null;
        try {
            ocr = new FastOCR(lang);
            return (source instanceof File f) ? ocr.read(f) : ocr.read((BufferedImage) source);
        } catch (RuntimeException e) {
            throw e;
        } catch (Throwable t) {
            throw new IllegalStateException("Error de OCR (idioma '" + lang + "'): " + describe(t), t);
        } finally {
            if (ocr != null) {
                try { ocr.close(); }
                catch (Throwable ignored) { /* el cierre no debe enmascarar el resultado o el error */ }
            }
        }
    }

    /**
     * PDF cifrado sin permiso de extracción → error claro (patrón PdfTool;
     * spec ocr «PDF cifrado sin permiso»).
     */
    private static void checkNotEncrypted(PDDocument doc, File file) {
        if (doc.isEncrypted()) {
            AccessPermission perms = doc.getCurrentAccessPermission();
            if (perms == null || !perms.canExtractContent()) {
                throw new IllegalArgumentException(
                    "El PDF está protegido con contraseña y no permite extraer contenido: " + file.getName());
            }
        }
    }

    /** Extensión de imagen válida (validación «entrada no imagen» de la spec ocr). */
    private static boolean isImageFile(File file) {
        String name = file.getName().toLowerCase(Locale.ROOT);
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) return false;
        return IMAGE_EXTS.contains(name.substring(dot + 1));
    }

    /** 'lang' opcional; por defecto DEFAULT_LANG (design D4). */
    private static String langOrDefault(Map<String, Object> args) {
        Object v = (args == null) ? null : args.get("lang");
        String s = (v == null) ? DEFAULT_LANG : v.toString().strip();
        return s.isBlank() ? DEFAULT_LANG : s;
    }

    /** 'max_chars' opcional (por defecto 100 000, spec seguridad-y-limites). */
    private static int maxCharsOrDefault(Map<String, Object> args) {
        int max = num(args, "max_chars", DEFAULT_MAX_CHARS);
        if (max < 1) throw new IllegalArgumentException("'max_chars' debe ser >= 1");
        return max;
    }

    private static int num(Map<String, Object> args, String key, int def) {
        Object v = (args == null) ? null : args.get(key);
        if (v == null) return def;
        if (v instanceof Number n) return n.intValue();
        try {
            return Integer.parseInt(v.toString().strip());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("El parámetro '" + key + "' debe ser un entero (recibido: " + v + ")");
        }
    }

    /** FastOCR 0.1.x es Windows-only (design D4): error claro en otros SO. */
    private static void checkOs() {
        if (!System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win"))
            throw new IllegalArgumentException(
                "SO no soportado: FastOCR (motor OCR) requiere Windows 10/11 x86_64");
    }

    /** Detalle de un Throwable nativo para el mensaje de error. */
    private static String describe(Throwable t) {
        String msg = t.getMessage();
        return t.getClass().getSimpleName() + ((msg == null || msg.isBlank()) ? "" : ": " + msg);
    }

    private String required(Map<String, Object> args, String key) {
        Object v = (args == null) ? null : args.get(key);
        if (v == null) throw new IllegalArgumentException("Falta el parámetro '" + key + "'");
        return v.toString();
    }
}
