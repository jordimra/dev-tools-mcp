package com.example.mcp.tools;

import com.example.mcp.browser.DriverHandle;
import com.example.mcp.browser.FakeWebDriver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests de {@link BrowserTool} (tareas 2.1-2.4: sesiones, navegación,
 * elementos, source/script/screenshot) contra el driver sintético
 * {@link FakeWebDriver} (design D8): sin procesos de driver reales y
 * sin navegador real.
 */
class BrowserToolTest {

    /** Handle de driver sintético: puerto + cierre del servidor falso. */
    record FakeHandle(FakeWebDriver fake) implements DriverHandle {
        @Override public int port() { return fake.port(); }
        @Override public void close() { fake.close(); }
    }

    private final List<FakeWebDriver> fakes = new ArrayList<>();
    private BrowserTool tool;

    @BeforeEach
    void setUp() throws Exception {
        tool = new BrowserTool((exe, browser) -> {
            try {
                var fake = new FakeWebDriver();
                fakes.add(fake);
                return new FakeHandle(fake);
            } catch (java.io.IOException e) {
                throw new IllegalStateException("No se pudo arrancar el driver sintético", e);
            }
        });
    }

    @AfterEach
    void tearDown() {
        tool.shutdown();
        for (var f : fakes) f.close();
    }

    private static Map<String, Object> args(Object... kv) {
        var m = new java.util.LinkedHashMap<String, Object>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    @Test
    @DisplayName("start: abre la sesión de chrome (headless por defecto)")
    void startChrome() {
        String out = tool.execute(args("action", "start", "browser", "chrome"));
        assertTrue(out.contains("Sesión de chrome iniciada"), out);
        assertTrue(out.contains("headless"), out);

        String status = tool.execute(args("action", "status"));
        assertTrue(status.contains("chrome"), status);
        assertTrue(status.contains("headless"), status);
    }

    @Test
    @DisplayName("start: headless:false → sesión visible en status")
    void startVisible() {
        tool.execute(args("action", "start", "browser", "edge", "headless", false));
        String status = tool.execute(args("action", "status"));
        assertTrue(status.contains("visible"), status);
    }

    @Test
    @DisplayName("start: sesiones concurrentes de navegadores distintos")
    void concurrentSessions() {
        tool.execute(args("action", "start", "browser", "chrome"));
        tool.execute(args("action", "start", "browser", "firefox"));
        String status = tool.execute(args("action", "status"));
        assertTrue(status.contains("chrome"), status);
        assertTrue(status.contains("firefox"), status);
    }

    @Test
    @DisplayName("start repetida: reposición (la sesión previa se cierra, sin huérfanos)")
    void restartReplacesSession() throws Exception {
        tool.execute(args("action", "start", "browser", "firefox"));
        FakeWebDriver primera = fakes.get(0);
        tool.execute(args("action", "start", "browser", "firefox"));
        FakeWebDriver segunda = fakes.get(1);

        assertTrue(primera.isClosed(), "el driver de la sesión previa debe cerrarse");
        assertFalse(segunda.isClosed());
        long chromeCount = fakes.stream().count();
        String status = tool.execute(args("action", "status"));
        // Solo una sesión de firefox lista
        assertEquals(1, status.lines().filter(l -> l.startsWith("firefox")).count(), status);
        assertEquals(2, chromeCount, "dos drivers arrancados en total");
    }

    @Test
    @DisplayName("close: cierra la sesión; close sin sesión → error indicando el navegador")
    void close() {
        tool.execute(args("action", "start", "browser", "chrome"));
        String out = tool.execute(args("action", "close", "browser", "chrome"));
        assertTrue(out.contains("Sesión de chrome cerrada"), out);
        assertEquals("Sin sesiones activas", tool.execute(args("action", "status")));

        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(args("action", "close", "browser", "chrome")));
        assertTrue(e.getMessage().contains("No hay sesión activa de chrome"), e.getMessage());
    }

