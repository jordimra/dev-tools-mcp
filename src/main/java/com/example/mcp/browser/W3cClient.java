package com.example.mcp.browser;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Set;

/**
 * Cliente del protocolo W3C WebDriver sobre HTTP (design D1, DEC-B3): la
 * superficie mínima que {@code BrowserTool} usa contra chromedriver,
 * msedgedriver y geckodriver (mismo protocolo en 127.0.0.1).
 *
 * JSON con el ObjectMapper de Jackson ya presente en el fat JAR (transitiva
 * de mcp-json-jackson2): cero dependencias nuevas (build offline, DEC-5).
 *
 * Cada método lanza {@link W3cException} ante fallo: respuesta no-2xx (con el
 * mensaje del driver), campo {@code value.error} o driver inalcanzable
 * (excepción {@code dead}). El timeout de comando es el de la sesión
 * (design: {@code timeout_seconds + 30 s}).
 */
public class W3cClient {

    /** Códigos de error W3C que implican que la sesión ya no existe. */
    private static final Set<String> DEAD_CODES = Set.of(
        "invalid session id", "session not created",
        "unable to connect to browser", "browser has closed", "disconnected");

    private final String base;
    private final Duration commandTimeout;
    private final HttpClient http;
    private final ObjectMapper json = new ObjectMapper();

    /**
     * @param port           puerto local del driver (127.0.0.1)
     * @param commandTimeout límite por comando
     */
    public W3cClient(int port, Duration commandTimeout) {
        this.base = "http://127.0.0.1:" + port;
        this.commandTimeout = commandTimeout;
        this.http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();
    }

    // ------------------------------------------------------------------
    // Sesión
    // ------------------------------------------------------------------

    /** GET /status — sondeo de readiness del driver. */
    public JsonNode status() throws W3cException {
        return get("/status");
    }

    /** POST /session — abre sesión; devuelve el sessionId. */
    public String newSession(ObjectNode alwaysMatch) throws W3cException {
        ObjectNode body = json.createObjectNode();
        ObjectNode caps = body.putObject("capabilities");
        caps.set("alwaysMatch", alwaysMatch);
        caps.putArray("firstMatch").addObject();
        JsonNode v = post("/session", body);
        String id = v.path("sessionId").asText("");
        if (id.isEmpty())
            throw new W3cException("El driver no devolvió sessionId", (String) null, false);
        return id;
    }

    /** DELETE /session/{id} — cierra la sesión (el driver mata el navegador). */
    public void deleteSession(String id) throws W3cException {
        HttpRes r = raw("DELETE", "/session/" + id, null);
        if (r.status() == 404) return; // ya no existe: idempotente
        check(r);
    }

    // ------------------------------------------------------------------
    // Navegación
    // ------------------------------------------------------------------

    /** GET /session/{id}/url */
    public String getUrl(String id) throws W3cException {
        JsonNode v = get("/session/" + id + "/url");
        return v == null ? "" : v.asText();
    }

    /** POST /session/{id}/url — navega (el driver aplica pageLoadTimeout). */
    public void navigateUrl(String id, String url) throws W3cException {
        ObjectNode body = json.createObjectNode();
        body.put("url", url);
        post("/session/" + id + "/url", body);
    }

    /** POST /session/{id}/back */
    public void navigateBack(String id) throws W3cException {
        post("/session/" + id + "/back", json.createObjectNode());
    }

    /** POST /session/{id}/forward */
    public void navigateForward(String id) throws W3cException {
        post("/session/" + id + "/forward", json.createObjectNode());
    }

    /** POST /session/{id}/refresh */
    public void navigateRefresh(String id) throws W3cException {
        post("/session/" + id + "/refresh", json.createObjectNode());
    }

    /** POST /session/{id}/timeouts — timeout de carga W3C (comando, no capacidad). */
    public void setPageLoadTimeout(String id, Duration pageLoad) throws W3cException {
        ObjectNode body = json.createObjectNode();
        body.put("pageLoad", pageLoad.toMillis());
        post("/session/" + id + "/timeouts", body);
    }

    /** GET /session/{id}/title */
    public String getTitle(String id) throws W3cException {
        JsonNode v = get("/session/" + id + "/title");
        return v == null ? "" : v.asText();
    }

    /** GET /session/{id}/source — HTML completo de la página. */
    public String getSource(String id) throws W3cException {
        JsonNode v = get("/session/" + id + "/source");
        return v == null ? "" : v.asText();
    }

    // ------------------------------------------------------------------
    // Elementos
    // ------------------------------------------------------------------

    /** POST /session/{id}/elements — ids W3C de los elementos que coinciden. */
    public List<String> findElements(String id, String using, String value) throws W3cException {
        ObjectNode body = json.createObjectNode();
        body.put("using", using);
        body.put("value", value);
        JsonNode v = post("/session/" + id + "/elements", body);
        List<String> out = new ArrayList<>();
        if (v != null && v.isArray()) {
            for (JsonNode el : v) {
                var it = el.fields();
                if (it.hasNext()) out.add(it.next().getValue().asText());
            }
        }
        return out;
    }

    /** POST /session/{id}/element/{el}/click */
    public void elementClick(String id, String el) throws W3cException {
        post(elPath(id, el, "/click"), json.createObjectNode());
    }

    /** POST /session/{id}/element/{el}/clear */
    public void elementClear(String id, String el) throws W3cException {
        post(elPath(id, el, "/clear"), json.createObjectNode());
    }

