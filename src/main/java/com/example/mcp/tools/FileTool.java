package com.example.mcp.tools;

import com.example.mcp.Tool;

import java.io.*;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.*;
import java.util.*;
import java.util.regex.*;
import java.util.stream.*;

/**
 * Herramienta MCP para operaciones de fichero en Windows (y compatible POSIX).
 *
 * Operaciones ("action"):
 *   read            — lee un fichero de texto
 *   write           — escribe (sobreescribe) un fichero de texto
 *   append          — añade texto al final de un fichero
 *   delete          — elimina un fichero o directorio vacío
 *   move            — mueve o renombra un fichero/directorio
 *   copy            — copia un fichero
 *   list_dir        — lista el contenido de un directorio
 *   tree            — árbol recursivo de directorios
 *   file_info       — metadatos de un fichero o directorio
 *   create_dir      — crea un directorio (y los intermedios)
 *   search_content  — busca texto (literal o regex) en ficheros
 *   find_files      — busca ficheros por nombre (glob o regex)
 *   replace_in_file — sustituye texto en un fichero
 */
public class FileTool implements Tool {

    private static final int MAX_READ_BYTES  = 2 * 1024 * 1024; // 2 MB
    private static final int MAX_TREE_DEPTH  = 8;
    private static final int MAX_GREP_FILES  = 500;
    private static final int MAX_GREP_LINES  = 200;

    @Override
    public String name() { return "file"; }

