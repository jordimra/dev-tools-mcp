package com.example.mcp.x86;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Decodificador 16 bits (spec com-disasm). Vectores de referencia:
 * B4 09 = MOV AH,09h · CD 21 = INT 21h · 90 = NOP · 50/58 = PUSH/POP AX.
 */
class X86DecoderTest {

    private static byte[] bytes(String hex) {
        String s = hex.replaceAll("\\s+", "");
        byte[] out = new byte[s.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }

    private static Instr decode(String hex, Cpu cpu) {
        return X86Decoder.decode(bytes(hex), 0, cpu);
    }

    private static Instr.Mnemo mnemo(String hex) {
        Instr in = decode(hex, Cpu.CPU_8086);
        if (in instanceof Instr.Mnemo m) return m;
        throw new AssertionError("esperado Mnemo, obtenido: " + in);
    }

    private static List<String> ops(Instr.Mnemo m) {
        return m.operands().stream().map(Operand::toAssembly).collect(Collectors.toList());
    }

    @Test
    @DisplayName("B4 09 → MOV AH,09h")
    void movAhImm8() {
        var m = mnemo("B4 09");
        assertEquals("MOV", m.mnemo());
        assertEquals(List.of("AH", "09h"), ops(m));
    }

    @Test
    @DisplayName("CD 21 → INT 21h")
    void int21() {
        var m = mnemo("CD 21");
        assertEquals("INT", m.mnemo());
        assertEquals(List.of("21h"), ops(m));
    }

    @Test
    @DisplayName("90 → NOP")
    void nop() {
        var m = mnemo("90");
        assertEquals("NOP", m.mnemo());
        assertEquals(List.of(), ops(m));
    }

    @Test
    @DisplayName("50 / 58 → PUSH AX / POP AX")
    void pushPopAx() {
        assertEquals(List.of("AX"), ops(mnemo("50")));
        assertEquals("PUSH", mnemo("50").mnemo());
        assertEquals("POP", mnemo("58").mnemo());
    }

    @Test
    @DisplayName("0F 01 FB → HLT")
    void hlt() {
        var m = mnemo("0F 01 FB");
        assertEquals("HLT", m.mnemo());
        assertEquals(3, m.size());
    }

    @Test
    @DisplayName("B8 12 34 → MOV AX,3412h")
    void movAxImm16() {
        var m = mnemo("B8 12 34");
        assertEquals("MOV", m.mnemo());
        assertEquals(List.of("AX", "3412h"), ops(m));
    }

    @Test
    @DisplayName("05 34 12 → ADD AX,1234h (little-endian) · 04 2A → ADD AL,2Ah")
    void addAxAlImm() {
        assertEquals(List.of("AX", "1234h"), ops(mnemo("05 34 12")));
        assertEquals("ADD", mnemo("05 34 12").mnemo());
        assertEquals(List.of("AL", "2Ah"), ops(mnemo("04 2A")));
    }

    @Test
    @DisplayName("familias aritméticas AL/AX,imm: OR/ADC/SBB/AND/SUB/XOR/CMP")
    void arithAlAxImm() {
        assertEquals("OR", mnemo("0C 01").mnemo());
        assertEquals("ADC", mnemo("15 10 00").mnemo());
        assertEquals("SBB", mnemo("1C 02").mnemo());
        assertEquals("AND", mnemo("25 0F 00").mnemo());
        assertEquals("SUB", mnemo("2D FF FF").mnemo());
        assertEquals("XOR", mnemo("34 00").mnemo());
        assertEquals(List.of("AX", "FFFFh"), ops(mnemo("3D FF FF")));
    }

    // ------------------------------------------------------------------
    // ModR/M: los 8 modos de direccionamiento de 16 bits
    // ------------------------------------------------------------------

    @Test
    @DisplayName("8B 00 → MOV AX,[BX+SI] · 8B 01 → MOV AX,[BX+DI]")
    void modRmBxSiBxDi() {
        assertEquals(List.of("AX", "[BX+SI]"), ops(mnemo("8B 00")));
        assertEquals(List.of("AX", "[BX+DI]"), ops(mnemo("8B 01")));
    }

    @Test
    @DisplayName("8B 02 → MOV AX,[BP+SI] · 8B 03 → MOV AX,[BP+DI]")
    void modRmBpSiBpDi() {
        assertEquals(List.of("AX", "[BP+SI]"), ops(mnemo("8B 02")));
        assertEquals(List.of("AX", "[BP+DI]"), ops(mnemo("8B 03")));
    }

    @Test
    @DisplayName("mod=00 rm=110: 8B 06 24 01 → MOV AX,[0124h] ([disp16])")
    void modRmDisp16() {
        assertEquals(List.of("AX", "[124h]"), ops(mnemo("8B 06 24 01")));
    }

    @Test
    @DisplayName("mod=00 registros sueltos: 8B 04→[SI] · 8B 05→[DI] · 8B 07→[BX] (tabla Intel)")
    void modRmSingleRegs() {
        assertEquals(List.of("AX", "[SI]"), ops(mnemo("8B 04")));
        assertEquals(List.of("AX", "[DI]"), ops(mnemo("8B 05")));
        assertEquals(List.of("AX", "[BX]"), ops(mnemo("8B 07")));
    }

    @Test
    @DisplayName("mod=01: 8B 44 01→[SI+1h] · 8B 45 01→[DI+1h] · 8B 46 01→[BP+1h] · 8B 47 01→[BX+1h]")
    void modRmWithDisp8() {
        assertEquals(List.of("AX", "[SI+1h]"), ops(mnemo("8B 44 01")));
        assertEquals(List.of("AX", "[DI+1h]"), ops(mnemo("8B 45 01")));
        assertEquals(List.of("AX", "[BP+1h]"), ops(mnemo("8B 46 01")));
        assertEquals(List.of("AX", "[BX+1h]"), ops(mnemo("8B 47 01")));
    }

    @Test
    @DisplayName("mod=10: 8B 84 24 01→[SI+124h] · 8B 86 24 01→[BP+124h] · 8B 87 24 01→[BX+124h]")
    void modRmWithDisp16() {
        assertEquals(List.of("AX", "[SI+124h]"), ops(mnemo("8B 84 24 01")));
        assertEquals(List.of("AX", "[BP+124h]"), ops(mnemo("8B 86 24 01")));
        assertEquals(List.of("AX", "[BX+124h]"), ops(mnemo("8B 87 24 01")));
    }

    @Test
    @DisplayName("matriz ModR/M 16 bits: los 24 modos de memoria (8 por mod) según Intel 8086")
    void modRmFullMatrix() {
        // mod=00
        assertEquals(List.of("AX", "[BX+SI]"), ops(mnemo("8B 00")));
        assertEquals(List.of("AX", "[BX+DI]"), ops(mnemo("8B 01")));
        assertEquals(List.of("AX", "[BP+SI]"), ops(mnemo("8B 02")));
        assertEquals(List.of("AX", "[BP+DI]"), ops(mnemo("8B 03")));
        assertEquals(List.of("AX", "[SI]"), ops(mnemo("8B 04")));
        assertEquals(List.of("AX", "[DI]"), ops(mnemo("8B 05")));
        assertEquals(List.of("AX", "[124h]"), ops(mnemo("8B 06 24 01")));
        assertEquals(List.of("AX", "[BX]"), ops(mnemo("8B 07")));
        // mod=01 (disp8=01)
        assertEquals(List.of("AX", "[BX+SI+1h]"), ops(mnemo("8B 40 01")));
        assertEquals(List.of("AX", "[BX+DI+1h]"), ops(mnemo("8B 41 01")));
        assertEquals(List.of("AX", "[BP+SI+1h]"), ops(mnemo("8B 42 01")));
        assertEquals(List.of("AX", "[BP+DI+1h]"), ops(mnemo("8B 43 01")));
        assertEquals(List.of("AX", "[SI+1h]"), ops(mnemo("8B 44 01")));
        assertEquals(List.of("AX", "[DI+1h]"), ops(mnemo("8B 45 01")));
        assertEquals(List.of("AX", "[BP+1h]"), ops(mnemo("8B 46 01")));
        assertEquals(List.of("AX", "[BX+1h]"), ops(mnemo("8B 47 01")));
        // mod=10 (disp16=0x0124)
        assertEquals(List.of("AX", "[BX+SI+124h]"), ops(mnemo("8B 80 24 01")));
        assertEquals(List.of("AX", "[BX+DI+124h]"), ops(mnemo("8B 81 24 01")));
        assertEquals(List.of("AX", "[BP+SI+124h]"), ops(mnemo("8B 82 24 01")));
        assertEquals(List.of("AX", "[BP+DI+124h]"), ops(mnemo("8B 83 24 01")));
        assertEquals(List.of("AX", "[SI+124h]"), ops(mnemo("8B 84 24 01")));
        assertEquals(List.of("AX", "[DI+124h]"), ops(mnemo("8B 85 24 01")));
        assertEquals(List.of("AX", "[BP+124h]"), ops(mnemo("8B 86 24 01")));
        assertEquals(List.of("AX", "[BX+124h]"), ops(mnemo("8B 87 24 01")));
    }

    @Test
    @DisplayName("mod=11: 8B C1 → MOV AX,CX (registro)")
    void modRmRegister() {
        assertEquals(List.of("AX", "CX"), ops(mnemo("8B C1")));
    }

    @Test
    @DisplayName("dirección inversa: 89 00 → MOV [BX+SI],AX")
    void movToMemory() {
        assertEquals(List.of("[BX+SI]", "AX"), ops(mnemo("89 00")));
    }

    @Test
    @DisplayName("XCHG/TEST/LEA/INC/DEC/PUSH/POP/CALL/JMP/shifts con ModR/M (tabla Intel)")
    void modRmFamilies() {
        assertEquals("XCHG", mnemo("87 C1").mnemo());
        assertEquals(List.of("CX", "AX"), ops(mnemo("87 C1")));
        assertEquals("TEST", mnemo("85 C1").mnemo());
        assertEquals(List.of("CX", "[BP+4h]"), ops(mnemo("8D 4E 04")));
        assertEquals("LEA", mnemo("8D 4E 04").mnemo());
        // r/m, inme sobre [BP] (mod=01 rm=110, disp8=0)
        assertEquals(List.of("[BP]", "41h"), ops(mnemo("C6 46 00 41")));
        // GRP1 (80): mnemónico por campo reg del ModR/M; 46=reg000→ADD, rm110+mod01→[BP]
        assertEquals(List.of("[BP]", "01h"), ops(mnemo("80 46 00 01")));
        assertEquals("ADD", mnemo("80 46 00 01").mnemo()); // 80: GRP1 /0=ADD [BP],1
        assertEquals("INC", mnemo("FF 46 00").mnemo());    // FF /0 [BP]
        assertEquals("CALL", mnemo("FF 56 00").mnemo());   // FF /2 [BP]
        assertEquals("CALL FAR", mnemo("FF 1D").mnemo());  // FF /3 [DI]
        assertEquals("JMP", mnemo("FF 25").mnemo());       // FF /4 [DI] (cercano, no far)
        assertEquals(List.of("[BX+1h]", "01h"), ops(mnemo("D0 47 01")));
        assertEquals("ROL", mnemo("D0 47 01").mnemo());
        assertEquals(List.of("[BP]", "CL"), ops(mnemo("D3 46 00")));
    }

    @Test
    @DisplayName("FF /n (silicio 8086): matriz /0-7 forma registro FF C0..C7 + formas memoria (vectores Fija 4)")
    void feffSubopcodeMatrix() {
        String[] mnemos = {"INC", "DEC", "CALL", "CALL FAR", "JMP", "JMP FAR", "PUSH", "POP"};
        for (int i = 0; i < 8; i++) {
            String hex = "FF " + String.format("%X", 0xC0 | (i << 3));   // mod=11, reg=i, rm=AX
            assertEquals(mnemos[i], mnemo(hex).mnemo(), "subopcode /" + i);
            assertEquals(List.of("AX"), ops(mnemo(hex)), "subopcode /" + i);
        }
        // FF D0..D7 varían rm con reg fijo 000 → 8x INC (D0 = /2 CALL AX)
        assertEquals("CALL", mnemo("FF D0").mnemo());
        assertEquals(List.of("AX"), ops(mnemo("FF D0")));
        // formas memoria mod=00 (sin desplazamiento)
        assertEquals("INC", mnemo("FF 07").mnemo());                    // /0 [BX]
        assertEquals(List.of("[BX]"), ops(mnemo("FF 07")));
        assertEquals("DEC", mnemo("FF 0F").mnemo());                    // /1 [BX]
        assertEquals("CALL FAR", mnemo("FF 1D").mnemo());               // /3 [DI]
        assertEquals(List.of("[DI]"), ops(mnemo("FF 1D")));
        assertEquals("JMP FAR", mnemo("FF 2D").mnemo());                // /5 [DI]
        assertEquals(List.of("[DI]"), ops(mnemo("FF 2D")));
        assertEquals("POP", mnemo("FF 3F").mnemo());                    // /7 [BX] (alias de 8F /0)
        assertEquals(List.of("[BX]"), ops(mnemo("FF 3F")));
        // vectores del juego (Fija 4)
        assertEquals("PUSH", mnemo("FF 76 02").mnemo());                // /6 [BP]+disp8 (0x34EA)
        assertEquals(List.of("[BP+2h]"), ops(mnemo("FF 76 02")));
        assertEquals("JMP", mnemo("FF A4 27 36").mnemo());              // /4 [SI]+disp16 (0x3538, sin prefijo CS aquí)
        assertEquals(List.of("[SI+3627h]"), ops(mnemo("FF A4 27 36")));
        assertEquals("INC", mnemo("FF 46 10").mnemo());                 // /0 [BP]+disp8 (0x359E)
        assertEquals(List.of("[BP+10h]"), ops(mnemo("FF 46 10")));
        assertEquals("PUSH", mnemo("FF 36 4F 08").mnemo());             // /6 [disp16] absoluto (0x35E8)
        assertEquals(List.of("[84fh]"), ops(mnemo("FF 36 4F 08")));
    }

    @Test
    @DisplayName("MOV AL/AX, m16: A1 24 01 → MOV AX,[0124h] · A3 → MOV [0124h],AX")
    void movMemDirect() {
        assertEquals(List.of("AX", "[124h]"), ops(mnemo("A1 24 01")));
        assertEquals(List.of("[124h]", "AX"), ops(mnemo("A3 24 01")));
    }

    // ------------------------------------------------------------------
    // D-05: opcodes 8086 ausentes (familia r/m+r, 8C/8E/8F, A8/A9, CE/CF/DC, 0F B0/B1)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("familia r/m+r: 00 01→ADD [BX+DI],AL · 03 01→ADD AX,[BX+DI] · 33 C0→XOR AX,AX · 33 DB→XOR BX,BX")
    void arithModrmFamily() {
        assertEquals("ADD", mnemo("00 01").mnemo());
        assertEquals(List.of("[BX+DI]", "AL"), ops(mnemo("00 01")));    // 8 bits, r/m destino
        assertEquals("ADD", mnemo("03 01").mnemo());
        assertEquals(List.of("AX", "[BX+DI]"), ops(mnemo("03 01")));    // 16 bits, r destino
        assertEquals("XOR", mnemo("33 C0").mnemo());
        assertEquals(List.of("AX", "AX"), ops(mnemo("33 C0")));         // XOR AX,AX (prólogo)
        assertEquals("XOR", mnemo("33 DB").mnemo());
        assertEquals(List.of("BX", "BX"), ops(mnemo("33 DB")));         // XOR BX,BX (prólogo)
        assertEquals("SUB", mnemo("2B D8").mnemo());                    // SUB BX,AX
        assertEquals(List.of("BX", "AX"), ops(mnemo("2B D8")));
        assertEquals("OR", mnemo("08 C8").mnemo());                     // OR AL,CL (8 bits)
        assertEquals(List.of("AL", "CL"), ops(mnemo("08 C8")));
        assertEquals("AND", mnemo("20 C1").mnemo());
        assertEquals("CMP", mnemo("38 C1").mnemo());
        assertEquals("ADC", mnemo("10 C1").mnemo());
        assertEquals("SBB", mnemo("18 C1").mnemo());
        // r/m destino: 00→8b, 01→16b · reg destino: 02→8b, 03→16b (mapa 8086)
        assertEquals(List.of("[BX+SI]", "AL"), ops(mnemo("00 00")));    // ADD [BX+SI],AL (8b)
        assertEquals(List.of("[BX+SI]", "AX"), ops(mnemo("01 00")));    // ADD [BX+SI],AX (16b)
        assertEquals(List.of("AL", "[BX+SI]"), ops(mnemo("02 00")));    // ADD AL,[BX+SI] (8b, reg destino)
        assertEquals(List.of("AX", "[BX+SI]"), ops(mnemo("03 00")));    // ADD AX,[BX+SI] (16b, reg destino)
    }

    @Test
    @DisplayName("8E /r MOV Sreg,r16: 8E D8→MOV DS,AX · 8E D0→MOV SS,AX · 8E C0→MOV ES,AX")
    void movSregR16() {
        assertEquals("MOV", mnemo("8E D8").mnemo());
        assertEquals(List.of("DS", "AX"), ops(mnemo("8E D8")));         // prólogo
        assertEquals(List.of("SS", "AX"), ops(mnemo("8E D0")));
        assertEquals(List.of("ES", "AX"), ops(mnemo("8E C0")));
        assertEquals(List.of("CS", "AX"), ops(mnemo("8E C8")));
    }

    @Test
    @DisplayName("8C /r MOV r/m16,Sreg: 8C CB→MOV BX,CS · 8C D8→MOV AX,DS · 8C D0→MOV AX,SS · 8C C0→MOV AX,ES · 8C 07→MOV [BX],ES · reg 4-7 → Db")
    void movRm16Sreg() {
        assertEquals("MOV", mnemo("8C CB").mnemo());
        assertEquals(List.of("BX", "CS"), ops(mnemo("8C CB")));         // reg=1(CS), rm=3(BX)
        assertEquals(List.of("AX", "DS"), ops(mnemo("8C D8")));
        assertEquals(List.of("AX", "SS"), ops(mnemo("8C D0")));
        assertEquals(List.of("AX", "ES"), ops(mnemo("8C C0")));
        assertEquals(List.of("[BX]", "ES"), ops(mnemo("8C 07")));       // destino memoria (mod=00 rm=111)
        // reg 4-7 no codifica un segmento válido en 8086 → DB (no excepción)
        assertTrue(decode("8C E0", Cpu.CPU_8086) instanceof Instr.Db, "8C reg=4 → Db");
    }

    @Test
    @DisplayName("8F /0 POP r/m16: 8F 07→POP [BX] · 8F C1→POP CX · /1 → Db")
    void popRm16() {
        assertEquals("POP", mnemo("8F 07").mnemo());
        assertEquals(List.of("[BX]"), ops(mnemo("8F 07")));
        assertEquals(List.of("CX"), ops(mnemo("8F C1")));
        // /1 no existe en 8086 → DB
        assertTrue(decode("8F 48", Cpu.CPU_8086) instanceof Instr.Db, "8F /1 → Db");
    }

    @Test
    @DisplayName("A8/A9 TEST AL/AX,inme: A8 0F→TEST AL,0Fh · A9 34 12→TEST AX,1234h")
    void testAlAxImm() {
        assertEquals("TEST", mnemo("A8 0F").mnemo());
        assertEquals(List.of("AL", "0Fh"), ops(mnemo("A8 0F")));
        assertEquals(List.of("AX", "1234h"), ops(mnemo("A9 34 12")));
        assertEquals("TEST", mnemo("A9 34 12").mnemo());
    }

    @Test
    @DisplayName("CE→RETF · CF→IRET · DC→XLAT (8086)")
    void retFAndXlat() {
        assertEquals("RETF", mnemo("CE").mnemo());
        assertEquals("IRET", mnemo("CF").mnemo());
        assertEquals("XLAT", mnemo("DC").mnemo());
    }

    @Test
    @DisplayName("0F B0/B1 MOV Sreg,r16: 0F B0 D8→MOV DS,AX · 0F B0 C0→MOV ES,AX · 0F B1 D8→MOV AX,DS · 0F B1 C0→MOV AX,ES")
    void movSregR16DoubleByte() {
        assertEquals("MOV", mnemo("0F B0 D8").mnemo());
        assertEquals(List.of("DS", "AX"), ops(mnemo("0F B0 D8")));      // reg=3(DS), rm=0(AX)
        assertEquals(List.of("ES", "AX"), ops(mnemo("0F B0 C0")));      // reg=0(ES), rm=0(AX)
        assertEquals("MOV", mnemo("0F B1 D8").mnemo());
        assertEquals(List.of("AX", "DS"), ops(mnemo("0F B1 D8")));      // reg=3(DS), rm=0(AX)
        assertEquals(List.of("AX", "ES"), ops(mnemo("0F B1 C0")));      // reg=0(ES), rm=0(AX)
    }

    @Test
    @DisplayName("ModR/M truncado al final del buffer → DB (no excepción)")
    void modRmTruncated() {
        // [disp16] (mod=00 rm=110) necesita 2 bytes de desplazamiento
        assertTrue(decode("8B 06 24", Cpu.CPU_8086) instanceof Instr.Db, "esperado Db");
        // mod=01 con disp8 ausente
        assertTrue(decode("8B 46", Cpu.CPU_8086) instanceof Instr.Db, "esperado Db");
    }

    // ------------------------------------------------------------------
    // Saltos y llamadas (destino absoluto)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("E9 0A 01 → JMP 010Dh (fin+desplazamiento)")
    void jmpRel16() {
        assertEquals("JMP", mnemo("E9 0A 01").mnemo());
        assertEquals(List.of("010Dh"), ops(mnemo("E9 0A 01")));
    }

    @Test
    @DisplayName("EB 02 → JMP 0004h (fin=2, rel=+2; destino 16 bits)")
    void jmpRel8() {
        assertEquals(List.of("0004h"), ops(mnemo("EB 02")));
    }

    @Test
    @DisplayName("74 02 → JE 0004h (Jcc rel8)")
    void jccRel8() {
        var m = mnemo("74 02");
        assertEquals("JE", m.mnemo());
        assertEquals(List.of("0004h"), ops(m));
    }

    @Test
    @DisplayName("Jcc: JO/JNO/JB/JAE/JNE/JBE/JA/JS/JNS/JP/JNP/JL/JGE/JLE/JG")
    void jccAll() {
        String[] mnemos = {"JO", "JNO", "JB", "JAE", "JE", "JNE", "JBE", "JA",
                "JS", "JNS", "JP", "JNP", "JL", "JGE", "JLE", "JG"};
        for (int i = 0; i < 16; i++) {
            assertEquals(mnemos[i], mnemo(String.format("%02X 02", 0x70 + i)).mnemo(),
                    "Jcc " + Integer.toHexString(0x70 + i));
        }
    }

    @Test
    @DisplayName("E8 05 00 → CALL 0008h · EA 24 01 → JMP 0124h · 9A 24 01 → CALL 0124h")
    void callForms() {
        assertEquals(List.of("0008h"), ops(mnemo("E8 05 00")));
        assertEquals("CALL", mnemo("E8 05 00").mnemo());
        assertEquals(List.of("0124h"), ops(mnemo("EA 24 01")));
        assertEquals("JMP", mnemo("EA 24 01").mnemo());
        assertEquals("CALL", mnemo("9A 24 01").mnemo());
    }

    @Test
    @DisplayName("salto hacia atrás: EB FC en offset 10 → JMP 0008h (fin=12, rel=-4)")
    void backwardJump() {
        Instr in = X86Decoder.decode(bytes("00 00 00 00 00 00 00 00 00 00 EB FC"), 10, Cpu.CPU_8086);
        if (in instanceof Instr.Mnemo m) {
            assertEquals("JMP", m.mnemo());
            assertEquals(List.of("0008h"), m.operands().stream().map(Operand::toAssembly).toList());
        } else {
            throw new AssertionError("esperado Mnemo, obtenido: " + in);
        }
    }

    @Test
    @DisplayName("RET/RETF: C3 · C2 08 00 · CA · C5 08 00")
    void rets() {
        assertEquals("RET", mnemo("C3").mnemo());
        assertEquals(List.of("0008h"), ops(mnemo("C2 08 00")));
        assertEquals("RETF", mnemo("CA").mnemo());
        assertEquals("RETF", mnemo("C5 08 00").mnemo());
        assertEquals(List.of("0008h"), ops(mnemo("C5 08 00")));
    }

    // ------------------------------------------------------------------
    // Prefijos e instrucciones de cadena
    // ------------------------------------------------------------------

    @Test
    @DisplayName("F3 AB → REP STOSW · F2 A4 → REPNE MOVSB")
    void repStringOps() {
        var m = mnemo("F3 AB");
        assertEquals(List.of("REP"), m.prefixes());
        assertEquals("STOSW", m.mnemo());
        var m2 = mnemo("F2 A4");
        assertEquals(List.of("REPNE"), m2.prefixes());
        assertEquals("MOVSB", m2.mnemo());
    }

    @Test
    @DisplayName("26 89 4E 04 → MOV ES:[BP+4h],CX (prefijo de segmento)")
    void segmentPrefix() {
        var m = mnemo("26 89 4E 04");
        assertEquals(List.of("ES"), m.prefixes());
        assertEquals(List.of("[BP+4h]", "CX"), ops(m));
    }

    @Test
    @DisplayName("F0 87 06 24 01 → LOCK XCHG [0124h],AX (prefijo LOCK)")
    void lockPrefix() {
        var m = mnemo("F0 87 06 24 01");
        assertEquals(List.of("LOCK"), m.prefixes());
        assertEquals("XCHG", m.mnemo());
        assertEquals(List.of("[124h]", "AX"), ops(m));
    }

    @Test
    @DisplayName("instrucciones de cadena: MOVSB/MOVSW/CMPSB/CMPSW/LODSB/LODSW/SCASB/SCASW")
    void stringOps() {
        assertEquals("MOVSB", mnemo("A4").mnemo());
        assertEquals("MOVSW", mnemo("A5").mnemo());
        assertEquals("CMPSB", mnemo("A6").mnemo());
        assertEquals("CMPSW", mnemo("A7").mnemo());
        assertEquals("LODSB", mnemo("AC").mnemo());
        assertEquals("LODSW", mnemo("AD").mnemo());
        assertEquals("SCASB", mnemo("AE").mnemo());
        assertEquals("SCASW", mnemo("AF").mnemo());
    }

    // ------------------------------------------------------------------
    // Tarea 1.6: gating por CPU (8086 vs 80186/V20) y resto del ISA común
    // ------------------------------------------------------------------

    private static void expectDb(String hex, Cpu cpu) {
        Instr in = decode(hex, cpu);
        assertTrue(in instanceof Instr.Db, "esperado Db, obtenido: " + in);
        assertEquals(1, in.size(), "DB consume 1 byte: " + hex);
    }

    private static Instr.Mnemo mnemo186(String hex) {
        Instr in = decode(hex, Cpu.CPU_80186);
        if (in instanceof Instr.Mnemo m) return m;
        throw new AssertionError("esperado Mnemo (80186), obtenido: " + in);
    }

    @Test
    @DisplayName("PUSH/POP de segmento (06/07/0E/16/17/27): válidos en 8086 y 80186/V20 (D-14)")
    void segRegGating() {
        // D-14: válidos en 8086 (antes 06/07/17/27 eran DB en 8086)
        assertEquals("PUSH ES", mnemo("06").mnemo());
        assertEquals("POP ES", mnemo("07").mnemo());
        assertEquals("PUSH CS", mnemo("0E").mnemo());
        assertEquals("PUSH DS", mnemo("16").mnemo());
        assertEquals("POP SS", mnemo("17").mnemo());
        assertEquals("POP DS", mnemo("27").mnemo());
        // En 80186 y V20 igual
        assertEquals("PUSH ES", mnemo186("06").mnemo());
        assertEquals("POP ES", mnemo186("07").mnemo());
        assertEquals("POP SS", mnemo186("17").mnemo());
        assertEquals("POP DS", mnemo186("27").mnemo());
        assertEquals("PUSH ES", decode("06", Cpu.CPU_V20) instanceof Instr.Mnemo m ? m.mnemo() : "Db");
    }

    @Test
    @DisplayName("PUSHF/POPF: 9C/9D (8086) · PUSHA/POPA: 60/61 (80186+, DB en 8086)")
    void flagsAndAllRegs() {
        assertEquals("PUSHF", mnemo("9C").mnemo());
        assertEquals("POPF", mnemo("9D").mnemo());
        // PUSHA/POPA son 80186+; en 8086 undefined (alias Jcc) → DB
        expectDb("60", Cpu.CPU_8086);
        expectDb("61", Cpu.CPU_8086);
        assertEquals("PUSHA", mnemo186("60").mnemo());
        assertEquals("POPA", mnemo186("61").mnemo());
    }

    @Test
    @DisplayName("INC/DEC r16 (40-4F): 40→INC AX · 46→INC SI · 47→INC DI · 48→DEC AX · 4E→DEC SI · 4F→DEC DI")
    void incDecReg() {
        assertEquals("INC", mnemo("40").mnemo());
        assertEquals(List.of("AX"), ops(mnemo("40")));
        assertEquals("INC", mnemo("46").mnemo());
        assertEquals(List.of("SI"), ops(mnemo("46")));      // prólogo MOONBUGS 0142
        assertEquals("INC", mnemo("47").mnemo());
        assertEquals(List.of("DI"), ops(mnemo("47")));      // prólogo MOONBUGS 0155
        assertEquals("DEC", mnemo("48").mnemo());
        assertEquals(List.of("AX"), ops(mnemo("48")));
        assertEquals("DEC", mnemo("4E").mnemo());
        assertEquals(List.of("SI"), ops(mnemo("4E")));
        assertEquals("DEC", mnemo("4F").mnemo());
        assertEquals(List.of("DI"), ops(mnemo("4F")));
    }

    @Test
    @DisplayName("formas /2 byte (reg destino, 8b): 32 C0→XOR AL,AL · 2A C0→SUB AL,AL · 02 2B→ADD DL,[BP+DI] · 0A 01→OR AL,[BX+DI]")
    void byteFormRegDest() {
        // Antes (bug): se decodificaban como formas /0 de 16 bits (XOR AX,AX / SUB AX,AX).
        assertEquals("XOR", mnemo("32 C0").mnemo());
        assertEquals(List.of("AL", "AL"), ops(mnemo("32 C0")));     // XOR AL,AL
        assertEquals("SUB", mnemo("2A C0").mnemo());
        assertEquals(List.of("AL", "AL"), ops(mnemo("2A C0")));     // SUB AL,AL
        assertEquals("ADD", mnemo("02 2B").mnemo());
        assertEquals(List.of("CH", "[BP+DI]"), ops(mnemo("02 2B"))); // ADD CH,[BP+DI] (reg 8b, r/m)
        assertEquals("OR", mnemo("0A 01").mnemo());
        assertEquals(List.of("AL", "[BX+DI]"), ops(mnemo("0A 01"))); // OR AL,[BX+DI] (reg 8b, r/m)
        // Invariantes: /0 (r/m destino) y /1 (16b) intactos
        assertEquals(List.of("AX", "AX"), ops(mnemo("03 C0")));     // ADD AX,AX (reg 16b destino)
        assertEquals(List.of("[BX+SI]", "AL"), ops(mnemo("00 00"))); // ADD [BX+SI],AL (r/m 8b destino)
    }

    @Test
    @DisplayName("familia 60-6B (80186+): PUSHA/POPA/PUSH ES/PUSH r16/PUSH i16/IMUL r16/PUSH i8/IMUL r8 · DB en 8086")
    void pushFamily80186() {
        // En 8086 undefined (alias Jcc, Shirriff; mapa SDM vacías) → DB de 1 byte
        for (int op = 0x60; op <= 0x6B; op++) {
            expectDb(String.format("%02X", op), Cpu.CPU_8086);
        }
        // En 80186/V20: familia PUSH/IMUL
        assertEquals("PUSHA", mnemo186("60").mnemo());
        assertEquals("POPA", mnemo186("61").mnemo());
        assertEquals("PUSH", mnemo186("62").mnemo());
        assertEquals(List.of("ES"), ops(mnemo186("62")));
        assertEquals("PUSH", mnemo186("63").mnemo());
        assertEquals(List.of("AX"), ops(mnemo186("63")));
        assertEquals("PUSH", mnemo186("64").mnemo());
        assertEquals(List.of("CX"), ops(mnemo186("64")));
        assertEquals("PUSH", mnemo186("68 34 12").mnemo());
        assertEquals(List.of("1234h"), ops(mnemo186("68 34 12")));  // PUSH inme16
        assertEquals("IMUL", mnemo186("69 D8").mnemo());
        assertEquals(List.of("BX", "AX"), ops(mnemo186("69 D8")));  // IMUL r16,r/m16
        assertEquals("PUSH", mnemo186("6A 2B").mnemo());
        assertEquals(List.of("2Bh"), ops(mnemo186("6A 2B")));       // PUSH inme8
        assertEquals("IMUL", mnemo186("6B C0").mnemo());
        assertEquals(List.of("AL", "AL"), ops(mnemo186("6B C0")));  // IMUL r8,r/m8
    }

    @Test
    @DisplayName("PUSH CS/DS: 0E/16 (D-14: el código anterior los mostraba intercambiados)")
    void pushCsDs() {
        assertEquals("PUSH CS", mnemo("0E").mnemo());
        assertEquals("PUSH DS", mnemo("16").mnemo());
    }

    @Test
    @DisplayName("XCHG AX,reg: 91-97 → CX/DX/BX/SP/BP/SI/DI")
    void xchgAxReg() {
        String[] regs = {"CX", "DX", "BX", "SP", "BP", "SI", "DI"};
        for (int i = 0; i < 7; i++) {
            var m = mnemo(String.format("%02X", 0x91 + i));
            assertEquals("XCHG", m.mnemo(), "opcode " + (0x91 + i));
            assertEquals(List.of("AX", regs[i]), ops(m), "opcode " + (0x91 + i));
        }
    }

    @Test
    @DisplayName("conversión/banderas: CBW/CWD/FWAIT/SAHF/LAHF/CMC/CLC/STC/CLD/STD/CLI/STI")
    void convAndFlags() {
        assertEquals("CBW", mnemo("98").mnemo());
        assertEquals("CWD", mnemo("99").mnemo());
        assertEquals("FWAIT", mnemo("9B").mnemo());
        assertEquals("SAHF", mnemo("9E").mnemo());
        assertEquals("LAHF", mnemo("9F").mnemo());
        assertEquals("CMC", mnemo("F5").mnemo());
        assertEquals("CLC", mnemo("F8").mnemo());
        assertEquals("STC", mnemo("F9").mnemo());
        assertEquals("CLD", mnemo("FA").mnemo());
        assertEquals("STD", mnemo("FB").mnemo());
        assertEquals("CLI", mnemo("FC").mnemo());
        assertEquals("STI", mnemo("FD").mnemo());
    }

    @Test
    @DisplayName("aritmética decimal: DAA/DAS/AAA/AAS (D8-DB)")
    void decimalArith() {
        assertEquals("DAA", mnemo("D8").mnemo());
        assertEquals("DAS", mnemo("D9").mnemo());
        assertEquals("AAA", mnemo("DA").mnemo());
        assertEquals("AAS", mnemo("DB").mnemo());
    }

    @Test
    @DisplayName("LOOPNE/LOOPE/LOOP/JCXZ + IN/OUT (inmediato y DX)")
    void loopAndIo() {
        assertEquals("LOOPNE", mnemo("E0 02").mnemo());
        assertEquals(List.of("0004h"), ops(mnemo("E0 02")));
        assertEquals("LOOPE", mnemo("E1 02").mnemo());
        assertEquals("LOOP", mnemo("E2 02").mnemo());
        assertEquals(List.of("0004h"), ops(mnemo("E2 02")));
        // D-13: E3 (JCXZ) consume rel8 obligatorio → 2 bytes, destino = 2 + rel
        assertEquals("JCXZ", mnemo("E3 0D").mnemo());
        assertEquals(List.of("000Fh"), ops(mnemo("E3 0D")));
        assertEquals(2, mnemo("E3 0D").size());
        assertEquals(List.of("AL", "21h"), ops(mnemo("E4 21")));
        assertEquals("IN", mnemo("E4 21").mnemo());
        assertEquals(List.of("AX", "21h"), ops(mnemo("E5 21")));
        assertEquals(List.of("AL", "DX"), ops(mnemo("EC")));
        assertEquals(List.of("AX", "DX"), ops(mnemo("ED")));
        assertEquals(List.of("21h", "AL"), ops(mnemo("E6 21")));
        assertEquals("OUT", mnemo("E6 21").mnemo());
        assertEquals(List.of("21h", "AX"), ops(mnemo("E7 21")));
        assertEquals(List.of("DX", "AL"), ops(mnemo("EE")));
        assertEquals(List.of("DX", "AX"), ops(mnemo("EF")));
    }

    @Test
    @DisplayName("D-13: E3 0D C6 05 20 47 → alineado: JCXZ +0D (2 B), MOV [DI],20h@2, INC DI@5")
    void jcxzKeepsAlignment() {
        byte[] code = bytes("E3 0D C6 05 20 47");
        Instr first = X86Decoder.decode(code, 0, Cpu.CPU_8086);
        assertTrue(first instanceof Instr.Mnemo, "esperado JCXZ, obtenido: " + first);
        Instr.Mnemo m1 = (Instr.Mnemo) first;
        assertEquals("JCXZ", m1.mnemo());
        assertEquals(2, first.size());
        Instr second = X86Decoder.decode(code, 2, Cpu.CPU_8086);
        assertTrue(second instanceof Instr.Mnemo m
                        && m.mnemo().equals("MOV") && List.of("[DI]", "20h").equals(ops(m)),
                "tras JCXZ se esperaba MOV [DI],20h en el offset 2, obtenido: " + second);
        assertEquals(3, second.size());
        Instr third = X86Decoder.decode(code, 5, Cpu.CPU_8086);
        assertTrue(third instanceof Instr.Mnemo m && m.mnemo().equals("INC"),
                "tras MOV [DI],20h se esperaba INC DI en el offset 5, obtenido: " + third);
    }

    @Test
    @DisplayName("D-13: rel8 firmado negativo: E3 FC en offset 4 → JCXZ 0002h (retroceso)")
    void jcxzBackwardRel() {
        byte[] code = bytes("90 90 90 90 E3 FC");
        Instr in = X86Decoder.decode(code, 4, Cpu.CPU_8086);
        assertTrue(in instanceof Instr.Mnemo, "esperado JCXZ, obtenido: " + in);
        Instr.Mnemo m = (Instr.Mnemo) in;
        assertEquals("JCXZ", m.mnemo());
        assertEquals(List.of("0002h"), ops(m)); // destino = 4 + 2 - 4 = 2
    }

    @Test
    @DisplayName("TEST r/m, inme: F6 C0 01 → TEST AL,01h · F7 C0 34 12 → TEST AX,1234h")
    void testRmImm() {
        assertEquals(List.of("AL", "01h"), ops(mnemo("F6 C0 01")));
        assertEquals("TEST", mnemo("F6 C0 01").mnemo());
        assertEquals(List.of("AX", "1234h"), ops(mnemo("F7 C0 34 12")));
        assertEquals(List.of("[BP]", "41h"), ops(mnemo("F6 46 00 41"))); // [BP] (mod=01 rm=110)
    }

    @Test
    @DisplayName("ModR/M de 8 bits: 88 C0 → MOV AL,AL · 8A C1 → MOV AL,CL · 88 FB → MOV BL,BH")
    void byteModRmRegisters() {
        assertEquals("MOV", mnemo("88 C0").mnemo());
        assertEquals(List.of("AL", "AL"), ops(mnemo("88 C0")));
        assertEquals(List.of("AL", "CL"), ops(mnemo("8A C1")));
        assertEquals("MOV", mnemo("8A C1").mnemo());
        assertEquals(List.of("BL", "BH"), ops(mnemo("88 FB")));      // reg=7(BH), rm=3(BL)
        assertEquals("INC", mnemo("FE C0").mnemo());
        assertEquals(List.of("AL"), ops(mnemo("FE C0")));
        assertEquals(List.of("CL", "AL"), ops(mnemo("86 C1")));      // XCHG r/m8, r8
        assertEquals("XCHG", mnemo("86 C1").mnemo());
    }

    @Test
    @DisplayName("reg de byte AH/CH/DH/BH (8086): 88 C4→MOV AH,AL · FE C7→INC BH · 88 E5→MOV CH,AH · 8A E6→MOV AH,DH")
    void byteRegHigh() {
        // Los códigos 4-7 de 8 bits son AH/CH/DH/BH (válidos en 8086; la misma
        // codificación que el campo reg). SPL/BPL/SIL/DIL NO se codifican aquí.
        assertEquals("MOV", mnemo("88 C4").mnemo());
        assertEquals(List.of("AH", "AL"), ops(mnemo("88 C4")));   // MOV AH,AL (rm=4=AH, reg=0=AL)
        assertEquals("INC", mnemo("FE C7").mnemo());
        assertEquals(List.of("BH"), ops(mnemo("FE C7")));          // INC BH (rm=7=BH)
        assertEquals("MOV", mnemo("88 E5").mnemo());
        assertEquals(List.of("CH", "AH"), ops(mnemo("88 E5")));   // MOV CH,AH (rm=5=CH, reg=4=AH)
        assertEquals("MOV", mnemo("8A E6").mnemo());
        assertEquals(List.of("AH", "DH"), ops(mnemo("8A E6")));   // MOV AH,DH (reg=4=AH, rm=6=DH)
        // Misma codificación en 80186 (4-7 = AH/CH/DH/BH, no SPL/BPL/SIL/DIL)
        assertEquals(List.of("AH", "AL"), ops(mnemo186("88 C4")));
        assertEquals(List.of("CH", "AH"), ops(mnemo186("88 E5")));
    }

    @Test
    @DisplayName("GRP1 r/m,inme (80-83): mnemónico por campo reg · 80/82/83 inme8 · 81 inme16 · 83 C3 04→ADD BX,4")
    void grp1RmImm() {
        // 80: GRP1 Eb Ib (r/m8, inme8). C0=reg0(AL),rm0(AL) → ADD AL,5
        assertEquals("ADD", mnemo("80 C0 05").mnemo());
        assertEquals(List.of("AL", "05h"), ops(mnemo("80 C0 05")));
        // 81: GRP1 Ev Iv (r/m16, inme16). C0=reg0,r0 → ADD AX,3412h
        assertEquals("ADD", mnemo("81 C0 12 34").mnemo());
        assertEquals(List.of("AX", "3412h"), ops(mnemo("81 C0 12 34")));
        // 82: GRP1 Eb Ib. C1=reg0(AL),rm1(CL) → ADD CL,2
        assertEquals("ADD", mnemo("82 C1 02").mnemo());
        assertEquals(List.of("CL", "02h"), ops(mnemo("82 C1 02")));
        // 83: GRP1 Ev Ib (r/m16, inme8). C3=reg0(BX) → ADD BX,4 (prólogo MOONBUGS 0147)
        assertEquals("ADD", mnemo("83 C3 04").mnemo());
        assertEquals(List.of("BX", "04h"), ops(mnemo("83 C3 04")));
        // El mnemónico lo da el campo reg del ModR/M (no el opcode):
        //   reg1→OR (C8) · reg4→AND (E0) · reg6→XOR (F0) · reg7→CMP (F8)
        assertEquals("OR", mnemo("80 C8 02").mnemo());
        assertEquals(List.of("AL", "02h"), ops(mnemo("80 C8 02")));   // OR AL,2
        assertEquals("AND", mnemo("80 E0 02").mnemo());
        assertEquals("XOR", mnemo("80 F0 02").mnemo());
        assertEquals(List.of("AL", "02h"), ops(mnemo("80 F0 02")));   // XOR AL,2
        assertEquals("CMP", mnemo("80 F8 02").mnemo());
        assertEquals(List.of("AL", "02h"), ops(mnemo("80 F8 02")));   // CMP AL,2
    }

    @Test
    @DisplayName("ENTER/LEAVE (C8/C9): DB en 8086, válidas en 80186/V20")
    void enterLeaveGating() {
        expectDb("C8 08 00", Cpu.CPU_8086);
        expectDb("C9", Cpu.CPU_8086);
        var m = mnemo186("C8 08 00");
        assertEquals("ENTER", m.mnemo());
        assertEquals(List.of("08h", "00h"), ops(m));
        assertEquals("LEAVE", mnemo186("C9").mnemo());
        assertEquals("ENTER", decode("C8 08 00", Cpu.CPU_V20) instanceof Instr.Mnemo x ? x.mnemo() : "Db");
    }

    @Test
    @DisplayName("grupo 0F 80186+: SLDT/STR/LLDT/LTR, SLD, LAR/LSL, TSD, IMUL, MOVZX/MOVSX")
    void group0f186Plus() {
        // 0F 01 /0-3: SLDT/STR/LLDT/LTR (byte = reg<<3, rm=0) → DB en 8086
        expectDb("0F 01 00", Cpu.CPU_8086);
        expectDb("0F 01 08", Cpu.CPU_8086);
        assertEquals("SLDT", mnemo186("0F 01 00").mnemo());
        assertEquals(List.of("[BX+SI]"), ops(mnemo186("0F 01 00")));
        assertEquals("STR", mnemo186("0F 01 08").mnemo());   // reg=1, rm=0
        assertEquals("LLDT", mnemo186("0F 01 10").mnemo());   // reg=2, rm=0
        assertEquals("LTR", mnemo186("0F 01 18").mnemo());    // reg=3, rm=0
        // 0F 01 /4-7: CLI/STI/PUSHF/HLT
        assertEquals("CLI", mnemo186("0F 01 20").mnemo());    // reg=4
        assertEquals("STI", mnemo186("0F 01 28").mnemo());    // reg=5
        expectDb("0F 01 30", Cpu.CPU_8086);   // PUSHF (186+) → DB en 8086
        assertEquals("PUSHF", mnemo186("0F 01 30").mnemo());  // reg=6
        assertEquals("HLT", mnemo("0F 01 38").mnemo());       // reg=7
        // 0F 00: SLD r/m, inme8 (186+; r/m16 en modo 16 bits)
        expectDb("0F 00 C0 04", Cpu.CPU_8086);
        var sld = mnemo186("0F 00 C0 04");
        assertEquals("SLD", sld.mnemo());
        assertEquals(List.of("AX", "04h"), ops(sld));
        assertEquals(4, sld.size());
        // 0F 02/03: LAR/LSL (186+)
        expectDb("0F 02 11", Cpu.CPU_8086);
        assertEquals("LAR", mnemo186("0F 02 11").mnemo());
        assertEquals(List.of("DX", "[BX+DI]"), ops(mnemo186("0F 02 11"))); // reg=2, rm=1
        assertEquals("LSL", mnemo186("0F 03 C0").mnemo());
        assertEquals(List.of("AX", "AX"), ops(mnemo186("0F 03 C0")));      // LSL r16, m16
        // 0F 14: TSD (186+)
        expectDb("0F 14", Cpu.CPU_8086);
        assertEquals("TSD", mnemo186("0F 14").mnemo());
        // 0F AF: IMUL r16, r/m16 (186+)
        expectDb("0F AF 11", Cpu.CPU_8086);
        var imul = mnemo186("0F AF 11");
        assertEquals("IMUL", imul.mnemo());
        assertEquals(List.of("DX", "[BX+DI]"), ops(imul));                  // reg=2, rm=1
        // 0F B6/B7/BE/BF: MOVZX/MOVSX (186+)
        expectDb("0F B6 C0", Cpu.CPU_8086);
        assertEquals("MOVZX", mnemo186("0F B6 C0").mnemo());
        assertEquals(List.of("AX", "AL"), ops(mnemo186("0F B6 C0")));       // r/m8
        assertEquals("MOVZX", mnemo186("0F B7 00").mnemo());
        assertEquals(List.of("AX", "[BX+SI]"), ops(mnemo186("0F B7 00"))); // r/m16
        assertEquals("MOVSX", mnemo186("0F BE C0").mnemo());
        assertEquals("MOVSX", mnemo186("0F BF 01").mnemo());
        assertEquals(List.of("AX", "[BX+DI]"), ops(mnemo186("0F BF 01")));
    }

    @Test
    @DisplayName("opcode 0F no reconocido (0F FA) → DB (no excepción)")
    void unrecognized0fIsDb() {
        expectDb("0F FA", Cpu.CPU_8086);
        expectDb("0F FA", Cpu.CPU_80186);
    }

    @Test
    @DisplayName("instrucción truncada al final del buffer → DB (no excepción)")
    void truncatedInstructionIsDb() {
        Instr in = decode("B4", Cpu.CPU_8086);
        assertTrue(in instanceof Instr.Db, "esperado Db, obtenido: " + in);
        assertEquals(1, in.size());
    }

    @Test
    @DisplayName("raw y offset de la instrucción")
    void rawAndOffset() {
        var m = mnemo("B4 09");
        assertEquals(0, m.offset());
        assertEquals(2, m.size());
        assertEquals(2, m.raw().length);
        assertEquals((byte) 0xB4, m.raw()[0]);
        assertEquals((byte) 0x09, m.raw()[1]);
    }
}
