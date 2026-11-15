package com.example.mcp.tools;

import com.example.mcp.Tool;
import com.example.mcp.ToolArgs;
import com.example.mcp.browser.BrowserSession;
import com.example.mcp.browser.DriverHandle;
import com.example.mcp.browser.DriverProcess;
import com.example.mcp.browser.DriverResolver;
import com.example.mcp.browser.W3cClient;
import com.example.mcp.browser.W3cException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Herramienta de navegación web (spec {@code browser}, change
 * add-browser-control): control de Chrome, Edge y Firefox mediante sus
 * ejecutables WebDriver (protocolo W3C, design DEC-B3) a través de los
 * binarios de {@code driver/}.
 *
 * <p>Sesiones múltiples concurrentes (una por navegador, DEC-B2):
 * {@code start}/{@code close}/{@code status} gestionan el ciclo de vida;
 * las demás acciones operan sobre la sesión del navegador indicado
 * (parámetro {@code browser}). Headless por defecto (DEC-B4).
 *
 * <p>Errores: toda falla responde {@code isError:true} (excepción con
 * mensaje claro, la convierte {@code ToolAdapter}). Si una sesión muere
 * externamente, la siguiente acción la detecta, limpia los procesos y lo
 * reporta (spec «Errores y limpieza de sesiones»).
 */
public class BrowserTool implements Tool {

    /** Directorio de trabajo del servidor (base de {@code driver/} y screenshots;
     *  mutable de paquete para tests, design D8). */
    static Path workDir = Path.of("");

    /** Timeout de carga por defecto y tope (spec «Navegación»). */
    static final int DEFAULT_TIMEOUT_S = 30;
    static final int MAX_TIMEOUT_S = 120;

    /** Límites de salida (spec seguridad-y-limites, «Límite de salida de la herramienta browser»). */
    static final int FIND_DEFAULT_LIMIT = 10;
    static final int FIND_MAX_LIMIT = 50;
    static final int FIND_TEXT_MAX = 100;
    static final int ELEMENT_TEXT_MAX = 10_000;
    /** Tope de salida de source y script (spec seguridad-y-limites). */
    static final int OUTPUT_MAX = 100_000;

    /** wait_for: timeout defecto y tope (design D1, DEC-W1). */
    static final int WAIT_DEFAULT_TIMEOUT_S = 10;
    static final int WAIT_MAX_TIMEOUT_S = 60;
    /** wait_for: intervalo de polling fijo (design D2, DEC-W2). */
    static final int WAIT_POLL_MS = 250;
    /** wait_for: objetivos válidos (spec «Espera explícita (wait_for)»). */
    static final java.util.Set<String> WAIT_TARGETS =
            java.util.Set.of("selector", "url", "title", "js");

    private final ObjectMapper json = new ObjectMapper();
    /** Sesiones activas: navegador → sesión (una por navegador, DEC-B2). */
    private final Map<String, BrowserSession> sessions = new LinkedHashMap<>();
    /** Arranque del driver (inyectable en tests: driver sintético, design D8). */
    private final java.util.function.BiFunction<Path, String, DriverHandle> launcher;

    public BrowserTool() {
        this(DriverProcess::launch);
    }

    /**
     * Constructor inyectable (tests con driver sintético, design D8).
     *
     * @param launcher arranca el driver: (ejecutable, navegador) → handle
     */
    public BrowserTool(java.util.function.BiFunction<Path, String, DriverHandle> launcher) {
        this.launcher = launcher;
    }

    @Override
    public String name() { return "browser"; }

    @Override
    public String description() {
        return "Navegadores Chrome/Edge/Firefox vía WebDriver (protocolo W3C). " +
               "Gestión de sesión (start, close, status; headless por defecto), " +
               "navegación (open, back, forward, refresh, url, title), " +
               "página (source), elementos (find, click, fill, text, attribute; " +
               "selector CSS por defecto o using:xpath), screenshot (PNG a fichero) " +
               "y script (JavaScript síncrono). Parámetros 'action' y 'browser' " +
               "(chrome|edge|firefox); sesiones concurrentes por navegador. " +
                "wait_for: espera explícita (target selector|url|title|js, " +
                "timeout 10-60 s).";
    }

