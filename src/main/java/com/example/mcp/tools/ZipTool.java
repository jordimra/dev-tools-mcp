package com.example.mcp.tools;

import com.example.mcp.Tool;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Herramienta ZIP/JAR (spec zip), sobre java.util.zip del JDK:
 *   create  — empaqueta un fichero o un directorio (recursivo) con rutas relativas
 *   list    — tabla de entradas (nombre, tipo, tamaños, fecha), acotada a 500
 *   extract — extrae todo o una entrada a dest, con prevención zip-slip
 *             (rutas absolutas o .. → error y nada escrito)
 *
 * JARs se tratan como ZIP (son ZIP).
 */
public class ZipTool implements Tool {

    private static final int MAX_ENTRIES = 500;

    @Override
    public String name() { return "zip"; }

    @Override
    public String description() {
        return "Archivos ZIP y JAR: crear (create, fichero o directorio recursivo), listar " +
               "entradas (list) y extraer (extract, con prevención zip-slip). Parámetro 'action' requerido.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Map.of(
            "type", "object",
            "properties", new LinkedHashMap<>(Map.of(
                "action",    Map.of("type", "string", "enum", List.of("create", "list", "extract"),
                                    "description", "Operación a realizar"),
                "path",      Map.of("type", "string", "description",
                                    "Fuente: fichero/directorio a empaquetar (create) o ZIP (list, extract)"),
                "dest",      Map.of("type", "string", "description",
                                    "Destino: ruta del ZIP (create) o directorio de extracción (extract)"),
                "overwrite", Map.of("type", "boolean", "description",
                                    "Reemplazar si el destino/fichero ya existe (create, extract)"),
                "entry",     Map.of("type", "string", "description",
                                    "Entrada concreta a extraer (extract; opcional)"))),
            "required", List.of("action", "path")
        );
    }

    @Override
    public String execute(Map<String, Object> args) {
        String action = req(args, "action");
        return switch (action) {
            case "create"  -> create(args);
            case "list"    -> list(args);
            case "extract" -> extract(args);
            default -> throw new IllegalArgumentException("Acción desconocida: " + action);
        };
    }

    // -------------------------------------------------------------------------
    // Acciones
    // -------------------------------------------------------------------------

    private String create(Map<String, Object> args) {
        Path src = Path.of(req(args, "path"));
        if (!Files.exists(src)) throw new IllegalArgumentException("No existe: " + src);
        Path dest = Path.of(req(args, "dest"));
        if (Files.exists(dest) && !boolArg(args, "overwrite"))
            throw new IllegalArgumentException("El archivo ya existe: " + dest +
                ". Usa overwrite:true para reemplazarlo");

        if (dest.getParent() != null) {
            try {
                Files.createDirectories(dest.getParent());
            } catch (IOException e) {
                throw new IllegalArgumentException("No se pudo crear el directorio de destino: " + e.getMessage());
            }
        }

        int count;
        try (var zos = new ZipOutputStream(Files.newOutputStream(dest))) {
            if (Files.isDirectory(src)) {
                List<Path> files = Files.walk(src)
                    .filter(Files::isRegularFile)
                    .sorted(Comparator.naturalOrder())
                    .toList();
                if (files.isEmpty())
                    throw new IllegalArgumentException("El directorio no contiene ficheros: " + src);
                for (Path f : files) {
                    putEntry(zos, src.relativize(f).toString().replace('\\', '/'), f);
                }
                count = files.size();
            } else {
                putEntry(zos, src.getFileName().toString(), src);
                count = 1;
            }
        } catch (IOException e) {
            throw new IllegalArgumentException("Error creando el ZIP " + dest + ": " + e.getMessage());
        }
        return "ZIP creado: " + dest + " (" + count + " fichero(s))";
    }

    private String list(Map<String, Object> args) {
        Path p = Path.of(req(args, "path"));
        if (!Files.exists(p)) throw new IllegalArgumentException("No existe: " + p);

        var rows = new ArrayList<List<String>>();
        try (ZipFile zf = new ZipFile(p.toFile())) {
            Enumeration<? extends ZipEntry> es = zf.entries();
            while (es.hasMoreElements()) {
                ZipEntry ze = es.nextElement();
                rows.add(List.of(
                    ze.getName(),
                    ze.isDirectory() ? "DIR" : "FILE",
                    ze.getSize() >= 0 ? String.valueOf(ze.getSize()) : "-",
                    ze.getCompressedSize() >= 0 ? String.valueOf(ze.getCompressedSize()) : "-",
                    Instant.ofEpochMilli(ze.getTime()).toString()));
            }
        } catch (ZipException zex) {
            throw new IllegalArgumentException("El fichero no es un ZIP válido (corrupto): " + zex.getMessage());
        } catch (IOException ioe) {
            throw new IllegalArgumentException("Error leyendo " + p + ": " + ioe.getMessage());
        }

        int shown = Math.min(rows.size(), MAX_ENTRIES);
        var sb = new StringBuilder();
        sb.append(table(List.of("nombre", "tipo", "tamaño", "comprimido", "fecha"), rows.subList(0, shown)));
        sb.append(rows.size()).append(" entrada(s)");
        if (rows.size() > shown)
            sb.append(" (límite de ").append(MAX_ENTRIES).append(" entradas alcanzado)");
        return sb.toString();
    }

    private String extract(Map<String, Object> args) {
        Path zip = Path.of(req(args, "path"));
        if (!Files.exists(zip)) throw new IllegalArgumentException("No existe: " + zip);
        Path dest = Path.of(req(args, "dest")).toAbsolutePath().normalize();
        if (Files.exists(dest) && !Files.isDirectory(dest))
            throw new IllegalArgumentException("El destino no es un directorio: " + dest);
        String only = opt(args, "entry");

        try (ZipFile zf = new ZipFile(zip.toFile())) {
            // Fase 1: seleccionar y validar entradas ANTES de escribir nada (zip-slip).
            var targets = new ArrayList<ZipEntry>();
            Enumeration<? extends ZipEntry> es = zf.entries();
            while (es.hasMoreElements()) {
                ZipEntry ze = es.nextElement();
                if (only != null && !ze.getName().equals(only)) continue;
                Path out = dest.resolve(ze.getName()).normalize();
                if (!out.startsWith(dest))
                    throw new IllegalArgumentException("Entrada rechazada (fuera del directorio de destino): "
                        + ze.getName());
                targets.add(ze);
            }
            if (targets.isEmpty())
                throw new IllegalArgumentException(only == null
                    ? "El ZIP no contiene entradas"
                    : "La entrada no existe en el ZIP: " + only);

            if (!boolArg(args, "overwrite"))
                for (ZipEntry ze : targets) {
                    if (!ze.isDirectory() && Files.exists(dest.resolve(ze.getName())))
                        throw new IllegalArgumentException("Ya existe: " + dest.resolve(ze.getName())
                            + ". Usa overwrite:true para reemplazarlo");
                }

            // Fase 2: extracción (todas las entradas ya validadas).
            for (ZipEntry ze : targets) {
                Path out = dest.resolve(ze.getName()).normalize();
                if (ze.isDirectory()) {
                    Files.createDirectories(out);
                } else {
                    if (out.getParent() != null) Files.createDirectories(out.getParent());
                    try (InputStream in = zf.getInputStream(ze);
                         OutputStream os = Files.newOutputStream(out)) {
                        in.transferTo(os);
                    }
                }
            }
            return "Extraídas " + targets.size() + " entrada(s) en " + dest;
        } catch (ZipException zex) {
            throw new IllegalArgumentException("El fichero no es un ZIP válido (corrupto): " + zex.getMessage());
        } catch (IOException ioe) {
            throw new IllegalArgumentException("Error extrayendo " + zip + ": " + ioe.getMessage());
        }
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private static void putEntry(ZipOutputStream zos, String name, Path file) throws IOException {
        zos.putNextEntry(new ZipEntry(name));
        Files.copy(file, zos);
        zos.closeEntry();
    }

    private static String table(List<String> header, List<List<String>> rows) {
        int cols = header.size();
        var widths = new int[cols];
        for (int c = 0; c < cols; c++) widths[c] = header.get(c).length();
        for (var r : rows)
            for (int c = 0; c < cols && c < r.size(); c++)
                widths[c] = Math.max(widths[c], r.get(c).length());

        var sb = new StringBuilder();
        sb.append(String.join("  ", header)).append('\n');
        for (var r : rows) {
            for (int c = 0; c < cols; c++) {
                String cell = c < r.size() ? r.get(c) : "";
                sb.append(cell);
                if (c < cols - 1) sb.append(" ".repeat(Math.max(2, widths[c] - cell.length() + 2)));
            }
            sb.append('\n');
        }
        return sb.toString().stripTrailing() + "\n";
    }

    private static boolean boolArg(Map<String, Object> args, String key) {
        return Boolean.TRUE.equals(args.get(key));
    }

    private static String req(Map<String, Object> args, String key) {
        Object v = args.get(key);
        if (v == null) throw new IllegalArgumentException("Falta el argumento '" + key + "'");
        return v.toString();
    }

    private static String opt(Map<String, Object> args, String key) {
        Object v = args.get(key);
        return v == null ? null : v.toString();
    }
}
