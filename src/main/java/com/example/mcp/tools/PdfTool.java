package com.example.mcp.tools;

import com.example.mcp.ExternalProcess;
import com.example.mcp.Tool;
import com.example.mcp.ToolArgs;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.text.PDFTextStripper;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Herramienta MCP para leer y buscar en ficheros PDF.
 *
 * <p>Dependencia Maven (disponible en repositorio empresarial):
 * <pre>{@code
 * <dependency>
 *   <groupId>org.apache.pdfbox</groupId>
 *   <artifactId>pdfbox</artifactId>
 *   <version>3.0.3</version>
 * </dependency>
 * }</pre>
 *
 * <p>Operaciones disponibles (campo "action"):
 * <ul>
 *   <li>{@code extract_text}  — extrae el texto completo o un rango de páginas</li>
 *   <li>{@code extract_page}  — extrae el texto de una página concreta (1-based)</li>
 *   <li>{@code info}          — metadatos del documento (título, autor, páginas, cifrado…)</li>
 *   <li>{@code list_pages}    — lista todas las páginas con un fragmento de texto de cada una</li>
 *   <li>{@code search}        — busca texto (literal o regex) y devuelve coincidencias con contexto</li>
 *   <li>{@code compare}       — compara el texto de dos PDF y devuelve una diferencia línea a línea</li>
 *   <li>{@code create}        — genera un PDF nativo desde secciones de texto (PDFBox)</li>
 *   <li>{@code convert}       — convierte Office (.docx/.xlsx/.doc/.xls) a PDF (LibreOffice headless)</li>
 *   <li>{@code available}     — disponibilidad de 'create' (PDFBox) y 'convert' (LibreOffice)</li>
 * </ul>
 *
 * <p>Escritura restringida (spec pdf «Solo lectura», modificado por add-pdf-create):
 * las únicas acciones que escriben son {@code create} y {@code convert}; ninguna
 * acción modifica un PDF existente.
 *
 * <p>La acción {@code compare} requiere {@code path} (PDF A) y {@code path_b} (PDF B).
 * Opcional: {@code max_diff_lines} (límite de líneas de salida, por defecto 400) y
 * {@code ignore_case} (comparación sin distinguir mayúsculas, por defecto true).
 */
public class PdfTool implements Tool {

    private static final int MAX_SEARCH_HITS = 200;
    private static final int DEFAULT_MAX_CHARS = 100_000;
    private static final int PAGE_PREVIEW_CHARS = 100;

    private static final int MAX_DIFF_INPUT_LINES = 2000;
    private static final int DEFAULT_MAX_DIFF_LINES = 400;

    // ------------------------------------------------------------------
    // Conversión Office a PDF (change add-pdf-create, design D3/D4)
    // ------------------------------------------------------------------

