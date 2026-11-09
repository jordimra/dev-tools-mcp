package com.example.mcp.x86.dos;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tabla de funciones DOS/BIOS (tarea 6.1, design D5, spec com-annotate).
 */
class DosFunctionsTest {

    @Test
    @DisplayName("INT 21h: 00h,01h,02h,03h,09h,25h,35h,3Dh,3Eh,3Fh,40h,4Ch en la tabla")
    void int21Functions() {
        int[] fns = {0x00, 0x01, 0x02, 0x03, 0x09, 0x25, 0x35, 0x3D, 0x3E, 0x3F, 0x40, 0x4C};
        for (int fn : fns) {
            assertTrue(DosFunctions.has(0x21, fn), "INT 21h " + Integer.toHexString(fn) + "h");
            assertNotNull(DosFunctions.meaning(0x21, fn));
        }
    }

    @Test
    @DisplayName("INT 10h: 00h–03h y 0Eh · INT 16h: 00h–03h · INT 2Ah: 00h,01h,03h · INT 33h: 00h–02h")
    void biosFunctions() {
        for (int fn : new int[]{0x00, 0x01, 0x02, 0x03, 0x0E}) {
            assertTrue(DosFunctions.has(0x10, fn), "INT 10h " + Integer.toHexString(fn) + "h");
        }
        for (int fn = 0; fn <= 3; fn++) {
            assertTrue(DosFunctions.has(0x16, fn), "INT 16h " + Integer.toHexString(fn) + "h");
        }
        for (int fn : new int[]{0x00, 0x01, 0x03}) assertTrue(DosFunctions.has(0x2A, fn));
        for (int fn = 0; fn <= 2; fn++) assertTrue(DosFunctions.has(0x33, fn));
    }

    @Test
    @DisplayName("significados: 21h/3Dh abre fichero · 21h/09h escribe cadena $ (spec «función de la tabla»)")
    void meanings() {
        String open = DosFunctions.meaning(0x21, 0x3D);
        assertNotNull(open);
        assertTrue(open.toLowerCase().contains("abre"), "21h/3Dh: " + open);
        String str = DosFunctions.meaning(0x21, 0x09);
        assertNotNull(str);
        assertTrue(str.contains("$"), "21h/09h: " + str);
    }

    @Test
    @DisplayName("D-09: 10h/0Eh teletype (DL/BH) · 21h/03h lectura sin eco (spec «teletype de vídeo»)")
    void d09Functions() {
        String tele = DosFunctions.meaning(0x10, 0x0E);
        assertNotNull(tele, "10h/0Eh debe estar en la tabla");
        assertTrue(tele.toLowerCase().contains("teletype"), "10h/0Eh: " + tele);
        assertTrue(tele.contains("DL"), "10h/0Eh: " + tele);
        assertTrue(tele.contains("BH"), "10h/0Eh: " + tele);
        String noEcho = DosFunctions.meaning(0x21, 0x03);
        assertNotNull(noEcho, "21h/03h debe estar en la tabla");
        assertTrue(noEcho.toLowerCase().contains("eco"), "21h/03h: " + noEcho);
    }

    @Test
    @DisplayName("fuera de tabla → null (el llamador anota «función desconocida» con el número)")
    void unknownFunctions() {
        assertNull(DosFunctions.meaning(0x21, 0xAA), "21h/AAh no está en la tabla");
        assertNull(DosFunctions.meaning(0x10, 0x05), "10h/05h no está en la tabla");
        assertFalse(DosFunctions.has(0x21, 0xAA));
        assertFalse(DosFunctions.has(0x12, 0x00), "vector 12h fuera de cobertura");
    }

    @Test
    @DisplayName("cobertura mínima: 27 entradas (12 + 5 + 4 + 3 + 3)")
    void tableSize() {
        assertEquals(27, DosFunctions.size());
    }
}
