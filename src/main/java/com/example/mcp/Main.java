package com.example.mcp;

import com.example.mcp.tools.*;

import java.util.List;

/**
 * Punto de entrada del servidor MCP (change migrate-to-official-mcp-sdk).
 *
 * El protocolo lo gestiona el SDK oficial (mcp-core 2.1.0) montado sobre el
 * {@link StdioProtocolGuard}, que conserva las semánticas de línea base ante
 * líneas que el transporte del SDK rechazaria.
 *
 * Para añadir una nueva herramienta:
 *   1. Crea una clase en com.example.mcp.tools que implemente Tool
 *   2. Regístrala aquí en la lista {@link #tools()}
 */
public class Main {

    public static void main(String[] args) throws InterruptedException {
        // Los logs van SIEMPRE a stderr; stdout es exclusivo del protocolo MCP.
        // No se redirige System.out a mano (design D6): el transporte escribe
        // UTF-8 explícito y el bridge SLF4J→log4j2 manda las logs a stderr.
        System.err.println("[MCP] Servidor iniciando...");

        // El SDK lee stdin en un hilo no-daemon propio (mantiene el JVM vivo).
        // El latch se libera cuando el guard entrega el EOF al SDK, ya con todas
        // las respuestas de las peticiones escritas (hold de EOF, design D4).
        // closeGracefully() es un cierre ACTIVO, no una espera: solo se llama
        // tras ese punto, para limpiar los schedulers y salir del JVM (R2).
        var drained = new java.util.concurrent.CountDownLatch(1);
        var browserTool = new BrowserTool();
        var bundle = McpServerFactory.create(System.in, System.out, tools(browserTool),
            drained::countDown);
        try {
            drained.await();
            bundle.transport().closeGracefully().block();
        } finally {
            browserTool.shutdown(); // cierra sesiones y drivers del navegador (design D5)
            bundle.server().close();
        }
        System.err.println("[MCP] Servidor finalizado.");
    }

    /** Herramientas registradas en producción (la reutilizan los tests de protocolo). */
    public static List<Tool> tools() {
        return tools(new BrowserTool());
    }

    /** Lista de herramientas con la instancia de {@link BrowserTool} dada
     *  (permite a {@code main} cerrarla en el {@code finally}). */
    static List<Tool> tools(BrowserTool browser) {
        return List.of(
            // Herramientas de utilidad (sin dependencias)
            new EchoTool(),
            new SystemInfoTool(),
            new DateTimeTool(),  // now, convert, format, diff
            new EncodingTool(),  // base64, url, hex, charset
            new HashTool(),      // hash (MD5/SHA-1/SHA-256), hmac
            new CsvTool(),       // read, filter, write
            new JsonTool(),      // parse, format, jsonpath, validate
            new XmlTool(),       // parse, format, xpath, validate (XSD)
            new YamlTool(),      // parse, format, query, validate (snakeyaml 2.3)
            new PropertiesTool(), // .properties, .ini, .env: read, set, delete
            new DiffTool(),       // compare, patch, apply (LCS, exacto)
            new TemplateTool(),   // Mustache (subconjunto): render
            new ZipTool(),        // create, list, extract (zip-slip safe)
            new GitTool(),        // log, blame, diff, status, branch, stash
            new MavenTool(),      // run, pom, deps (repo local)
            new ClipboardTool(),  // get, set (PowerShell)
            new ProcessTool(),    // list, kill, ports (tasklist/taskkill/netstat)
            new RegistryTool(),   // list, get (solo lectura, reg query)
            new ServiceTool(),    // list, start, stop (CIM/Start-Service)

            // Herramientas de desarrollo
            new FileTool(),       // read, write, append, delete, move, copy,
                                  // list_dir, tree, file_info, create_dir,
                                  // search_content, find_files, replace_in_file
            new ShellTool(),      // cmd, powershell, run  (con timeout y captura stderr)
            browser,              // chrome/edge/firefox vía WebDriver W3C: start/close/status,
                                  // open, back, forward, refresh, url, title, source,
                                  // find, click, fill, text, attribute, screenshot, script
            new HttpTool(),       // request, download (HTTP no interactivo; JDK java.net.http)
            new MarkdownTool(),   // to_html, to_text, extract_toc, extract_links, summary
            new SqliteTool(),     // query, execute, list_tables, describe_table, list_databases

            // Herramientas de documentos (requieren Apache POI / PDFBox en pom.xml)
            new PdfTool(),        // extract_text, extract_page, info, list_pages, search
            new ExcelTool(),      // list_sheets, read_sheet, read_range, cell_info,
                                  // write_cell, write_range, create, info, find
            new WordTool(),       // extract_text, info, list_sections, read_tables,
                                  // search, replace_text, append_text, create
            new OcrTool(),        // image, pdf, available (Tika Parser OCR 3.3.0 delega en Tesseract; solo lectura)

            // Análisis de .COM de DOS (8088/8086/80186/NEC V20)
            new ComDisasmTool(), // disasm_com: listado lineal/recursivo
            new ComCfgTool(),    // cfg_com: bloques básicos y grafo de control
            new ComAnnotateTool(), // annotate_dos_calls: anotación INT DOS/BIOS
            new ComStringTool()   // string_scan: cadenas $ / ASCII y referencias

            // Añade tus herramientas aquí
        );
    }
}