    @Override
    public Map<String, Object> inputSchema() {
        var props = new LinkedHashMap<String, Object>();
        props.put("action",  Map.of("type", "string",
            "enum", List.of("start", "close", "status", "open", "back",
                "forward", "refresh", "url", "title", "source", "find",
                "click", "fill", "text", "attribute", "screenshot", "script",
                "wait_for"),
            "description", "Operación a realizar"));
        props.put("browser", Map.of("type", "string",
            "enum", List.of("chrome", "edge", "firefox"),
            "description", "Navegador (obligatorio salvo en 'status')"));
        props.put("url",     Map.of("type", "string",
            "description", "URL a abrir (open; http, https o about:blank)"));
        props.put("headless",Map.of("type", "boolean",
            "description", "Abrir sin ventanas visibles (start; por defecto true)"));
        props.put("timeout_seconds", Map.of("type", "integer",
            "description", "Tiempo máximo en segundos: carga de página (start; "
                + "defecto 30, máximo 120) o espera (wait_for; defecto 10, máximo 60)"));
        props.put("driver_path", Map.of("type", "string",
            "description", "Ruta explícita del ejecutable del driver (start)"));
        props.put("selector", Map.of("type", "string",
            "description", "Selector del elemento (find, click, fill, text, attribute)"));
        props.put("using",   Map.of("type", "string",
            "enum", List.of("css selector", "xpath"),
            "description", "Tipo de selector (por defecto css selector)"));
        props.put("limit",   Map.of("type", "integer",
            "description", "Máximo de coincidencias de find (defecto 10, máximo 50)"));
        props.put("text",    Map.of("type", "string",
            "description", "Texto a escribir en el campo (fill)"));
        props.put("name",    Map.of("type", "string",
            "description", "Nombre del atributo (attribute)"));
        props.put("path",    Map.of("type", "string",
            "description", "Fichero destino del PNG (screenshot; defecto: nombre temporal junto al servidor)"));
        props.put("code",    Map.of("type", "string",
            "description", "Código JavaScript a ejecutar (script); basta una " +
                "expresión final o un return explícito"));
        props.put("args",    Map.of("type", "array",
            "description", "Argumentos primitivos para el script (script)"));
        props.put("target",  Map.of("type", "string",
            "enum", List.of("selector", "url", "title", "js"),
            "description", "Objetivo de wait_for (defecto selector): selector "
                + "(CSS por defecto o using:xpath), url o title (substring) o "
                + "js (script que evalúe a valor truthy)"));
        props.put("value",   Map.of("type", "string",
            "description", "Valor esperado de wait_for: selector (target:selector), "
                + "substring (target:url o title) o código JavaScript (target:js)"));
        props.put("negate",  Map.of("type", "boolean",
            "description", "wait_for: esperar a que el selector DEJE de coincidir "
                + "(solo target:selector; defecto false)"));
        return Map.of("type", "object", "properties", props,
            "required", List.of("action"));
    }

    @Override
    public String execute(Map<String, Object> args) {
        String action = ToolArgs.requiredStr(args, "action");
        return switch (action) {
            case "start"   -> start(args);
            case "close"   -> close(args);
            case "status"  -> status();
            case "open"    -> open(args);
            case "back"    -> nav(args, "back");
            case "forward" -> nav(args, "forward");
            case "refresh" -> nav(args, "refresh");
            case "url"     -> url(args);
            case "title"   -> title(args);
            case "find"    -> find(args);
            case "click"   -> click(args);
            case "fill"    -> fill(args);
            case "text"    -> text(args);
            case "attribute" -> attribute(args);
            case "source"   -> source(args);
            case "script"   -> script(args);
            case "wait_for" -> waitFor(args);
            case "screenshot" -> screenshot(args);
            default -> throw new IllegalStateException(
                "Acción aún no implementada: " + action);
        };
    }

    /** Cierra todas las sesiones activas (llamado al finalizar el servidor). */
    public void shutdown() {
        for (var s : sessions.values()) s.closeQuietly();
        sessions.clear();
    }

    // -------------------------------------------------------------------------
    // Sesión (tarea 2.1)
    // -------------------------------------------------------------------------

