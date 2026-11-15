package com.example.mcp.tools;

import com.example.mcp.Tool;
import com.example.mcp.ToolArgs;

import java.io.IOException;
import java.io.InputStream;
import java.net.ConnectException;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.channels.UnresolvedAddressException;
import javax.net.ssl.SSLException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Peticiones HTTP no interactivas (change add-http-tool, design D1-D9).
 *
 * Acciones:
 *   - request:  GET/POST/PUT/PATCH/DELETE/HEAD con headers, body y timeout
 *               (defecto 30 s, tope 120 s; design D3).
 *   - download: descarga a fichero local con límite de 128 MB (tarea 2.1).
 *
 * Cliente: {@code java.net.http.HttpClient} del JDK compartido
 * (connectTimeout 10 s; design D1), sin dependencias nuevas (DEC-5).
 * Errores de red: la excepción viaja a {@code ToolAdapter} y se convierte en
 * {@code isError:true} (línea base P-05); el servidor sigue vivo.
 */
public class HttpTool implements Tool {

    /** Cuerpo de respuesta de request: 64 KB (design D3). */
    static final int MAX_BODY_BYTES = 65_536;

    /** Descargas: 128 MB (design D3/D5). */
    static final long MAX_DOWNLOAD_BYTES = 134_217_728L;

    static final int TIMEOUT_DEFECTO_S = 30;
    static final int TIMEOUT_MAX_S = 120;

    static final Set<String> METODOS =
            Set.of("GET", "POST", "PUT", "PATCH", "DELETE", "HEAD");

    /** Razones HTTP para el formato de salida (design D4). */
    private static final Map<Integer, String> RAZONES = Map.ofEntries(
            Map.entry(100, "Continue"),
            Map.entry(200, "OK"),
            Map.entry(201, "Created"),
            Map.entry(202, "Accepted"),
            Map.entry(204, "No Content"),
            Map.entry(301, "Moved Permanently"),
            Map.entry(302, "Found"),
            Map.entry(304, "Not Modified"),
            Map.entry(307, "Temporary Redirect"),
            Map.entry(308, "Permanent Redirect"),
            Map.entry(400, "Bad Request"),
            Map.entry(401, "Unauthorized"),
            Map.entry(403, "Forbidden"),
            Map.entry(404, "Not Found"),
            Map.entry(405, "Method Not Allowed"),
            Map.entry(408, "Request Timeout"),
            Map.entry(409, "Conflict"),
            Map.entry(410, "Gone"),
            Map.entry(413, "Payload Too Large"),
            Map.entry(415, "Unsupported Media Type"),
            Map.entry(429, "Too Many Requests"),
            Map.entry(500, "Internal Server Error"),
            Map.entry(501, "Not Implemented"),
            Map.entry(502, "Bad Gateway"),
            Map.entry(503, "Service Unavailable"),
            Map.entry(504, "Gateway Timeout"));

    /** Cliente compartido: un solo HttpClient para todas las llamadas (D1). */
    private final HttpClient http;

    /**
     * Límite efectivo de descarga (design D3/D5); package-private para que
     * los tests lo bajen sin esperar 128 MB (design D8).
     */
    long maxDownloadBytes = MAX_DOWNLOAD_BYTES;

