package com.example.mcp.tools;

import com.example.mcp.ExternalProcess;
import com.example.mcp.Tool;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Herramienta de OCR (reconocimiento óptico de caracteres) sobre Apache Tika
 * Parser OCR Module 3.3.0 (org.apache.tika:tika-parser-ocr-module,
 * licencia Apache 2.0), que delega en un motor OCR externo (ej. Tesseract)
 * cuando está disponible.
 *
 * <p>Operaciones disponibles (campo "action"):
 * <ul>
 *   <li>{@code image}     — OCR de un fichero de imagen (vía tesseract)</li>
 *   <li>{@code pdf}       — OCR de un PDF renderizando páginas con PDFBox</li>
 *   <li>{@code available} — disponibilidad del motor OCR delegado e idiomas</li>
 * </ul>
 *
 * <p>Solo lectura: no existe ninguna acción de escritura ni de modificación
 * de ficheros (spec ocr «Solo lectura»).
 *
 * <p>Fallos del motor delegado (tesseract no instalado, Tika no disponible,
 * SO no soportado) se capturan como {@code Throwable} y se convierten en error
 * claro (isError del servidor) sin interrumpir el proceso del servidor
 * (design D3, R-05). Esta herramienta no escribe en stdout (design D3).
 */
public class OcrTool implements Tool {

    private static final int DEFAULT_MAX_CHARS = 100_000;
    /** Idioma por defecto (design D4): 'eng' es el más seguro (pack casi siempre presente). */
    private static final String DEFAULT_LANG = "eng";
    /** DPI de renderizado PDF→imagen (design D2; 300 por defecto, Open Question 2). */
    private static final int DEFAULT_DPI = 300;
    /** Extensiones de imagen válidas para la acción 'image'. */
    private static final Set<String> IMAGE_EXTS = Set.of(
        "png", "jpg", "jpeg", "bmp", "gif", "tiff", "tif", "webp");
    /** Comando del motor OCR externo (Tesseract). */
    private static final String OCR_CMD = "tesseract";
    /** Timeout por invocación del motor OCR (design D2; límite acotado, spec seguridad-y-limites). */
    static final int OCR_TIMEOUT_S = 120;
    /** Timeout del sondeo del motor (`--version`, `--list-langs`; design D4). */
    static final int PROBE_TIMEOUT_S = 10;

    /**
     * Seama de test (design D3): permite a los tests sustituir la ejecución del
     * motor sin requerir Tesseract instalado. Defecto: {@code ExternalProcess.run}
     * (sin directorio de trabajo). (package-private para tests.)
     *
     * <p>Desviación aplicada respecto al diseño original
     * ({@code Function<List<String>, ExternalProcess.Result>}): se declara la
     * interfaz local {@link OcrRunner} porque {@code ExternalProcess.run} lanza
     * {@link IOException} y el timeout es por llamada (120 s OCR / 10 s sondeo).
     */
    static volatile OcrRunner ocrRunner = (argv, timeoutMs) -> ExternalProcess.run(argv, timeoutMs, null);

    /** Ejecución del motor OCR externo (seama de test, design D3). */
    @FunctionalInterface
    interface OcrRunner {
        ExternalProcess.Result run(List<String> argv, long timeoutMs) throws IOException;
    }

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
               "OCR delegado de Tika Parser OCR está disponible y los idiomas instalados. " +
               "Parámetro 'action': image | pdf | available. Solo lectura.";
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
            "description", "Idioma de reconocimiento (por defecto 'eng'; p. ej. 'spa' requiere el paquete de idioma de Tesseract instalado)"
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

        checkOs(); // el motor delegado se necesita desde aquí (design D4); la validación es portable (design D5)
        String text = ocrReadImage(file, lang);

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

            checkOs(); // el motor delegado se necesita desde aquí (design D4); la validación es portable (design D5)

