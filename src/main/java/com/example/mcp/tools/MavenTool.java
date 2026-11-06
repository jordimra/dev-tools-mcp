package com.example.mcp.tools;

import com.example.mcp.ExternalProcess;
import com.example.mcp.Tool;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.Stream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/**
 * Herramienta Maven (spec maven), vía binario `mvn` (design D2):
 *   run  — ejecuta un goal en el proyecto (timeout 300 s, salida acotada
 *          a 50 000 caracteres, reporta código de salida; modo batch -B)
 *   pom  — parsea el pom.xml: GAV del proyecto, dependencias (con scope)
 *          y plugins declarados
 *   deps — busca un artefacto (groupId/artifactId, versión opcional) en el
 *          repositorio local (~/.m2/repository) y lista las versiones
 *          instaladas con sus rutas
 */
public class MavenTool implements Tool {

    private static final long RUN_TIMEOUT_MS = 300_000;
    private static final int MAX_OUTPUT_CHARS = 50_000;
    private static final int MAX_DEPS_RESULTS = 50;

    @Override
    public String name() { return "maven"; }

    @Override
    public String description() {
        return "Maven: ejecutar un goal en un proyecto (run, timeout 300 s), leer el pom.xml " +
               "(pom: GAV, dependencias, plugins) y listar versiones instaladas de un artefacto " +
               "en el repositorio local (deps). Parámetro 'action' requerido.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Map.of(
            "type", "object",
            "properties", new LinkedHashMap<>(Map.of(
                "action",    Map.of("type", "string", "enum", List.of("run", "pom", "deps"),
                                   "description", "Operación a realizar"),
                "goal",      Map.of("type", "string",
                                   "description", "Goal a ejecutar (run), p. ej. 'validate', 'package'"),
                "path",      Map.of("type", "string",
                                   "description", "Directorio del proyecto (run, pom; por defecto, el del servidor)"),
                "groupId",   Map.of("type", "string", "description", "groupId del artefacto (deps)"),
                "artifactId",Map.of("type", "string", "description", "artifactId del artefacto (deps)"),
                "version",   Map.of("type", "string",
                                   "description", "Versión concreta (deps; opcional)"),
                "repo",      Map.of("type", "string",
                                   "description", "Repositorio local Maven (deps; por defecto ~/.m2/repository)"))),
            "required", List.of("action")
        );
    }

    @Override
    public String execute(Map<String, Object> args) {
        String action = req(args, "action");
        return switch (action) {
            case "run"  -> run(args);
            case "pom"  -> pom(args);
            case "deps" -> deps(args);
            default -> throw new IllegalArgumentException("Acción desconocida: " + action);
        };
    }

    // -------------------------------------------------------------------------
    // Acciones
    // -------------------------------------------------------------------------

    private String run(Map<String, Object> args) {
        String goal = req(args, "goal");
        String project = opt(args, "path");
        if (project != null) {
            Path p = Path.of(project);
            if (!Files.isDirectory(p)) throw new IllegalArgumentException("No existe el proyecto: " + p);
        }

        var argv = new ArrayList<String>(List.of("mvn", "-o", "-B"));
        for (String token : goal.split("\\s+")) argv.add(token);

        ExternalProcess.Result r;
        try {
            r = ExternalProcess.run(argv, RUN_TIMEOUT_MS, project);
        } catch (IOException e) {
            throw new IllegalArgumentException("Maven no está disponible (mvn no encontrado en el PATH): "
                + e.getMessage());
        }

        if (r.timedOut()) {
            throw new IllegalArgumentException("El goal superó el timeout de " + (RUN_TIMEOUT_MS / 1000) + " s. "
                + "Salida parcial: " + tail(r.stdout(), 2000));
        }

        var sb = new StringBuilder();
        sb.append("Código de salida: ").append(r.exitCode()).append('\n');
        String out = r.stdout().strip() + (r.stderr().strip().isEmpty() ? "" : "\n[stderr]\n" + r.stderr().strip());
        if (out.isEmpty()) out = "(sin salida)";
        sb.append(truncate(out, MAX_OUTPUT_CHARS));
        if (!r.success())
            sb.append("\n(Fallo de Maven: exit ").append(r.exitCode()).append(')');
        return sb.toString();
    }

    private String pom(Map<String, Object> args) {
        String project = opt(args, "path");
        Path dir = Path.of(project == null ? System.getProperty("user.dir") : project);
        Path pomPath = dir.resolve("pom.xml");
        if (!Files.exists(pomPath))
            throw new IllegalArgumentException("No existe pom.xml en: " + dir);

        Document doc;
        try {
            var factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(false);
            doc = factory.newDocumentBuilder().parse(pomPath.toFile());
        } catch (Exception e) {
            throw new IllegalArgumentException("Error parseando " + pomPath + ": " + e.getMessage());
        }

        Element root = doc.getDocumentElement();
        if (!root.getTagName().equals("project"))
            throw new IllegalArgumentException("El fichero no parece un pom.xml (raíz: <" + root.getTagName() + ">)");

        String groupId    = text(direct(root, "groupId"));
        String artifactId = text(direct(root, "artifactId"));
        String version    = text(direct(root, "version"));
        String packaging  = text(direct(root, "packaging"));

        var sb = new StringBuilder();
        sb.append("Proyecto: ").append(nvl(groupId)).append(':')
          .append(nvl(artifactId)).append(':').append(nvl(version));
        if (packaging != null) sb.append(" (").append(packaging).append(')');
        sb.append('\n');

        // Dependencias declaradas (project/dependencies)
        Element deps = direct(root, "dependencies");
        var rows = new ArrayList<String[]>();
        if (deps != null) {
            for (Element d : childElements(deps, "dependency"))
                rows.add(new String[]{
                    nvl(text(direct(d, "groupId"))),
                    nvl(text(direct(d, "artifactId"))),
                    nvl(text(direct(d, "version"))),
                    nvlOr(text(direct(d, "scope")), "compile")});
        }
        if (rows.isEmpty()) {
            sb.append("Dependencias: (ninguna)\n");
        } else {
            sb.append(table(List.of("groupId", "artifactId", "versión", "scope"), rows));
            sb.append(rows.size()).append(" dependencia(s)\n");
        }

        // Plugins (project/build/plugins)
        Element build = direct(root, "build");
        Element plugins = build == null ? null : direct(build, "plugins");
        var prows = new ArrayList<String[]>();
        if (plugins != null) {
            for (Element p : childElements(plugins, "plugin"))
                prows.add(new String[]{
                    nvl(text(direct(p, "groupId"))),
                    nvl(text(direct(p, "artifactId"))),
                    nvl(text(direct(p, "version"))) });
        }
        if (prows.isEmpty()) {
            sb.append("Plugins: (ninguno)");
        } else {
            sb.append(table(List.of("groupId", "artifactId", "versión"), prows));
            sb.append(prows.size()).append(" plugin(s)");
        }
        return sb.toString();
    }

    private String deps(Map<String, Object> args) {
        String artifactId = req(args, "artifactId");
        String groupId = opt(args, "groupId");
        String version = opt(args, "version");
        Path repo = Path.of(opt(args, "repo") == null
            ? System.getProperty("user.home") + "/.m2/repository"
            : opt(args, "repo"));
        if (!Files.isDirectory(repo))
            throw new IllegalArgumentException("No existe el repositorio local Maven: " + repo);

        Path base;
        if (groupId != null) {
            base = repo.resolve(groupId.replace('.', '/')).resolve(artifactId);
        } else {
            // Sin groupId: buscar el directorio del artifactId (contiene directorios de versión).
            var found = new ArrayList<Path>();
            try (Stream<Path> s = Files.walk(repo, 12)) {
                for (Path p : s.filter(Files::isDirectory)
                              .filter(p -> p.getFileName() != null
                                   && p.getFileName().toString().equals(artifactId))
                              .toList()) {
                    if (hasDirectoryChild(p)) found.add(p);
                    if (found.size() >= 100) break;
                }
            } catch (IOException e) {
                throw new IllegalArgumentException("Error recorriendo el repositorio local: " + e.getMessage());
            }
            if (found.isEmpty())
                return "No se encontró ninguna versión de '" + artifactId + "' en " + repo;
            if (found.size() > 1)
                throw new IllegalArgumentException("Ambiguo: el artifactId '" + artifactId
                    + "' existe en " + found.size() + " rutas. Indica también 'groupId'");
            base = found.get(0);
        }

        if (!Files.isDirectory(base))
            return "No se encontró ninguna versión de '" + artifactId + "' en " + repo;

        var versions = new TreeSet<String>();
        try (Stream<Path> s = Files.list(base)) {
            for (Path v : s.filter(Files::isDirectory).toList())
                versions.add(v.getFileName().toString());
        } catch (IOException e) {
            throw new IllegalArgumentException("Error listando " + base + ": " + e.getMessage());
        }

        var sb = new StringBuilder();
        sb.append(artifactId).append(" en ").append(base).append('\n');
        int shown = 0;
        for (String v : versions) {
            if (version != null && !v.equals(version)) continue;
            if (shown >= MAX_DEPS_RESULTS) {
                sb.append("(límite de ").append(MAX_DEPS_RESULTS).append(" versiones alcanzado)\n");
                break;
            }
            Path jar = base.resolve(v).resolve(artifactId + "-" + v + ".jar");
            sb.append("- ").append(v)
              .append("  (").append(Files.exists(jar) ? "jar instalado" : "solo pom/metadata")
              .append(": ").append(base.resolve(v)).append('\n');
            shown++;
        }
        if (shown == 0)
            sb.append("Ninguna versión coincide" + (version != null ? " con " + version : "") + '\n');
        return sb.toString().strip() + '\n';
    }

    // -------------------------------------------------------------------------
    // Helpers (XML sin namespace: setNamespaceAware(false))
    // -------------------------------------------------------------------------

    /** Hijo directo de 'parent' con la etiqueta dada, o null. */
    private static Element direct(Element parent, String tag) {
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling())
            if (n instanceof Element e && e.getTagName().equals(tag)) return e;
        return null;
    }

    private static List<Element> childElements(Element parent, String tag) {
        var out = new ArrayList<Element>();
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling())
            if (n instanceof Element e && e.getTagName().equals(tag)) out.add(e);
        return out;
    }

    private static String text(Element e) {
        return e == null ? null : e.getTextContent().strip();
    }

    private static boolean hasDirectoryChild(Path p) {
        try (Stream<Path> s = Files.list(p)) {
            return s.anyMatch(Files::isDirectory);
        } catch (IOException e) {
            return false;
        }
    }

    private static String nvl(String s) {
        return s == null ? "(heredado)" : s;
    }

    private static String nvlOr(String s, String def) {
        return (s == null || s.isEmpty()) ? def : s;
    }

    private static String truncate(String s, int max) {
        if (s.length() <= max) return s;
        return s.substring(0, max) + "\n\n[salida truncada: " + (s.length() - max) + " caracteres omitidos — límite de "
            + max + " alcanzado]";
    }

    private static String tail(String s, int max) {
        if (s == null || s.isEmpty()) return "(sin salida)";
        s = s.strip();
        return s.length() <= max ? s : "…" + s.substring(s.length() - max);
    }

    private static String table(List<String> header, List<String[]> rows) {
        int cols = header.size();
        var widths = new int[cols];
        for (int c = 0; c < cols; c++) widths[c] = header.get(c).length();
        for (var r : rows)
            for (int c = 0; c < cols && c < r.length; c++)
                widths[c] = Math.max(widths[c], r[c].length());
        var sb = new StringBuilder();
        sb.append(String.join("  ", header)).append('\n');
        for (var r : rows) {
            for (int c = 0; c < cols; c++) {
                String cell = c < r.length ? r[c] : "";
                sb.append(cell);
                if (c < cols - 1) sb.append(" ".repeat(Math.max(2, widths[c] - cell.length() + 2)));
            }
            sb.append('\n');
        }
        return sb.toString();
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