    public HttpTool() {
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    @Override
    public String name() {
        return "http";
    }

    @Override
    public String description() {
        return "Peticiones HTTP no interactivas (solo http/https): request (métodos "
                + "GET/POST/PUT/PATCH/DELETE/HEAD con headers, body y timeout 30-120 s; "
                + "cuerpo de respuesta acotado a 64 KB) y download (fichero local, "
                + "límite 128 MB).";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Map.of(
            "type", "object",
            "properties", Map.of(
                "action", Map.of(
                    "type", "string",
                    "enum", List.of("request", "download"),
                    "description", "Acción a ejecutar"
                ),
                "method", Map.of(
                    "type", "string",
                    "enum", List.of("GET", "POST", "PUT", "PATCH", "DELETE", "HEAD"),
                    "description", "Método HTTP (solo request)"
                ),
                "url", Map.of(
                    "type", "string",
                    "description", "URL http/https destino"
                ),
                "headers", Map.of(
                    "type", "object",
                    "description", "Encabezados de la petición (request; opcional)"
                ),
                "body", Map.of(
                    "type", "string",
                    "description", "Cuerpo de la petición (request; solo métodos con cuerpo)"
                ),
                "timeout_seconds", Map.of(
                    "type", "integer",
                    "description", "Timeout de la petición en segundos (request; defecto 30, máximo 120)"
                ),
                "path", Map.of(
                    "type", "string",
                    "description", "Ruta de destino local (download; se crean los directorios intermedios)"
                )
            ),
            "required", List.of("action", "url")
        );
    }

    @Override
    public String execute(Map<String, Object> arguments) {
        String action = ToolArgs.requiredStr(arguments, "action");
        var uri = validateUrl(ToolArgs.requiredStr(arguments, "url"));
        return switch (action) {
            case "request" -> request(arguments, uri);
            case "download" -> download(arguments, uri);
            default -> throw new IllegalArgumentException(
                    "Acción no válida: '" + action + "' (esperado 'request' o 'download')");
        };
    }

    /** Valida la URL: solo esquemas http/https (design D6). */
    static URI validateUrl(String url) {
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("URL inválida: '" + url + "'");
        }
        String scheme = uri.getScheme();
        if (scheme == null || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))) {
            throw new IllegalArgumentException("Solo se aceptan URLs http/https: '" + url + "'");
        }
        if (uri.getHost() == null) {
            throw new IllegalArgumentException("URL sin host: '" + url + "'");
        }
        return uri;
    }

    /**
     * Resolución del timeout de la petición (design D3/D8): ausente o
     * no-Number → 30 s; valores superiores al tope → 120 s.
     * Package-private para tests sin red.
     */
    static int resolveTimeoutSeconds(Object value) {
        if (value instanceof Number n) {
            return (int) Math.min(n.longValue(), TIMEOUT_MAX_S);
        }
        return TIMEOUT_DEFECTO_S;
    }

    private String request(Map<String, Object> args, URI uri) {
        String method = ToolArgs.requiredStr(args, "method").toUpperCase(Locale.ROOT);
        if (!METODOS.contains(method)) {
            throw new IllegalArgumentException(
                    "Método no soportado: '" + method + "' (esperado " + String.join("/", METODOS) + ")");
        }
        // GET y HEAD no envían cuerpo (spec http «Acción request»): para esos
        // métodos el body indicado no se envía.
        boolean sinCuerpo = method.equals("GET") || method.equals("HEAD");
        String body = sinCuerpo ? null : ToolArgs.optStr(args, "body");

        var builder = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(resolveTimeoutSeconds(args.get("timeout_seconds"))));
        builder.method(method, body != null
                ? HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8)
                : HttpRequest.BodyPublishers.noBody());

        var headers = args.get("headers");
        if (headers instanceof Map<?, ?> map) {
            map.forEach((k, v) -> builder.header(String.valueOf(k), String.valueOf(v)));
        }

        HttpResponse<InputStream> resp;
        try {
            resp = http.send(builder.build(), HttpResponse.BodyHandlers.ofInputStream());
        } catch (IOException e) {
            // Mapeo a mensajes claros (design D6); la excepción viaja a
            // ToolAdapter → isError:true sin interrumpir el servidor (P-05).
            throw new RuntimeException(falloRed(e), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("La petición HTTP fue interrumpida", e);
        }

        // Cuerpo acotado a MAX_BODY_BYTES (design D3): se lee un byte extra
        // para detectar el truncamiento.
        byte[] buffer = new byte[MAX_BODY_BYTES + 1];
        int total = 0;
        try {
            try (var in = resp.body()) {
                int n;
                while (total < buffer.length
                        && (n = in.read(buffer, total, buffer.length - total)) != -1) {
                    total += n;
                }
            }
        } catch (IOException e) {
            throw new RuntimeException("Fallo al leer el cuerpo de la respuesta: " + e.getMessage(), e);
        }
        boolean truncado = total > MAX_BODY_BYTES;
        String cuerpo = new String(buffer, 0, Math.min(total, MAX_BODY_BYTES), StandardCharsets.UTF_8);

        StringBuilder out = new StringBuilder();
        String razon = RAZONES.get(resp.statusCode());
        out.append("HTTP ").append(resp.statusCode());
        if (razon != null) {
            out.append(' ').append(razon);
        }
        resp.headers().map().forEach((name, values) -> values.forEach(
                v -> out.append('\n').append(name).append(": ").append(v)));
        // HEAD no devuelve cuerpo de respuesta (spec http «Acción request»).
        if (!method.equals("HEAD")) {
            out.append("\n\n").append(cuerpo);
            if (truncado) {
                out.append("\n[AVISO: cuerpo truncado a 64 KB (65 536 bytes)]");
            }
        }
        return out.toString();
    }

    /**
     * Descarga a fichero local con límite aplicado en vuelo (design D5):
     * directorios intermedios creados (patrón {@code file write}),
     * sobreescritura si existe, copia por bloques de 8 KB contando bytes;
     * al exceder el límite se elimina el fichero parcial.
     */
    private String download(Map<String, Object> args, URI uri) {
        String path = ToolArgs.requiredStr(args, "path");
        var dest = Path.of(path).toAbsolutePath();

        HttpResponse<InputStream> resp;
        try {
            var builder = HttpRequest.newBuilder(uri)
                    .timeout(Duration.ofSeconds(resolveTimeoutSeconds(args.get("timeout_seconds"))));
            builder.GET();
            resp = http.send(builder.build(), HttpResponse.BodyHandlers.ofInputStream());
        } catch (IOException e) {
            throw new RuntimeException(falloRed(e), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("La descarga fue interrumpida", e);
        }

        int status = resp.statusCode();
        if (status < 200 || status >= 300) {
            try {
                resp.body().close();
            } catch (IOException ignored) {
                // El error de estado es el mensaje relevante.
            }
            throw new RuntimeException("La descarga falló: el servidor respondió HTTP " + status);
        }

        var parent = dest.getParent();
        if (parent != null) {
            try {
                Files.createDirectories(parent);
            } catch (IOException e) {
                throw new RuntimeException(
                        "No se pudieron crear los directorios intermedios de '" + path + "': "
                                + e.getMessage(), e);
            }
        }

        long total = 0;
        var buf = new byte[8192];
        try (var in = resp.body();
             var out = Files.newOutputStream(dest,
                     StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING,
                     StandardOpenOption.WRITE)) {
            int n;
            while ((n = in.read(buf)) != -1) {
                total += n;
                if (total > maxDownloadBytes) {
                    throw new DescargaLímiteExcedido(maxDownloadBytes);
                }
                out.write(buf, 0, n);
            }
        } catch (DescargaLímiteExcedido ex) {
            // Sin fichero parcial en el destino (spec http «Descarga a fichero local»).
            try {
                Files.deleteIfExists(dest);
            } catch (IOException ignored) {
                // El límite ya se ha comunicado; no enmascarar el mensaje.
            }
            throw new RuntimeException(
                    "La descarga supera el límite de " + maxDownloadBytes + " bytes", ex);
        } catch (IOException e) {
            throw new RuntimeException(
                    "Fallo al guardar la descarga en '" + path + "': " + e.getMessage(), e);
        }
        return "Guardado en " + dest + " (" + total + " bytes)";
    }

    /** Marca el exceso del límite de descarga (design D5) para limpiar el parcial. */
    private static final class DescargaLímiteExcedido extends IOException {
        DescargaLímiteExcedido(long limite) {
            super("Límite de descarga excedido: " + limite + " bytes");
        }
    }

    /**
     * Mapeo de fallos de red a mensajes claros (design D6): recorre la cadena
     * de causas (el HttpClient envuelve el fallo subyacente en
     * HttpConnectException). Package-private para tests con excepciones
     * sintéticas.
     */
    static String falloRed(IOException e) {
        // Recorrido completo de la cadena de causas (el JDK envuelve el fallo
        // subyacente en ConnectException; el fallo real, p. ej.
        // UnresolvedAddressException, aparece más abajo): se marcan los
        // indicadores y se prioriza al final (design D6).
        boolean timeout = false, dns = false, tls = false, conn = false;
        Throwable t = e;
        for (int i = 0; t != null && i < 5; i++) {
            if (t instanceof HttpTimeoutException) {
                timeout = true;
            } else if (t instanceof UnresolvedAddressException || t instanceof UnknownHostException) {
                dns = true;
            } else if (t instanceof SSLException) {
                tls = true;
            } else if (t instanceof ConnectException) {
                conn = true;
            }
            t = t.getCause();
        }
        if (timeout) {
            return "Timeout de la petición: el servidor no respondió en el tiempo límite";
        }
        if (dns) {
            return "Fallo de DNS: no se pudo resolver el host";
        }
        if (tls) {
            return "Fallo de verificación TLS en la conexión";
        }
        if (conn) {
            return "No se pudo conectar al host (conexión rechazada)";
        }
        return "Fallo de la petición HTTP: " + e.getMessage();
    }
}