            var renderer = new PDFRenderer(doc);
            for (int p = from; p <= to; p++) {
                BufferedImage img;
                try {
                    img = renderer.renderImageWithDPI(p - 1, DEFAULT_DPI, ImageType.RGB);
                } catch (IOException e) {
                    throw new IllegalStateException("Error renderizando la página " + p + ": " + e.getMessage(), e);
                }
                String pageText = ocrReadImage(img, lang);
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

    /** available — disponibilidad del motor delegado e idiomas instalados (design D3/D4). */
    private String available() {
        checkOs();

        boolean ok;
        try {
            ok = isOcrEngineAvailable();
        } catch (Throwable t) {
            throw new IllegalStateException("Motor OCR no disponible: no se pudo cargar el motor delegado (Tika Parser OCR) — "
                + describe(t));
        }
        if (!ok) {
            throw new IllegalStateException("Motor OCR no disponible en este sistema " +
                "(Tika Parser OCR requiere un motor OCR externo como Tesseract instalado)");
        }

        String[] langs;
        try {
            langs = getSupportedLanguages();
        } catch (Throwable t) {
            throw new IllegalStateException("Motor OCR disponible, pero no se pudo obtener la lista de idiomas — "
                + describe(t));
        }

        StringBuilder sb = new StringBuilder();
        sb.append("Motor OCR (Tika Parser OCR): DISPONIBLE\n");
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
     * OCR de una imagen ({@link File} o {@link BufferedImage}) delegando en
     * el motor OCR externo (tesseract) vía {@link ExternalProcess} (design D1,
     * fix-ocr-spec-alignment; timeout {@link #OCR_TIMEOUT_S}, D2). Convierte los
     * fallos del motor en error claro sin matar el servidor (R-05).
     */
    private static String ocrReadImage(Object source, String lang) {
        File tmp = null; // PNG temporal (solo para BufferedImage; D5: limpieza en finally)
        File imgFile;
        try {
            if (source instanceof File f) {
                imgFile = f;
            } else {
                tmp = File.createTempFile("ocr-", ".png");
                tmp.deleteOnExit(); // respaldo por si el finally no llega a ejecutarse
                javax.imageio.ImageIO.write((BufferedImage) source, "png", tmp);
                imgFile = tmp;
            }
        } catch (IOException e) {
            throw new IllegalStateException("Error preparando imagen para OCR: " + describe(e), e);
        }

        try {
            ExternalProcess.Result r = ocrRunner.run(
                List.of(OCR_CMD, imgFile.getAbsolutePath(), "stdout", "-l", lang),
                OCR_TIMEOUT_S * 1000L);
            if (r.timedOut()) {
                throw new IllegalStateException("Timeout de OCR (" + OCR_TIMEOUT_S
                    + " s): el motor tesseract no terminó en el tiempo límite");
            }
            if (r.exitCode() != 0) {
                throw new IllegalStateException("tesseract salió con código " + r.exitCode() + ": "
                    + (r.stdout() + r.stderr()).trim());
            }
            return r.stdout();
        } catch (IOException e) {
            throw new IllegalStateException("Error ejecutando tesseract: " + describe(e), e);
        } finally {
            // D5: el PNG temporal de la página se elimina siempre (éxito o fallo);
            // deleteOnExit queda como respaldo.
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp.toPath());
                } catch (IOException ignore) {
                    // No crítico: deleteOnExit lo elimina al salir el JVM.
                }
            }
        }
    }

    /** Verifica si el motor OCR delegado (tesseract) está disponible (design D1: vía ExternalProcess). */
    private static boolean isOcrEngineAvailable() {
        try {
            ExternalProcess.Result r = ocrRunner.run(List.of(OCR_CMD, "--version"), PROBE_TIMEOUT_S * 1000L);
            return r.success();
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Idiomas soportados por el motor (design D4): consulta
     * {@code tesseract --list-langs} (timeout acotado, {@link #PROBE_TIMEOUT_S} s)
     * y extrae los códigos de las líneas sin dos puntos (la cabecera
     * «List of available languages…:» lleva dos puntos y se excluye).
     */
    private static String[] getSupportedLanguages() {
        ExternalProcess.Result r;
        try {
            r = ocrRunner.run(List.of(OCR_CMD, "--list-langs"), PROBE_TIMEOUT_S * 1000L);
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo consultar tesseract --list-langs: " + describe(e), e);
        }
        if (r.timedOut()) {
            throw new IllegalStateException("Timeout consultando tesseract --list-langs (" + PROBE_TIMEOUT_S + " s)");
        }
        List<String> langs = new ArrayList<>();
        for (String line : r.stdout().split("\\R")) {
            String code = line.strip();
            if (!code.isEmpty() && !code.contains(":")) {
                langs.add(code);
            }
        }
        return langs.toArray(new String[0]);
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

    /** Tika Parser OCR delega en Tesseract, disponible en Windows/Linux/macOS. */
    private static void checkOs() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (!os.contains("win") && !os.contains("linux") && !os.contains("mac"))
            throw new IllegalArgumentException(
                "SO no soportado: Tika Parser OCR requiere un SO con motor OCR externo (ej. Tesseract)");
    }

    /** Detalle de un Throwable para el mensaje de error. */
    private static String describe(Throwable t) {
        String msg = t.getMessage();
        return t.getClass().getSimpleName() + ((msg == null || msg.isBlank()) ? "" : ": " + msg);
    }

    private static String required(Map<String, Object> args, String key) {
        Object v = (args == null) ? null : args.get(key);
        if (v == null) throw new IllegalArgumentException("Falta el parámetro '" + key + "'");
        return v.toString();
    }
}
