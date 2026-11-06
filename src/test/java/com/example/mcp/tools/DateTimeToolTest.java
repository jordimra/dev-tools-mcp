package com.example.mcp.tools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Herramienta datetime (spec datetime). Tests de las 4 acciones con
 * valores deterministas; `now` se valida por parseo, no por valor exacto.
 */
class DateTimeToolTest {

    private final DateTimeTool tool = new DateTimeTool();

    @Test
    @DisplayName("now en zona concreta: ISO-8601 parseable con el offset de la zona")
    void nowInZone() {
        String out = tool.execute(Map.of("action", "now", "zone", "Europe/Madrid"));
        var odt = OffsetDateTime.parse(out, DateTimeFormatter.ISO_OFFSET_DATE_TIME);
        // Noviembre → CET (+01:00)
        assertEquals(java.time.ZoneOffset.ofHours(1), odt.getOffset());
    }

    @Test
    @DisplayName("now con zona inválida → error claro")
    void nowInvalidZone() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "now", "zone", "Marte/Olímpo")));
        assertTrue(e.getMessage().contains("Marte/Olímpo"), e.getMessage());
    }

    @Test
    @DisplayName("now con pattern")
    void nowWithPattern() {
        String out = tool.execute(Map.of(
            "action", "now", "zone", "Europe/Madrid", "pattern", "yyyy-MM-dd"));
        assertEquals(10, out.length(), out);
        assertTrue(out.startsWith("20"), out);
    }

    @Test
    @DisplayName("convert Madrid → CDMX (CET +01:00 → CST -06:00)")
    void convertBetweenZones() {
        String out = tool.execute(Map.of(
            "action", "convert",
            "input", "2026-11-05T10:00",
            "from_zone", "Europe/Madrid",
            "to_zone", "America/Mexico_City"));
        assertTrue(out.contains("2026-11-05T03:00"), out);
    }

    @Test
    @DisplayName("convert con entrada con offset propio")
    void convertWithOffsetInput() {
        String out = tool.execute(Map.of(
            "action", "convert",
            "input", "2026-11-05T10:00:00Z",
            "from_zone", "Europe/Madrid",
            "to_zone", "America/Mexico_City"));
        assertTrue(out.contains("2026-11-05T04:00"), out);
    }

    @Test
    @DisplayName("convert con entrada no parseable → error con formatos listados")
    void convertUnparseable() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of(
                "action", "convert",
                "input", "5-nov-2026",
                "from_zone", "Europe/Madrid",
                "to_zone", "America/Mexico_City")));
        assertTrue(e.getMessage().contains("yyyy-MM-dd"), e.getMessage());
    }

    @Test
    @DisplayName("format con pattern dd/MM/yyyy")
    void formatWithPattern() {
        String out = tool.execute(Map.of(
            "action", "format",
            "datetime", "2026-11-05T10:00",
            "pattern", "dd/MM/yyyy",
            "zone", "Europe/Madrid"));
        assertEquals("05/11/2026", out);
    }

    @Test
    @DisplayName("diff: 3 días, 6 horas y 30 minutos")
    void diffBreakdown() {
        String out = tool.execute(Map.of(
            "action", "diff",
            "from", "2026-11-05T00:00",
            "to", "2026-11-08T06:30",
            "zone", "Europe/Madrid"));
        assertEquals("3 día(s), 6 hora(s), 30 minuto(s)", out);
    }

    @Test
    @DisplayName("diff en unidad DAYS")
    void diffInDays() {
        String out = tool.execute(Map.of(
            "action", "diff",
            "from", "2026-11-05T00:00",
            "to", "2026-11-08T06:30",
            "zone", "Europe/Madrid",
            "unit", "DAYS"));
        assertEquals("3 days", out);
    }

    @Test
    @DisplayName("diff con unidad no soportada → error")
    void diffInvalidUnit() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of(
                "action", "diff",
                "from", "2026-11-05T00:00",
                "to", "2026-11-08T06:30",
                "unit", "WEEKS")));
        assertTrue(e.getMessage().contains("WEEKS"), e.getMessage());
    }
}
