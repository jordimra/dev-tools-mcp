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

    // ------------------------------------------------------------------
    // Fija 3c (design D-E): siembra por destinos far absolutos
    // ------------------------------------------------------------------

    /**
     * Buffer de 35 B (origin 0100h): prefijo far en los offsets iniciales,
     * ceros intermedios (data) y {@code CD xx C3} en el offset 32 (= 0120h
     * absoluta, destino far típico).
     */
    private static byte[] farFixture(byte[] prefix, int cdVector) {
        byte[] code = new byte[35];
        System.arraycopy(prefix, 0, code, 0, prefix.length);
        code[32] = (byte) 0xCD;
        code[33] = (byte) cdVector;
        code[34] = (byte) 0xC3;
        return code;
    }

    @Test
    @DisplayName("Fija 3c (e): EA 20 01 (JMP 0120h) en la entrada → la región 0120h (off 32) es código")
    void farJmpSeed() {
        CodeMap cm = CodeMap.compute(image(farFixture(
                new byte[]{(byte) 0xEA, 0x20, 0x01, 0x00}, 0x21)));
        assertTrue(cm.isCode(0), "el EA en la entrada es código");
        assertTrue(cm.isCode(32), "la INT 21h en el destino far (off 32 = 0120h-0100h) es código");
        assertTrue(cm.isCode(34), "el RET del destino es código");
        assertFalse(cm.isCode(4), "los bytes intermedios son data (el camino muere en el JMP far)");
        assertFalse(cm.isCode(31), "los bytes intermedios son data");
    }

    @Test
    @DisplayName("Fija 3c (f): FF 16 20 01 (JMP [0120h], FF /2 con [disp16]) → la región 0120h (off 32) es código")
    void farJmpIndirectDisp16Seed() {
        CodeMap cm = CodeMap.compute(image(farFixture(
                new byte[]{(byte) 0xFF, 0x16, 0x20, 0x01}, 0x21)));
        assertTrue(cm.isCode(0), "el FF /2 en la entrada es código");
        assertTrue(cm.isCode(32), "la INT 21h en el destino far (off 32) es código");
        assertFalse(cm.isCode(4), "los bytes intermedios son data");
    }

    @Test
    @DisplayName("Fija 3c (g): 9A 20 01 (CALL 0120h) → el llamado es código y la caída (RET@3) continúa")
    void farCallSeedAndFallthrough() {
        byte[] code = new byte[35];
        code[0] = (byte) 0x9A; code[1] = 0x20; code[2] = 0x01; // 00: CALL 0120h (3 B)
        code[3] = (byte) 0xC3;                                  // 03: RET (caída)
        code[32] = (byte) 0xCD; code[33] = 0x10;                // 32: INT 10h
        code[34] = (byte) 0xC3;                                 // 34: RET
        CodeMap cm = CodeMap.compute(image(code));
        assertTrue(cm.isCode(0), "el 9A en la entrada es código");
        assertTrue(cm.isCode(3), "el RET de caída es código");
        assertTrue(cm.isCode(32), "la INT 10h en el llamado far (off 32) es código");
        assertTrue(cm.isCode(34), "el RET del llamado es código");
        assertFalse(cm.isCode(4), "los bytes intermedios son data");
        assertFalse(cm.isCode(31), "los bytes intermedios son data");
    }

    @Test
    @DisplayName("Fija 3c (h): destino far fuera de la imagen (EA 00 02 → 0200h) → ignorado sin fallo")
    void farTargetOutOfImageIgnored() {
        byte[] code = new byte[10];
        code[0] = (byte) 0xEA; code[1] = 0x00; code[2] = 0x02; // JMP 0200h (off 256 ≥ len)
        code[3] = (byte) 0xC3;                                 // 03: RET (no alcanzado: el JMP far corta)
        CodeMap cm = CodeMap.compute(image(code));
        assertTrue(cm.isCode(0), "el EA en la entrada es código");
        assertFalse(cm.isCode(3), "el RET posterior no es alcanzable (el JMP far termina el camino)");
    }

    // ------------------------------------------------------------------
    // Fija 3c (design D-E.2/D-E.3): siembra por prólogo + presupuesto
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Fija 3c (i): RET en la entrada + 55 8B EC … CD 21 C3 → siembra por prólogo: el thunk es código")
    void prologueSeedAfterRet() {
        // 00: RET  01: PUSH BP  02: MOV BP,SP  04: MOV AH,09h  06: INT 21h  08: RET
        byte[] code = {
                (byte) 0xC3,
                (byte) 0x55,
                (byte) 0x8B, (byte) 0xEC,
                (byte) 0xB4, 0x09,
                (byte) 0xCD, 0x21,
                (byte) 0xC3};
        CodeMap cm = CodeMap.compute(image(code));
        assertTrue(cm.isCode(0), "el RET en la entrada es código");
        assertTrue(cm.isCode(1), "el PUSH BP en offset 1 es código (siembra por prólogo)");
        assertTrue(cm.isCode(6), "la INT 21h del thunk (offset 6) es código");
        assertTrue(cm.isCode(8), "el RET del thunk es código");
    }

    @Test
    @DisplayName("Fija 3c (i-bis): tras RET la siguiente instrucción no es PUSH/MOV/LEA → no se siembra")
    void noSeedForNonPrologueMnemo() {
        // 00: RET  01: XCHG AX,AX (91)  02: CD 0B (INT 0Bh en data)
        byte[] code = {(byte) 0xC3, (byte) 0x91, (byte) 0xCD, 0x0B};
        CodeMap cm = CodeMap.compute(image(code));
        assertTrue(cm.isCode(0), "el RET en la entrada es código");
        assertFalse(cm.isCode(1), "el XCHG no está en PROLOGUE_MNEMOS: no se siembra");
        assertFalse(cm.isCode(2), "el CD del par posterior está en data");
    }

    @Test
    @DisplayName("Fija 3c (j): 2 000 funciones sintéticas → completa dentro del presupuesto (la cadena se cierra en SEED_CAP)")
    void manyFunctionsStayWithinBudget() {
        int functions = 2000;
        byte[] code = new byte[functions * 4];
        for (int f = 0; f < functions; f++) {
            int b = f * 4;
            code[b] = (byte) 0x55;                                  // PUSH BP
            code[b + 1] = (byte) 0x8B; code[b + 2] = (byte) 0xEC;   // MOV BP,SP
            code[b + 3] = (byte) 0xC3;                              // RET
        }
        CodeMap cm = CodeMap.compute(image(code));
        assertTrue(cm.isCode(0), "la primera función es código");
        assertTrue(cm.isCode(512 * 4), "la función 512 (siembra nº512, SEED_CAP) es código");
        assertFalse(cm.isCode(513 * 4), "más allá de SEED_CAP el resto de funciones queda en data");
    }
}
