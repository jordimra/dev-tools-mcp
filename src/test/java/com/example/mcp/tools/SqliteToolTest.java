package com.example.mcp.tools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Herramienta sqlite (spec sqlite). Tests de caracterización con fixture .db
 * sintético en @TempDir (sqlite-jdbc). Captura la línea base observada,
 * incluido el quirk Q-04 (REAL 20 → "20.0").
 */
class SqliteToolTest {

    private final SqliteTool tool = new SqliteTool();

    @TempDir
    Path tmp;

    private static Map<String, Object> args(Object... kv) {
        var m = new HashMap<String, Object>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    /** Crea un .db sintético con tabla, índice y datos de prueba. */
    private Path crearDb() throws SQLException {
        Path db = tmp.resolve("test.db");
        try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + db);
             Statement stmt = conn.createStatement()) {
            stmt.executeUpdate("CREATE TABLE productos (id INTEGER PRIMARY KEY, nombre TEXT, precio REAL)");
            stmt.executeUpdate("INSERT INTO productos VALUES (1, 'Alpha', 10)");
            stmt.executeUpdate("INSERT INTO productos VALUES (2, 'Beta', 20)");
            stmt.executeUpdate("INSERT INTO productos VALUES (3, 'Gamma', 30.25)");
            stmt.executeUpdate("INSERT INTO productos VALUES (4, NULL, NULL)");
            stmt.executeUpdate("CREATE INDEX idx_productos_nombre ON productos (nombre)");
        }
        return db;
    }

    @Test
    @DisplayName("query: tabla de texto con filas y recuento")
    void queryDevuelveFilas() throws SQLException {
        Path db = crearDb();
        String out = tool.execute(args("action", "query",
                "db_path", db.toString(),
                "sql", "SELECT id, nombre, precio FROM productos ORDER BY id"));
        assertTrue(out.contains("4 fila(s)"), out);
        assertTrue(out.contains("Alpha"), out);
        assertTrue(out.contains("Gamma"), out);
        assertTrue(out.contains("30.25"), out);
        assertTrue(out.contains("NULL"), "los NULL se muestran como NULL: " + out);
    }

    @Test
    @DisplayName("Q-04: REAL 20 → \"20.0\" (Double.toString, línea base congelada)")
    void realFormateadoConDecimal() throws SQLException {
        Path db = crearDb();
        String out = tool.execute(args("action", "query",
                "db_path", db.toString(),
                "sql", "SELECT precio FROM productos WHERE id = 2"));
        assertTrue(out.contains("20.0"), "Q-04: REAL debe mostrarse como 20.0, no 20: " + out);
    }

    @Test
    @DisplayName("query: max_rows=2 limita filas y avisa del límite")
    void maxRowsConAviso() throws SQLException {
        Path db = crearDb();
        String out = tool.execute(args("action", "query",
                "db_path", db.toString(),
                "sql", "SELECT id FROM productos ORDER BY id",
                "max_rows", 2));
        assertTrue(out.contains("2 fila(s)"), out);
        assertTrue(out.contains("límite alcanzado; usa max_rows para ampliar"), out);
        assertFalse(out.contains("4 fila(s)"), out);
    }

    @Test
    @DisplayName("execute: INSERT y UPDATE devuelven filas afectadas")
    void executeDml() throws SQLException {
        Path db = crearDb();
        String out = tool.execute(args("action", "execute",
                "db_path", db.toString(),
                "sql", "UPDATE productos SET precio = 25 WHERE id = 1"));
        assertEquals("OK — 1 fila(s) afectada(s).", out);

        String out2 = tool.execute(args("action", "execute",
                "db_path", db.toString(),
                "sql", "INSERT INTO productos VALUES (5, 'Delta', 5)"));
        assertEquals("OK — 1 fila(s) afectada(s).", out2);
    }

    @Test
    @DisplayName("list_tables: tablas y vistas del esquema")
    void listTables() throws SQLException {
        Path db = crearDb();
        try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + db);
             Statement stmt = conn.createStatement()) {
            stmt.executeUpdate("CREATE VIEW vista AS SELECT id FROM productos");
        }
        String out = tool.execute(args("action", "list_tables", "db_path", db.toString()));
        assertTrue(out.contains("productos"), out);
        assertTrue(out.contains("vista"), out);
        assertTrue(out.contains("table"), out);
        assertTrue(out.contains("view"), out);
    }

    @Test
    @DisplayName("describe_table: columnas, tipos, PK e índices")
    void describeTable() throws SQLException {
        Path db = crearDb();
        String out = tool.execute(args("action", "describe_table",
                "db_path", db.toString(), "table", "productos"));
        assertTrue(out.contains("Tabla: productos"), out);
        assertTrue(out.contains("INTEGER"), out);
        assertTrue(out.contains("REAL"), out);
        assertTrue(out.contains("PK1"), "la PK id debe aparecer como PK1: " + out);
        assertTrue(out.contains("Índices:"), out);
        assertTrue(out.contains("idx_productos_nombre"), out);
    }

    @Test
    @DisplayName("describe_table: tabla inexistente → error")
    void describeTableNoExiste() throws SQLException {
        Path db = crearDb();
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> tool.execute(args("action", "describe_table",
                        "db_path", db.toString(), "table", "no_existe")));
        assertTrue(e.getMessage().contains("Tabla no encontrada: no_existe"), e.getMessage());
    }

    @Test
    @DisplayName("list_databases: .db/.sqlite del directorio, sin otros ficheros")
    void listDatabases() throws IOException, SQLException {
        Path db = crearDb();
        Files.writeString(tmp.resolve("extra.sqlite"), "");
        Files.writeString(tmp.resolve("ignorado.txt"), "no es una BD");
        String out = tool.execute(args("action", "list_databases", "directory", tmp.toString()));
        assertTrue(out.contains("test.db"), out);
        assertTrue(out.contains("extra.sqlite"), out);
        assertFalse(out.contains("ignorado.txt"), out);
        assertTrue(out.contains(db.toAbsolutePath().toString()), "se incluye la ruta absoluta: " + out);
    }

    @Test
    @DisplayName("list_databases: directorio inexistente → error")
    void listDatabasesDirectorioNoExiste() {
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> tool.execute(args("action", "list_databases", "directory", tmp.resolve("no_existe").toString())));
        assertTrue(e.getMessage().contains("Directorio no encontrado"), e.getMessage());
    }

    @Test
    @DisplayName("errores SQL → RuntimeException con prefijo (isError en el servidor)")
    void errorSql() throws SQLException {
        Path db = crearDb();
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> tool.execute(args("action", "query",
                        "db_path", db.toString(),
                        "sql", "SELECT * FROM tabla_inexistente")));
        assertTrue(e.getMessage().startsWith("Error SQL:"), e.getMessage());
        assertTrue(e.getMessage().contains("no such table"), e.getMessage());
    }

    @Test
    @DisplayName("falta db_path → IllegalArgumentException")
    void faltaDbPath() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> tool.execute(args("action", "query", "sql", "SELECT 1")));
        assertTrue(e.getMessage().contains("Falta el parámetro 'db_path'"), e.getMessage());
    }

    @Test
    @DisplayName("acción desconocida → IllegalArgumentException")
    void accionDesconocida() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> tool.execute(args("action", "otro", "db_path", "x")));
        assertTrue(e.getMessage().contains("Acción desconocida"), e.getMessage());
    }
}