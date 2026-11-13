package com.example.mcp.browser;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests de {@link W3cClient} contra el driver sintético {@link FakeWebDriver}
 * (design D8): sin red externa y sin navegador real.
 */
class W3cClientTest {

    private FakeWebDriver driver;
    private W3cClient client;
    private String session;

    @BeforeEach
    void setUp() throws Exception {
        driver = new FakeWebDriver();
        client = new W3cClient(driver.port(), Duration.ofSeconds(10));
        ObjectNode caps = new com.fasterxml.jackson.databind.ObjectMapper().createObjectNode();
        caps.put("browserName", "chrome");
        session = client.newSession(caps);
    }

    @AfterEach
    void tearDown() {
        driver.close();
    }

    @Test
    @DisplayName("status: el driver sintético responde listo")
    void status() throws Exception {
        JsonNode v = client.status();
        assertTrue(v.path("ready").asBoolean());
    }

    @Test
    @DisplayName("newSession devuelve el id y la sesión existe")
    void newSession() throws Exception {
        assertNotNull(session);
        assertTrue(driver.hasSession(session));
    }

    @Test
    @DisplayName("navigateUrl + getUrl + getTitle navegan y leen")
    void navigation() throws Exception {
        client.navigateUrl(session, "http://127.0.0.1:1/pagina");
        assertEquals("http://127.0.0.1:1/pagina", client.getUrl(session));
        assertEquals("Título de http://127.0.0.1:1/pagina", client.getTitle(session));
    }

    @Test
    @DisplayName("back/forward/refresh no fallan")
    void navigationControls() throws Exception {
        client.navigateBack(session);
        assertEquals("http://127.0.0.1:1/previa", client.getUrl(session));
        client.navigateForward(session);
        assertEquals("http://127.0.0.1:1/siguiente", client.getUrl(session));
        client.navigateRefresh(session);
    }

    @Test
    @DisplayName("getSource devuelve el HTML actual")
    void source() throws Exception {
        driver.setSource("<html><body>contenido</body></html>");
        assertEquals("<html><body>contenido</body></html>", client.getSource(session));
    }

    @Test
    @DisplayName("findElements devuelve los ids W3C (o lista vacía)")
    void findElements() throws Exception {
        var els = client.findElements(session, "css selector", "h1");
        assertEquals(java.util.List.of("e1", "e2"), els);
        assertTrue(client.findElements(session, "css selector", "none").isEmpty());
    }

    @Test
    @DisplayName("operaciones sobre elemento: click, clear, value, text, tag, attribute")
    void elementOperations() throws Exception {
        client.elementClick(session, "e1");
        assertEquals(java.util.List.of("e1"), driver.clicked());

        client.elementClear(session, "e1");
        assertEquals(java.util.List.of("e1"), driver.cleared());

        client.elementSendKeys(session, "e1", "hola");
        assertEquals("hola", driver.filled("e1"));

        assertEquals("texto e1", client.elementText(session, "e1"));
        assertEquals("h1", client.elementTag(session, "e1"));
        assertEquals("valor-href", client.elementAttribute(session, "e1", "href"));
        assertNull(client.elementAttribute(session, "e1", "missing"));
    }

    @Test
    @DisplayName("screenshot devuelve el PNG decodificado")
    void screenshot() throws Exception {
        byte[] png = client.screenshot(session);
        // Firma PNG: 89 50 4E 47
        assertEquals((byte) 0x89, png[0]);
        assertEquals((byte) 0x50, png[1]);
        assertEquals((byte) 0x4E, png[2]);
        assertEquals((byte) 0x47, png[3]);
    }

    @Test
    @DisplayName("executeScript: valor de retorno (cadena y número) y error de JS")
    void executeScript() throws Exception {
        assertEquals("resultado", client.executeScript(session, "1+1", null).asText());
        assertEquals(42, client.executeScript(session, "num", java.util.List.of(1, "a")).asInt());

        W3cException e = assertThrows(W3cException.class,
            () -> client.executeScript(session, "throw new Error()", null));
        assertEquals("javascript error", e.code());
        assertTrue(e.getMessage().contains("boom"));
        assertFalse(e.isDead(), "un error de JS no mata la sesión");
    }

    @Test
    @DisplayName("modo estricto: simula la exigencia W3C de return explícito")
    void strictScriptReturn() throws Exception {
        driver.setStrictScriptReturn(true);
        JsonNode sinReturn = client.executeScript(session, "1+1", null);
        assertTrue(sinReturn.isNull(), "sin return explícito el driver no devuelve valor");
        assertEquals("1+1", driver.lastScript(), "lastScript expone el script enviado");

        assertEquals(42,
            client.executeScript(session, "return num", java.util.List.of(1, "a")).asInt());
        assertEquals("return num", driver.lastScript());

        // Modo por defecto: el comportamiento actual no cambia
        driver.setStrictScriptReturn(false);
        assertEquals("resultado", client.executeScript(session, "1+1", null).asText());
    }

    @Test
    @DisplayName("stale element: error con código stale (sesión sigue viva)")
    void staleElement() throws Exception {
        var els = client.findElements(session, "css selector", "stale");
        assertEquals(1, els.size());
        W3cException e = assertThrows(W3cException.class,
            () -> client.elementClick(session, els.get(0)));
        assertEquals("stale element reference", e.code());
        assertFalse(e.isDead());
        // La sesión sigue usable
        assertEquals("(sin título)", client.getTitle(session));
    }

    @Test
    @DisplayName("sesión desconocida: error 404 invalid session id (dead)")
    void unknownSession() throws Exception {
        W3cException e = assertThrows(W3cException.class, () -> client.getUrl("noexiste"));
        assertEquals("invalid session id", e.code());
        assertTrue(e.isDead());
    }

    @Test
    @DisplayName("deleteSession cierra la sesión; delete repetida es idempotente")
    void deleteSession() throws Exception {
        client.deleteSession(session);
        assertFalse(driver.hasSession(session));
        assertDoesNotThrow(() -> client.deleteSession(session));
        W3cException e = assertThrows(W3cException.class, () -> client.getUrl(session));
        assertTrue(e.isDead());
    }

    @Test
    @DisplayName("timeout de comando: respuesta lenta → W3cException sin dead")
    void commandTimeout() throws Exception {
        driver.setSlowResponses(true, 500);
        var shortClient = new W3cClient(driver.port(), Duration.ofMillis(150));
        W3cException e = assertThrows(W3cException.class, () -> shortClient.getTitle(session));
        assertTrue(e.getMessage().contains("Timeout"));
        assertFalse(e.isDead(), "un timeout de comando no implica sesión muerta");
    }

    @Test
    @DisplayName("driver caído: conexión rechazada → W3cException dead")
    void driverDown() throws Exception {
        int deadPort;
        try (var s = new java.net.ServerSocket(0)) { deadPort = s.getLocalPort(); }
        var c = new W3cClient(deadPort, Duration.ofSeconds(2));
        W3cException e = assertThrows(W3cException.class, () -> c.status());
        assertTrue(e.isDead());
        assertTrue(e.getMessage().contains("Driver inalcanzable"));
    }
}
