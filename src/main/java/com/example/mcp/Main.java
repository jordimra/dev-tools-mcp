package com.example.mcp;

import com.example.mcp.tools.*;

/**
 * Punto de entrada del servidor MCP.
 *
 * Para añadir una nueva herramienta:
 *   1. Crea una clase en com.example.mcp.tools que implemente Tool
 *   2. Regístrala aquí con server.addTool(new TuHerramienta())
 */
public class Main {

    public static void main(String[] args) throws Exception {
        // Forzar UTF-8 en stdout y stderr (importante para acentos y ñ en Windows)
        var utf8Out = new java.io.PrintStream(System.out, true, "UTF-8");
        var utf8Err = new java.io.PrintStream(System.err, true, "UTF-8");
        System.setOut(utf8Out);
        System.setErr(utf8Err);

        // Los logs van SIEMPRE a stderr; stdout es exclusivo del protocolo MCP
        System.err.println("[MCP] Servidor iniciando...");

        new McpServer("dev-tools-mcp", "1.0.0")
            // Herramientas de utilidad (sin dependencias)
            .addTool(new EchoTool())
            .addTool(new SystemInfoTool())
            .addTool(new DateTimeTool())  // now, convert, format, diff
            .addTool(new EncodingTool())  // base64, url, hex, charset
            .addTool(new HashTool())      // hash (MD5/SHA-1/SHA-256), hmac
            .addTool(new CsvTool())       // read, filter, write
            .addTool(new JsonTool())      // parse, format, jsonpath, validate
            .addTool(new XmlTool())       // parse, format, xpath, validate (XSD)
            .addTool(new PropertiesTool()) // .properties, .ini, .env: read, set, delete
            .addTool(new DiffTool())       // compare, patch, apply (LCS, exacto)
            .addTool(new TemplateTool())   // Mustache (subconjunto): render
            .addTool(new ZipTool())        // create, list, extract (zip-slip safe)
            .addTool(new GitTool())        // log, blame, diff, status, branch, stash
            .addTool(new MavenTool())      // run, pom, deps (repo local)
            .addTool(new ClipboardTool())  // get, set (PowerShell)
            .addTool(new ProcessTool())    // list, kill, ports (tasklist/taskkill/netstat)
            .addTool(new RegistryTool())   // list, get (solo lectura, reg query)
            .addTool(new ServiceTool())    // list, start, stop (CIM/Start-Service)

            // Herramientas de desarrollo
            .addTool(new FileTool())       // read, write, append, delete, move, copy,
                                           // list_dir, tree, file_info, create_dir,
                                           // search_content, find_files, replace_in_file
            .addTool(new ShellTool())      // cmd, powershell, run  (con timeout y captura stderr)
            .addTool(new MarkdownTool())   // to_html, to_text, extract_toc, extract_links, summary
            .addTool(new SqliteTool())     // query, execute, list_tables, describe_table, list_databases

            // Herramientas de documentos (requieren Apache POI / PDFBox en pom.xml)
            .addTool(new PdfTool())        // extract_text, extract_page, info, list_pages, search
            .addTool(new ExcelTool())      // list_sheets, read_sheet, read_range, cell_info,
                                           // write_cell, write_range, create, info, find
            .addTool(new WordTool())       // extract_text, info, list_sections, read_tables,
                                           // search, replace_text, append_text, create
            .addTool(new OcrTool())        // image, pdf, available (FastOCR, Windows-only)

            // Análisis de .COM de DOS (8088/8086/80186/NEC V20)
            .addTool(new ComDisasmTool()) // disasm_com: listado lineal/recursivo
            .addTool(new ComCfgTool())    // cfg_com: bloques básicos y grafo de control
            .addTool(new ComAnnotateTool()) // annotate_dos_calls: anotación INT DOS/BIOS
            .addTool(new ComStringTool())   // string_scan: cadenas $ / ASCII y referencias

            //
            // Añade tus herramientas aquí:
            // .addTool(new MiHerramienta())
            .run();

        System.err.println("[MCP] Servidor finalizado.");
    }
}