    @Test
    @DisplayName("start: driver_path inexistente → error listando la ubicación probada")
    void driverPathMissing() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(args("action", "start", "browser", "chrome",
                "driver_path", "C:/no-existe/chromedriver.exe")));
        assertTrue(e.getMessage().contains("no encontrado"), e.getMessage());
        assertTrue(e.getMessage().contains("no-existe"), e.getMessage());
        assertTrue(e.getMessage().contains("chromedriver.exe"), e.getMessage());
    }

    @Test
    @DisplayName("timeout_seconds: defecto 30, tope 120, mínimo 1")
    void timeoutClamps() {
        String out = tool.execute(args("action", "start", "browser", "chrome"));
        assertTrue(out.contains("timeout 30 s"), out);
        assertEquals(30_000, current().pageLoadTimeoutMs(), "timeout de carga W3C aplicado");

        out = tool.execute(args("action", "start", "browser", "edge",
            "timeout_seconds", 999));
        assertTrue(out.contains("timeout 120 s"), out);
        assertEquals(120_000, current().pageLoadTimeoutMs(), "tope 120 s aplicado");

        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(args("action", "start", "browser", "firefox",
                "timeout_seconds", 0)));
        assertTrue(e.getMessage().contains("timeout_seconds debe ser ≥ 1"), e.getMessage());
    }

    @Test
    @DisplayName("start: capacidades de edge con prefijo de vendor ms:edgeOptions (regresión D4)")
    void edgeVendorOptions() {
        tool.execute(args("action", "start", "browser", "edge"));
        var caps = current().lastCapabilities();
        assertEquals("msedge", caps.path("browserName").asText(), caps.toString());
        assertTrue(caps.path("ms:edgeOptions").toString().contains("--headless=new"),
            caps.toString());
    }

    @Test
    @DisplayName("start: capacidades de chrome con prefijo goog:chromeOptions")
    void chromeVendorOptions() {
        tool.execute(args("action", "start", "browser", "chrome"));
        var caps = current().lastCapabilities();
        assertEquals("chrome", caps.path("browserName").asText(), caps.toString());
        assertTrue(caps.path("goog:chromeOptions").toString().contains("--headless=new"),
            caps.toString());
    }

    // ------------------------------------------------------------------
    // Navegación (tarea 2.2)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("open: página disponible → respuesta con URL y título resultantes")
    void openSuccess() {
        tool.execute(args("action", "start", "browser", "chrome"));
        String out = tool.execute(args("action", "open", "browser", "chrome",
            "url", "http://127.0.0.1:8080/inicio"));
        assertTrue(out.contains("http://127.0.0.1:8080/inicio"), out);
        assertTrue(out.contains("Título de http://127.0.0.1:8080/inicio"), out);
    }

    @Test
    @DisplayName("url y title: devuelven la URL cargada y el título de la página")
    void urlAndTitleAfterOpen() {
        tool.execute(args("action", "start", "browser", "chrome"));
        tool.execute(args("action", "open", "browser", "chrome",
            "url", "http://127.0.0.1:8080/pagina"));
        assertEquals("http://127.0.0.1:8080/pagina",
            tool.execute(args("action", "url", "browser", "chrome")));
        assertEquals("Título de http://127.0.0.1:8080/pagina",
            tool.execute(args("action", "title", "browser", "chrome")));
    }

    @Test
    @DisplayName("open: about:blank aceptado sin error")
    void openAboutBlank() {
        tool.execute(args("action", "start", "browser", "chrome"));
        String out = tool.execute(args("action", "open", "browser", "chrome",
            "url", "about:blank"));
        assertTrue(out.contains("about:blank"), out);
    }

    @Test
    @DisplayName("open: esquema no permitido → isError indicando las opciones")
    void openInvalidUrl() {
        tool.execute(args("action", "start", "browser", "chrome"));
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(args("action", "open", "browser", "chrome",
                "url", "ftp://127.0.0.1/fichero")));
        assertTrue(e.getMessage().contains("URL no válida"), e.getMessage());
        assertTrue(e.getMessage().contains("ftp://127.0.0.1/fichero"), e.getMessage());
    }

    @Test
    @DisplayName("open: timeout de carga → isError indicando timeout")
    void openTimeout() {
        tool.execute(args("action", "start", "browser", "chrome"));
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(args("action", "open", "browser", "chrome",
                "url", FakeWebDriver.SLOW_URL)));
        assertTrue(e.getMessage().contains("Timeout de carga"), e.getMessage());
        assertTrue(e.getMessage().contains("timeout 30 s"), e.getMessage());
    }

    @Test
    @DisplayName("back/forward/refresh: navegan y devuelven la URL resultante")
    void backForwardRefresh() {
        tool.execute(args("action", "start", "browser", "chrome"));
        tool.execute(args("action", "open", "browser", "chrome",
            "url", "http://127.0.0.1:8080/actual"));

        String back = tool.execute(args("action", "back", "browser", "chrome"));
        assertTrue(back.contains("http://127.0.0.1:1/previa"), back);

        String forward = tool.execute(args("action", "forward", "browser", "chrome"));
        assertTrue(forward.contains("http://127.0.0.1:1/siguiente"), forward);

        String refresh = tool.execute(args("action", "refresh", "browser", "chrome"));
        assertTrue(refresh.contains("refresh"), refresh);
        assertTrue(refresh.contains("http://127.0.0.1:1/siguiente"), refresh);
    }

    @Test
    @DisplayName("acción de navegación sobre navegador sin sesión → error indicando el navegador")
    void noActiveSession() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(args("action", "url", "browser", "edge")));
        assertTrue(e.getMessage().contains("No hay sesión activa de edge"), e.getMessage());
    }

    // ------------------------------------------------------------------
    // Elementos (tarea 2.3)
    // ------------------------------------------------------------------

    private FakeWebDriver current() { return fakes.get(fakes.size() - 1); }

    @Test
    @DisplayName("find: varias coincidencias → lista con referencia, tag y texto")
    void findCss() {
        tool.execute(args("action", "start", "browser", "chrome"));
        String out = tool.execute(args("action", "find", "browser", "chrome",
            "selector", "h1"));
        assertTrue(out.contains("2 coincidencias"), out);
        assertTrue(out.contains("[e1] <h1> texto e1"), out);
        assertTrue(out.contains("[e2] <h1> texto e2"), out);
    }

    @Test
    @DisplayName("find con using:xpath → usa el XPath como selector")
    void findXpath() {
        tool.execute(args("action", "start", "browser", "chrome"));
        String out = tool.execute(args("action", "find", "browser", "chrome",
            "selector", "//h1", "using", "xpath"));
        assertTrue(out.contains("xpath"), out);
        assertTrue(out.contains("[e1] <h1>"), out);
    }

    @Test
    @DisplayName("find: limit menor que las coincidencias → lista acotada con aviso")
    void findLimitTruncates() {
        tool.execute(args("action", "start", "browser", "chrome"));
        String out = tool.execute(args("action", "find", "browser", "chrome",
            "selector", "h1", "limit", 1));
        assertTrue(out.contains("[e1] <h1> texto e1"), out);
        assertFalse(out.contains("[e2]"), out);
        assertTrue(out.contains("listado truncado"), out);
        assertTrue(out.contains("límite de 1 alcanzado"), out);
    }

    @Test
    @DisplayName("find: sin coincidencias → respuesta informativa sin error")
    void findNoMatch() {
        tool.execute(args("action", "start", "browser", "chrome"));
        String out = tool.execute(args("action", "find", "browser", "chrome",
            "selector", "none"));
        assertTrue(out.contains("Sin coincidencias"), out);
    }

    @Test
    @DisplayName("click: pulsa el primer elemento que coincide")
    void clickFirst() {
        tool.execute(args("action", "start", "browser", "chrome"));
        String out = tool.execute(args("action", "click", "browser", "chrome",
            "selector", "h1"));
        assertTrue(out.contains("pulsado"), out);
        assertEquals(List.of("e1"), current().clicked());
    }

    @Test
    @DisplayName("fill: limpia el campo y escribe el texto indicado")
    void fillClearsAndWrites() {
        tool.execute(args("action", "start", "browser", "chrome"));
        String out = tool.execute(args("action", "fill", "browser", "chrome",
            "selector", "h1", "text", "hola"));
        assertTrue(out.contains("escrito"), out);
        assertEquals(List.of("e1"), current().cleared(), "fill debe limpiar antes de escribir");
        assertEquals("hola", current().filled("e1"));
    }

    @Test
    @DisplayName("click sin coincidencias → isError sugiriendo wait_for y find (MODIFIED «Interacción»)")
    void clickNoMatch() {
        tool.execute(args("action", "start", "browser", "chrome"));
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(args("action", "click", "browser", "chrome",
                "selector", "missing")));
        assertTrue(e.getMessage().contains("Sin coincidencias"), e.getMessage());
        assertTrue(e.getMessage().contains("'wait_for'"), e.getMessage());
        assertTrue(e.getMessage().contains("'find'"), e.getMessage());
    }

    @Test
    @DisplayName("click sobre elemento stale → isError sugiriendo find")
    void clickStale() {
        tool.execute(args("action", "start", "browser", "chrome"));
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(args("action", "click", "browser", "chrome",
                "selector", "stale")));
        assertTrue(e.getMessage().contains("stale"), e.getMessage());
        assertTrue(e.getMessage().contains("'find'"), e.getMessage());
    }

    @Test
    @DisplayName("text: acotado a 10 000 caracteres con aviso del límite")
    void elementTextTruncated() {
        tool.execute(args("action", "start", "browser", "chrome"));
        String out = tool.execute(args("action", "text", "browser", "chrome",
            "selector", "bigtext"));
        assertTrue(out.startsWith("X"), out);
        assertTrue(out.length() > 10_000, "longitud=" + out.length());
        assertTrue(out.contains("contenido truncado"), out);
        assertTrue(out.contains("límite de 10000 alcanzado"), out);
    }

    @Test
    @DisplayName("attribute: valor del atributo, y ausencia sin error")
    void attributeValueAndMissing() {
        tool.execute(args("action", "start", "browser", "chrome"));
        String v = tool.execute(args("action", "attribute", "browser", "chrome",
            "selector", "h1", "name", "href"));
        assertTrue(v.contains("valor-href"), v);

        String m = tool.execute(args("action", "attribute", "browser", "chrome",
            "selector", "h1", "name", "missing"));
        assertTrue(m.contains("no existe"), m);
    }

    // ------------------------------------------------------------------
    // source / script / screenshot (tarea 2.4)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("source: HTML pequeño devuelto completo sin aviso")
    void sourceSmall() {
        tool.execute(args("action", "start", "browser", "chrome"));
        String out = tool.execute(args("action", "source", "browser", "chrome"));
        assertTrue(out.contains("hola"), out);
        assertFalse(out.contains("truncado"), out);
    }

    @Test
    @DisplayName("source: HTML de 120 000 chars → acotado a 100 000 con aviso")
    void sourceTruncated() {
        tool.execute(args("action", "start", "browser", "chrome"));
        current().setSource("A".repeat(120_000));
        String out = tool.execute(args("action", "source", "browser", "chrome"));
        assertTrue(out.length() > 100_000, "longitud=" + out.length());
        assertTrue(out.contains("contenido truncado"), out);
        assertTrue(out.contains("límite de 100000 alcanzado"), out);
    }

    @Test
    @DisplayName("script: retorno textual tal cual y numérico como JSON")
    void scriptReturns() {
        tool.execute(args("action", "start", "browser", "chrome"));
        assertEquals("resultado",
            tool.execute(args("action", "script", "browser", "chrome", "code", "1 + 1")));
        assertEquals("42",
            tool.execute(args("action", "script", "browser", "chrome", "code", "num")));
    }

    @Test
    @DisplayName("script: args primitivos aceptados; args no primitivos → isError")
    void scriptArgs() {
        tool.execute(args("action", "start", "browser", "chrome"));
        String out = tool.execute(args("action", "script", "browser", "chrome",
            "code", "fn", "args", List.of(1, "hola", true)));
        assertEquals("resultado", out);

        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(args("action", "script", "browser", "chrome",
                "code", "fn", "args", Map.of("k", "v"))));
        assertTrue(e.getMessage().contains("array"), e.getMessage());
    }

    @Test
    @DisplayName("script: error de JavaScript → isError con el mensaje del error")
    void scriptJsError() {
        tool.execute(args("action", "start", "browser", "chrome"));
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(args("action", "script", "browser", "chrome",
                "code", "throw new Error('boom')")));
        assertTrue(e.getMessage().contains("Uncaught Error: boom"), e.getMessage());
    }

    @Test
    @DisplayName("script: expresión suelta sin return → devol-ve su valor (regresión: era (sin valor))")
    void scriptBareExpressionReturnsValue() {
        tool.execute(args("action", "start", "browser", "chrome"));
        current().setStrictScriptReturn(true);
        String out = tool.execute(args("action", "script", "browser", "chrome",
            "code", "navigator.userAgent"));
        assertEquals("resultado", out, "la expresión suelta debe devolver su valor");
    }

    @Test
    @DisplayName("script: return explícito → valor del return")
    void scriptExplicitReturn() {
        tool.execute(args("action", "start", "browser", "chrome"));
        current().setStrictScriptReturn(true);
        assertEquals("42", tool.execute(args("action", "script", "browser", "chrome",
            "code", "return num", "args", List.of(1, "a"))));
    }

    @Test
    @DisplayName("script: envoltorio preserva arguments vía .apply en el script enviado")
    void scriptWrapperPreservesArguments() {
        tool.execute(args("action", "start", "browser", "chrome"));
        current().setStrictScriptReturn(true);
        String out = tool.execute(args("action", "script", "browser", "chrome",
            "code", "arguments[0]", "args", List.of(7)));
        assertEquals("resultado", out);
        String sent = current().lastScript();
        assertTrue(sent.startsWith("return (function(){ try { return eval(\"arguments[0]\");"), sent);
        assertTrue(sent.contains("(function(){arguments[0]}).apply(null, arguments)"),
            "el fallback debe reenviar los args W3C con .apply: " + sent);
    }

    @Test
    @DisplayName("screenshot: path explícita → PNG guardado, respuesta con ruta y bytes")
    void screenshotExplicitPath(@TempDir Path tmp) throws IOException {
        tool.execute(args("action", "start", "browser", "chrome"));
        Path dest = tmp.resolve("captura.png");
        String out = tool.execute(args("action", "screenshot", "browser", "chrome",
            "path", dest.toString()));
        assertTrue(out.contains(dest.toString()), out);
        byte[] png = Files.readAllBytes(dest);
        assertEquals(0x89, png[0] & 0xFF, "firma PNG");
        assertTrue(out.contains(png.length + " bytes"), out);
    }

    @Test
    @DisplayName("screenshot: sin path → browser-<browser>-<YYYYmmdd-HHmmss>.png junto al CWD")
    void screenshotDefaultName(@TempDir Path tmp) throws IOException {
        tool.execute(args("action", "start", "browser", "chrome"));
        Path prev = BrowserTool.workDir;
        BrowserTool.workDir = tmp;
        try {
            String out = tool.execute(args("action", "screenshot", "browser", "chrome"));
            long n = Files.list(tmp)
                .filter(p -> p.getFileName().toString()
                    .matches("browser-chrome-\\d{8}-\\d{6}\\.png"))
                .count();
            assertEquals(1, n, "debe existir un único PNG con el nombre por defecto");
            assertTrue(out.contains("browser-chrome-"), out);
        } finally {
            BrowserTool.workDir = prev;
        }
    }

    // ------------------------------------------------------------------
    // Robustez (tarea 2.5)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("sesión muerta externamente → siguiente acción limpia y reporta 'muerta'")
    void deadSessionDetected() {
        tool.execute(args("action", "start", "browser", "chrome"));
        FakeWebDriver fake = current();
        fake.killSession("s1"); // la sesión deja de existir "externamente"
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(args("action", "url", "browser", "chrome")));
        assertTrue(e.getMessage().contains("muerta"), e.getMessage());
        assertTrue(e.getMessage().contains("limpiados"), e.getMessage());
        assertEquals("Sin sesiones activas", tool.execute(args("action", "status")));
        assertTrue(fake.isClosed(), "el driver debe cerrarse tras detectar la sesión muerta");
    }

    @Test
    @DisplayName("driver caído (conexión rechazada) → sesión muerta y procesos limpiados")
    void deadDriver() {
        tool.execute(args("action", "start", "browser", "chrome"));
        FakeWebDriver fake = current();
        fake.close(); // el proceso del driver muere externamente
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(args("action", "url", "browser", "chrome")));
        assertTrue(e.getMessage().contains("muerta"), e.getMessage());
        assertEquals("Sin sesiones activas", tool.execute(args("action", "status")));
    }

    @Test
    @DisplayName("shutdown: cierra todas las sesiones y sus drivers")
    void shutdownClosesAll() {
        tool.execute(args("action", "start", "browser", "chrome"));
        tool.execute(args("action", "start", "browser", "firefox"));
        tool.shutdown();
        assertEquals("Sin sesiones activas", tool.execute(args("action", "status")));
        assertTrue(fakes.stream().allMatch(FakeWebDriver::isClosed));
    }

    // ---------------------------------------------------------------------
    // wait_for (change add-browser-wait-for)
    // ---------------------------------------------------------------------

    @Test
    @DisplayName("wait_for: el inputSchema expone la acción y target/value/negate")
    void waitForSchema() {
        var schema = tool.inputSchema();
        var props = (Map<String, Object>) schema.get("properties");
        var action = (Map<String, Object>) props.get("action");
        assertTrue(((List<?>) action.get("enum")).contains("wait_for"), action.toString());
        var target = (Map<String, Object>) props.get("target");
        assertEquals(List.of("selector", "url", "title", "js"), target.get("enum"));
        assertNotNull(props.get("value"));
        assertNotNull(props.get("negate"));
    }

    @Test
    @DisplayName("wait_for sin value → error indicando el argumento")
    void waitForSinValue() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(args("action", "wait_for", "browser", "chrome",
                "target", "selector")));
        assertTrue(e.getMessage().contains("'value'"), e.getMessage());
    }

    @Test
    @DisplayName("wait_for con target fuera del enum → error indicando los valores")
    void waitForTargetInvalido() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(args("action", "wait_for", "browser", "chrome",
                "target", "xpath", "value", "x")));
        assertTrue(e.getMessage().contains("target no válido"), e.getMessage());
        assertTrue(e.getMessage().contains("selector, url, title, js"), e.getMessage());
    }

    @Test
    @DisplayName("wait_for con negate y target:url → error (solo selector)")
    void waitForNegateOtroObjetivo() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(args("action", "wait_for", "browser", "chrome",
                "target", "url", "value", "x", "negate", true)));
        assertTrue(e.getMessage().contains("negate solo es válido con target:selector"),
            e.getMessage());
    }

    @Test
    @DisplayName("wait_for: timeout_seconds 0 y 120 → error con el rango 1-60")
    void waitForTimeoutFueraDeRango() {
        for (int t : new int[] {0, 120}) {
            var e = assertThrows(IllegalArgumentException.class,
                () -> tool.execute(args("action", "wait_for", "browser", "chrome",
                    "value", "x", "timeout_seconds", t)),
                "timeout " + t + " fuera de rango");
            assertTrue(e.getMessage().contains("entre 1 y 60"), e.getMessage());
        }
    }

    @Test
    @DisplayName("wait_for: objetivo que nunca se cumple dura al menos el timeout (polling 250 ms)")
    void waitForNuncaCumplido() throws Exception {
        tool.execute(args("action", "start", "browser", "chrome"));
        long inicio = System.nanoTime();
        var e = assertThrows(IllegalStateException.class,
            () -> tool.execute(args("action", "wait_for", "browser", "chrome",
                "target", "selector", "value", "none", "timeout_seconds", 2)));
        long ms = (System.nanoTime() - inicio) / 1_000_000;
        assertTrue(ms >= 1_900, "debe durar al menos el timeout (2 s): " + ms + " ms");
        assertTrue(ms < 3_500, "el polling no debe superar el timeout + holgura: " + ms + " ms");
        assertTrue(e.getMessage().contains("none"), e.getMessage());
        assertTrue(e.getMessage().contains("2 s"), e.getMessage());
        assertTrue(e.getMessage().contains("find") && e.getMessage().contains("source"),
            e.getMessage());
    }

    @Test
    @DisplayName("wait_for selector: elemento que aparece a los ~1 s → OK con tiempo y comprobaciones")
    void waitForSelectorApareceConRetardo() throws Exception {
        tool.execute(args("action", "start", "browser", "chrome"));
        current().setElementAppearDelay("tarde", 1_000);
        long inicio = System.nanoTime();
        String out = tool.execute(args("action", "wait_for", "browser", "chrome",
            "value", "tarde"));
        long ms = (System.nanoTime() - inicio) / 1_000_000;
        assertTrue(out.matches(".*wait_for: OK \\u2014 selector \\(tarde\\) cumplido en "
                + "[0-9]+\\.[0-9] s \\([0-9]+ comprobaciones\\).*"), out);
        assertTrue(ms >= 900 && ms < 2_500, "debe esperar ~1 s: " + ms + " ms");
        int checks = Integer.parseInt(
            out.substring(out.lastIndexOf('(') + 1, out.lastIndexOf(" comprobaciones")));
        assertTrue(checks >= 3 && checks <= 10,
            "comprobaciones coherentes con el polling de 250 ms: " + checks);
    }

    @Test
    @DisplayName("wait_for selector negate: elemento que desaparece → OK al dejar de coincidir")
    void waitForSelectorNegateDesaparece() throws Exception {
        tool.execute(args("action", "start", "browser", "chrome"));
        current().setElementGoneDelay("desaparece", 700);
        long inicio = System.nanoTime();
        String out = tool.execute(args("action", "wait_for", "browser", "chrome",
            "value", "desaparece", "negate", true));
        long ms = (System.nanoTime() - inicio) / 1_000_000;
        assertTrue(out.contains("wait_for: OK"), out);
        assertTrue(ms >= 600 && ms < 2_000, "debe esperar ~0,7 s: " + ms + " ms");
    }

    @Test
    @DisplayName("wait_for selector con using:xpath → objetivo evaluado con XPath")
    void waitForSelectorXPath() {
        tool.execute(args("action", "start", "browser", "chrome"));
        current().setElementAppearDelay("xpath-tarde", 500);
        String out = tool.execute(args("action", "wait_for", "browser", "chrome",
            "value", "xpath-tarde", "using", "xpath"));
        assertTrue(out.contains("wait_for: OK"), out);
        assertTrue(out.contains("xpath-tarde"), out);
    }

    @Test
    @DisplayName("wait_for url: URL que cambia con retardo → OK (substring case-sensitive)")
    void waitForUrlConRetardo() throws Exception {
        tool.execute(args("action", "start", "browser", "chrome"));
        current().setDelayedUrl("http://spa/resultado", "Título final", 1_000);
        long inicio = System.nanoTime();
        String out = tool.execute(args("action", "wait_for", "browser", "chrome",
            "target", "url", "value", "resultado"));
        long ms = (System.nanoTime() - inicio) / 1_000_000;
        assertTrue(out.contains("wait_for: OK"), out);
        assertTrue(out.contains("url (resultado)"), out);
        assertTrue(ms >= 900 && ms < 2_500, "debe esperar ~1 s: " + ms + " ms");
    }

    @Test
    @DisplayName("wait_for title: título que cambia con retardo → OK")
    void waitForTitleConRetardo() {
        tool.execute(args("action", "start", "browser", "chrome"));
        current().setDelayedUrl("http://spa/x", "Título listo", 600);
        String out = tool.execute(args("action", "wait_for", "browser", "chrome",
            "target", "title", "value", "listo"));
        assertTrue(out.contains("wait_for: OK"), out);
        assertTrue(out.contains("title (listo)"), out);
    }

    @Test
    @DisplayName("wait_for url que nunca contiene el valor → isError con objetivo, valor, timeout y find/source")
    void waitForUrlNuncaCumplido() {
        tool.execute(args("action", "start", "browser", "chrome"));
        var e = assertThrows(IllegalStateException.class,
            () -> tool.execute(args("action", "wait_for", "browser", "chrome",
                "target", "url", "value", "inexistente", "timeout_seconds", 1)));
        assertTrue(e.getMessage().contains("url"), e.getMessage());
        assertTrue(e.getMessage().contains("inexistente"), e.getMessage());
        assertTrue(e.getMessage().contains("1 s"), e.getMessage());
        assertTrue(e.getMessage().contains("find") && e.getMessage().contains("source"),
            e.getMessage());
    }

    @Test
    @DisplayName("wait_for js: script falsy al inicio y truthy a los ~1 s → OK")
    void waitForJsFalsyATruthy() throws Exception {
        tool.execute(args("action", "start", "browser", "chrome"));
        current().setJsDelay(1_000);
        long inicio = System.nanoTime();
        String out = tool.execute(args("action", "wait_for", "browser", "chrome",
            "target", "js", "value", "wait_delay"));
        long ms = (System.nanoTime() - inicio) / 1_000_000;
        assertTrue(out.contains("wait_for: OK"), out);
        assertTrue(out.contains("js (wait_delay)"), out);
        assertTrue(ms >= 900 && ms < 2_500, "debe esperar ~1 s: " + ms + " ms");
    }

    @Test
    @DisplayName("wait_for js: error JS durante parte del polling y luego truthy → OK")
    void waitForJsErrorIntermedio() {
        tool.execute(args("action", "start", "browser", "chrome"));
        current().setJsDelay(800);
        String out = tool.execute(args("action", "wait_for", "browser", "chrome",
            "target", "js", "value", "wait_boomdelay"));
        assertTrue(out.contains("wait_for: OK"), out);
        assertTrue(out.contains("js (wait_boomdelay)"), out);
    }

    @Test
    @DisplayName("wait_for js que nunca es truthy → isError de timeout")
    void waitForJsNuncaTruthy() {
        tool.execute(args("action", "start", "browser", "chrome"));
        var e = assertThrows(IllegalStateException.class,
            () -> tool.execute(args("action", "wait_for", "browser", "chrome",
                "target", "js", "value", "wait_falsy", "timeout_seconds", 1)));
        assertTrue(e.getMessage().contains("js"), e.getMessage());
        assertTrue(e.getMessage().contains("wait_falsy"), e.getMessage());
        assertTrue(e.getMessage().contains("1 s"), e.getMessage());
    }

    @Test
    @DisplayName("wait_for js: semántica truthy del resultado JSON (false/null/0/'' falsy; resto truthy)")
    void isTruthyJsonSemantica() throws Exception {
        var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        assertFalse(BrowserTool.isTruthyJson(mapper.readTree("false")));
        assertFalse(BrowserTool.isTruthyJson(mapper.readTree("null")));
        assertFalse(BrowserTool.isTruthyJson(mapper.readTree("0")));
        assertFalse(BrowserTool.isTruthyJson(mapper.readTree("\"\"")));
        assertTrue(BrowserTool.isTruthyJson(mapper.readTree("1")));
        assertTrue(BrowserTool.isTruthyJson(mapper.readTree("42")));
        assertTrue(BrowserTool.isTruthyJson(mapper.readTree("\"ok\"")));
        assertTrue(BrowserTool.isTruthyJson(mapper.readTree("[1]")));
        assertTrue(BrowserTool.isTruthyJson(mapper.readTree("{}")));
    }

    @Test
    @DisplayName("wait_for: sesión que muere durante la espera → isError de sesión muerta y status sin ella")
    void waitForSesionMuertaDuranteLaEspera() throws Exception {
        tool.execute(args("action", "start", "browser", "chrome"));
        FakeWebDriver fake = current();
        Thread killer = new Thread(() -> {
            try { Thread.sleep(500); } catch (InterruptedException ignored) { }
            fake.killSession("s1"); // la sesión deja de existir "externamente" a mitad de la espera
        });
        killer.start();
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(args("action", "wait_for", "browser", "chrome",
                "value", "none", "timeout_seconds", 5)));
        assertTrue(e.getMessage().contains("muerta"), e.getMessage());
        assertEquals("Sin sesiones activas", tool.execute(args("action", "status")));
        killer.join(2_000);
    }
}