    /** Comando del convertidor externo (LibreOffice headless). */
    static final String SOFFICE_CMD = "soffice";
    /** Timeout del sondeo del convertidor (`--version`; design D4, patrón OcrTool). */
    static final long PROBE_TIMEOUT_MS = 10_000;
    // Layout de 'create' (design D2): A4, márgenes 50 pt, fuentes base 14.
    static final int MARGIN_PT = 50;
    static final float TITLE_SIZE = 18f;
    static final float HEADING_SIZE = 14f;
    static final float BODY_SIZE = 11f;
    /** Fuentes base 14 según la especie de línea (0 = título, 1 = heading, 2 = cuerpo). */
    static final Map<Integer, PDFont> FONTS = Map.of(
        0, new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD),
        1, new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD),
        2, new PDType1Font(Standard14Fonts.FontName.HELVETICA));
    /** Timeout por defecto de conversión (design D3; 30 s, patrón shell). */
    static final long DEFAULT_CONVERT_TIMEOUT_MS = 30_000;
    /** Tope de conversión (spec seguridad-y-limites «Límite temporal de la conversión PDF»). */
    static final long MAX_CONVERT_TIMEOUT_MS = 120_000;
    /** Extensiones Office aceptadas por 'convert' (design D3; paridad POI word/excel). */
    static final Set<String> OFFICE_EXTS = Set.of("docx", "xlsx", "doc", "xls");
    /** Límite de entrada de 'create': caracteres totales de secciones (design D2). */
    static final int MAX_CREATE_CHARS = 200_000;

    /**
     * Seama de test (design D4, patrón {@code OcrTool.ocrRunner}): sustituye la
     * ejecución del convertidor LibreOffice y su sondeo. Defecto:
     * {@code ExternalProcess.run} (argv por lista, sin shell).
     * (package-private volatile para tests sin LibreOffice instalado.)
     */
    static volatile SofficeRunner sofficeRunner =
        (argv, timeoutMs) -> ExternalProcess.run(argv, timeoutMs, null);

    /** Ejecución del convertidor externo (seama de test, design D4). */
    @FunctionalInterface
    interface SofficeRunner {
        ExternalProcess.Result run(List<String> argv, long timeoutMs) throws IOException;
    }

    @Override
    public String name() {
        return "pdf";
    }

    @Override
    public String description() {
        return "Lee y busca en ficheros PDF (extract_text | extract_page | info | list_pages | " +
               "search | compare), y genera PDFs: 'create' (PDF nativo desde secciones de " +
               "texto, PDFBox), 'convert' (Office .docx/.xlsx/.doc/.xls a PDF vía LibreOffice " +
               "headless, opcional) y 'available' (disponibilidad de create/convert). " +
               "Para compare: 'path' (PDF A) y 'path_b' (PDF B), opcional 'max_diff_lines' " +
               "y 'ignore_case'. Para create: 'output_path', 'title' (opcional) y 'sections' " +
               "(array de {heading, lines}). Para convert: 'path' del documento Office, " +
               "'output' (opcional) y 'timeout_ms' (opcional, máx. 120000).";
    }

    @Override
    public Map<String, Object> inputSchema() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("action", Map.of(
            "type", "string",
            "enum", List.of("extract_text", "extract_page", "info", "list_pages", "search", "compare",
                "create", "convert", "available"),
            "description", "Operación a realizar (lectura; create/convert/available: escritura generada)"
        ));
        props.put("path", Map.of(
            "type", "string",
            "description", "Ruta al fichero PDF (requerido)"
        ));
        props.put("page", Map.of(
            "type", "integer",
            "description", "Número de página a extraer, 1-based (para extract_page)"
        ));
        props.put("page_from", Map.of(
            "type", "integer",
            "description", "Página inicial del rango, 1-based (para extract_text)"
        ));
        props.put("page_to", Map.of(
            "type", "integer",
            "description", "Página final del rango, 1-based inclusivo (para extract_text)"
        ));
        props.put("pattern", Map.of(
            "type", "string",
            "description", "Texto o expresión regular a buscar (para search)"
        ));
        props.put("regex", Map.of(
            "type", "boolean",
            "description", "Tratar 'pattern' como expresión regular (por defecto false)"
        ));
        props.put("max_chars", Map.of(
            "type", "integer",
            "description", "Límite de caracteres en la salida de extract_text (por defecto 100000)"
        ));
        props.put("path_b", Map.of(
            "type", "string",
            "description", "Ruta al segundo PDF, PDF B (requerido para compare)"
        ));
        props.put("max_diff_lines", Map.of(
            "type", "integer",
            "description", "Límite de líneas en la salida de la diferencia (para compare, por defecto 400)"
        ));
        props.put("ignore_case", Map.of(
            "type", "boolean",
            "description", "Comparar texto sin distinguir mayúsculas/minúsculas (para compare, por defecto true)"
        ));
        // Acciones de generación (change add-pdf-create, design D2/D3):
        props.put("output_path", Map.of(
            "type", "string",
            "description", "Ruta del PDF a generar (create)"
        ));
        props.put("title", Map.of(
            "type", "string",
            "description", "Título del documento, metadatos (create, opcional)"
        ));
        props.put("sections", Map.of(
            "type", "array",
            "description", "Secciones del PDF (create): array de objetos {'heading' (opcional), 'lines' (array de strings, no vacío)}"
        ));
        props.put("output", Map.of(
            "type", "string",
            "description", "Ruta del PDF resultante (convert, opcional; defecto: carpeta y basename del origen con .pdf)"
        ));
        props.put("timeout_ms", Map.of(
            "type", "integer",
            "description", "Límite de la conversión en ms (convert, por defecto 30000, máximo 120000)"
        ));

        return Map.of(
            "type", "object",
            "properties", props,
            // 'path' solo es requerido para las acciones de lectura y para convert
            // (las acciones de generación usan output_path / no requieren fichero).
            "required", List.of("action")
        );
    }

    @Override
    public String execute(Map<String, Object> args) {
        String action = ToolArgs.requiredParam(args, "action");
        return switch (action) {
            case "create"    -> create(args);
            case "convert"   -> convert(args);
            case "available" -> available();
            default -> {
                // Línea base: 'path' requerido y legible para las acciones de
                // lectura (y para acciones desconocidas, orden de fallos igual).
                String path = ToolArgs.requiredParam(args, "path");
                File file = new File(path);
                if (!file.exists())  throw new RuntimeException("No existe el fichero: " + path);
                if (!file.isFile())  throw new RuntimeException("No es un fichero: " + path);
                if (!file.canRead()) throw new RuntimeException("Sin permiso de lectura: " + path);
                yield switch (action) {
                    case "extract_text" -> extractText(file, args);
                    case "extract_page" -> extractPage(file, args);
                    case "info"         -> info(file);
                    case "list_pages"   -> listPages(file);
                    case "search"       -> search(file, args);
                    case "compare"      -> compare(args);
                    default -> throw new IllegalArgumentException("Acción desconocida: " + action);
                };
            }
        };
    }

    // -------------------------------------------------------------------------
    // create (change add-pdf-create, design D2)
    // -------------------------------------------------------------------------

    /** Línea a dibujar: texto + fuente (0 = título 18 pt, 1 = heading 14 pt, 2 = cuerpo 11 pt). */
    private record CreateLine(String text, int kind) { }

    /**
     * create — genera un PDF nativo desde texto estructurado (design D2):
     * 'output_path' obligatorio, 'title' opcional (metadatos) y 'sections'
     * (array no vacío de {'heading' opcional, 'lines' no vacío}). A4, fuentes
     * base 14, entrada total ≤ {@link #MAX_CREATE_CHARS}.
     */
    private String create(Map<String, Object> args) {
        String outputPath = ToolArgs.requiredParam(args, "output_path");
        String title = ToolArgs.optStr(args, "title");
        if (!(args.get("sections") instanceof List<?> sections) || sections.isEmpty())
            throw new IllegalArgumentException(
                "create requiere 'sections' (array no vacío de secciones {heading, lines})");

        List<CreateLine> lines = new ArrayList<>();
        int total = 0;
        if (title != null && !title.isBlank()) {
            lines.add(new CreateLine(title.strip(), 0));
            total += title.length();
        }
        for (Object so : sections) {
            if (!(so instanceof Map<?, ?> sec))
                throw new IllegalArgumentException(
                    "create: cada sección debe ser un objeto {'heading' (opcional), 'lines' (array)}");
            List<?> rawLines = sec.get("lines") instanceof List<?> l ? l : null;
            if (rawLines == null || rawLines.isEmpty())
                throw new IllegalArgumentException(
                    "create: la sección no tiene 'lines' (array de strings, no vacío)");
            Object headingObj = sec.get("heading");
            String heading = headingObj == null ? null : headingObj.toString().strip();
            if (heading != null && !heading.isEmpty()) {
                lines.add(new CreateLine(heading, 1));
                total += heading.length();
            }
            int sectionChars = 0;
            for (Object lo : rawLines) {
                String line = String.valueOf(lo).strip();
                if (line.isEmpty()) continue;
                lines.add(new CreateLine(line, 2));
                total += line.length();
                sectionChars += line.length();
            }
            if (sectionChars == 0)
                throw new IllegalArgumentException(
                    "create: la sección no tiene 'lines' con texto (array de strings, no vacío)");
        }
        if (total > MAX_CREATE_CHARS)
            throw new IllegalArgumentException(
                "create: la entrada supera el límite de " + MAX_CREATE_CHARS
                + " caracteres (total: " + total + ")");

        // Guardado atómico (design D5, patrón WordSaveAtomicityTest): escribir a
        // <destino>.mcp_tmp en el mismo directorio y Files.move REPLACE_EXISTING;
        // si falla, se limpia el temporal y el destino queda intacto.
        Path dest = Path.of(outputPath).toAbsolutePath().normalize();
        Path tmp = dest.resolveSibling(dest.getFileName() + ".mcp_tmp");
        boolean moved = false;
        try {
            try (PDDocument doc = new PDDocument()) {
                if (title != null && !title.isBlank())
                    doc.getDocumentInformation().setTitle(title.strip());
                renderCreate(doc, lines);
                doc.save(tmp.toFile());
            }
            Files.move(tmp, dest, StandardCopyOption.REPLACE_EXISTING);
            moved = true;
        } catch (IOException e) {
            throw new RuntimeException("Error generando el PDF: " + e.getMessage(), e);
        } finally {
            if (!moved) deleteQuietly(tmp); // fallo: sin residuo y destino intacto
        }
        return "PDF creado: " + dest + " (" + docPages(dest) + " página(s), "
            + humanSize(destSize(dest)) + ")";
    }

    /** Borra un fichero sin ruido (limpieza de temporales; design D5). */
    private static void deleteQuietly(Path p) {
        try {
            Files.deleteIfExists(p);
        } catch (IOException ignore) {
            // No crítico: el temporal queda como mucho como residuo del fallo.
        }
    }

    /**
     * Dibuja las líneas en páginas A4 (design D2): márgenes de 50 pt, reflow
     * por palabras (anchos medidos con {@code PDFont.getStringWidth}) y salto
     * de página cuando la línea siguiente no cabe bajo el margen inferior.
     */
    private static void renderCreate(PDDocument doc, List<CreateLine> lines) throws IOException {
        float pageW = PDRectangle.A4.getWidth();
        float pageH = PDRectangle.A4.getHeight();
        float bottom = MARGIN_PT;
        float usableWidth = pageW - 2 * MARGIN_PT;
        float y = pageH - MARGIN_PT;

        PDPage page = new PDPage(PDRectangle.A4);
        doc.addPage(page);
        PDPageContentStream cs = new PDPageContentStream(doc, page);
        for (CreateLine line : lines) {
            float size = line.kind() == 0 ? TITLE_SIZE : line.kind() == 1 ? HEADING_SIZE : BODY_SIZE;
            PDFont font = FONTS.get(line.kind());
            for (String visual : wrapLine(font, size, line.text(), usableWidth)) {
                if (y - size < bottom) {
                    cs.close();
                    page = new PDPage(PDRectangle.A4);
                    doc.addPage(page);
                    cs = new PDPageContentStream(doc, page);
                    y = pageH - MARGIN_PT;
                }
                cs.beginText();
                cs.setFont(font, size);
                cs.newLineAtOffset(MARGIN_PT, y - size);
                cs.showText(visual);
                cs.endText();
                y -= size * 1.4f;
            }
        }
        cs.close();
    }

    /**
     * Reflow por palabras (design D2): divide el texto en líneas que caben en
     * {@code widthPt}. Un término más ancho que la línea va solo (se desborda
     * sin partirse; los textos de entrada no se rompen).
     * (package-private para tests.)
     */
    static List<String> wrapLine(PDFont font, float size, String text, float widthPt)
            throws IOException {
        var out = new ArrayList<String>();
        StringBuilder current = new StringBuilder();
        for (String w : text.split(" ")) {
            if (w.isEmpty()) continue;
            String candidate = current.isEmpty() ? w : current + " " + w;
            if (!current.isEmpty() && fontWidthPt(font, size, candidate) > widthPt) {
                out.add(current.toString());
                current = new StringBuilder(w);
            } else {
                current = new StringBuilder(candidate);
            }
        }
        if (current.length() > 0 || out.isEmpty()) out.add(current.toString());
        return out;
    }

    /** Ancho del texto en puntos para la fuente y tamaño dados (getStringWidth/1000). */
    static float fontWidthPt(PDFont font, float size, String text) throws IOException {
        return font.getStringWidth(text) * size / 1000f;
    }

    private static int docPages(Path f) {
        try (PDDocument doc = Loader.loadPDF(f.toFile())) {
            return doc.getNumberOfPages();
        } catch (IOException e) {
            return -1;
        }
    }

    private static long destSize(Path f) {
        try {
            return Files.size(f);
        } catch (IOException e) {
            return 0;
        }
    }

    // -------------------------------------------------------------------------
    // convert (change add-pdf-create, design D3)
    // -------------------------------------------------------------------------

    /**
     * convert — Office (.docx/.xlsx/.doc/.xls) a PDF vía LibreOffice headless
     * (design D3/D5). Validaciones: extensión aceptada, origen existente,
     * timeout_ms (defecto 30 000, máximo 120 000; por encima: error sin
     * arrancar proceso) y convertidor disponible (sin él: error de instalación).
     * Destino: 'output' o carpeta+basename del origen con .pdf.
     */
    private String convert(Map<String, Object> args) {
        String srcPath = ToolArgs.requiredParam(args, "path");
        File src = new File(srcPath);
        if (!src.exists())  throw new IllegalArgumentException("No existe el fichero: " + srcPath);
        if (!src.isFile())  throw new IllegalArgumentException("No es un fichero: " + srcPath);
        String ext = extensionOf(src.getName());
        if (!OFFICE_EXTS.contains(ext))
            throw new IllegalArgumentException(
                "Extensión no aceptada para convert: '." + ext
                + "' (aceptadas: .docx, .xlsx, .doc, .xls)");
        long timeoutMs = ToolArgs.intVal(args, "timeout_ms", (int) DEFAULT_CONVERT_TIMEOUT_MS);
        if (timeoutMs < 1 || timeoutMs > MAX_CONVERT_TIMEOUT_MS)
            throw new IllegalArgumentException(
                "timeout_ms debe estar entre 1 y " + MAX_CONVERT_TIMEOUT_MS
                + " ms (máximo 120 s) — recibido: " + timeoutMs);
        if (!isSofficeAvailable())
            throw new IllegalStateException(
                "LibreOffice no está disponible para 'convert': instale LibreOffice y " +
                "asegúrese de que 'soffice' esté en el PATH");

        String outArg = ToolArgs.optStr(args, "output");
        Path dest = (outArg != null && !outArg.isBlank())
            ? Path.of(outArg).toAbsolutePath().normalize()
            : src.toPath().toAbsolutePath().getParent()
                .resolve(basenameOf(src.getName()) + ".pdf");

        // --outdir temporal propio (limpieza en finally; design D3/D5): el PDF
        // resultante se identifica como el único .pdf del outdir.
        Path outdir = null;
        try {
            outdir = Files.createTempDirectory("pdf-convert-");
            ExternalProcess.Result r = sofficeRunner.run(
                List.of(SOFFICE_CMD, "--headless", "--convert-to", "pdf",
                    "--outdir", outdir.toString(), srcPath),
                timeoutMs);
            if (r.timedOut()) {
                throw new IllegalArgumentException("Timeout de conversión (" + timeoutMs
                    + " ms): LibreOffice no terminó en el tiempo límite");
            }
            if (r.exitCode() != 0) {
                String msg = (r.stderr().strip().isEmpty() ? r.stdout() : r.stderr()).strip();
                throw new IllegalArgumentException(
                    "La conversión falló (exit " + r.exitCode() + "): " + truncate(msg, 500));
            }
            List<Path> pdfs;
            try (var stream = Files.list(outdir)) {
                pdfs = stream.filter(p -> p.getFileName().toString()
                        .toLowerCase(Locale.ROOT).endsWith(".pdf"))
                    .toList();
            }
            if (pdfs.isEmpty())
                throw new IllegalArgumentException("El convertidor no produjo ningún PDF ("
                    + truncate(r.stdout().strip(), 200) + ")");
            Path produced = pdfs.get(0);
            Path tmp = dest.resolveSibling(dest.getFileName() + ".mcp_tmp");
            boolean moved = false;
            try {
                Files.move(produced, tmp, StandardCopyOption.REPLACE_EXISTING);
                Files.move(tmp, dest, StandardCopyOption.REPLACE_EXISTING);
                moved = true;
            } finally {
                if (!moved) deleteQuietly(tmp); // fallo: sin residuo y destino intacto
            }
            return "PDF generado: " + dest + " (" + humanSize(destSize(dest)) + ")";
        } catch (IOException e) {
            throw new RuntimeException("Error convirtiendo a PDF: " + e.getMessage(), e);
        } finally {
            if (outdir != null) deleteDirRecursive(outdir);
        }
    }

    /** Sondeo del convertidor vía seama (design D4): éxito de `soffice --headless --version`. */
    private static boolean isSofficeAvailable() {
        try {
            return sofficeRunner.run(
                List.of(SOFFICE_CMD, "--headless", "--version"), PROBE_TIMEOUT_MS).success();
        } catch (Throwable t) {
            return false; // binario ausente: ExternalProcess lanza IOException
        }
    }

    /** Extensión en minúsculas (sin el punto; vacía si no hay). */
    private static String extensionOf(String name) {
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) return "";
        return name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    /** Nombre sin extensión (basename). */
    private static String basenameOf(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    /** Trunca un mensaje a n caracteres (design D3: salida del convertidor acotada). */
    private static String truncate(String s, int n) {
        return s.length() <= n ? s : s.substring(0, n) + "…";
    }

    /** Borra un árbol de ficheros sin ruido (limpieza del outdir; design D3). */
    private static void deleteDirRecursive(Path dir) {
        try (var stream = Files.walk(dir)) {
            stream.sorted(java.util.Comparator.reverseOrder())
                .forEach(p -> {
                    try {
                        Files.deleteIfExists(p);
                    } catch (IOException ignore) {
                        // No crítico: el directorio temporal queda como residuo.
                    }
                });
        } catch (IOException ignore) {
            // No crítico.
        }
    }

    // -------------------------------------------------------------------------
    // available (change add-pdf-create, design D4)
    // -------------------------------------------------------------------------

    /**
     * available — disponibilidad de 'create' (PDFBox, siempre) y 'convert'
     * (LibreOffice, sondeo {@code soffice --version} acotado; sin convertidor,
     * error con la instrucción de instalación).
     */
    private String available() {
        var sb = new StringBuilder();
        sb.append("PDFBox (create): DISPONIBLE (embebido en el servidor)\n");
        boolean ok = false;
        String version = "";
        try {
            // Sondeo en modo headless: es el modo exacto en que 'convert' ejecuta
            // el binario; sin --headless, soffice puede bloquearse en la UI
            // (p. ej. primer arranque en Windows).
            ExternalProcess.Result r = sofficeRunner.run(
                List.of(SOFFICE_CMD, "--headless", "--version"), PROBE_TIMEOUT_MS);
            ok = r.success();
            if (ok) {
                version = r.stdout().lines().findFirst().map(String::strip).orElse("");
            }
        } catch (Throwable t) {
            ok = false; // binario ausente: ExternalProcess lanza IOException
        }
        if (!ok) {
            throw new IllegalStateException(
                "LibreOffice no está disponible para 'convert': instale LibreOffice y " +
                "asegúrese de que 'soffice' esté en el PATH (la acción 'create' vía " +
                "PDFBox sigue disponible)");
        }
        sb.append("LibreOffice (convert): DISPONIBLE")
          .append(version.isEmpty() ? "" : " (" + version + ")");
        return sb.toString().stripTrailing();
    }

    // -------------------------------------------------------------------------
    // extract_text
    // -------------------------------------------------------------------------

    private String extractText(File file, Map<String, Object> args) {
        int maxChars = num(args, "max_chars", DEFAULT_MAX_CHARS);

        try (PDDocument doc = Loader.loadPDF(file)) {
            checkNotEncrypted(doc, file);

            int totalPages = doc.getNumberOfPages();
            int from = num(args, "page_from", 1);
            int to   = num(args, "page_to",   totalPages);

            from = Math.max(1, Math.min(from, totalPages));
            to   = Math.max(from, Math.min(to, totalPages));

            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setStartPage(from);
            stripper.setEndPage(to);

            String text = stripper.getText(doc);

            StringBuilder sb = new StringBuilder();
            sb.append("PDF: ").append(file.getName())
              .append("  |  Páginas extraídas: ").append(from).append("–").append(to)
              .append(" de ").append(totalPages).append("\n");
            sb.append("─".repeat(60)).append("\n");

            if (text.isBlank()) {
                sb.append("[Sin texto en este rango de páginas. Puede ser un PDF escaneado " +
                           "sin capa de texto (imagen). Considera usar OCR externo.]");
            } else {
                if (text.length() > maxChars) {
                    sb.append(text, 0, maxChars);
                    sb.append("\n\n[... texto truncado a ").append(maxChars)
                      .append(" caracteres. Usa page_from/page_to para acotar el rango.]");
                } else {
                    sb.append(text);
                }
            }
            return sb.toString();

        } catch (IOException e) {
            throw new RuntimeException("Error leyendo PDF: " + e.getMessage());
        }
    }

    // -------------------------------------------------------------------------
    // extract_page
    // -------------------------------------------------------------------------

    private String extractPage(File file, Map<String, Object> args) {
        int page = num(args, "page", -1);
        if (page < 1) throw new IllegalArgumentException("Falta el parámetro 'page' (entero >= 1)");

        try (PDDocument doc = Loader.loadPDF(file)) {
            checkNotEncrypted(doc, file);

            int total = doc.getNumberOfPages();
            if (page > total)
                throw new IllegalArgumentException("Página " + page + " no existe (el PDF tiene " + total + " páginas)");

            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setStartPage(page);
            stripper.setEndPage(page);
            String text = stripper.getText(doc);

            StringBuilder sb = new StringBuilder();
            sb.append("Página ").append(page).append(" de ").append(total)
              .append("  —  ").append(file.getName()).append("\n");
            sb.append("─".repeat(60)).append("\n");

            if (text.isBlank()) {
                sb.append("[Página sin texto. Puede ser una página escaneada (imagen) " +
                           "sin capa de texto.]");
            } else {
                sb.append(text);
            }
            return sb.toString();

        } catch (IOException e) {
            throw new RuntimeException("Error leyendo PDF: " + e.getMessage());
        }
    }

    // -------------------------------------------------------------------------
    // info
    // -------------------------------------------------------------------------

    private String info(File file) {
        try (PDDocument doc = Loader.loadPDF(file)) {
            PDDocumentInformation info = doc.getDocumentInformation();
            AccessPermission perms = doc.getCurrentAccessPermission();
            boolean encrypted = doc.isEncrypted();

            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");

            StringBuilder sb = new StringBuilder();
            sb.append("Fichero:     ").append(file.getAbsolutePath()).append("\n");
            sb.append("Tamaño:      ").append(humanSize(file.length())).append("\n");
            sb.append("Páginas:     ").append(doc.getNumberOfPages()).append("\n");
            sb.append("Cifrado:     ").append(encrypted ? "SÍ" : "no").append("\n");
            if (encrypted) {
                sb.append("Puede leer:  ").append(perms.canExtractContent() ? "sí" : "no").append("\n");
            }
            sb.append("\n");
            sb.append("Título:      ").append(nullOrEmpty(info.getTitle())).append("\n");
            sb.append("Autor:       ").append(nullOrEmpty(info.getAuthor())).append("\n");
            sb.append("Asunto:      ").append(nullOrEmpty(info.getSubject())).append("\n");
            sb.append("Palabras cl: ").append(nullOrEmpty(info.getKeywords())).append("\n");
            sb.append("Creador:     ").append(nullOrEmpty(info.getCreator())).append("\n");
            sb.append("Productor:   ").append(nullOrEmpty(info.getProducer())).append("\n");
            sb.append("\n");
            if (info.getCreationDate() != null)
                sb.append("Creado:      ").append(sdf.format(info.getCreationDate().getTime())).append("\n");
            if (info.getModificationDate() != null)
                sb.append("Modificado:  ").append(sdf.format(info.getModificationDate().getTime())).append("\n");

            return sb.toString().stripTrailing();

        } catch (IOException e) {
            throw new RuntimeException("Error leyendo PDF: " + e.getMessage());
        }
    }

    // -------------------------------------------------------------------------
    // list_pages
    // -------------------------------------------------------------------------

    private String listPages(File file) {
        try (PDDocument doc = Loader.loadPDF(file)) {
            checkNotEncrypted(doc, file);

            int total = doc.getNumberOfPages();
            StringBuilder sb = new StringBuilder();
            sb.append(file.getName()).append("  —  ").append(total).append(" páginas\n\n");

            PDFTextStripper stripper = new PDFTextStripper();
            for (int i = 1; i <= total; i++) {
                stripper.setStartPage(i);
                stripper.setEndPage(i);
                String text = stripper.getText(doc).strip();

                // Tomar los primeros PAGE_PREVIEW_CHARS, colapsando espacios
                String preview;
                if (text.isBlank()) {
                    preview = "[sin texto — posiblemente imagen escaneada]";
                } else {
                    preview = text.replaceAll("\\s+", " ");
                    if (preview.length() > PAGE_PREVIEW_CHARS)
                        preview = preview.substring(0, PAGE_PREVIEW_CHARS) + "…";
                }

                sb.append(String.format("p.%3d  %s%n", i, preview));
            }
            return sb.toString().stripTrailing();

        } catch (IOException e) {
            throw new RuntimeException("Error leyendo PDF: " + e.getMessage());
        }
    }

    // -------------------------------------------------------------------------
    // search
    // -------------------------------------------------------------------------

    private String search(File file, Map<String, Object> args) {
        String patternStr = ToolArgs.requiredParam(args, "pattern");
        boolean useRegex  = bool(args, "regex", false);

        Pattern compiled;
        try {
            compiled = useRegex
                ? Pattern.compile(patternStr, Pattern.CASE_INSENSITIVE)
                : Pattern.compile(Pattern.quote(patternStr), Pattern.CASE_INSENSITIVE);
        } catch (Exception e) {
            throw new IllegalArgumentException("Expresión regular inválida: " + e.getMessage());
        }

        List<String> hits = new ArrayList<>();

        try (PDDocument doc = Loader.loadPDF(file)) {
            checkNotEncrypted(doc, file);

            int total = doc.getNumberOfPages();
            PDFTextStripper stripper = new PDFTextStripper();

            outer:
            for (int pageNum = 1; pageNum <= total; pageNum++) {
                stripper.setStartPage(pageNum);
                stripper.setEndPage(pageNum);
                String pageText = stripper.getText(doc);

                String[] lines = pageText.split("\n");
                for (int lineIdx = 0; lineIdx < lines.length; lineIdx++) {
                    String line = lines[lineIdx];
                    Matcher m = compiled.matcher(line);
                    if (m.find()) {
                        hits.add(String.format("p.%d:%d  %s", pageNum, lineIdx + 1, line.strip()));
                        if (hits.size() >= MAX_SEARCH_HITS) break outer;
                    }
                }
            }

        } catch (IOException e) {
            throw new RuntimeException("Error leyendo PDF: " + e.getMessage());
        }

        if (hits.isEmpty()) {
            return "Sin coincidencias para «" + patternStr + "» en " + file.getName();
        }

        StringBuilder sb = new StringBuilder();
        sb.append(hits.size()).append(" coincidencia(s)");
        if (hits.size() >= MAX_SEARCH_HITS)
            sb.append(" (límite de ").append(MAX_SEARCH_HITS).append(" alcanzado)");
        sb.append("  —  ").append(file.getName()).append("\n");
        sb.append("Formato: p.<página>:<línea>  <texto>\n");
        sb.append("─".repeat(60)).append("\n");
        for (String hit : hits) sb.append(hit).append("\n");
        return sb.toString().stripTrailing();
    }

    // -------------------------------------------------------------------------
    // compare
    // -------------------------------------------------------------------------

    private String compare(Map<String, Object> args) {
        File fa = new File(ToolArgs.requiredParam(args, "path"));
        String pathB = ToolArgs.requiredParam(args, "path_b");
        File fb = new File(pathB);
        validateFile(fa);
        validateFile(fb);

        boolean ignoreCase = bool(args, "ignore_case", true);
        int maxDiffLines   = num(args, "max_diff_lines", DEFAULT_MAX_DIFF_LINES);

        DocInfo da = readDocInfo(fa);
        DocInfo db = readDocInfo(fb);

        StringBuilder sb = new StringBuilder();
        sb.append("COMPARACIÓN DE PDF\n");
        sb.append("A: ").append(fa.getAbsolutePath())
          .append("  (").append(da.pages).append(" pág., ").append(humanSize(fa.length())).append(")\n");
        sb.append("B: ").append(fb.getAbsolutePath())
          .append("  (").append(db.pages).append(" pág., ").append(humanSize(fb.length())).append(")\n");
        sb.append("Título A: «").append(da.title).append("»   Título B: «").append(db.title).append("»\n");
        if (ignoreCase) sb.append("(comparación sin distinguir mayúsculas/minúsculas)\n");
        sb.append("─".repeat(60)).append("\n");

        List<String> la = normalize(da.text);
        List<String> lb = normalize(db.text);

        if (la.isEmpty() && lb.isEmpty()) {
            sb.append("[Ambos PDF carecen de capa de texto (posiblemente escaneados). " +
                      "No hay texto que comparar; considera usar OCR externo.]");
            return sb.toString();
        }
        if (la.isEmpty() || lb.isEmpty()) {
            String empty = la.isEmpty() ? fa.getName() : fb.getName();
            sb.append("[El documento ").append(empty)
              .append(" no tiene capa de texto; toda su diferencia es texto presente solo en el otro.]\n\n");
        }

        boolean truncatedA = la.size() > MAX_DIFF_INPUT_LINES;
        boolean truncatedB = lb.size() > MAX_DIFF_INPUT_LINES;
        if (truncatedA) la = la.subList(0, MAX_DIFF_INPUT_LINES);
        if (truncatedB) lb = lb.subList(0, MAX_DIFF_INPUT_LINES);

        if (la.equals(lb)) {
            sb.append("RESULTADO: texto IDENTICO (").append(la.size()).append(" líneas en común");
            if (truncatedA || truncatedB)
                sb.append(", comparadas las primeras ").append(MAX_DIFF_INPUT_LINES).append(" líneas de cada documento");
            sb.append(")\n");
            return sb.toString().stripTrailing();
        }

        DiffResult d = diff(la, lb, ignoreCase);
        sb.append("RESULTADO: textos DIFERENTES\n");
        sb.append("Líneas en común: ").append(d.common)
          .append("   solo en A: ").append(d.onlyA)
          .append("   solo en B: ").append(d.onlyB).append("\n");
        if (truncatedA || truncatedB)
            sb.append("[Atención: se compararon solo las primeras ").append(MAX_DIFF_INPUT_LINES)
              .append(" líneas de cada documento]\n");
        sb.append("─".repeat(60)).append("\n");
        sb.append("Formato: '- ' solo en A, '+ ' solo en B, '  ' en común\n\n");

        int shown = 0;
        for (String line : d.lines) {
            if (shown >= maxDiffLines) break;
            sb.append(line).append("\n");
            shown++;
        }
        if (shown < d.lines.size())
            sb.append("…(diferencia truncada a ").append(maxDiffLines)
              .append(" líneas. Usa 'max_diff_lines' para ampliar)…\n");

        return sb.toString().stripTrailing();
    }

    private record DocInfo(int pages, String title, String text) { }

    private DocInfo readDocInfo(File file) {
        try (PDDocument doc = Loader.loadPDF(file)) {
            checkNotEncrypted(doc, file);
            PDDocumentInformation di = doc.getDocumentInformation();
            String title = (di != null && di.getTitle() != null && !di.getTitle().isBlank())
                ? di.getTitle().strip() : "(sin título)";
            String text = new PDFTextStripper().getText(doc);
            return new DocInfo(doc.getNumberOfPages(), title, text);
        } catch (IOException e) {
            throw new RuntimeException("Error leyendo PDF " + file.getName() + ": " + e.getMessage());
        }
    }

    /** Normaliza el texto en líneas: colapsa espacios y descarta líneas vacías. */
    private List<String> normalize(String text) {
        List<String> out = new ArrayList<>();
        for (String line : text.split("\n")) {
            String l = line.replaceAll("\\s+", " ").strip();
            if (!l.isEmpty()) out.add(l);
        }
        return out;
    }

    /**
     * Diferencia línea a línea entre dos listas (LCS clásico, DP).
     * Devuelve las líneas marcadas con '  ' (común), '- ' (solo en A) y '+ ' (solo en B).
     */
    private record DiffResult(int common, int onlyA, int onlyB, List<String> lines) { }

    private DiffResult diff(List<String> a, List<String> b, boolean ignoreCase) {
        int n = a.size(), m = b.size();
        short[][] dp = new short[n + 1][m + 1];
        for (int i = n - 1; i >= 0; i--) {
            for (int j = m - 1; j >= 0; j--) {
                dp[i][j] = lineEq(a.get(i), b.get(j), ignoreCase)
                    ? (short) (dp[i + 1][j + 1] + 1)
                    : (short) Math.max(dp[i + 1][j], dp[i][j + 1]);
            }
        }

        List<String> lines = new ArrayList<>(n + m);
        int common = 0, onlyA = 0, onlyB = 0;
        int i = 0, j = 0;
        while (i < n && j < m) {
            if (lineEq(a.get(i), b.get(j), ignoreCase)) {
                lines.add("  " + a.get(i));
                common++; i++; j++;
            } else if (dp[i + 1][j] >= dp[i][j + 1]) {
                lines.add("- " + a.get(i));
                onlyA++; i++;
            } else {
                lines.add("+ " + b.get(j));
                onlyB++; j++;
            }
        }
        while (i < n) { lines.add("- " + a.get(i++)); onlyA++; }
        while (j < m) { lines.add("+ " + b.get(j++)); onlyB++; }
        return new DiffResult(common, onlyA, onlyB, lines);
    }

    private static boolean lineEq(String x, String y, boolean ignoreCase) {
        return ignoreCase ? x.equalsIgnoreCase(y) : x.equals(y);
    }

    private void validateFile(File f) {
        if (!f.exists())  throw new RuntimeException("No existe el fichero: " + f.getPath());
        if (!f.isFile())  throw new RuntimeException("No es un fichero: " + f.getPath());
        if (!f.canRead()) throw new RuntimeException("Sin permiso de lectura: " + f.getPath());
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private void checkNotEncrypted(PDDocument doc, File file) {
        if (doc.isEncrypted()) {
            AccessPermission perms = doc.getCurrentAccessPermission();
            if (!perms.canExtractContent()) {
                throw new RuntimeException(
                    "El PDF está protegido con contraseña y no permite extraer texto: " + file.getName());
            }
        }
    }

    private int num(Map<String, Object> args, String key, int def) {
        Object v = args.get(key);
        if (v == null) return def;
        return ((Number) v).intValue();
    }

    private boolean bool(Map<String, Object> args, String key, boolean def) {
        Object v = args.get(key);
        if (v == null) return def;
        if (v instanceof Boolean b) return b;
        return Boolean.parseBoolean(v.toString());
    }

    private String nullOrEmpty(String s) {
        return (s == null || s.isBlank()) ? "(no especificado)" : s;
    }

    private String humanSize(long bytes) {
        if (bytes < 1024)              return bytes + " B";
        if (bytes < 1024L * 1024)      return String.format("%.1f KB", bytes / 1024.0);
        if (bytes < 1024L * 1024*1024) return String.format("%.1f MB", bytes / (1024.0 * 1024));
        return String.format("%.2f GB", bytes / (1024.0 * 1024 * 1024));
    }
}
