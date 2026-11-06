package com.example.mcp.tools;

import com.example.mcp.Tool;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.DateTimeException;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Herramienta de fechas y horas (spec datetime):
 *   now     — fecha y hora actuales en la zona indicada (o del sistema)
 *   convert — conversión de un instante entre zonas horarias
 *   format  — aplicar un pattern (java.time) a una fecha y hora
 *   diff    — diferencia entre dos fechas y horas (desglose o unidad)
 *
 * Formatos de entrada aceptados: ISO-8601 (con o sin offset),
 * yyyy-MM-dd, yyyy-MM-dd HH:mm, yyyy-MM-dd HH:mm:ss.
 */
public class DateTimeTool implements Tool {

    private static final DateTimeFormatter F_ISO_OFFSET = DateTimeFormatter.ISO_OFFSET_DATE_TIME;
    private static final DateTimeFormatter F_ISO_LOCAL  = DateTimeFormatter.ISO_LOCAL_DATE_TIME;
    private static final DateTimeFormatter F_DATE       = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter F_DATETIME   = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final DateTimeFormatter F_DATETIME_S = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Override
    public String name() { return "datetime"; }

    @Override
    public String description() {
        return "Fechas y horas: fecha actual (now), conversión entre zonas horarias (convert), " +
               "formateo con pattern java.time (format) y diferencia entre dos fechas (diff). " +
               "Parámetro 'action' requerido.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Map.of(
            "type", "object",
            "properties", new LinkedHashMap<>(Map.of(
                "action",    Map.of("type", "string", "enum", List.of("now", "convert", "format", "diff"),
                                    "description", "Operación a realizar"),
                "zone",      Map.of("type", "string", "description", "Zona horaria IANA, p. ej. Europe/Madrid (now, format, diff; por defecto la del sistema)"),
                "pattern",   Map.of("type", "string", "description", "Patrón de formato java.time (now, format)"),
                "input",     Map.of("type", "string", "description", "Fecha a convertir (convert)"),
                "from_zone", Map.of("type", "string", "description", "Zona origen (convert)"),
                "to_zone",   Map.of("type", "string", "description", "Zona destino (convert)"),
                "datetime",  Map.of("type", "string", "description", "Fecha a formatear (format)"),
                "from",      Map.of("type", "string", "description", "Fecha inicial (diff)"),
                "to",        Map.of("type", "string", "description", "Fecha final (diff)"),
                "unit",      Map.of("type", "string", "enum", List.of("DAYS", "HOURS", "MINUTES", "SECONDS"),
                                    "description", "Unidad de la diferencia (diff; por defecto desglose humano)")
            )),
            "required", List.of("action")
        );
    }

    @Override
    public String execute(Map<String, Object> args) {
        String action = req(args, "action");
        return switch (action) {
            case "now"     -> now(args);
            case "convert" -> convert(args);
            case "format"  -> format(args);
            case "diff"    -> diff(args);
            default -> throw new IllegalArgumentException("Acción desconocida: " + action);
        };
    }

    // -------------------------------------------------------------------------
    // Acciones
    // -------------------------------------------------------------------------

    private String now(Map<String, Object> args) {
        ZoneId zone = zoneOf(opt(args, "zone"));
        ZonedDateTime now = ZonedDateTime.now(zone);
        String pattern = opt(args, "pattern");
        return pattern != null
            ? now.format(DateTimeFormatter.ofPattern(pattern))
            : now.format(F_ISO_OFFSET);
    }

    private String convert(Map<String, Object> args) {
        String input = req(args, "input");
        ZoneId from  = zoneOf(req(args, "from_zone"));
        ZoneId to    = zoneOf(req(args, "to_zone"));

        ZonedDateTime src = parseToZoned(input, from);
        ZonedDateTime dst = src.withZoneSameInstant(to);
        return dst.format(F_ISO_OFFSET);
    }

    private String format(Map<String, Object> args) {
        String dt      = req(args, "datetime");
        String pattern = req(args, "pattern");
        ZoneId zone    = zoneOf(opt(args, "zone"));

        ZonedDateTime z = parseToZoned(dt, zone);
        return z.format(DateTimeFormatter.ofPattern(pattern));
    }

    private String diff(Map<String, Object> args) {
        String from = req(args, "from");
        String to   = req(args, "to");
        ZoneId zone = zoneOf(opt(args, "zone"));

        Duration d = Duration.between(parseToZoned(from, zone), parseToZoned(to, zone));
        String unit = opt(args, "unit");

        if (unit != null) {
            long v = switch (unit.toUpperCase()) {
                case "DAYS"    -> d.toDays();
                case "HOURS"   -> d.toHours();
                case "MINUTES" -> d.toMinutes();
                case "SECONDS" -> d.getSeconds();
                default -> throw new IllegalArgumentException(
                    "Unidad no soportada: '" + unit + "'. Unidades: DAYS, HOURS, MINUTES, SECONDS");
            };
            return v + " " + unit.toLowerCase();
        }

        boolean negative = d.isNegative();
        long days    = Math.abs(d.toDaysPart());
        long hours   = Math.abs(d.toHoursPart());
        long minutes = Math.abs(d.toMinutesPart());
        long seconds = Math.abs(d.toSecondsPart());

        var parts = new StringBuilder();
        if (days    > 0) parts.append(days).append(" día(s)");
        if (hours   > 0) parts.append(parts.isEmpty() ? "" : ", ").append(hours).append(" hora(s)");
        if (minutes > 0) parts.append(parts.isEmpty() ? "" : ", ").append(minutes).append(" minuto(s)");
        if (parts.isEmpty() || seconds > 0)
            parts.append(parts.isEmpty() ? "" : ", ").append(seconds).append(" segundo(s)");

        return (negative ? "-" : "") + parts;
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private static ZoneId zoneOf(String zone) {
        if (zone == null) return ZoneId.systemDefault();
        try {
            return ZoneId.of(zone);
        } catch (DateTimeException e) {
            throw new IllegalArgumentException("Zona horaria inválida: '" + zone +
                "'. Ejemplos: Europe/Madrid, America/Mexico_City");
        }
    }

    /**
     * Parsea la entrada como ZonedDateTime usando la zona dada para los
     * instantes locales. Si la entrada lleva offset propio, se usa ese.
     */
    private static ZonedDateTime parseToZoned(String input, ZoneId zone) {
        try {
            return OffsetDateTime.parse(input, F_ISO_OFFSET).toZonedDateTime();
        } catch (DateTimeParseException ignored) { }
        try {
            return LocalDate.parse(input, F_DATE).atStartOfDay(zone);
        } catch (DateTimeParseException ignored) { }
        for (var f : List.of(F_ISO_LOCAL, F_DATETIME_S, F_DATETIME)) {
            try {
                return LocalDateTime.parse(input, f).atZone(zone);
            } catch (DateTimeParseException ignored) { }
        }
        throw new IllegalArgumentException("No se pudo parsear la fecha '" + input + "'. " +
            "Formatos aceptados: ISO-8601 (con o sin offset), yyyy-MM-dd, yyyy-MM-dd HH:mm[:ss]");
    }

    private static String req(Map<String, Object> args, String key) {
        Object v = args.get(key);
        if (v == null) throw new IllegalArgumentException("Falta el argumento '" + key + "'");
        return v.toString();
    }

    private static String opt(Map<String, Object> args, String key) {
        Object v = args.get(key);
        return v == null ? null : v.toString();
    }
}
