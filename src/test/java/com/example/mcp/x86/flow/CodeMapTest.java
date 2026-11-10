package com.example.mcp.x86.flow;

import com.example.mcp.x86.ComImage;
import com.example.mcp.x86.Cpu;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Clasificador código/data (tarea 1.1, design D1, cambio
 * fix-com-annotate-strings-defects).
 *
 * <p>Verifica la semántica de reachability: {@code INT} en fall-through,
 * {@code RET} termina el camino, destinos de {@code JMP}/{@code CALL} directos
 * a la worklist, bytes desconocidos (data) fuera del mapa.
 */
class CodeMapTest {

    private static ComImage image(byte[] code) {
        return new ComImage(code, 256, 256, Cpu.CPU_8086);
    }

    @Test
    @DisplayName("(a) RET en la entrada: la INT posterior está en data (no alcanzable)")
    void retThenIntInData() {
        // 00: RET   01: CD 0B (INT 0Bh en data)
        byte[] code = {(byte) 0xC3, (byte) 0xCD, 0x0B};
        CodeMap cm = CodeMap.compute(image(code));
        assertTrue(cm.isCode(0), "el RET en la entrada es código");
        assertFalse(cm.isCode(1), "el CD del par posterior está en data");
        assertFalse(cm.isCode(2), "el vector 0Bh está en data");
    }

    @Test
    @DisplayName("(b) INTs en secuencia (fall-through): ambas son código — invariante biosVectors")
    void sequentialIntsAllCode() {
        // 00: MOV AH,02h  02: INT 10h  04: MOV AH,01h  06: INT 16h  08: RET
        byte[] code = {
                (byte) 0xB4, 0x02,
                (byte) 0xCD, 0x10,
                (byte) 0xB4, 0x01,
                (byte) 0xCD, 0x16,
                (byte) 0xC3};
        CodeMap cm = CodeMap.compute(image(code));
        for (int off = 0; off < code.length; off++) {
            assertTrue(cm.isCode(off), "offset " + off + " del flujo lineal es código");
        }
        assertTrue(cm.isCode(2), "la INT 10h en offset 2 es código");
        assertTrue(cm.isCode(6), "la INT 16h en offset 6 es código (fall-through)");
    }

    @Test
    @DisplayName("(c) JMP directo: la INT en el destino es código; los NOPs intermedios, data")
    void jmpTargetIsCode() {
        // 00: JMP 5  02..04: NOP (data, no alcanzados)  05: INT 21h
        byte[] code = {(byte) 0xEB, 0x03, (byte) 0x90, (byte) 0x90, (byte) 0x90, (byte) 0xCD, 0x21};
        CodeMap cm = CodeMap.compute(image(code));
        assertTrue(cm.isCode(0), "el JMP en la entrada es código");
        assertTrue(cm.isCode(5), "la INT 21h en el destino del JMP (offset 5) es código");
        assertTrue(cm.isCode(6), "el vector 21h es código");
        assertFalse(cm.isCode(2), "los NOPs intermedios no son alcanzables (data)");
        assertFalse(cm.isCode(4), "los NOPs intermedios no son alcanzables (data)");
    }

    @Test
    @DisplayName("(d) CALL directo: la INT en el llamado es código; data tras RET no lo es")
    void callTargetIsCode() {
        // 00: CALL 6 (E8 rel16, 3 bytes)  03: RET  04..05: 00 00 (data)
        // 06: INT 21h  08: RET
        byte[] code = {
                (byte) 0xE8, 0x03, 0x00,   // 00: CALL 0006h
                (byte) 0xC3,               // 03: RET
                0x00, 0x00,                // 04: data
                (byte) 0xCD, 0x21,         // 06: INT 21h
                (byte) 0xC3                // 08: RET
        };
        CodeMap cm = CodeMap.compute(image(code));
        assertTrue(cm.isCode(0), "el CALL en la entrada es código");
        assertTrue(cm.isCode(3), "el RET de caída es código");
        assertTrue(cm.isCode(6), "la INT 21h en el destino del CALL (offset 6) es código");
        assertTrue(cm.isCode(8), "el RET del llamado es código");
        assertFalse(cm.isCode(4), "la data tras el RET (offset 4) no es código");
        assertFalse(cm.isCode(5), "la data tras el RET (offset 5) no es código");
    }
}
