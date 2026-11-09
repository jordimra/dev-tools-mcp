package com.example.mcp.x86.dos;

import com.example.mcp.x86.Cpu;
import com.example.mcp.x86.Instr;
import com.example.mcp.x86.X86Decoder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rastreo local de AH/AX antes de `INT` (tarea 6.1, design D5, spec com-annotate).
 * Se desensambulan vectores reales con el decodificador y se rastrean.
 */
class AhTrackerTest {

    /** Desensambila un vector hexadecimal a lista de instrucciones (CPU 8086). */
    private static List<Instr> decode(String hex) {
        byte[] code = fromHex(hex);
        var out = new ArrayList<Instr>();
        int pos = 0;
        while (pos < code.length) {
            Instr in = X86Decoder.decode(code, pos, Cpu.CPU_8086);
            out.add(in);
            pos += in.size();
        }
        return out;
    }

    private static byte[] fromHex(String hex) {
        hex = hex.replaceAll("\\s+", "");
        byte[] b = new byte[hex.length() / 2];
        for (int i = 0; i < b.length; i++) {
            b[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        }
        return b;
    }

    @Test
    @DisplayName("AH inmediato: MOV AH,09h → INT 21h → AH=9 determinable (spec «AH inmediato conocido»)")
    void ahImmediate() {
        // B4 09 = MOV AH,09h · CD 21 = INT 21h
        var r = AhTracker.trace(decode("B4 09 CD 21"));
        assertTrue(r.determinable());
        assertEquals(9, r.ah());
        assertEquals("AH", r.defKind());
        assertEquals(0, r.defOffset(), "MOV AH está en offset 0");
        assertEquals(0x09, r.defImm());
    }

    @Test
    @DisplayName("AH derivado de AX: MOV AX,0900h → INT 21h → AH=9 (spec «AH derivado de AX»)")
    void ahFromAx() {
        // B8 00 09 = MOV AX,0900h · CD 21 = INT 21h
        var r = AhTracker.trace(decode("B8 00 09 CD 21"));
        assertTrue(r.determinable());
        assertEquals(9, r.ah(), "AH = 0900h >> 8");
        assertEquals("AX", r.defKind());
        assertEquals(0x0900, r.defImm(), "se conserva el inme16 de origen");
    }

    @Test
    @DisplayName("AH no determinable: sin escritura previa de AH/AX → determinable:false (spec «AH no determinable»)")
    void ahUndeterminable() {
        // 90 = NOP · CD 21 = INT 21h
        var r = AhTracker.trace(decode("90 CD 21"));
        assertFalse(r.determinable());
    }

    @Test
    @DisplayName("AL tras AX: MOV AX,0900h · MOV AL,55h → INT 21h → no determinable")
    void alAfterAx() {
        // B8 00 09 = MOV AX,0900h · B0 55 = MOV AL,55h · CD 21 = INT 21h
        var r = AhTracker.trace(decode("B8 00 09 B0 55 CD 21"));
        assertFalse(r.determinable(), "la escritura posterior a AL invalida AH");
    }

    @Test
    @DisplayName("definición posterior gana: MOV AL,55h · MOV AH,40h → INT 21h → AH=0x40")
    void laterDefinitionWins() {
        // B0 55 = MOV AL,55h · B4 40 = MOV AH,40h · CD 21 = INT 21h
        var r = AhTracker.trace(decode("B0 55 B4 40 CD 21"));
        assertTrue(r.determinable());
        assertEquals(0x40, r.ah());
        assertEquals("AH", r.defKind());
    }

    @Test
    @DisplayName("MOV AX,reg (sin inme) → no determinable; la INT no cuenta como definición")
    void axFromRegisterUndeterminable() {
        // 89 C8 = MOV AX,CX · CD 21 = INT 21h
        var r = AhTracker.trace(decode("89 C8 CD 21"));
        assertFalse(r.determinable());
    }

    @Test
    @DisplayName("instrucciones no-MOV no interfiere: ADD AH,01h invalida AH")
    void otherWritesInvalidate() {
        // B4 09 = MOV AH,09h · FE C0 = INC AL (escribe AL) · CD 21 = INT 21h
        var r = AhTracker.trace(decode("B4 09 FE C0 CD 21"));
        assertFalse(r.determinable(), "INC AL escribe AL → invalida");
    }
}
