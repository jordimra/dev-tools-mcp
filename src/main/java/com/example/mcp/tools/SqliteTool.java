package com.example.mcp.tools;

import com.example.mcp.Tool;

import java.sql.*;
import java.util.*;

/**
 * Herramienta MCP para bases de datos SQLite.
 *
 * Operaciones disponibles (campo "action"):
 *   query           — SELECT arbitrario, devuelve filas como JSON
 *   execute         — INSERT / UPDATE / DELETE / CREATE / DROP
 *   list_tables     — lista todas las tablas de la BD
 *   describe_table  — schema de una tabla (columnas, tipos, PK, nullable)
 *   list_databases  — lista los ficheros .db del directorio indicado
 *
 * El campo "db_path" debe ser la ruta absoluta (o relativa al CWD del servidor)
 * al fichero .db de SQLite.
 *
 * Dependencia Maven (tu repositorio empresarial):
 *   <dependency>
 *     <groupId>org.xerial</groupId>
 *     <artifactId>sqlite-jdbc</artifactId>
 *     <version>3.47.0.0</version>
 *   </dependency>
 */
public class SqliteTool implements Tool {

    @Override
    public String name() { return "sqlite"; }

    @Override
    public String description() {
        return "Opera sobre bases de datos SQLite: ejecuta consultas SELECT, sentencias DML/DDL, " +
               "lista tablas y describe su schema. Parámetro 'action': query | execute | " +
               "list_tables | describe_table | list_databases.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Map.of(
            "type", "object",
            "properties", Map.of(
                "action", Map.of(
                    "type", "string",
                    "enum", List.of("query", "execute", "list_tables", "describe_table", "list_databases"),
                    "description", "Operación a realizar"
                ),
                "db_path", Map.of(
                    "type", "string",
                    "description", "Ruta al fichero .db de SQLite (absoluta o relativa). No requerida para list_databases."
                ),
                "sql", Map.of(
                    "type", "string",
                    "description", "Sentencia SQL a ejecutar (requerida para query y execute)"
                ),
                "table", Map.of(
                    "type", "string",
                    "description", "Nombre de la tabla (requerido para describe_table)"
                ),
                "directory", Map.of(
                    "type", "string",
                    "description", "Directorio donde buscar ficheros .db (para list_databases)"
                ),
                "max_rows", Map.of(
                    "type", "integer",
                    "description", "Límite de filas para query (por defecto 100)"
                )
            ),
            "required", List.of("action")
        );
    }

    @Override
    public String execute(Map<String, Object> args) {
        String action = required(args, "action");
        return switch (action) {
            case "query"          -> query(args);
            case "execute"        -> executeSql(args);
            case "list_tables"    -> listTables(args);
            case "describe_table" -> describeTable(args);
            case "list_databases" -> listDatabases(args);
            default -> throw new IllegalArgumentException("Acción desconocida: " + action);
        };
    }

    // -------------------------------------------------------------------------

    private String query(Map<String, Object> args) {
        String dbPath = required(args, "db_path");
        String sql    = required(args, "sql");
        int maxRows   = args.containsKey("max_rows") ? ((Number) args.get("max_rows")).intValue() : 100;

        try (Connection conn = connect(dbPath);
             Statement  stmt = conn.createStatement()) {

            stmt.setMaxRows(maxRows);
            ResultSet rs = stmt.executeQuery(sql);
            ResultSetMetaData meta = rs.getMetaData();
            int cols = meta.getColumnCount();

            List<String> headers = new ArrayList<>();
            for (int i = 1; i <= cols; i++) headers.add(meta.getColumnName(i));

            List<List<String>> rows = new ArrayList<>();
            while (rs.next()) {
                List<String> row = new ArrayList<>();
                for (int i = 1; i <= cols; i++) {
                    Object val = rs.getObject(i);
                    row.add(val == null ? "NULL" : val.toString());
                }
                rows.add(row);
            }

            return formatTable(headers, rows) +
                   "\n\n" + rows.size() + " fila(s)" +
                   (rows.size() == maxRows ? " (límite alcanzado; usa max_rows para ampliar)" : "");
        } catch (SQLException e) {
            throw new RuntimeException("Error SQL: " + e.getMessage());
        }
    }

    private String executeSql(Map<String, Object> args) {
        String dbPath = required(args, "db_path");
        String sql    = required(args, "sql");

        try (Connection conn = connect(dbPath);
             Statement  stmt = conn.createStatement()) {

            int affected = stmt.executeUpdate(sql);
            return "OK — " + affected + " fila(s) afectada(s).";
        } catch (SQLException e) {
            throw new RuntimeException("Error SQL: " + e.getMessage());
        }
    }

    private String listTables(Map<String, Object> args) {
        String dbPath = required(args, "db_path");

        try (Connection conn = connect(dbPath);
             Statement  stmt = conn.createStatement();
             ResultSet  rs   = stmt.executeQuery(
                 "SELECT name, type FROM sqlite_master WHERE type IN ('table','view') ORDER BY type, name")) {

            List<String> headers = List.of("nombre", "tipo");
            List<List<String>> rows = new ArrayList<>();
            while (rs.next()) rows.add(List.of(rs.getString(1), rs.getString(2)));

            if (rows.isEmpty()) return "No hay tablas ni vistas en esta base de datos.";
            return formatTable(headers, rows);
        } catch (SQLException e) {
            throw new RuntimeException("Error leyendo tablas: " + e.getMessage());
        }
    }

    private String describeTable(Map<String, Object> args) {
        String dbPath = required(args, "db_path");
        String table  = required(args, "table");

        try (Connection conn = connect(dbPath);
             Statement  stmt = conn.createStatement();
             ResultSet  rs   = stmt.executeQuery("PRAGMA table_info(" + quoteName(table) + ")")) {

            // cid | name | type | notnull | dflt_value | pk
            List<String> headers = List.of("cid", "columna", "tipo", "not_null", "default", "pk");
            List<List<String>> rows = new ArrayList<>();
            while (rs.next()) {
                rows.add(List.of(
                    rs.getString("cid"),
                    rs.getString("name"),
                    rs.getString("type"),
                    rs.getInt("notnull") == 1 ? "YES" : "no",
                    Objects.toString(rs.getString("dflt_value"), ""),
                    rs.getInt("pk") > 0 ? "PK" + rs.getInt("pk") : ""
                ));
            }

            if (rows.isEmpty()) throw new RuntimeException("Tabla no encontrada: " + table);

            // Índices de la tabla
            List<List<String>> indexRows = new ArrayList<>();
            try (ResultSet ri = stmt.executeQuery("PRAGMA index_list(" + quoteName(table) + ")")) {
                while (ri.next()) {
                    indexRows.add(List.of(
                        ri.getString("name"),
                        ri.getInt("unique") == 1 ? "UNIQUE" : "normal",
                        ri.getString("origin")
                    ));
                }
            }

            StringBuilder sb = new StringBuilder();
            sb.append("Tabla: ").append(table).append("\n\n");
            sb.append(formatTable(headers, rows));
            if (!indexRows.isEmpty()) {
                sb.append("\n\nÍndices:\n");
                sb.append(formatTable(List.of("nombre", "tipo", "origen"), indexRows));
            }
            return sb.toString();
        } catch (SQLException e) {
            throw new RuntimeException("Error describiendo tabla: " + e.getMessage());
        }
    }

    private String listDatabases(Map<String, Object> args) {
        String dir = args.containsKey("directory") ? (String) args.get("directory") : ".";
        java.io.File folder = new java.io.File(dir);
        if (!folder.exists() || !folder.isDirectory())
            throw new RuntimeException("Directorio no encontrado: " + dir);

        java.io.File[] files = folder.listFiles(f -> f.isFile() &&
            (f.getName().endsWith(".db") || f.getName().endsWith(".sqlite") || f.getName().endsWith(".sqlite3")));

        if (files == null || files.length == 0)
            return "No se encontraron ficheros .db en: " + folder.getAbsolutePath();

        List<String> headers = List.of("fichero", "tamaño", "ruta");
        List<List<String>> rows = new ArrayList<>();
        for (java.io.File f : files) {
            rows.add(List.of(f.getName(), humanSize(f.length()), f.getAbsolutePath()));
        }
        return formatTable(headers, rows);
    }

    // -------------------------------------------------------------------------
    // Helpers

    private Connection connect(String path) throws SQLException {
        return DriverManager.getConnection("jdbc:sqlite:" + path);
    }

    private String required(Map<String, Object> args, String key) {
        Object v = args.get(key);
        if (v == null) throw new IllegalArgumentException("Falta el parámetro '" + key + "'");
        return v.toString();
    }

    private String quoteName(String name) {
        return "\"" + name.replace("\"", "\"\"") + "\"";
    }

    private String humanSize(long bytes) {
        if (bytes < 1024)       return bytes + " B";
        if (bytes < 1024*1024)  return String.format("%.1f KB", bytes / 1024.0);
        return String.format("%.1f MB", bytes / (1024.0 * 1024));
    }

    /** Formatea una lista de filas como tabla de texto alineada. */
    private String formatTable(List<String> headers, List<List<String>> rows) {
        int cols = headers.size();
        int[] widths = new int[cols];
        for (int i = 0; i < cols; i++) widths[i] = headers.get(i).length();
        for (List<String> row : rows)
            for (int i = 0; i < cols && i < row.size(); i++)
                widths[i] = Math.max(widths[i], row.get(i).length());

        StringBuilder sb = new StringBuilder();
        // Cabecera
        for (int i = 0; i < cols; i++) sb.append(pad(headers.get(i), widths[i])).append(i < cols-1 ? "  " : "");
        sb.append("\n");
        for (int i = 0; i < cols; i++) sb.append("-".repeat(widths[i])).append(i < cols-1 ? "  " : "");
        sb.append("\n");
        // Filas
        for (List<String> row : rows) {
            for (int i = 0; i < cols; i++) {
                String cell = i < row.size() ? row.get(i) : "";
                sb.append(pad(cell, widths[i])).append(i < cols-1 ? "  " : "");
            }
            sb.append("\n");
        }
        return sb.toString().stripTrailing();
    }

    private String pad(String s, int width) {
        if (s.length() >= width) return s;
        return s + " ".repeat(width - s.length());
    }
}