    private String start(Map<String, Object> args) {
        String browser = ToolArgs.requiredStr(args, "browser");
        boolean headless = boolArg(args, "headless", true);
        int timeoutS = timeoutSecondsArg(args);
        String driverPath = ToolArgs.optStr(args, "driver_path");

        // Reposición: si ya hay sesión de ese navegador, se cierra primero (DEC-B2).
        BrowserSession previa = sessions.remove(browser);
        if (previa != null) previa.closeQuietly();

        Path driverExe;
        DriverHandle driverProc;
        try {
            driverExe = DriverResolver.resolve(browser, driverPath, workDir);
            driverProc = launcher.apply(driverExe, browser);
        } catch (W3cException e) {
            throw new IllegalArgumentException("No se pudo iniciar la sesión de "
                + browser + ": " + e.getMessage());
        }

        var client = new W3cClient(driverProc.port(),
            Duration.ofSeconds(timeoutS + 30L));
        try {
            String sessionId = client.newSession(capabilities(browser, headless));
            // Timeout de carga: comando W3C `timeouts` (pageLoadTimeout no es
            // una capacidad; chromedriver moderno la rechaza, design D4).
            client.setPageLoadTimeout(sessionId, Duration.ofSeconds(timeoutS));
            var session = new BrowserSession(browser, driverProc, client,
                sessionId, headless, timeoutS);
            sessions.put(browser, session);
            return "Sesión de " + browser + " iniciada (" + (headless ? "headless" : "visible")
                + ", timeout " + timeoutS + " s, driver: " + driverExe + ")";
        } catch (W3cException e) {
            // El driver arrancó pero no pudo crear la sesión (p. ej. navegador
            // ausente o desajuste de versiones): limpiar y reportar su mensaje.
            driverProc.close();
            throw new IllegalArgumentException("No se pudo iniciar la sesión de "
                + browser + ": " + e.getMessage());
        }
    }

    private String close(Map<String, Object> args) {
        String browser = ToolArgs.requiredStr(args, "browser");
        BrowserSession s = sessions.remove(browser);
        if (s == null)
            throw new IllegalArgumentException("No hay sesión activa de " + browser);
        s.closeQuietly();
        return "Sesión de " + browser + " cerrada";
    }

    private String status() {
        if (sessions.isEmpty()) return "Sin sesiones activas";
        var sb = new StringBuilder();
        for (var it = sessions.entrySet().iterator(); it.hasNext(); ) {
            var s = it.next().getValue();
            String url;
            try {
                url = s.client().getUrl(s.id());
            } catch (W3cException e) {
                if (e.isDead()) { killSession(s); continue; }
                url = "(error: " + e.getMessage() + ")";
            }
            if (sb.length() > 0) sb.append('\n');
            sb.append(s.browser()).append(" | ").append(url)
              .append(" | ").append(s.headless() ? "headless" : "visible");
        }
        return sb.isEmpty() ? "Sin sesiones activas" : sb.toString();
    }

    // ---------------------------------------------------------------------
    // Navegación (tarea 2.2, spec «Navegación»)
    // ---------------------------------------------------------------------

    /** open: valida la URL, navega y responde con URL y título resultantes. */
    private String open(Map<String, Object> args) {
        String browser = ToolArgs.requiredStr(args, "browser");
        String url = ToolArgs.requiredStr(args, "url");
        validateUrl(url);
        return withSession(browser, s -> {
            s.client().navigateUrl(s.id(), url);
            return "Página abierta: " + s.client().getUrl(s.id())
                + " (título: " + s.client().getTitle(s.id()) + ")";
        });
    }

    /** back/forward/refresh: navega y responde con URL y título resultantes. */
    private String nav(Map<String, Object> args, String accion) {
        String browser = ToolArgs.requiredStr(args, "browser");
        return withSession(browser, s -> {
            switch (accion) {
                case "back"    -> s.client().navigateBack(s.id());
                case "forward" -> s.client().navigateForward(s.id());
                default        -> s.client().navigateRefresh(s.id());
            }
            return "Navegación " + accion + ": " + s.client().getUrl(s.id())
                + " (título: " + s.client().getTitle(s.id()) + ")";
        });
    }

    /** url: URL de la página actual. */
    private String url(Map<String, Object> args) {
        String browser = ToolArgs.requiredStr(args, "browser");
        return withSession(browser, s -> s.client().getUrl(s.id()));
    }

    /** title: título de la página actual. */
    private String title(Map<String, Object> args) {
        String browser = ToolArgs.requiredStr(args, "browser");
        return withSession(browser, s -> s.client().getTitle(s.id()));
    }

