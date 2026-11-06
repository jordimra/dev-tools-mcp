package com.example.mcp.tools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Herramienta properties (spec properties): read/set/delete sobre
 * .properties, .ini y .env. Fixtures sintéticos en @TempDir.
 */
class PropertiesToolTest {

    private final PropertiesTool tool = new PropertiesTool();

    @TempDir
    Path tmp;

    @Test
    @DisplayName("read .properties: tabla clave/valor con línea y recuento")
    void readProperties() throws IOException {
        Path f = tmp.resolve("app.properties");
        Files.writeString(f, "# comentario\na=1\nb = dos\n! otro comentario\nc=tres\n");

        String out = tool.execute(Map.of("action", "read", "path", f.toString()));
        assertTrue(out.contains("a") && out.contains("1"), out);
        assertTrue(out.contains("b") && out.contains("dos"), out);
        assertTrue(out.contains("c") && out.contains("tres"), out);
        assertTrue(out.contains("3 clave(s)"), out);
        assertTrue(!out.contains("comentario"), out);
    }

    @Test
    @DisplayName("read .ini: agrupado por sección")
    void readIni() throws IOException {
        Path f = tmp.resolve("conf.ini");
        Files.writeString(f, "global=yes\n[db]\nhost=localhost\nport=5432\n[web]\nurl=http://x\n");

        String out = tool.execute(Map.of("action", "read", "path", f.toString()));
        assertTrue(out.contains("[global]"), out);
        assertTrue(out.contains("[db]"), out);
        assertTrue(out.contains("[web]"), out);
        assertTrue(out.contains("host") && out.contains("localhost"), out);
        assertTrue(out.contains("4 clave(s)"), out);
        assertTrue(out.indexOf("[db]") < out.indexOf("host"), "la clave debe estar bajo su sección");
    }

    @Test
    @DisplayName("read .env: claves (con export opcional)")
    void readEnv() throws IOException {
        Path f = tmp.resolve(".env");
        Files.writeString(f, "# entorno\nAPI_KEY=abc123\nexport DEBUG=true\n");

        String out = tool.execute(Map.of("action", "read", "path", f.toString()));
        assertTrue(out.contains("API_KEY") && out.contains("abc123"), out);
        assertTrue(out.contains("DEBUG") && out.contains("true"), out);
        assertTrue(out.contains("2 clave(s)"), out);
    }

    @Test
    @DisplayName("read: extensión no reconocida sin format → error sugiriendo 'format'")
    void unrecognizedExtension() throws IOException {
        Path f = tmp.resolve("config.xyz");
        Files.writeString(f, "a=1\n");
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "read", "path", f.toString())));
        assertTrue(e.getMessage().contains("format"), e.getMessage());
    }

    @Test
    @DisplayName("read: extensión no reconocida con format explícito → OK")
    void explicitFormat() throws IOException {
        Path f = tmp.resolve("config.xyz");
        Files.writeString(f, "a=1\n");
        String out = tool.execute(Map.of(
            "action", "read", "path", f.toString(), "format", "properties"));
        assertTrue(out.contains("a") && out.contains("1"), out);
    }

    @Test
    @DisplayName("set: upsert reemplaza en su sitio y conserva comentarios/orden")
    void setUpsert() throws IOException {
        Path f = tmp.resolve("app.properties");
        Files.writeString(f, "# cabecera\na=1\nb=2\n");

        String out = tool.execute(Map.of(
            "action", "set", "path", f.toString(), "key", "b", "value", "99"));
        assertTrue(out.contains("actualizada"), out);

        String raw = Files.readString(f);
        assertTrue(raw.startsWith("# cabecera"), "el comentario debe conservarse: " + raw);
        assertTrue(raw.contains("b=99"), raw);
        assertTrue(raw.indexOf("a=1") < raw.indexOf("b=99"), "el orden debe conservarse: " + raw);
    }

    @Test
    @DisplayName("set: clave nueva → añadida al final")
    void setNewKey() throws IOException {
        Path f = tmp.resolve("app.properties");
        Files.writeString(f, "a=1\n");

        tool.execute(Map.of("action", "set", "path", f.toString(), "key", "z", "value", "0"));
        String raw = Files.readString(f);
        assertTrue(raw.contains("z=0"), raw);
        assertTrue(raw.indexOf("a=1") < raw.indexOf("z=0"), raw);
    }

    @Test
    @DisplayName("set .ini: clave en sección existente")
    void setIniExistingSection() throws IOException {
        Path f = tmp.resolve("conf.ini");
        Files.writeString(f, "global=yes\n[db]\nhost=localhost\n");

        String out = tool.execute(Map.of(
            "action", "set", "path", f.toString(), "key", "port", "value", "5432", "section", "db"));
        assertTrue(out.contains("[db]"), out);

        String raw = Files.readString(f);
        int db = raw.indexOf("[db]");
        int port = raw.indexOf("port=5432");
        assertTrue(port > db, raw);
    }

    @Test
    @DisplayName("set .ini: sección nueva → se crea al final con la clave")
    void setIniNewSection() throws IOException {
        Path f = tmp.resolve("conf.ini");
        Files.writeString(f, "[db]\nhost=localhost\n");

        String out = tool.execute(Map.of(
            "action", "set", "path", f.toString(), "key", "token", "value", "t1", "section", "web"));
        assertTrue(out.contains("creadas"), out);

        String raw = Files.readString(f);
        assertTrue(raw.contains("[web]"), raw);
        assertTrue(raw.contains("token=t1"), raw);
        assertTrue(raw.indexOf("[db]") < raw.indexOf("[web]"), raw);
    }

    @Test
    @DisplayName("delete: elimina la clave y conserva el resto")
    void deleteExisting() throws IOException {
        Path f = tmp.resolve("app.properties");
        Files.writeString(f, "a=1\nb=2\nc=3\n");

        String out = tool.execute(Map.of("action", "delete", "path", f.toString(), "key", "b"));
        assertTrue(out.contains("eliminada"), out);

        String raw = Files.readString(f);
        assertTrue(!raw.contains("b=2"), raw);
        assertTrue(raw.contains("a=1") && raw.contains("c=3"), raw);
    }

    @Test
    @DisplayName("delete: clave inexistente → idempotente (no error, fichero intacto)")
    void deleteMissingIdempotent() throws IOException {
        Path f = tmp.resolve("app.properties");
        Files.writeString(f, "a=1\n");
        String antes = Files.readString(f);

        String out = tool.execute(Map.of("action", "delete", "path", f.toString(), "key", "noexiste"));
        assertTrue(out.contains("No había nada que borrar"), out);
        assertEquals(antes, Files.readString(f), "el fichero no debe modificarse");
    }

    @Test
    @DisplayName("read: acotado a 500 claves con aviso")
    void truncation500() throws IOException {
        Path f = tmp.resolve("big.properties");
        var sb = new StringBuilder();
        for (int i = 0; i < 600; i++) sb.append("k").append(i).append("=").append(i).append('\n');
        Files.writeString(f, sb.toString());

        String out = tool.execute(Map.of("action", "read", "path", f.toString()));
        assertTrue(out.contains("límite de 500 claves alcanzado"), out);
        assertTrue(out.contains("k0"), out);
        assertTrue(out.contains("k499"), out);
        assertTrue(!out.contains("k500"), "k500 no debe aparecer");
        assertTrue(out.contains("600 clave(s)"), out);
    }
}
