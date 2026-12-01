package com.example.mcp.tools;

import com.example.mcp.Tool;
import com.example.mcp.ToolArgs;

import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;

import java.io.*;
import java.nio.file.*;
import java.text.SimpleDateFormat;
import java.util.*;

/**
 * Herramienta MCP para leer y manipular ficheros Excel (.xlsx y .xls).
 *
 * <p>Dependencias Maven (repositorio empresarial):
 * <pre>{@code
 * <!-- Apache POI para .xlsx (OOXML) -->
 * <dependency>
 *   <groupId>org.apache.poi</groupId>
 *   <artifactId>poi-ooxml</artifactId>
 *   <version>5.3.0</version>
 * </dependency>
 * <!-- Apache POI base (incluye soporte .xls) -->
 * <dependency>
 *   <groupId>org.apache.poi</groupId>
 *   <artifactId>poi</artifactId>
 *   <version>5.3.0</version>
 * </dependency>
 * }</pre>
 *
 * <p>Operaciones disponibles (campo "action"):
 * <ul>
 *   <li>{@code list_sheets}   — lista las hojas del libro con índice y nombre</li>
 *   <li>{@code read_sheet}    — lee una hoja como tabla de texto alineado</li>
 *   <li>{@code read_range}    — lee un rango de celdas (ej. "A1:D10")</li>
 *   <li>{@code cell_info}     — información detallada de una celda (tipo, valor, fórmula…)</li>
 *   <li>{@code write_cell}    — escribe un valor en una celda y guarda el fichero</li>
 *   <li>{@code write_range}   — escribe una matriz de valores en un rango</li>
 *   <li>{@code create}        — crea un libro nuevo (.xlsx/.xls) con una hoja y datos opcionales</li>
 *   <li>{@code info}          — metadatos del libro (hojas, propiedades del documento)</li>
 *   <li>{@code find}          — busca texto en todas las hojas</li>
 * </ul>
 */
public class ExcelTool implements Tool {

    private static final int MAX_ROWS_DEFAULT = 200;
    private static final int MAX_COLS = 256;
    private static final int MAX_FIND_HITS = 100;

    @Override
    public String name() { return "excel"; }