    /** open: solo esquemas http, https y about:blank (spec «Navegación»). */
    private static void validateUrl(String url) {
        String u = url.strip().toLowerCase(Locale.ROOT);
        if (u.startsWith("http://") || u.startsWith("https://") || u.equals("about:blank")) return;
        throw new IllegalArgumentException("URL no válida: '" + url
            + "' (esquemas permitidos: http://, https:// o about:blank)");
    }

    // ---------------------------------------------------------------------
    // Elementos (tarea 2.3, specs «Búsqueda de elementos»/«Interacción»)
    // ---------------------------------------------------------------------

    /** find: hasta `limit` coincidencias con referencia, tag y texto (≤100 chars). */
    private String find(Map<String, Object> args) {
        String browser = ToolArgs.requiredStr(args, "browser");
        String selector = ToolArgs.requiredStr(args, "selector");
        String using = usingArg(args);
        int limit = findLimit(args);
        return withSession(browser, s -> {
            List<String> els = s.client().findElements(s.id(), using, selector);
            if (els.isEmpty())
                return "Sin coincidencias para " + using + " '" + selector + "'";
            boolean listTruncated = els.size() > limit;
            int n = listTruncated ? limit : els.size();
            var sb = new StringBuilder();
            for (int i = 0; i < n; i++) {
                String el = els.get(i);
                String tag = s.client().elementTag(s.id(), el);
                String t = s.client().elementText(s.id(), el);
                if (t.length() > FIND_TEXT_MAX) t = t.substring(0, FIND_TEXT_MAX) + "…";
                if (sb.length() > 0) sb.append('\n');
                sb.append(i + 1).append(". [").append(el).append("] <").append(tag).append("> ")
                  .append(t.isEmpty() ? "(sin texto)" : t);
            }
            String out = n + " coincidencia" + (n == 1 ? "" : "s") + " para " + using + " '"
                + selector + "':\n" + sb;
            if (listTruncated) {
                int om = els.size() - n;
                out += "\n\n[listado truncado: " + om + " coincidencia" + (om == 1 ? "" : "s")
                    + " omitida" + (om == 1 ? "" : "s") + " — límite de " + n + " alcanzado]";
            }
            return out;
        });
    }

    /** click: pulsa el primer elemento que coincide. */
    private String click(Map<String, Object> args) {
        String browser = ToolArgs.requiredStr(args, "browser");
        String selector = ToolArgs.requiredStr(args, "selector");
        String using = usingArg(args);
        return withSession(browser, s -> {
            String el = firstElement(s, using, selector);
            s.client().elementClick(s.id(), el);
            return "Elemento [" + el + "] pulsado (" + using + " '" + selector + "')";
        });
    }

    /** fill: limpia el primer elemento que coincide y escribe `text`. */
    private String fill(Map<String, Object> args) {
        String browser = ToolArgs.requiredStr(args, "browser");
        String selector = ToolArgs.requiredStr(args, "selector");
        String text = ToolArgs.requiredStr(args, "text");
        String using = usingArg(args);
        return withSession(browser, s -> {
            String el = firstElement(s, using, selector);
            s.client().elementClear(s.id(), el); // limpia antes de escribir (spec)
            s.client().elementSendKeys(s.id(), el, text);
            return "Texto escrito en [" + el + "] (" + using + " '" + selector + "')";
        });
    }

    /** text: texto visible del primer elemento, acotado a 10 000 caracteres. */
    private String text(Map<String, Object> args) {
        String browser = ToolArgs.requiredStr(args, "browser");
        String selector = ToolArgs.requiredStr(args, "selector");
        String using = usingArg(args);
        return withSession(browser, s -> {
            String el = firstElement(s, using, selector);
            String t = s.client().elementText(s.id(), el);
            if (t.length() <= ELEMENT_TEXT_MAX) return t;
            return t.substring(0, ELEMENT_TEXT_MAX) + "\n\n[contenido truncado: "
                + (t.length() - ELEMENT_TEXT_MAX) + " caracteres omitidos — límite de "
                + ELEMENT_TEXT_MAX + " alcanzado]";
        });
    }

