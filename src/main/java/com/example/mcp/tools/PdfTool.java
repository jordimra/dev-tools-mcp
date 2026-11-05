package com.example.mcp.tools;

import com.example.mcp.Tool;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.text.PDFTextStripper;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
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
 * </ul>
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

    @Override
    public String name() {
        return "pdf";
    }

    @Override
    public String description() {
        return "Lee y busca en ficheros PDF: extrae texto completo o por página, obtiene " +
               "metadatos del documento, lista páginas con preview, busca texto (literal o " +
               "regex) con contexto, y compara el texto de dos PDF (diferencia línea a línea). " +
               "Parámetro 'action': extract_text | extract_page | info | list_pages | " +
               "search | compare. Para compare: 'path' (PDF A) y 'path_b' (PDF B), " +
               "opcional 'max_diff_lines' y 'ignore_case'.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("action", Map.of(
            "type", "string",
            "enum", List.of("extract_text", "extract_page", "info", "list_pages", "search", "compare"),
            "description", "Operación a realizar"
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

        return Map.of(
            "type", "object",
            "properties", props,
            "required", List.of("action", "path")
        );
    }

    @Override
    public String execute(Map<String, Object> args) {
        String action = required(args, "action");
        String path   = required(args, "path");

        File file = new File(path);
        if (!file.exists())  throw new RuntimeException("No existe el fichero: " + path);
        if (!file.isFile())  throw new RuntimeException("No es un fichero: " + path);
        if (!file.canRead()) throw new RuntimeException("Sin permiso de lectura: " + path);

        return switch (action) {
            case "extract_text" -> extractText(file, args);
            case "extract_page" -> extractPage(file, args);
            case "info"         -> info(file);
            case "list_pages"   -> listPages(file);
            case "search"       -> search(file, args);
            case "compare"      -> compare(args);
            default -> throw new IllegalArgumentException("Acción desconocida: " + action);
        };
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
        String patternStr = required(args, "pattern");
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
        File fa = new File(required(args, "path"));
        String pathB = required(args, "path_b");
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

    private String required(Map<String, Object> args, String key) {
        Object v = args.get(key);
        if (v == null) throw new IllegalArgumentException("Falta el parámetro '" + key + "'");
        return v.toString();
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
