package com.example.mcp.browser;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Driver W3C sintético para tests (design D8): servidor HTTP en localhost
 * (puerto efímero) que emula la superficie mínima de chromedriver /
 * geckodriver. Sin red externa y sin navegador real.
 *
 * Comportamientos simulables (flags):
 *  - {@code ready=false} → /status responde "not ready" (sondeo de readiness)
 *  - URL {@value #SLOW_URL} → error W3C {@code timeout} en navegar
 *  - {@code slowResponses=true} → cada respuesta demora {@code slowMs}
 *  - selector {@code stale} → los elementos devueltos fallan con
 *    {@code stale element reference} al operar sobre ellos
 *  - selector {@code bigtext} → un elemento cuyo texto supera 10 000 chars
 *  - {@code killSession(id)} → la sesión deja de existir (404 invalid session)
 *  - {@code strictScriptReturn=true} → /execute/sync solo devuelve valor si
 *    el script recibido contiene "return" (simula la exigencia W3C; se aplica
 *    al script completo, envoltorio incluido; las reglas de contenido —"throw",
 *    "num"— se aplican al código del usuario extraído del envoltorio)
 */
public final class FakeWebDriver implements AutoCloseable {

    /** URL que simula una página que no termina de cargar. */
    public static final String SLOW_URL = "http://127.0.0.1:1/slow";

    /** PNG 1x1 px (base64) para screenshots. */
    static final String PNG_1X1_B64 =
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk" +
        "YPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==";

    private final HttpServer server;
    private final ObjectMapper json = new ObjectMapper();
    private volatile boolean closed = false;

    // Estado de sesiones
    private final Map<String, Session> sessions = new LinkedHashMap<>();
    private int seq = 0;

    /** Capacidades (alwaysMatch) de la última creación de sesión. */
    private volatile com.fasterxml.jackson.databind.JsonNode lastCaps;

    /** Último script recibido en POST /execute/sync (para asserts). */
    private volatile String lastScript;

    /** Simula la exigencia W3C de return explícito en /execute/sync. */
    private volatile boolean strictScriptReturn = false;

    // Flags de comportamiento
    private volatile boolean ready = true;
    private volatile boolean slowResponses = false;
    private volatile long slowMs = 500;
    private volatile String source = "<html><head><title>Prueba</title></head><body>hola</body></html>";
    private volatile boolean staleMode = false;

    // Retardos relativos al arranque de sesión (change add-browser-wait-for, design D8):
    // elementos que aparecen/desaparecen, URL/título que cambian (navegación SPA) y
    // scripts falsy o con error durante un intervalo (valor 42 al cumplirse el retardo).
    private final Map<String, Long> elementAppearDelayMs = new ConcurrentHashMap<>();
    private final Map<String, Long> elementGoneDelayMs = new ConcurrentHashMap<>();
    private volatile long jsDelayMs = 0;
    private volatile long urlDelayMs = 0;
    private volatile String delayedUrl = "";
    private volatile String delayedTitle = "";

    /** Selector que pasa a coincidir (≥1 elemento) tras {@code ms} ms desde el arranque de sesión. */
    public void setElementAppearDelay(String selector, long ms) {
        elementAppearDelayMs.put(selector, ms);
    }

    /** Selector que deja de coincidir tras {@code ms} ms desde el arranque de sesión. */
    public void setElementGoneDelay(String selector, long ms) {
        elementGoneDelayMs.put(selector, ms);
    }

    /** Retardo de los scripts "delay"/"boomdelay" de /execute/sync (ms desde el arranque). */
    public void setJsDelay(long ms) {
        this.jsDelayMs = ms;
    }

    /** URL y título de la sesión pasan a (url, title) tras {@code ms} ms (navegación SPA). */
    public void setDelayedUrl(String url, String title, long ms) {
        this.delayedUrl = url;
        this.delayedTitle = title;
        this.urlDelayMs = ms;
    }

    // Registro de operaciones (para asserts)
    private final List<String> clicked = new CopyOnWriteArrayList<>();
    private final List<String> cleared = new CopyOnWriteArrayList<>();
    private final Map<String, String> filled = new java.util.concurrent.ConcurrentHashMap<>();

    public FakeWebDriver() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 16);
        server.createContext("/", this::route);
        server.setExecutor(Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "fake-webdriver");
            t.setDaemon(true);
            return t;
        }));
        server.start();
    }

    public int port() {
        return server.getAddress().getPort();
    }

    /** Cierra el servidor sintético. */
    @Override
    public void close() {
        closed = true;
        server.stop(0);
    }

    /** true tras {@link #close()}. */
    public boolean isClosed() {
        return closed;
    }

    // ------------------------------------------------------------------
    // Flags y consultas de estado
    // ------------------------------------------------------------------

    public void setReady(boolean ready) { this.ready = ready; }

    public void setSlowResponses(boolean slow, long ms) {
        this.slowResponses = slow;
        this.slowMs = ms;
    }

    public void setSource(String html) { this.source = html; }

    /** Marca una sesión como muerta (las peticiones siguientes dan 404). */
    public void killSession(String id) {
        synchronized (sessions) { sessions.remove(id); }
    }

    public List<String> clicked() { return new ArrayList<>(clicked); }

    public List<String> cleared() { return new ArrayList<>(cleared); }

    public String filled(String elementId) { return filled.get(elementId); }

    public boolean hasSession(String id) {
        synchronized (sessions) { return sessions.containsKey(id); }
    }

    /** Capacidades (alwaysMatch) enviadas en la última POST /session. */
    public com.fasterxml.jackson.databind.JsonNode lastCapabilities() {
        return lastCaps;
    }

    /** Último script recibido en POST /execute/sync (null si no hubo ninguno). */
    public String lastScript() {
        return lastScript;
    }

    /** Simula la exigencia W3C de return explícito: en modo estricto,
     *  /execute/sync solo devuelve valor si el script recibido contiene
     *  "return"; si no, el valor es null. Defecto: false (cualquier script
     *  tiene valor). */
    public void setStrictScriptReturn(boolean strict) {
        this.strictScriptReturn = strict;
    }

    // ------------------------------------------------------------------
    // Enrutado W3C
    // ------------------------------------------------------------------

    private void route(HttpExchange ex) throws IOException {
        if (slowResponses) {
            try { Thread.sleep(slowMs); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }
        String method = ex.getRequestMethod();
        String path = ex.getRequestURI().getPath();
        String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        JsonNode reqBody = body.isBlank() ? null : json.readTree(body);

        // /status
        if (method.equals("GET") && path.equals("/status")) {
            ObjectNode v = json.createObjectNode();
            v.put("ready", ready);
            v.put("message", ready ? "ok" : "not ready yet");
            send(ex, 200, wrap(v));
            return;
        }

        // POST /session (nueva)
        if (method.equals("POST") && path.equals("/session")) {
            String id = "s" + (++seq);
            synchronized (sessions) { sessions.put(id, new Session(id)); }
            lastCaps = reqBody == null ? null
                : reqBody.path("capabilities").path("alwaysMatch").deepCopy();
            ObjectNode v = json.createObjectNode();
            v.put("sessionId", id);
            v.putObject("capabilities").put("browserName", "fake");
            send(ex, 200, wrap(v));
            return;
        }

        // Peticiones sobre una sesión existente
        if (path.startsWith("/session/")) {
            String[] seg = path.substring("/session/".length()).split("/");
            String id = seg[0];
            Session s;
            synchronized (sessions) { s = sessions.get(id); }
            if (s == null) {
                send(ex, 404, error("invalid session id", "No such session: " + id));
                return;
            }

            // DELETE /session/{id}
            if (method.equals("DELETE") && seg.length == 1) {
                synchronized (sessions) { sessions.remove(id); }
                send(ex, 200, json.createObjectNode());
                return;
            }

            // Elemento concreto: /session/{id}/element/{el}[/...|/attribute/{name}]
            if (seg.length >= 2 && seg[1].equals("element")) {
                String el = seg[2];
                if (staleMode) {
                    send(ex, 500, error("stale element reference",
                        "element is not attached to the page document"));
                    return;
                }
                handleElement(ex, method, reqBody, el, seg);
                return;
            }

            String tail = seg.length > 1 ? "/" + String.join("/", java.util.Arrays.copyOfRange(seg, 1, seg.length)) : "";
            switch (method + " " + tail) {
                case "GET /url"      -> { send(ex, 200, wrap(TextNode.valueOf(effectiveUrl(s)))); }
                case "GET /title"    -> { send(ex, 200, wrap(TextNode.valueOf(effectiveTitle(s)))); }
                case "GET /source"   -> { send(ex, 200, wrap(TextNode.valueOf(source))); }
                case "GET /screenshot" -> { send(ex, 200, wrap(TextNode.valueOf(PNG_1X1_B64))); }
                case "POST /url"     -> {
                    String u = reqBody.path("url").asText("");
                    if (SLOW_URL.equals(u)) {
                        send(ex, 500, error("timeout",
                            "timeout: Timed out receiving message from renderer"));
                        return;
                    }
                    s.url = u;
                    s.title = "Título de " + u;
                    send(ex, 200, json.createObjectNode());
                }
                case "POST /back" -> { s.url = "http://127.0.0.1:1/previa"; send(ex, 200, json.createObjectNode()); }
                case "POST /forward" -> { s.url = "http://127.0.0.1:1/siguiente"; send(ex, 200, json.createObjectNode()); }
                case "POST /refresh" -> { send(ex, 200, json.createObjectNode()); }
                case "POST /timeouts" -> {
                    s.pageLoadMs = reqBody.path("pageLoad").asLong(0);
                    send(ex, 200, json.createObjectNode());
                }
                case "POST /elements" -> {
                    String value = reqBody.path("value").asText("");
                    send(ex, 200, wrap(elementsFor(value, s)));
                }
                case "POST /execute/sync" -> {
                    String script = reqBody.path("script").asText("");
                    lastScript = script;
                    // BrowserTool envuelve el código (eval + fallback IIFE): el fake
                    // aplica sus reglas al código del usuario extraído del envoltorio
                    // (o al script tal cual si no viene envuelto).
                    String code = userCodeOf(script);
                    if (code.contains("throw")) {
                        send(ex, 500, error("javascript error", "Uncaught Error: boom"));
                        return;
                    }
                    // Reglas de retardo (change add-browser-wait-for): relativas al
                    // arranque de la sesión; al cumplirse el retardo el valor pasa a 42.
                    long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - s.startNanos);
                    if (code.contains("boomdelay")) {
                        // "javascript error" mientras dure el retardo; valor 42 después.
                        if (jsDelayMs > 0 && elapsedMs < jsDelayMs) {
                            send(ex, 500, error("javascript error", "Uncaught Error: boom"));
                        } else {
                            send(ex, 200, wrap(IntNode.valueOf(42)));
                        }
                        return;
                    }
                    if (code.contains("delay")) {
                        // null (falsy) mientras dure el retardo; valor 42 después.
                        send(ex, 200, wrap(jsDelayMs > 0 && elapsedMs < jsDelayMs
                            ? NullNode.getInstance() : IntNode.valueOf(42)));
                        return;
                    }
                    if (code.contains("falsy")) {
                        send(ex, 200, wrap(NullNode.getInstance()));
                        return;
                    }
                    if (strictScriptReturn && !script.contains("return")) {
                        send(ex, 200, wrap(NullNode.getInstance()));
                        return;
                    }
                    if (code.contains("num")) {
                        send(ex, 200, wrap(IntNode.valueOf(42)));
                        return;
                    }
                    send(ex, 200, wrap(TextNode.valueOf("resultado")));
                }
                default -> send(ex, 404, error("unknown command", method + " " + path));
            }
        } else {
            send(ex, 404, error("unknown command", method + " " + path));
        }
    }

    /**
     * Código del usuario dentro del envoltorio de {@code BrowserTool.script}
     * (el literal JSON de {@code eval("...")}); si el script no viene envuelto,
     * se devuelve tal cual.
     */
    private static String userCodeOf(String script) {
        int i = script.indexOf("return eval(");
        if (i < 0) return script;
        int start = script.indexOf('"', i);
        if (start < 0) return script;
        StringBuilder sb = new StringBuilder();
        for (int j = start + 1; j < script.length(); j++) {
            char c = script.charAt(j);
            if (c == '\\' && j + 1 < script.length()) {
                char n = script.charAt(++j);
                switch (n) {
                    case '"'  -> sb.append('"');
                    case '\\' -> sb.append('\\');
                    case 'n'  -> sb.append('\n');
                    case 't'  -> sb.append('\t');
                    case 'r'  -> sb.append('\r');
                    case 'u'  -> { sb.append((char) Integer.parseInt(script, j + 1, j + 5, 16)); j += 4; }
                    default   -> sb.append(n);
                }
            } else if (c == '"') {
                break;
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /** Operaciones sobre /session/{id}/element/{el}/... (click, clear, value, text, tag, attribute). */
    private void handleElement(HttpExchange ex, String method, JsonNode reqBody, String el, String[] seg) throws IOException {
        // seg: [id, "element", el, op(, name)]
        if (seg.length == 4 && method.equals("POST")) {
            switch (seg[3]) {
                case "click" -> { clicked.add(el); send(ex, 200, json.createObjectNode()); return; }
                case "clear" -> { cleared.add(el); send(ex, 200, json.createObjectNode()); return; }
                case "value" -> {
                    String text = reqBody == null ? "" : reqBody.path("text").asText("");
                    filled.put(el, text);
                    send(ex, 200, json.createObjectNode());
                    return;
                }
                default -> { send(ex, 404, error("unknown command", seg[3])); return; }
            }
        }
        if (seg.length == 4 && method.equals("GET")) {
            switch (seg[3]) {
                case "text" -> {
                    String t = el.startsWith("big") ? "X".repeat(20_000) : "texto " + el;
                    send(ex, 200, wrap(TextNode.valueOf(t)));
                    return;
                }
                case "name" -> { send(ex, 200, wrap(TextNode.valueOf("h1"))); return; }
                default -> { send(ex, 400, error("unknown command", seg[3])); return; }
            }
        }
        if (seg.length == 5 && method.equals("GET") && seg[3].equals("attribute")) {
            String name = seg[4];
            if (name.equals("missing")) send(ex, 200, wrap(NullNode.getInstance()));
            else send(ex, 200, wrap(TextNode.valueOf("valor-" + name)));
            return;
        }
        send(ex, 404, error("unknown command", method + "/" + String.join("/", seg)));
    }

    /** Construye la lista de elementos según el selector (comportamiento simulado). */
    private JsonNode elementsFor(String value, Session s) {
        ArrayNode arr = json.createArrayNode();
        // Retardos de aparición/desaparición (change add-browser-wait-for): el
        // selector no coincide antes de aparecer o después de desaparecer.
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - s.startNanos);
        Long appear = elementAppearDelayMs.get(value);
        if (appear != null && elapsedMs < appear) return arr;
        Long gone = elementGoneDelayMs.get(value);
        if (gone != null && elapsedMs >= gone) return arr;
        List<String> ids = new ArrayList<>();
        if (value.equals("none") || value.equals("missing")) {
            ids = List.of();
        } else if (value.equals("stale")) {
            staleMode = true; // las siguientes operaciones sobre el elemento fallan
            ids = List.of("e9");
        } else if (value.equals("bigtext")) {
            ids = List.of("big1");
        } else {
            ids = List.of("e1", "e2"); // caso por defecto: dos coincidencias
        }
        for (String id : ids) {
            arr.add(json.createObjectNode().put("element-6066-11e4-a52e-4f735466cecf", id));
        }
        return arr;
    }

    // ------------------------------------------------------------------
    // Utilidades de respuesta
    // ------------------------------------------------------------------

    private JsonNode wrap(JsonNode value) {
        return json.createObjectNode().set("value", value);
    }

    private ObjectNode error(String code, String message) {
        ObjectNode root = json.createObjectNode();
        root.set("value", json.createObjectNode().put("error", code).put("message", message));
        return root;
    }

    private void send(HttpExchange ex, int status, JsonNode body) throws IOException {
        byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }

    /** URL efectiva: si hay cambio retardado programado, cambia al cumplirse (SPA). */
    private String effectiveUrl(Session s) {
        return urlDelayMs > 0 && System.nanoTime() - s.startNanos
                >= TimeUnit.MILLISECONDS.toNanos(urlDelayMs)
            ? delayedUrl : s.url;
    }

    /** Título efectivo (mismo retardo que {@link #effectiveUrl}). */
    private String effectiveTitle(Session s) {
        return urlDelayMs > 0 && System.nanoTime() - s.startNanos
                >= TimeUnit.MILLISECONDS.toNanos(urlDelayMs)
            ? delayedTitle : s.title;
    }

    /** Sesión simulada: id, url y título actuales, y marca de arranque (para retardos). */
    static final class Session {
        final String id;
        volatile String url = "about:blank";
        volatile String title = "(sin título)";
        volatile long pageLoadMs = 0;
        final long startNanos = System.nanoTime();

        Session(String id) { this.id = id; }
    }

    /** Timeout de carga (ms) aplicado por POST /timeouts en la última sesión. */
    public long pageLoadTimeoutMs() {
        var it = sessions.values().iterator();
        Session last = null;
        while (it.hasNext()) last = it.next();
        return last == null ? 0 : last.pageLoadMs;
    }
}