    /** attribute: valor del atributo `name` del primer elemento (o su ausencia). */
    private String attribute(Map<String, Object> args) {
        String browser = ToolArgs.requiredStr(args, "browser");
        String selector = ToolArgs.requiredStr(args, "selector");
        String name = ToolArgs.requiredStr(args, "name");
        String using = usingArg(args);
        return withSession(browser, s -> {
            String el = firstElement(s, using, selector);
            String v = s.client().elementAttribute(s.id(), el, name);
            return v == null
                ? "El atributo '" + name + "' no existe en [" + el + "]"
                : "Atributo '" + name + "' de [" + el + "]: " + v;
        });
    }

    /** Primer elemento que coincide o error sugiriendo `wait_for`/`find` (spec «Interacción»). */
    private String firstElement(BrowserSession s, String using, String selector) {
        List<String> els = s.client().findElements(s.id(), using, selector);
        if (els.isEmpty())
            throw new IllegalArgumentException("Sin coincidencias para " + using + " '" + selector
                + "' (usa la acción 'wait_for' si el elemento puede aparecer; "
                + "revísalo con la acción 'find')");
        return els.get(0);
    }

    /** Tipo de selector: CSS por defecto o XPath (spec «Búsqueda de elementos»). */
    private static String usingArg(Map<String, Object> args) {
        String u = ToolArgs.optStr(args, "using");
        if (u == null || u.isBlank()) return "css selector";
        return switch (u.strip()) {
            case "css selector", "css" -> "css selector";
            case "xpath" -> "xpath";
            default -> throw new IllegalArgumentException(
                "using no válido: '" + u + "' (valores: 'css selector' o 'xpath')");
        };
    }

    /** Límite de coincidencias de find: defecto 10, tope 50 (spec seguridad-y-limites). */
    private static int findLimit(Map<String, Object> args) {
        int l = ToolArgs.intVal(args, "limit", FIND_DEFAULT_LIMIT);
        if (l < 1)
            throw new IllegalArgumentException("limit debe ser ≥ 1");
        return Math.min(l, FIND_MAX_LIMIT);
    }

    // ---------------------------------------------------------------------
    // Contenido de página (tarea 2.4, specs «Fuente HTML»/«JavaScript»/«Captura»)
    // ---------------------------------------------------------------------

    /** source: HTML completo de la página, acotado a 100 000 caracteres con aviso. */
    private String source(Map<String, Object> args) {
        String browser = ToolArgs.requiredStr(args, "browser");
        return withSession(browser, s -> truncateOutput(s.client().getSource(s.id())));
    }

    /** script: JavaScript síncrono con `args` primitivos opcionales; resultado como texto.
     *  El código se envuelve para que una expresión suelta devuelva su valor: W3C
     *  compila el script como cuerpo de función y exige return explícito (design D2).
     *  `eval` devuelve el valor de completado de la última sentencia (las expresiones
     *  sueltas incluidas) con acceso a los args W3C vía `arguments`; si el código usa
     *  `return` a nivel superior (ilegal en eval), se reenvuelve como cuerpo de función
     *  y los args se reenvían con `.apply(null, arguments)` (design D2). */
    private String script(Map<String, Object> args) {
        String browser = ToolArgs.requiredStr(args, "browser");
        String code = ToolArgs.requiredStr(args, "code");
        List<Object> jsArgs = scriptArgs(args);
        return withSession(browser, s ->
            truncateOutput(renderResult(
                s.client().executeScript(s.id(), wrapScript(code), jsArgs))));
    }

    /**
     * Envuelve el código del usuario para que una expresión suelta devuelva su
     * valor: W3C compila el script como cuerpo de función y exige return
     * explícito; {@code eval} devuelve el valor de completación de la última
     * sentencia con acceso a los args W3C vía {@code arguments}; si el código
     * usa {@code return} a nivel superior (ilegal en eval), se reenvuelve como
     * cuerpo de función (design D2). Lo comparten la acción {@code script} y
     * el objetivo {@code js} de {@code wait_for} (design D5).
     */
    static String wrapScript(String code) {
        return "return (function(){ try { return eval(" + stringLiteral(code)
            + "); } catch (e) { if (e instanceof SyntaxError && /return/.test(e.message)) "
            + "return (function(){" + code + "}).apply(null, arguments); throw e; } })()";
    }

    /** El código JS como literal de string (comillas y escapes seguros para eval). */
    private static String stringLiteral(String code) {
        try {
            return LITERAL_MAPPER.writeValueAsString(code);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException("No se pudo codificar el código JS", e);
        }
    }