    /** POST /session/{id}/element/{el}/value — escribe texto. */
    public void elementSendKeys(String id, String el, String text) throws W3cException {
        ObjectNode body = json.createObjectNode();
        body.put("text", text);
        post(elPath(id, el, "/value"), body);
    }

    /** GET /session/{id}/element/{el}/text — texto visible. */
    public String elementText(String id, String el) throws W3cException {
        JsonNode v = get(elPath(id, el, "/text"));
        return v == null ? "" : v.asText();
    }

    /** GET /session/{id}/element/{el}/name — nombre del tag (endpoint W3C). */
    public String elementTag(String id, String el) throws W3cException {
        JsonNode v = get(elPath(id, el, "/name"));
        return v == null ? "" : v.asText();
    }

    /** GET /session/{id}/element/{el}/attribute/{name} — null si no existe. */
    public String elementAttribute(String id, String el, String name) throws W3cException {
        JsonNode v = get(elPath(id, el, "/attribute/" + name));
        return v == null || v.isNull() ? null : v.asText();
    }

    // ------------------------------------------------------------------
    // Screenshot y script
    // ------------------------------------------------------------------

    /** GET /session/{id}/screenshot — PNG decodificado. */
    public byte[] screenshot(String id) throws W3cException {
        JsonNode v = get("/session/" + id + "/screenshot");
        if (v == null || v.asText().isEmpty())
            throw new W3cException("El driver no devolvió screenshot", (String) null, false);
        try {
            return Base64.getDecoder().decode(v.asText());
        } catch (IllegalArgumentException e) {
            throw new W3cException("Screenshot no es base64 válido", e);
        }
    }

    /** POST /session/{id}/execute/sync — JavaScript síncrono; valor de retorno. */
    public JsonNode executeScript(String id, String script, List<Object> args) throws W3cException {
        ObjectNode body = json.createObjectNode();
        body.put("script", script);
        ArrayNode arr = body.putArray("args");
        if (args != null) {
            for (Object a : args) arr.addPOJO(a); // Strings, Number, Boolean
        }
        return post("/session/" + id + "/execute/sync", body);
    }

    // ------------------------------------------------------------------
    // Transporte
    // ------------------------------------------------------------------

    private String elPath(String id, String el, String suffix) {
        return "/session/" + id + "/element/" + el + suffix;
    }

    private JsonNode get(String path) throws W3cException {
        return valueOf(raw("GET", path, null));
    }

    private JsonNode post(String path, JsonNode body) throws W3cException {
        String payload = (body == null || body.isEmpty()) ? "{}" : body.toString();
        return valueOf(raw("POST", path, payload));
    }

    /** Envía la petición y devuelve estado + cuerpo (texto UTF-8). */
    private HttpRes raw(String method, String path, String body) throws W3cException {
        HttpRequest.Builder b = HttpRequest.newBuilder()
            .uri(URI.create(base + path))
            .timeout(commandTimeout)
            .header("Content-Type", "application/json; charset=utf-8");
        b.method(method, body == null
            ? HttpRequest.BodyPublishers.noBody()
            : HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        HttpResponse<String> resp;
        try {
            resp = http.send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (HttpTimeoutException e) {
            throw W3cException.timeout(
                "Timeout de comando W3C (" + commandTimeout.getSeconds() + " s): " + method + " " + path, e);
        } catch (IOException e) {
            throw new W3cException("Driver inalcanzable en " + base + ": " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new W3cException("Interrumpido esperando el driver en " + method + " " + path, e);
        }
        return new HttpRes(resp.statusCode(), resp.body(), path);
    }

    /** Valida la respuesta y extrae el nodo {@code value}. */
    private JsonNode valueOf(HttpRes r) throws W3cException {
        check(r);
        JsonNode root = parse(r);
        return root.has("value") ? root.get("value") : null;
    }

    /** No-2xx → W3cException con el mensaje y código de error del driver. */
    private void check(HttpRes r) throws W3cException {
        if (r.status() >= 400) {
            String msg = "HTTP " + r.status() + " en " + r.path();
            String code = null;
            JsonNode root = parseQuietly(r.body());
            if (root != null) {
                JsonNode err = root.path("value").isMissingNode() ? root.path("error") : root.path("value");
                code = err.path("error").asText(null);
                String m = err.path("message").asText(null);
                if (m != null && !m.isBlank()) msg = m;
            }
            throw new W3cException(msg, code, code != null && DEAD_CODES.contains(code));
        }
    }

    private JsonNode parse(HttpRes r) throws W3cException {
        JsonNode root = parseQuietly(r.body);
        if (root == null)
            throw new W3cException("Respuesta del driver no es JSON: " + r.body(), (String) null, false);
        // Defensa: algunos drivers devuelven el error dentro de una 2xx.
        JsonNode err = root.path("value").path("error");
        if (err.isTextual()) {
            String m = root.path("value").path("message").asText("error desconocido");
            throw new W3cException(m, err.asText(), DEAD_CODES.contains(err.asText()));
        }
        return root;
    }

    /** Parseo tolerante: body nulo/vacío o JSON no válido → null. */
    private JsonNode parseQuietly(String body) {
        try {
            return body == null || body.isBlank() ? null : json.readTree(body);
        } catch (Exception e) {
            return null;
        }
    }

    /** Estado, cuerpo y ruta de una respuesta HTTP. */
    private record HttpRes(int status, String body, String path) {
    }
}