    @Override
    public String description() {
        return "Operaciones de fichero para Windows: leer, escribir, copiar, mover, borrar, " +
               "listar directorios, árbol, buscar contenido (grep), buscar ficheros (find), " +
               "reemplazar texto, y obtener metadatos. Parámetro 'action' requerido.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Map.of(
            "type", "object",
            "properties", new LinkedHashMap<>(Map.of(
                "action", Map.of("type", "string",
                    "enum", List.of("read","write","append","delete","move","copy",
                                    "list_dir","tree","file_info","create_dir",
                                    "search_content","find_files","replace_in_file"),
                    "description", "Operación a realizar"),
                "path",    Map.of("type", "string", "description", "Ruta del fichero o directorio"),
                "dest",    Map.of("type", "string", "description", "Ruta destino (move, copy)"),
                "content", Map.of("type", "string", "description", "Contenido a escribir (write, append)"),
                "encoding",Map.of("type", "string", "description", "Encoding del fichero, p.ej. UTF-8, windows-1252 (por defecto UTF-8)"),
                "pattern", Map.of("type", "string", "description", "Texto o regex a buscar (search_content, find_files)"),
                "replacement", Map.of("type", "string", "description", "Texto de sustitución (replace_in_file)"),
                "recursive",   Map.of("type", "boolean", "description", "Buscar recursivamente (search_content, find_files, delete para directorios)"),
                "regex",       Map.of("type", "boolean", "description", "Tratar 'pattern' como expresión regular"),
                "max_depth",   Map.of("type", "integer", "description", "Profundidad máxima para tree (por defecto 4)")
            )),
            "required", List.of("action")
        );
    }

    @Override
    public String execute(Map<String, Object> args) {
        String action = req(args, "action");
        return switch (action) {
            case "read"            -> read(args);
            case "write"           -> write(args);
            case "append"          -> append(args);
            case "delete"          -> delete(args);
            case "move"            -> move(args);
            case "copy"            -> copy(args);
            case "list_dir"        -> listDir(args);
            case "tree"            -> tree(args);
            case "file_info"       -> fileInfo(args);
            case "create_dir"      -> createDir(args);
            case "search_content"  -> searchContent(args);
            case "find_files"      -> findFiles(args);
            case "replace_in_file" -> replaceInFile(args);
            default -> throw new IllegalArgumentException("Acción desconocida: " + action);
        };
    }

    // -------------------------------------------------------------------------
    // Operaciones
    // -------------------------------------------------------------------------

    private String read(Map<String, Object> args) {
        Path p = path(args);
        if (!Files.exists(p)) throw new RuntimeException("No existe: " + p);
        if (Files.isDirectory(p)) throw new RuntimeException("Es un directorio, no un fichero: " + p);

        try {
            long size = Files.size(p);
            if (size > MAX_READ_BYTES)
                throw new RuntimeException("Fichero demasiado grande (" + humanSize(size) +
                    "). Usa search_content para buscar dentro de él.");

            Charset cs = charset(args);
            String content = Files.readString(p, cs);
            int lines = content.split("\n", -1).length;
            return "--- " + p + " (" + humanSize(size) + ", " + lines + " líneas) ---\n" + content;
        } catch (IOException e) {
            throw new RuntimeException("Error leyendo fichero: " + e.getMessage());
        }
    }

    private String write(Map<String, Object> args) {
        Path p = path(args);
        String content = req(args, "content");
        try {
            if (p.getParent() != null) Files.createDirectories(p.getParent());
            Files.writeString(p, content, charset(args));
            return "Escrito: " + p + " (" + humanSize(Files.size(p)) + ")";
        } catch (IOException e) {
            throw new RuntimeException("Error escribiendo: " + e.getMessage());
        }
    }

    private String append(Map<String, Object> args) {
        Path p = path(args);
        String content = req(args, "content");
        try {
            if (p.getParent() != null) Files.createDirectories(p.getParent());
            Files.writeString(p, content, charset(args),
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            return "Añadido a: " + p + " (" + humanSize(Files.size(p)) + " total)";
        } catch (IOException e) {
            throw new RuntimeException("Error en append: " + e.getMessage());
        }
    }

    private String delete(Map<String, Object> args) {
        Path p = path(args);
        if (!Files.exists(p)) return "No existe (nada que borrar): " + p;
        boolean recursive = bool(args, "recursive", false);
        try {
            if (Files.isDirectory(p)) {
                if (recursive) {
                    deleteRecursive(p);
                    return "Directorio eliminado recursivamente: " + p;
                } else {
                    Files.delete(p); // falla si no está vacío
                    return "Directorio vacío eliminado: " + p;
                }
            } else {
                Files.delete(p);
                return "Fichero eliminado: " + p;
            }
        } catch (IOException e) {
            throw new RuntimeException("Error borrando: " + e.getMessage() +
                (Files.isDirectory(p) ? " (¿directorio no vacío? usa recursive: true)" : ""));
        }
    }

    private void deleteRecursive(Path dir) throws IOException {
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                try { Files.delete(p); } catch (IOException e) { throw new UncheckedIOException(e); }
            });
        }
    }

    private String move(Map<String, Object> args) {
        Path src = path(args);
        Path dst = Path.of(req(args, "dest"));
        try {
            if (dst.getParent() != null) Files.createDirectories(dst.getParent());
            Files.move(src, dst, StandardCopyOption.REPLACE_EXISTING);
            return "Movido: " + src + " → " + dst;
        } catch (IOException e) {
            throw new RuntimeException("Error moviendo: " + e.getMessage());
        }
    }

    private String copy(Map<String, Object> args) {
        Path src = path(args);
        Path dst = Path.of(req(args, "dest"));
        try {
            if (dst.getParent() != null) Files.createDirectories(dst.getParent());
            Files.copy(src, dst, StandardCopyOption.REPLACE_EXISTING);
            return "Copiado: " + src + " → " + dst + " (" + humanSize(Files.size(dst)) + ")";
        } catch (IOException e) {
            throw new RuntimeException("Error copiando: " + e.getMessage());
        }
    }

    private String listDir(Map<String, Object> args) {
        Path dir = path(args);
        if (!Files.isDirectory(dir)) throw new RuntimeException("No es un directorio: " + dir);

        try (Stream<Path> stream = Files.list(dir)) {
            List<Path> entries = stream.sorted(Comparator
                .comparing((Path p) -> !Files.isDirectory(p))
                .thenComparing(p -> p.getFileName().toString().toLowerCase()))
                .toList();

            if (entries.isEmpty()) return "Directorio vacío: " + dir;

            List<String> headers = List.of("tipo", "nombre", "tamaño", "modificado");
            List<List<String>> rows = new ArrayList<>();
            for (Path e : entries) {
                boolean isDir = Files.isDirectory(e);
                BasicFileAttributes attrs = Files.readAttributes(e, BasicFileAttributes.class);
                rows.add(List.of(
                    isDir ? "DIR " : "FILE",
                    e.getFileName().toString(),
                    isDir ? "" : humanSize(attrs.size()),
                    attrs.lastModifiedTime().toString().replace("T", " ").substring(0, 19)
                ));
            }
            return dir + "  (" + entries.size() + " entradas)\n\n" + formatTable(headers, rows);
        } catch (IOException e) {
            throw new RuntimeException("Error listando directorio: " + e.getMessage());
        }
    }

    private String tree(Map<String, Object> args) {
        Path dir = path(args);
        if (!Files.isDirectory(dir)) throw new RuntimeException("No es un directorio: " + dir);
        int maxDepth = num(args, "max_depth", 4);
        StringBuilder sb = new StringBuilder();
        sb.append(dir).append("\n");
        try {
            buildTree(dir, "", maxDepth, 0, sb);
        } catch (IOException e) {
            throw new RuntimeException("Error construyendo árbol: " + e.getMessage());
        }
        return sb.toString().stripTrailing();
    }

    private void buildTree(Path dir, String prefix, int maxDepth, int depth, StringBuilder sb)
            throws IOException {
        if (depth >= maxDepth) { sb.append(prefix).append("└── ...\n"); return; }
        List<Path> entries;
        try (Stream<Path> s = Files.list(dir)) {
            entries = s.sorted(Comparator
                .comparing((Path p) -> !Files.isDirectory(p))
                .thenComparing(p -> p.getFileName().toString().toLowerCase()))
                .toList();
        }
        for (int i = 0; i < entries.size(); i++) {
            Path e = entries.get(i);
            boolean last = (i == entries.size() - 1);
            sb.append(prefix).append(last ? "└── " : "├── ").append(e.getFileName());
            if (Files.isDirectory(e)) {
                sb.append("/\n");
                buildTree(e, prefix + (last ? "    " : "│   "), maxDepth, depth + 1, sb);
            } else {
                try { sb.append("  (").append(humanSize(Files.size(e))).append(")"); } catch (IOException ignored) {}
                sb.append("\n");
            }
        }
    }

    private String fileInfo(Map<String, Object> args) {
        Path p = path(args);
        if (!Files.exists(p)) return "No existe: " + p;
        try {
            BasicFileAttributes attrs = Files.readAttributes(p, BasicFileAttributes.class);
            StringBuilder sb = new StringBuilder();
            sb.append("Ruta:        ").append(p.toAbsolutePath()).append("\n");
            sb.append("Tipo:        ").append(Files.isDirectory(p) ? "Directorio" : "Fichero").append("\n");
            if (!Files.isDirectory(p))
                sb.append("Tamaño:      ").append(humanSize(attrs.size())).append("\n");
            sb.append("Creado:      ").append(fmt(attrs.creationTime())).append("\n");
            sb.append("Modificado:  ").append(fmt(attrs.lastModifiedTime())).append("\n");
            sb.append("Leído:       ").append(fmt(attrs.lastAccessTime())).append("\n");
            sb.append("Oculto:      ").append(Files.isHidden(p) ? "sí" : "no").append("\n");
            sb.append("Escritura:   ").append(Files.isWritable(p) ? "sí" : "no").append("\n");
            if (Files.isDirectory(p)) {
                try (Stream<Path> s = Files.list(p)) {
                    sb.append("Entradas:    ").append(s.count()).append("\n");
                }
            } else {
                sb.append("Extensión:   ").append(ext(p)).append("\n");
            }
            return sb.toString().stripTrailing();
        } catch (IOException e) {
            throw new RuntimeException("Error obteniendo info: " + e.getMessage());
        }
    }

    private String createDir(Map<String, Object> args) {
        Path p = path(args);
        try {
            Files.createDirectories(p);
            return "Directorio creado: " + p.toAbsolutePath();
        } catch (IOException e) {
            throw new RuntimeException("Error creando directorio: " + e.getMessage());
        }
    }

    private String searchContent(Map<String, Object> args) {
        Path base    = path(args);
        String pat   = req(args, "pattern");
        boolean rec  = bool(args, "recursive", true);
        boolean regex= bool(args, "regex", false);

        Pattern compiled = regex
            ? Pattern.compile(pat, Pattern.CASE_INSENSITIVE)
            : Pattern.compile(Pattern.quote(pat), Pattern.CASE_INSENSITIVE);

        List<String> results = new ArrayList<>();
        int[] fileCount = {0};

        try {
            Stream<Path> walk = rec
                ? Files.walk(base).filter(Files::isRegularFile)
                : Files.list(base).filter(Files::isRegularFile);

            walk.forEach(file -> {
                if (fileCount[0] > MAX_GREP_FILES) return;
                // Solo ficheros de texto (heurística por extensión)
                if (!isTextFile(file)) return;
                fileCount[0]++;
                try {
                    Charset cs = charset(args);
                    List<String> lines = Files.readAllLines(file, cs);
                    for (int i = 0; i < lines.size(); i++) {
                        if (compiled.matcher(lines.get(i)).find()) {
                            results.add(file + ":" + (i+1) + ":  " + lines.get(i).strip());
                            if (results.size() >= MAX_GREP_LINES) return;
                        }
                    }
                } catch (IOException ignored) {} // incluye MalformedInputException (binarios no leídos)
            });
        } catch (IOException e) {
            throw new RuntimeException("Error buscando: " + e.getMessage());
        }

        if (results.isEmpty()) return "Sin resultados para «" + pat + "» en " + base;
        String out = String.join("\n", results);
        if (results.size() >= MAX_GREP_LINES)
            out += "\n\n(límite de " + MAX_GREP_LINES + " coincidencias alcanzado)";
        return out;
    }

    private String findFiles(Map<String, Object> args) {
        Path base    = path(args);
        String pat   = req(args, "pattern");
        boolean rec  = bool(args, "recursive", true);
        boolean regex= bool(args, "regex", false);

        Pattern compiled = regex
            ? Pattern.compile(pat, Pattern.CASE_INSENSITIVE)
            : Pattern.compile(globToRegex(pat), Pattern.CASE_INSENSITIVE);

        List<Path> found = new ArrayList<>();
        try {
            Stream<Path> walk = rec ? Files.walk(base) : Files.list(base);
            walk.filter(p -> compiled.matcher(p.getFileName().toString()).find())
                .limit(500)
                .forEach(found::add);
        } catch (IOException e) {
            throw new RuntimeException("Error buscando ficheros: " + e.getMessage());
        }

        if (found.isEmpty()) return "Sin resultados para «" + pat + "» en " + base;

        List<String> headers = List.of("tipo", "ruta", "tamaño");
        List<List<String>> rows = new ArrayList<>();
        for (Path p : found) {
            boolean isDir = Files.isDirectory(p);
            String size = "";
            if (!isDir) { try { size = humanSize(Files.size(p)); } catch (IOException ignored) {} }
            rows.add(List.of(isDir ? "DIR" : "FILE", p.toString(), size));
        }
        return found.size() + " resultado(s)\n\n" + formatTable(headers, rows);
    }

    private String replaceInFile(Map<String, Object> args) {
        Path p           = path(args);
        String pattern   = req(args, "pattern");
        String replacement = req(args, "replacement");
        boolean regex    = bool(args, "regex", false);
        Charset cs       = charset(args);

        try {
            String content = Files.readString(p, cs);
            String updated;
            int count;
            if (regex) {
                Pattern compiled = Pattern.compile(pattern);
                Matcher m = compiled.matcher(content);
                updated = m.replaceAll(replacement);
                // contar ocurrencias originales
                m.reset();
                count = 0;
                while (m.find()) count++;
            } else {
                count = 0;
                StringBuilder sb = new StringBuilder();
                int idx = 0;
                while (true) {
                    int pos = content.indexOf(pattern, idx);
                    if (pos == -1) { sb.append(content, idx, content.length()); break; }
                    sb.append(content, idx, pos).append(replacement);
                    idx = pos + pattern.length();
                    count++;
                }
                updated = sb.toString();
            }
            if (count == 0) return "Patrón no encontrado en " + p;
            Files.writeString(p, updated, cs);
            return count + " sustitución(es) realizadas en " + p;
        } catch (IOException e) {
            throw new RuntimeException("Error en replace_in_file: " + e.getMessage());
        }
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private Path path(Map<String, Object> args) {
        return Path.of(req(args, "path"));
    }

    /**
     * Convierte un patrón glob (`*`, `?`) a expresión regular (fix D-02).
     * El resto de caracteres se tratan como literales.
     */
    private static String globToRegex(String glob) {
        var sb = new StringBuilder();
        for (char c : glob.toCharArray()) {
            switch (c) {
                case '*' -> sb.append(".*");
                case '?' -> sb.append('.');
                default  -> sb.append(Pattern.quote(String.valueOf(c)));
            }
        }
        return sb.toString();
    }

    private String req(Map<String, Object> args, String key) {
        Object v = args.get(key);
        if (v == null) throw new IllegalArgumentException("Falta el parámetro '" + key + "'");
        return v.toString();
    }

    private boolean bool(Map<String, Object> args, String key, boolean def) {
        Object v = args.get(key);
        if (v == null) return def;
        if (v instanceof Boolean b) return b;
        return Boolean.parseBoolean(v.toString());
    }

    private int num(Map<String, Object> args, String key, int def) {
        Object v = args.get(key);
        if (v == null) return def;
        return ((Number) v).intValue();
    }

    private Charset charset(Map<String, Object> args) {
        Object v = args.get("encoding");
        if (v == null) return StandardCharsets.UTF_8;
        try { return Charset.forName(v.toString()); }
        catch (Exception e) { return StandardCharsets.UTF_8; }
    }

    private String humanSize(long bytes) {
        if (bytes < 1024)             return bytes + " B";
        if (bytes < 1024L * 1024)     return String.format("%.1f KB", bytes / 1024.0);
        if (bytes < 1024L * 1024*1024)return String.format("%.1f MB", bytes / (1024.0*1024));
        return String.format("%.2f GB", bytes / (1024.0*1024*1024));
    }

    private String fmt(FileTime t) {
        return t.toString().replace("T", " ").substring(0, 19);
    }

    private String ext(Path p) {
        String name = p.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return dot >= 0 ? name.substring(dot) : "(sin extensión)";
    }

    private boolean isTextFile(Path p) {
        String name = p.getFileName().toString().toLowerCase();
        return name.matches(".*\\.(txt|md|java|kt|xml|json|yaml|yml|properties|" +
                             "html|htm|css|js|ts|csv|log|sql|sh|bat|cmd|ps1|" +
                             "py|rb|go|rs|c|cpp|h|hpp|ini|conf|gradle|toml|" +
                             "gitignore|env|tf|tf\\.json|feature|adoc|rst)$")
            || !name.contains("."); // sin extensión → probablemente texto
    }

    private String formatTable(List<String> headers, List<List<String>> rows) {
        int cols = headers.size();
        int[] widths = new int[cols];
        for (int i = 0; i < cols; i++) widths[i] = headers.get(i).length();
        for (List<String> row : rows)
            for (int i = 0; i < cols && i < row.size(); i++)
                widths[i] = Math.max(widths[i], row.get(i).length());

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < cols; i++) sb.append(pad(headers.get(i), widths[i])).append(i < cols-1 ? "  " : "");
        sb.append("\n");
        for (int i = 0; i < cols; i++) sb.append("-".repeat(widths[i])).append(i < cols-1 ? "  " : "");
        sb.append("\n");
        for (List<String> row : rows) {
            for (int i = 0; i < cols; i++) {
                String cell = i < row.size() ? row.get(i) : "";
                sb.append(pad(cell, widths[i])).append(i < cols-1 ? "  " : "");
            }
            sb.append("\n");
        }
        return sb.toString().stripTrailing();
    }

    private String pad(String s, int width) {
        return s.length() >= width ? s : s + " ".repeat(width - s.length());
    }
}