    private static final ObjectMapper LITERAL_MAPPER = new ObjectMapper();

    /** screenshot: guarda el PNG en `path` (o nombre por defecto) y devuelve ruta + bytes. */
    private String screenshot(Map<String, Object> args) {
        String browser = ToolArgs.requiredStr(args, "browser");
        Path dest = screenshotDest(browser, ToolArgs.optStr(args, "path"));
        return withSession(browser, s -> {
            byte[] png = s.client().screenshot(s.id());
            try {
                Path dir = dest.toAbsolutePath().getParent();
                if (dir != null) Files.createDirectories(dir);
                Files.write(dest, png);
            } catch (IOException e) {
                throw new IllegalArgumentException("No se pudo guardar el PNG en " + dest
                    + ": " + e.getMessage());
            }
            return "Screenshot guardado: " + dest.toAbsolutePath() + " (" + png.length + " bytes)";
        });
    }

    /** Resultado del script como texto: JSON si no es una cadena (spec «JavaScript»). */
    private static String renderResult(JsonNode v) {
        if (v == null || v.isNull()) return "(sin valor)";
        return v.isTextual() ? v.asText() : v.toString();
    }

    /** script: argumentos opcionales, solo primitivos (string, número, booleano). */
    private static List<Object> scriptArgs(Map<String, Object> args) {
        Object v = args.get("args");
        if (v == null) return null;
        if (!(v instanceof List<?> l))
            throw new IllegalArgumentException("args debe ser un array de valores primitivos");
        var out = new ArrayList<Object>(l.size());
        for (Object a : l) {
            if (a instanceof String || a instanceof Number || a instanceof Boolean) out.add(a);
            else throw new IllegalArgumentException(
                "args solo admite valores primitivos (string, número o booleano)");
        }
        return out;
    }

    /** Destino del screenshot: `path` explícita o browser-<browser>-<marca>.png junto al CWD. */
    private static Path screenshotDest(String browser, String explicit) {
        if (explicit != null && !explicit.isBlank()) return Path.of(explicit);
        return workDir.resolve("browser-" + browser + "-"
            + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + ".png");
    }

    /** Tope de salida de source/script: 100 000 caracteres con aviso (seguridad-y-limites). */
    private static String truncateOutput(String s) {
        if (s.length() <= OUTPUT_MAX) return s;
        return s.substring(0, OUTPUT_MAX) + "\n\n[contenido truncado: " + (s.length() - OUTPUT_MAX)
            + " caracteres omitidos — límite de " + OUTPUT_MAX + " alcanzado]";
    }

    // ---------------------------------------------------------------------
    // Espera explícita (tareas 1.1-3.1, spec «Espera explícita (wait_for)»)
    // ---------------------------------------------------------------------