    @Override
    public String description() {
        return "Lee y manipula ficheros Excel (.xlsx y .xls): lista hojas, lee celdas o " +
               "rangos, obtiene metadatos, busca texto, escribe valores en celdas y crea " +
               "libros nuevos. Parámetro 'action': list_sheets | read_sheet | read_range | " +
               "cell_info | write_cell | write_range | create | info | find. Para create: " +
               "'path' (.xlsx/.xls nuevo), opcionales 'sheet', 'values' (matriz), 'title' " +
               "y 'overwrite'.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("action", Map.of(
            "type", "string",
            "enum", List.of("list_sheets","read_sheet","read_range","cell_info",
                            "write_cell","write_range","create","info","find"),
            "description", "Operación a realizar"
        ));
        props.put("path", Map.of(
            "type", "string",
            "description", "Ruta al fichero Excel (requerido)"
        ));
        props.put("sheet", Map.of(
            "type", "string",
            "description", "Nombre o índice (0-based) de la hoja. Por defecto la primera hoja activa. " +
                           "(Para create: nombre de la hoja inicial, por defecto 'Hoja1')"
        ));
        props.put("range", Map.of(
            "type", "string",
            "description", "Rango en notación A1 (ej. 'A1:D10'). Para read_range, cell_info, write_cell, write_range."
        ));
        props.put("cell", Map.of(
            "type", "string",
            "description", "Referencia de celda en notación A1 (ej. 'B3'). Para cell_info y write_cell."
        ));
        props.put("value", Map.of(
            "type", "string",
            "description", "Valor a escribir (para write_cell). Números y booleanos se detectan automáticamente."
        ));
        props.put("values", Map.of(
            "type", "array",
            "items", Map.of("type", "array", "items", Map.of("type", "string")),
            "description", "Matriz fila×columna de valores a escribir desde A1 (para create y write_range)."
        ));
        props.put("title", Map.of(
            "type", "string",
            "description", "Título del libro (para create)"
        ));
        props.put("overwrite", Map.of(
            "type", "boolean",
            "description", "Permitir reemplazar si el fichero ya existe (para create, por defecto false)"
        ));
        props.put("max_rows", Map.of(
            "type", "integer",
            "description", "Máximo de filas a leer (por defecto " + MAX_ROWS_DEFAULT + ")"
        ));
        props.put("pattern", Map.of(
            "type", "string",
            "description", "Texto a buscar (para find, case-insensitive)"
        ));
        props.put("include_formulas", Map.of(
            "type", "boolean",
            "description", "Mostrar las fórmulas en lugar de los valores calculados (por defecto false)"
        ));

        return Map.of(
            "type", "object",
            "properties", props,
            "required", List.of("action", "path")
        );
    }

    @Override
    public String execute(Map<String, Object> args) {
        String action = ToolArgs.requiredParam(args, "action");
        String path   = ToolArgs.requiredParam(args, "path");

        File file = new File(path);
        String name = file.getName().toLowerCase();

        // Crear libro nuevo: el fichero no debe existir (salvo overwrite)
        if (action.equals("create")) {
            if (!name.endsWith(".xlsx") && !name.endsWith(".xls"))
                throw new IllegalArgumentException(
                    "La creación de libros solo soporta .xlsx o .xls: " + file.getName());
            if (file.exists() && !bool(args, "overwrite", false))
                throw new RuntimeException("El fichero ya existe: " + file.getAbsolutePath() +
                                          ". Usa 'overwrite': true para reemplazarlo.");
            return createWorkbook(file, args);
        }

        if (!file.exists())  throw new RuntimeException("No existe el fichero: " + path);
        if (!file.isFile())  throw new RuntimeException("No es un fichero: " + path);

        return switch (action) {
            case "list_sheets"  -> listSheets(file);
            case "read_sheet"   -> readSheet(file, args);
            case "read_range"   -> readRange(file, args);
            case "cell_info"    -> cellInfo(file, args);
            case "write_cell"   -> writeCell(file, args);
            case "write_range"  -> writeRange(file, args);
            case "info"         -> info(file);
            case "find"         -> find(file, args);
            default -> throw new IllegalArgumentException("Acción desconocida: " + action);
        };
    }

    // -------------------------------------------------------------------------
    // list_sheets
    // -------------------------------------------------------------------------

    private String listSheets(File file) {
        try (Workbook wb = openWorkbook(file)) {
            int n = wb.getNumberOfSheets();
            StringBuilder sb = new StringBuilder();
            sb.append(file.getName()).append("  —  ").append(n).append(" hoja(s)\n\n");
            for (int i = 0; i < n; i++) {
                Sheet s = wb.getSheetAt(i);
                sb.append(String.format("[%d]  %s", i, s.getSheetName()));
                if (i == wb.getActiveSheetIndex()) sb.append("  ← activa");
                int rowCount = s.getLastRowNum() - s.getFirstRowNum() + 1;
                sb.append("  (").append(rowCount).append(" filas aprox.)");
                sb.append("\n");
            }
            return sb.toString().stripTrailing();
        } catch (IOException e) {
            throw new RuntimeException("Error leyendo Excel: " + e.getMessage());
        }
    }

    // -------------------------------------------------------------------------
    // read_sheet
    // -------------------------------------------------------------------------

    private String readSheet(File file, Map<String, Object> args) {
        int maxRows       = num(args, "max_rows", MAX_ROWS_DEFAULT);
        boolean showFormulas = bool(args, "include_formulas", false);

        try (Workbook wb = openWorkbook(file)) {
            Sheet sheet = resolveSheet(wb, args);
            FormulaEvaluator evaluator = showFormulas ? null : wb.getCreationHelper().createFormulaEvaluator();

            int firstRow = sheet.getFirstRowNum();
            int lastRow  = Math.min(sheet.getLastRowNum(), firstRow + maxRows - 1);

            List<List<String>> rows = extractRows(sheet, firstRow, lastRow, 0, MAX_COLS - 1,
                                                   evaluator, showFormulas);
            if (rows.isEmpty()) return "La hoja '" + sheet.getSheetName() + "' está vacía.";

            StringBuilder sb = new StringBuilder();
            sb.append("Hoja: ").append(sheet.getSheetName())
              .append("  |  Filas ").append(firstRow + 1).append("–").append(lastRow + 1);
            if (sheet.getLastRowNum() > firstRow + maxRows - 1)
                sb.append("  (truncado a ").append(maxRows).append(" filas)");
            sb.append("\n").append("─".repeat(60)).append("\n");
            sb.append(formatTable(rows));
            return sb.toString();

        } catch (IOException e) {
            throw new RuntimeException("Error leyendo Excel: " + e.getMessage());
        }
    }

    // -------------------------------------------------------------------------
    // read_range
    // -------------------------------------------------------------------------

    private String readRange(File file, Map<String, Object> args) {
        String rangeStr = ToolArgs.requiredParam(args, "range");
        boolean showFormulas = bool(args, "include_formulas", false);

        try (Workbook wb = openWorkbook(file)) {
            Sheet sheet = resolveSheet(wb, args);
            FormulaEvaluator evaluator = showFormulas ? null : wb.getCreationHelper().createFormulaEvaluator();

            int[] bounds = parseRange(rangeStr);
            List<List<String>> rows = extractRows(sheet, bounds[0], bounds[2], bounds[1], bounds[3],
                                                   evaluator, showFormulas);

            StringBuilder sb = new StringBuilder();
            sb.append("Hoja: ").append(sheet.getSheetName())
              .append("  |  Rango: ").append(rangeStr.toUpperCase()).append("\n");
            sb.append("─".repeat(60)).append("\n");
            if (rows.isEmpty()) {
                sb.append("(sin datos en este rango)");
            } else {
                sb.append(formatTable(rows));
            }
            return sb.toString();

        } catch (IOException e) {
            throw new RuntimeException("Error leyendo Excel: " + e.getMessage());
        }
    }

    // -------------------------------------------------------------------------
    // cell_info
    // -------------------------------------------------------------------------

    private String cellInfo(File file, Map<String, Object> args) {
        String cellRef = ToolArgs.requiredParam(args, "cell");

        try (Workbook wb = openWorkbook(file)) {
            Sheet sheet = resolveSheet(wb, args);
            int[] rc = parseCellRef(cellRef);
            Row row = sheet.getRow(rc[0]);
            Cell cell = (row == null) ? null : row.getCell(rc[1]);

            StringBuilder sb = new StringBuilder();
            sb.append("Celda: ").append(cellRef.toUpperCase())
              .append("  (fila ").append(rc[0] + 1).append(", columna ").append(rc[1] + 1).append(")")
              .append("  —  Hoja: ").append(sheet.getSheetName()).append("\n");
            sb.append("─".repeat(60)).append("\n");

            if (cell == null) {
                sb.append("Tipo:   vacía / no existe\nValor:  (vacío)");
                return sb.toString();
            }

            CellType ct = cell.getCellType();
            sb.append("Tipo:   ").append(cellTypeName(ct)).append("\n");

            if (ct == CellType.FORMULA) {
                sb.append("Fórmula: =").append(cell.getCellFormula()).append("\n");
                try {
                    FormulaEvaluator ev = wb.getCreationHelper().createFormulaEvaluator();
                    CellValue cv = ev.evaluate(cell);
                    sb.append("Resultado calculado: ").append(formatCellValue(cv)).append("\n");
                } catch (Exception e) {
                    sb.append("Resultado calculado: (error al evaluar: ").append(e.getMessage()).append(")\n");
                }
            } else {
                sb.append("Valor:  ").append(getCellString(cell, null, false)).append("\n");
            }

            // Estilo / formato
            CellStyle style = cell.getCellStyle();
            if (style != null) {
                DataFormat df = wb.createDataFormat();
                String fmt = style.getDataFormatString();
                if (fmt != null && !fmt.isBlank() && !fmt.equals("General"))
                    sb.append("Formato número: ").append(fmt).append("\n");
                sb.append("Alineación H: ").append(style.getAlignment()).append("\n");
                Font f = wb.getFontAt(style.getFontIndex());
                sb.append("¿En negrita?: ").append(f != null && f.getBold()).append("\n");
            }

            // Comentario
            Comment comment = cell.getCellComment();
            if (comment != null && comment.getString() != null)
                sb.append("Comentario: ").append(comment.getString().getString()).append("\n");

            return sb.toString().stripTrailing();

        } catch (IOException e) {
            throw new RuntimeException("Error leyendo Excel: " + e.getMessage());
        }
    }

    // -------------------------------------------------------------------------
    // write_cell
    // -------------------------------------------------------------------------

    private String writeCell(File file, Map<String, Object> args) {
        String cellRef = ToolArgs.requiredParam(args, "cell");
        String value   = ToolArgs.requiredParam(args, "value");

        try (Workbook wb = openWorkbook(file)) {
            Sheet sheet = resolveSheet(wb, args);
            int[] rc = parseCellRef(cellRef);

            Row row = sheet.getRow(rc[0]);
            if (row == null) row = sheet.createRow(rc[0]);
            Cell cell = row.getCell(rc[1]);
            if (cell == null) cell = row.createCell(rc[1]);

            setCellValue(cell, value);

            saveWorkbook(wb, file);
            return "Escrito '" + value + "' en " + cellRef.toUpperCase() +
                   " (hoja: " + sheet.getSheetName() + ")  →  " + file.getAbsolutePath();

        } catch (IOException e) {
            throw new RuntimeException("Error manipulando Excel: " + e.getMessage());
        }
    }

    // -------------------------------------------------------------------------
    // write_range
    // -------------------------------------------------------------------------

    @SuppressWarnings("unchecked")
    private String writeRange(File file, Map<String, Object> args) {
        String rangeStr = ToolArgs.requiredParam(args, "range");
        Object rawValues = args.get("values");
        if (rawValues == null)
            throw new IllegalArgumentException("Falta el parámetro 'values' (matriz fila×columna)");

        List<List<Object>> matrix = (List<List<Object>>) rawValues;

        try (Workbook wb = openWorkbook(file)) {
            Sheet sheet = resolveSheet(wb, args);
            int[] bounds = parseRange(rangeStr);
            int startRow = bounds[0], startCol = bounds[1];

            int written = 0;
            for (int r = 0; r < matrix.size(); r++) {
                List<Object> rowData = matrix.get(r);
                Row row = sheet.getRow(startRow + r);
                if (row == null) row = sheet.createRow(startRow + r);
                for (int c = 0; c < rowData.size(); c++) {
                    Cell cell = row.getCell(startCol + c);
                    if (cell == null) cell = row.createCell(startCol + c);
                    setCellValue(cell, rowData.get(c) == null ? "" : rowData.get(c).toString());
                    written++;
                }
            }

            saveWorkbook(wb, file);
            return "Escritas " + written + " celdas en " + rangeStr.toUpperCase() +
                   " (hoja: " + sheet.getSheetName() + ")  →  " + file.getAbsolutePath();

        } catch (IOException e) {
            throw new RuntimeException("Error manipulando Excel: " + e.getMessage());
        }
    }

    // -------------------------------------------------------------------------
    // create
    // -------------------------------------------------------------------------

    @SuppressWarnings("unchecked")
    private String createWorkbook(File file, Map<String, Object> args) {
        Object sheetArg = args.get("sheet");
        String sheetName = sheetArg == null ? "Hoja1" : sheetArg.toString().strip();
        if (sheetName.isBlank()) sheetName = "Hoja1";

        Object rawValues = args.get("values");
        List<List<Object>> matrix =
            (rawValues instanceof List<?> l) ? (List<List<Object>>) l : null;

        String title = (String) args.get("title");

        Workbook wb = file.getName().toLowerCase().endsWith(".xls")
            ? new HSSFWorkbook() : new XSSFWorkbook();
        try (wb) {
            Sheet sheet = wb.createSheet(sheetName);

            int written = 0;
            if (matrix != null) {
                for (int r = 0; r < matrix.size(); r++) {
                    List<Object> rowData = matrix.get(r);
                    if (rowData == null || rowData.isEmpty()) continue;
                    Row row = sheet.createRow(r);
                    for (int c = 0; c < rowData.size(); c++) {
                        Cell cell = row.createCell(c);
                        setCellValue(cell, rowData.get(c) == null ? "" : rowData.get(c).toString());
                        written++;
                    }
                }
            }

            boolean titleSet = false;
            if (title != null && !title.isBlank()) {
                if (wb instanceof XSSFWorkbook xwb && xwb.getProperties() != null) {
                    xwb.getProperties().getCoreProperties().setTitle(title.strip());
                    titleSet = true;
                }
            }

            saveWorkbook(wb, file);
            return "Creado " + file.getAbsolutePath()
                 + "  |  hoja: " + sheetName
                 + "  |  " + written + " celdas escritas"
                 + (title != null && !titleSet ? "  |  [aviso: título no aplicado en .xls]" : "");

        } catch (IOException e) {
            throw new RuntimeException("Error creando libro Excel: " + e.getMessage());
        }
    }

    // -------------------------------------------------------------------------
    // info
    // -------------------------------------------------------------------------

    private String info(File file) {
        try (Workbook wb = openWorkbook(file)) {
            StringBuilder sb = new StringBuilder();
            sb.append("Fichero:   ").append(file.getAbsolutePath()).append("\n");
            sb.append("Tamaño:    ").append(humanSize(file.length())).append("\n");
            sb.append("Formato:   ").append(wb instanceof XSSFWorkbook ? ".xlsx (OOXML)" : ".xls (BIFF8)").append("\n");
            sb.append("Hojas:     ").append(wb.getNumberOfSheets()).append("\n");
            sb.append("Hoja activa: ").append(wb.getSheetAt(wb.getActiveSheetIndex()).getSheetName()).append("\n");

            if (wb instanceof XSSFWorkbook xwb) {
                var props = xwb.getProperties();
                var core  = props.getCoreProperties();
                sb.append("\n");
                if (core.getTitle() != null)   sb.append("Título:    ").append(core.getTitle()).append("\n");
                if (core.getCreator() != null) sb.append("Autor:     ").append(core.getCreator()).append("\n");
                if (core.getSubject() != null) sb.append("Asunto:    ").append(core.getSubject()).append("\n");
                if (core.getCreated() != null)
                    sb.append("Creado:    ").append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss")
                        .format(core.getCreated())).append("\n");
                if (core.getModified() != null)
                    sb.append("Modificado:").append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss")
                        .format(core.getModified())).append("\n");
            }

            sb.append("\nHojas:\n");
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                Sheet s = wb.getSheetAt(i);
                sb.append(String.format("  [%d] %-30s  filas: %d–%d%n",
                    i, s.getSheetName(),
                    s.getFirstRowNum() + 1, s.getLastRowNum() + 1));
            }

            return sb.toString().stripTrailing();

        } catch (IOException e) {
            throw new RuntimeException("Error leyendo Excel: " + e.getMessage());
        }
    }

    // -------------------------------------------------------------------------
    // find
    // -------------------------------------------------------------------------

    private String find(File file, Map<String, Object> args) {
        String pattern = ToolArgs.requiredParam(args, "pattern").toLowerCase();

        try (Workbook wb = openWorkbook(file)) {
            List<String> hits = new ArrayList<>();

            outer:
            for (int si = 0; si < wb.getNumberOfSheets(); si++) {
                Sheet sheet = wb.getSheetAt(si);
                for (Row row : sheet) {
                    if (row == null) continue;
                    for (Cell cell : row) {
                        if (cell == null) continue;
                        String val = getCellString(cell, null, false);
                        if (val.toLowerCase().contains(pattern)) {
                            String ref = columnName(cell.getColumnIndex()) + (cell.getRowIndex() + 1);
                            hits.add(String.format("%-20s  %-6s  %s",
                                sheet.getSheetName(), ref, val));
                            if (hits.size() >= MAX_FIND_HITS) break outer;
                        }
                    }
                }
            }

            if (hits.isEmpty())
                return "Sin coincidencias para «" + pattern + "» en " + file.getName();

            StringBuilder sb = new StringBuilder();
            sb.append(hits.size()).append(" coincidencia(s)");
            if (hits.size() >= MAX_FIND_HITS)
                sb.append(" (límite de ").append(MAX_FIND_HITS).append(" alcanzado)");
            sb.append("  —  ").append(file.getName()).append("\n");
            sb.append(String.format("%-20s  %-6s  %s%n", "HOJA", "CELDA", "VALOR"));
            sb.append("─".repeat(60)).append("\n");
            for (String h : hits) sb.append(h).append("\n");
            return sb.toString().stripTrailing();

        } catch (IOException e) {
            throw new RuntimeException("Error leyendo Excel: " + e.getMessage());
        }
    }

    // =========================================================================
    // Helpers internos
    // =========================================================================

    private Workbook openWorkbook(File file) throws IOException {
        String name = file.getName().toLowerCase();
        try (InputStream is = new FileInputStream(file)) {
            if (name.endsWith(".xlsx") || name.endsWith(".xlsm")) {
                return new XSSFWorkbook(is);
            } else if (name.endsWith(".xls")) {
                return new HSSFWorkbook(is);
            } else {
                // Intentar detectar por contenido
                try { return new XSSFWorkbook(is); }
                catch (Exception e2) {
                    throw new IllegalArgumentException(
                        "Formato no reconocido. Se esperaba .xlsx o .xls: " + file.getName());
                }
            }
        }
    }

    private void saveWorkbook(Workbook wb, File file) throws IOException {
        // Escribir a un fichero temporal primero, luego reemplazar
        File parent = file.getAbsoluteFile().getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs())
            throw new IOException("No se pudo crear el directorio: " + parent);
        File tmp = new File(parent, file.getName() + ".mcp_tmp");
        // D1 (fix-excel-word-tmp-cleanup): si la escritura del temporal o el
        // reemplazo fallan, se elimina el temporal y el error se propaga
        // (el adaptador lo convierte en isError).
        try {
            try (OutputStream os = new FileOutputStream(tmp)) {
                wb.write(os);
            }
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            Files.deleteIfExists(tmp.toPath());
            throw e;
        }
    }

    private Sheet resolveSheet(Workbook wb, Map<String, Object> args) {
        Object sheetArg = args.get("sheet");
        if (sheetArg == null) return wb.getSheetAt(wb.getActiveSheetIndex());
        String s = sheetArg.toString().trim();
        // Intentar como índice
        try {
            int idx = Integer.parseInt(s);
            if (idx < 0 || idx >= wb.getNumberOfSheets())
                throw new IllegalArgumentException("Índice de hoja fuera de rango: " + idx);
            return wb.getSheetAt(idx);
        } catch (NumberFormatException ignored) {}
        // Por nombre
        Sheet sheet = wb.getSheet(s);
        if (sheet == null) throw new IllegalArgumentException("Hoja no encontrada: " + s);
        return sheet;
    }

    /** Extrae filas entre [startRow..endRow] y [startCol..endCol]. */
    private List<List<String>> extractRows(Sheet sheet, int startRow, int endRow,
                                           int startCol, int endCol,
                                           FormulaEvaluator evaluator, boolean showFormulas) {
        List<List<String>> result = new ArrayList<>();
        // Determinar el rango real de columnas
        int actualEndCol = endCol;
        if (actualEndCol == MAX_COLS - 1) {
            // Auto-detectar última columna usada
            actualEndCol = 0;
            for (int r = startRow; r <= endRow; r++) {
                Row row = sheet.getRow(r);
                if (row != null && row.getLastCellNum() - 1 > actualEndCol)
                    actualEndCol = row.getLastCellNum() - 1;
            }
        }
        for (int r = startRow; r <= endRow; r++) {
            Row row = sheet.getRow(r);
            List<String> cells = new ArrayList<>();
            boolean hasData = false;
            for (int c = startCol; c <= actualEndCol; c++) {
                String val = "";
                if (row != null) {
                    Cell cell = row.getCell(c);
                    if (cell != null) {
                        val = getCellString(cell, evaluator, showFormulas);
                        if (!val.isEmpty()) hasData = true;
                    }
                }
                cells.add(val);
            }
            if (hasData || !result.isEmpty()) result.add(cells); // skip leading empty rows
        }
        return result;
    }

    private String getCellString(Cell cell, FormulaEvaluator evaluator, boolean showFormulas) {
        if (cell == null) return "";
        CellType ct = cell.getCellType();

        if (ct == CellType.FORMULA) {
            if (showFormulas) return "=" + cell.getCellFormula();
            if (evaluator != null) {
                try {
                    CellValue cv = evaluator.evaluate(cell);
                    return formatCellValue(cv);
                } catch (Exception ignored) {}
            }
            // Fallback: leer valor en caché
            ct = cell.getCachedFormulaResultType();
        }

        return switch (ct) {
            case NUMERIC -> {
                if (DateUtil.isCellDateFormatted(cell)) {
                    yield new SimpleDateFormat("yyyy-MM-dd HH:mm:ss")
                            .format(cell.getDateCellValue());
                }
                double d = cell.getNumericCellValue();
                yield (d == Math.floor(d) && !Double.isInfinite(d))
                    ? String.valueOf((long) d)
                    : String.valueOf(d);
            }
            case STRING  -> cell.getStringCellValue();
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
            case ERROR   -> "#ERR(" + cell.getErrorCellValue() + ")";
            case BLANK, _NONE -> "";
            default -> "";
        };
    }

    private String formatCellValue(CellValue cv) {
        if (cv == null) return "";
        return switch (cv.getCellType()) {
            case NUMERIC -> {
                double d = cv.getNumberValue();
                yield (d == Math.floor(d) && !Double.isInfinite(d))
                    ? String.valueOf((long) d) : String.valueOf(d);
            }
            case STRING  -> cv.getStringValue();
            case BOOLEAN -> String.valueOf(cv.getBooleanValue());
            case ERROR   -> "#ERR";
            default      -> "";
        };
    }

    private void setCellValue(Cell cell, String value) {
        if (value == null || value.isEmpty()) {
            cell.setBlank();
            return;
        }
        // Fórmula
        if (value.startsWith("=")) {
            cell.setCellFormula(value.substring(1));
            return;
        }
        // Booleano
        if (value.equalsIgnoreCase("true"))  { cell.setCellValue(true);  return; }
        if (value.equalsIgnoreCase("false")) { cell.setCellValue(false); return; }
        // Número
        try {
            cell.setCellValue(Double.parseDouble(value));
            return;
        } catch (NumberFormatException ignored) {}
        // Texto
        cell.setCellValue(value);
    }

    /** Formatea una lista de filas como tabla de texto alineado. */
    private String formatTable(List<List<String>> rows) {
        if (rows.isEmpty()) return "(sin datos)";
        int cols = rows.stream().mapToInt(List::size).max().orElse(0);
        int[] widths = new int[cols];
        for (List<String> row : rows)
            for (int c = 0; c < row.size(); c++)
                widths[c] = Math.max(widths[c], Math.min(row.get(c).length(), 40));

        StringBuilder sb = new StringBuilder();
        for (List<String> row : rows) {
            for (int c = 0; c < cols; c++) {
                String val = c < row.size() ? row.get(c) : "";
                if (val.length() > 40) val = val.substring(0, 37) + "...";
                // Ancho mínimo 1: una columna completamente vacía (ancho 0)
                // generaría la spec Java inválida "%-0s" (MissingFormatWidthException).
                int w = Math.max(1, widths[c]);
                sb.append(String.format("%-" + w + "s", val));
                if (c < cols - 1) sb.append("  ");
            }
            sb.append("\n");
        }
        return sb.toString();
    }

    /**
     * Parsea un rango en notación A1:D10.
     * Devuelve [startRow, startCol, endRow, endCol] (0-based).
     */
    private int[] parseRange(String range) {
        range = range.trim().toUpperCase();
        String[] parts = range.split(":");
        if (parts.length != 2) throw new IllegalArgumentException("Rango inválido: " + range);
        int[] start = parseCellRef(parts[0]);
        int[] end   = parseCellRef(parts[1]);
        return new int[]{ start[0], start[1], end[0], end[1] };
    }

    /** Parsea una referencia de celda en notación A1 (0-based). */
    private int[] parseCellRef(String ref) {
        ref = ref.trim().toUpperCase();
        int i = 0;
        while (i < ref.length() && Character.isLetter(ref.charAt(i))) i++;
        String colStr = ref.substring(0, i);
        String rowStr = ref.substring(i);
        int col = 0;
        for (char ch : colStr.toCharArray()) col = col * 26 + (ch - 'A' + 1);
        col--; // 0-based
        int row = Integer.parseInt(rowStr) - 1; // 0-based
        return new int[]{ row, col };
    }

    /** Convierte índice de columna 0-based a nombre (A, B, … Z, AA …). */
    private String columnName(int col) {
        StringBuilder sb = new StringBuilder();
        col++;
        while (col > 0) {
            col--;
            sb.insert(0, (char)('A' + col % 26));
            col /= 26;
        }
        return sb.toString();
    }

    private String cellTypeName(CellType ct) {
        return switch (ct) {
            case NUMERIC -> "numérico";
            case STRING  -> "texto";
            case BOOLEAN -> "booleano";
            case FORMULA -> "fórmula";
            case ERROR   -> "error";
            case BLANK, _NONE -> "vacía";
            default -> ct.name();
        };
    }

    private String humanSize(long bytes) {
        if (bytes < 1024)         return bytes + " B";
        if (bytes < 1024L * 1024) return String.format("%.1f KB", bytes / 1024.0);
        return String.format("%.1f MB", bytes / (1024.0 * 1024));
    }

    // -------------------------------------------------------------------------
    // Helpers de parámetros
    // -------------------------------------------------------------------------

    private int num(Map<String, Object> args, String key, int def) {
        Object v = args.get(key);
        if (v == null) return def;
        return ((Number) v).intValue();
    }

    private boolean bool(Map<String, Object> args, String key, boolean def) {
        Object v = args.get(key);
        if (v == null) return def;
        if (v instanceof Boolean b) return b;
        return Boolean.parseBoolean(v.toString());
    }
}
