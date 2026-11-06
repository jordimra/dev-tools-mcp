package com.example.mcp.tools;

import com.example.mcp.ExternalProcess;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Herramienta clipboard (spec clipboard): get/set vía PowerShell.
 * El portapapeles es un recurso global: se guarda el contenido original en
 * @BeforeAll y se restaura en @AfterAll.
 */
@EnabledOnOs(OS.WINDOWS)
class ClipboardToolTest {

    private final ClipboardTool tool = new ClipboardTool();

    private static String original; // null → vacío o no textual (no restaurable)

    @BeforeAll
    static void saveOriginal() throws Exception {
        Path tmp = Files.createTempFile("clip-save", ".txt");
        try {
            ExternalProcess.run(List.of("powershell", "-NoProfile", "-NonInteractive", "-Command",
                "try { Get-Clipboard -Raw | Out-File -LiteralPath '" + tmp + "' -Encoding utf8 } catch {}"),
                15_000, null);
            if (Files.exists(tmp)) {
                String t = Files.readString(tmp, StandardCharsets.UTF_8);
                if (t.startsWith("\uFEFF")) t = t.substring(1);
                if (!t.isEmpty()) original = t;
            }
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    @AfterAll
    static void restoreOriginal() {
        if (original != null)
            new ClipboardTool().execute(Map.of("action", "set", "text", original));
    }

    @Test
    @DisplayName("round-trip: set con acentos → get idéntico (UTF-8)")
    void roundTripAccents() {
        String text = "hola áéíóú ñ ü ÁÉÍÓÚÑ ß 中文";
        String out = tool.execute(Map.of("action", "set", "text", text));
        assertTrue(out.contains(text.length() + " carácter(es) escrito(s)"), out);

        String back = tool.execute(Map.of("action", "get"));
        assertTrue(back.contains(text), "get devuelto: [" + back + "]");
    }

    @Test
    @DisplayName("round-trip: saltos de línea preservados")
    void roundTripMultiline() {
        String text = "línea uno\nlínea dos\nlínea tres";
        tool.execute(Map.of("action", "set", "text", text));
        String back = tool.execute(Map.of("action", "get"));
        assertTrue(back.contains("línea uno\nlínea dos\nlínea tres"), back);
    }

    @Test
    @DisplayName("set: texto vacío → get indica portapapeles vacío (no error)")
    void emptyClipboard() {
        tool.execute(Map.of("action", "set", "text", ""));
        String out = tool.execute(Map.of("action", "get"));
        assertTrue(out.contains("Portapapeles vacío"), out);
    }

    @Test
    @DisplayName("set: falta el argumento text → error indicando la falta")
    void setMissingText() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "set")));
        assertTrue(e.getMessage().contains("text"), e.getMessage());
    }

    @Test
    @DisplayName("get: contenido > 100 000 caracteres → truncado con aviso")
    void truncation100k() {
        String big = "a".repeat(99_995) + "FIN-DE-PRUEBA";
        tool.execute(Map.of("action", "set", "text", big));
        String out = tool.execute(Map.of("action", "get"));
        assertTrue(out.contains("límite de 100000 alcanzado"), out);
        assertTrue(!out.contains("FIN-DE-PRUEBA"), "el final debe haberse truncado");
        assertTrue(out.startsWith("aaaa"), "el inicio debe conservarse");
    }

    @Test
    @DisplayName("acción desconocida → error")
    void unknownAction() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "borrar")));
        assertTrue(e.getMessage().contains("borrar"), e.getMessage());
    }
}