    /**
     * wait_for: espera explícita con polling fijo de 250 ms (design D2/D7).
     * Validación de argumentos: {@code target} (enum, defecto {@code selector}),
     * {@code value} (obligatorio), {@code negate} (solo {@code target:selector},
     * design D4) y {@code timeout_seconds} 1-60 (design D1).
     */
    private String waitFor(Map<String, Object> args) {
        String targetRaw = ToolArgs.optStr(args, "target");
        String target = (targetRaw == null || targetRaw.isBlank())
            ? "selector" : targetRaw.strip().toLowerCase(Locale.ROOT);
        if (!WAIT_TARGETS.contains(target))
            throw new IllegalArgumentException("target no válido: '" + target
                + "' (valores: selector, url, title, js)");
        String value = ToolArgs.optStr(args, "value");
        if (value == null || value.isBlank())
            throw new IllegalArgumentException("wait_for requiere el argumento 'value' "
                + "(valor esperado del objetivo '" + target + "')");
        boolean negate = boolArg(args, "negate", false);
        if (negate && !target.equals("selector"))
            throw new IllegalArgumentException("negate solo es válido con target:selector "
                + "(objetivo actual: '" + target + "'); para los demás objetivos exprese "
                + "la negación en el valor o el script (design D4)");
        int timeoutS = waitForTimeoutSeconds(args);
        String using = usingArg(args);
        String browser = ToolArgs.requiredStr(args, "browser");
        return withSession(browser, s -> {
            long startNanos = System.nanoTime();
            long deadlineNanos = startNanos
                + java.util.concurrent.TimeUnit.SECONDS.toNanos(timeoutS);
            int checks = 0;
            while (true) {
                checks++;
                boolean met;
                try {
                    met = targetMet(s, target, value, negate, using);
                } catch (W3cException e) {
                    if (e.isDead()) throw e; // sesión muerta: la limpia withSession
                    if (target.equals("js")) continue; // error JS: no cumplido (design D5)
                    throw e;
                }
                if (met) {
                    double secs = (System.nanoTime() - startNanos) / 1_000_000_000.0;
                    return String.format(Locale.ROOT,
                        "wait_for: OK — %s (%s) cumplido en %.1f s (%d comprobaciones)",
                        target, describeValue(value), secs, checks);
                }
                if (System.nanoTime() >= deadlineNanos)
                    throw new IllegalStateException(
                        timeoutMessage(target, value, timeoutS));
                try {
                    Thread.sleep(WAIT_POLL_MS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalArgumentException(
                        "La espera wait_for fue interrumpida");
                }
            }
        });
    }

    /**
     * wait_for: resolución del timeout (design D1): ausente → 10 s; fuera de
     * 1-60 → error indicando el rango. Package-private para tests sin espera.
     */
    static int waitForTimeoutSeconds(Map<String, Object> args) {
        Object v = args.get("timeout_seconds");
        if (!(v instanceof Number n)) return WAIT_DEFAULT_TIMEOUT_S;
        int t = n.intValue();
        if (t < 1 || t > WAIT_MAX_TIMEOUT_S)
            throw new IllegalArgumentException("timeout_seconds de wait_for debe estar "
                + "entre 1 y " + WAIT_MAX_TIMEOUT_S + " (recibido: " + t + ")");
        return t;
    }

    /**
     * wait_for: comprobación de un objetivo (design D3-D5, DEC-W3 a DEC-W5):
     *  - {@code selector}: ≥1 coincidencia en {@code findElements} (0 con
     *    {@code negate}); CSS por defecto o XPath vía {@code using};
     *  - {@code url}/{@code title}: la URL o el título actuales contienen
     *    {@code value} (substring case-sensitive);
     *  - {@code js}: el script (envoltorio común con la acción {@code script})
     *    evalúa a un valor JSON truthy.
     */
    private boolean targetMet(BrowserSession s, String target, String value,
                              boolean negate, String using) {
        return switch (target) {
            case "selector" -> {
                List<String> els = s.client().findElements(s.id(), using, value);
                yield negate ? els.isEmpty() : !els.isEmpty();
            }
            case "url" -> s.client().getUrl(s.id()).contains(value);
            case "title" -> s.client().getTitle(s.id()).contains(value);
            case "js" -> isTruthyJson(
                s.client().executeScript(s.id(), wrapScript(value), List.of()));
            default -> throw new IllegalArgumentException("target no válido: '" + target + "'");
        };
    }

    /**
     * wait_for js: el resultado JSON es truthy si no es {@code false},
     * {@code null}, {@code 0} ni cadena vacía (design D5, DEC-W5).
     * Package-private para tests.
     */
    static boolean isTruthyJson(JsonNode n) {
        if (n == null || n.isNull()) return false;
        if (n.isBoolean()) return n.asBoolean();
        if (n.isNumber()) return n.doubleValue() != 0.0;
        if (n.isTextual()) return !n.asText().isEmpty();
        return true; // arrays y objetos: truthy
    }

    /** Valor para los mensajes: truncado a 100 caracteres (design D6: una línea). */
    private static String describeValue(String v) {
        return v.length() <= 100 ? v : v.substring(0, 100) + "…";
    }

    /** Mensaje de timeout: objetivo, valor, timeout y cómo verificar (design D6). */
    private static String timeoutMessage(String target, String value, int timeoutS) {
        return "wait_for: el objetivo " + target + " (" + describeValue(value) + ") no se "
            + "cumplió en " + timeoutS + " s (verifica el estado de la página con las "
            + "acciones 'find' o 'source')";
    }

    /** Capacidades W3C de arranque (design D4). */
    private ObjectNode capabilities(String browser, boolean headless) {
        ObjectNode am = json.createObjectNode();
        am.put("browserName", browser.equals("edge") ? "msedge" : browser);
        Path bin = standardBrowser(browser);
        ObjectNode opts;
        if (browser.equals("firefox")) {
            // geckodriver: prefijo moz:
            opts = am.putObject("moz:firefoxOptions");
            if (bin != null) opts.put("binary", bin.toString());
            if (headless) opts.putArray("args").add("-headless");
        } else {
            // Drivers Chromium: prefijo ms:edgeOptions (edge) o goog:chromeOptions
            // (chrome); msedgedriver no respeta goog:chromeOptions.
            opts = am.putObject(browser.equals("edge") ? "ms:edgeOptions" : "goog:chromeOptions");
            if (bin != null) opts.put("binary", bin.toString());
            if (headless) opts.putArray("args").add("--headless=new");
        }
        return am;
    }

    /**
     * Ruta del navegador en sus ubicaciones estándar de Windows, si existe
     * (design D4): el descubrimiento de binario de msedgedriver falla en
     * algunos entornos aunque el navegador esté instalado; si ninguna
     * ubicación existe, el driver resuelve el navegador instalado.
     */
    private static Path standardBrowser(String browser) {
        var env = System.getenv();
        String pf = env.get("ProgramFiles");
        String pf86 = env.get("ProgramFiles(x86)");
        String la = env.get("LOCALAPPDATA");
        List<String> candidates = switch (browser) {
            case "chrome" -> List.of(
                pf + "\\Google\\Chrome\\Application\\chrome.exe",
                la + "\\Google\\Chrome\\Application\\chrome.exe");
            case "edge" -> List.of(
                pf86 + "\\Microsoft\\Edge\\Application\\msedge.exe",
                la + "\\Microsoft\\Edge\\Application\\msedge.exe");
            default -> List.of(
                pf + "\\Mozilla Firefox\\firefox.exe",
                la + "\\Mozilla\\Firefox\\firefox.exe");
        };
        for (String c : candidates) {
            Path p = Path.of(c);
            if (Files.exists(p)) return p;
        }
        return null;
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    /** Sesión activa del navegador o error claro (spec «Gestión de sesiones»). */
    private BrowserSession requireSession(String browser) {
        BrowserSession s = sessions.get(browser);
        if (s == null)
            throw new IllegalArgumentException("No hay sesión activa de " + browser
                + " (iniciarla con la acción 'start')");
        return s;
    }

    /** Ejecuta una operación sobre la sesión traduciendo fallos W3C a errores claros. */
    private <T> T withSession(String browser, SessionOp<T> op) {
        BrowserSession s = requireSession(browser);
        try {
            return op.run(s);
        } catch (W3cException e) {
            if (e.isDead()) {
                killSession(s);
                throw new IllegalArgumentException("Sesión de " + browser
                    + " muerta: " + e.getMessage() + " (sesión y procesos limpiados)");
            }
            // Timeout de carga: código W3C "timeout" del driver o el comando
            // tardó más de timeout_seconds + 30 s (la sesión sigue viva).
            if ("timeout".equals(e.code()) || e.code() == null) {
                throw new IllegalArgumentException("Timeout de carga en la sesión de "
                    + browser + " (timeout " + s.timeoutSeconds() + " s): " + e.getMessage());
            }
            // Elemento stale: la página cambió; se sugiere volver a buscarlo.
            if ("stale element reference".equals(e.code())) {
                throw new IllegalArgumentException("Elemento stale en la sesión de " + browser
                    + " (la página cambió; vuelve a localizarlo con la acción 'find'): "
                    + e.getMessage());
            }
            throw new IllegalArgumentException("Error en la sesión de " + browser
                + ": " + e.getMessage());
        }
    }

    /** Limpia una sesión (procesos + registro) de forma best-effort. */
    private void killSession(BrowserSession s) {
        s.closeQuietly();
        sessions.remove(s.browser());
    }

    private static int timeoutSecondsArg(Map<String, Object> args) {
        int t = ToolArgs.intVal(args, "timeout_seconds", DEFAULT_TIMEOUT_S);
        if (t < 1)
            throw new IllegalArgumentException("timeout_seconds debe ser ≥ 1");
        return Math.min(t, MAX_TIMEOUT_S);
    }

    @FunctionalInterface
    interface SessionOp<T> { T run(BrowserSession s); }

    private static boolean boolArg(Map<String, Object> args, String key, boolean def) {
        Object v = args.get(key);
        return v instanceof Boolean b ? b : def;
    }

}
