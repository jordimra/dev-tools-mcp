package com.example.mcp.x86;

import java.util.Arrays;
import java.util.List;

/**
 * Decodificador 16 bits (familia 8086/80186/V20) en Java puro.
 *
 * <p>Las instrucciones reconocidas producen {@link Instr.Mnemo}; un opcode no
 * reconocido (o reservado para la CPU objetivo) produce {@link Instr.Db}
 * (byte suelto) y NUNCA lanza una excepción: el recorrido continúa
 * (spec com-disasm «Opcode no reconocido»).
 *
 * <p>Cubre prefijos (ES/CS/SS/DS, REP/REPNE, LOCK), ModR/M de 16 bits
 * (sin SIB) y el conjunto común de instrucciones de 16 bits; el resto es DB.
 */
public final class X86Decoder {

    /** Registros de 16 bits en orden ModR/M. */
    public static final Operand.Reg AX = new Operand.Reg(0, "AX");
    public static final Operand.Reg CX = new Operand.Reg(1, "CX");
    public static final Operand.Reg DX = new Operand.Reg(2, "DX");
    public static final Operand.Reg BX = new Operand.Reg(3, "BX");
    public static final Operand.Reg SP = new Operand.Reg(4, "SP");
    public static final Operand.Reg BP = new Operand.Reg(5, "BP");
    public static final Operand.Reg SI = new Operand.Reg(6, "SI");
    public static final Operand.Reg DI = new Operand.Reg(7, "DI");

    /** Registros de 8 bits (bajo/alto). */
    public static final Operand.Reg AL = new Operand.Reg(0, "AL");
    public static final Operand.Reg CL = new Operand.Reg(1, "CL");
    public static final Operand.Reg DL = new Operand.Reg(2, "DL");
    public static final Operand.Reg BL = new Operand.Reg(3, "BL");
    public static final Operand.Reg AH = new Operand.Reg(4, "AH");
    public static final Operand.Reg CH = new Operand.Reg(5, "CH");
    public static final Operand.Reg DH = new Operand.Reg(6, "DH");
    public static final Operand.Reg BH = new Operand.Reg(7, "BH");

    /** Registros de segmento (operandos de PUSH/POP/MOV). */
    public static final Operand.Reg ES = new Operand.Reg(0, "ES");
    public static final Operand.Reg CS = new Operand.Reg(1, "CS");
    public static final Operand.Reg SS = new Operand.Reg(2, "SS");
    public static final Operand.Reg DS = new Operand.Reg(3, "DS");

    /** Bajos de SP/BP/SI/DI (80186 y posteriores; no existen en 8086). */
    public static final Operand.Reg SPL = new Operand.Reg(4, "SPL");
    public static final Operand.Reg BPL = new Operand.Reg(5, "BPL");
    public static final Operand.Reg SIL = new Operand.Reg(6, "SIL");
    public static final Operand.Reg DIL = new Operand.Reg(7, "DIL");

    private static final Operand.Reg[] REGS16 = {AX, CX, DX, BX, SP, BP, SI, DI};
    private static final Operand.Reg[] REGS8 = {AL, CL, DL, BL, AH, CH, DH, BH};

    /** Mnemónicos de las 8 familias aritméticas/lógicas (índice op/8). */
    private static final String[] AL_MNEMOS = {"ADD", "OR", "ADC", "SBB", "AND", "SUB", "XOR", "CMP"};

    /** Mnemónicos de Jcc (índice op - 0x70). */
    private static final String[] JCC_MNEMOS = {
        "JO", "JNO", "JB", "JAE", "JE", "JNE", "JBE", "JA",
        "JS", "JNS", "JP", "JNP", "JL", "JGE", "JLE", "JG"
    };

    private X86Decoder() {}

    /**
     * Decodifica la instrucción en {@code code[pos]} para la cpu indicada.
     *
     * @throws IndexOutOfBoundsException si pos está fuera de code (el llamador debe acotar)
     */
    public static Instr decode(byte[] code, int pos, Cpu cpu) {
        int p = pos;
        var prefixes = new java.util.ArrayList<String>();

        // Prefijos repetibles: segmento, REP/REPNE, LOCK
        while (p < code.length) {
            String pf = switch (code[p] & 0xFF) {
                case 0x26 -> "ES";
                case 0x2E -> "CS";
                case 0x36 -> "SS";
                case 0x3E -> "DS";
                case 0xF0 -> "LOCK";
                case 0xF2 -> "REPNE";
                case 0xF3 -> "REP";
                default -> null;
            };
            if (pf == null) break;
            prefixes.add(pf);
            p++;
        }

        if (p >= code.length) {
            return new Instr.Db(pos, code[pos]); // solo prefijos al final: byte suelto
        }

        int op = code[p] & 0xFF;
        p++;
        return decodeOpcode(code, p, op, cpu, prefixes, pos);
    }

    private static Instr decodeOpcode(byte[] code, int p, int op, Cpu cpu,
                                      List<String> prefixes, int start) {
        return switch (op) {
            case 0x90 -> instr(code, start, 1, "NOP", List.of(), prefixes);

            case 0x50, 0x51, 0x52, 0x53, 0x54, 0x55, 0x56, 0x57 ->
                instr(code, start, 1, "PUSH", List.of(REGS16[op - 0x50]), prefixes);
            case 0x58, 0x59, 0x5A, 0x5B, 0x5C, 0x5D, 0x5E, 0x5F ->
                instr(code, start, 1, "POP", List.of(REGS16[op - 0x58]), prefixes);

            // INC/DEC r16 (40-4F; mapa 8086: 40-47 INC, 48-4F DEC)
            case 0x40, 0x41, 0x42, 0x43, 0x44, 0x45, 0x46, 0x47 ->
                instr(code, start, 1, "INC", List.of(REGS16[op - 0x40]), prefixes);
            case 0x48, 0x49, 0x4A, 0x4B, 0x4C, 0x4D, 0x4E, 0x4F ->
                instr(code, start, 1, "DEC", List.of(REGS16[op - 0x48]), prefixes);

            case 0xB0, 0xB1, 0xB2, 0xB3, 0xB4, 0xB5, 0xB6, 0xB7 ->
                regImm8(code, p, "MOV", REGS8[op - 0xB0], prefixes, start);
            case 0xB8, 0xB9, 0xBA, 0xBB, 0xBC, 0xBD, 0xBE, 0xBF ->
                regImm16(code, p, "MOV", REGS16[op - 0xB8], prefixes, start);

            case 0x04, 0x0C, 0x14, 0x1C, 0x24, 0x2C, 0x34, 0x3C ->
                alImm8(code, p, AL_MNEMOS[op / 8], prefixes, start);
            case 0x05, 0x0D, 0x15, 0x1D, 0x25, 0x2D, 0x35, 0x3D ->
                axImm16(code, p, AL_MNEMOS[op / 8], prefixes, start);

            // --- Aritmética/lógica r/m + r (00-3B; 8 grupos) ---
            case 0x00, 0x01, 0x02, 0x03,
                 0x08, 0x09, 0x0A, 0x0B,
                 0x10, 0x11, 0x12, 0x13,
                 0x18, 0x19, 0x1A, 0x1B,
                 0x20, 0x21, 0x22, 0x23,
                 0x28, 0x29, 0x2A, 0x2B,
                 0x30, 0x31, 0x32, 0x33,
                 0x38, 0x39, 0x3A, 0x3B ->
                arithModrm(code, p, op, cpu, prefixes, start);

            case 0xCC -> instr(code, start, 1, "INT", List.of(new Operand.Imm(3, 8)), prefixes);
            case 0xCD -> intImm8(code, p, prefixes, start);

            // --- Saltos y llamadas (destino absoluto calculado) ---
            case 0x70, 0x71, 0x72, 0x73, 0x74, 0x75, 0x76, 0x77,
                 0x78, 0x79, 0x7A, 0x7B, 0x7C, 0x7D, 0x7E, 0x7F ->
                jccRel8(code, p, JCC_MNEMOS[op - 0x70], prefixes, start);
            case 0xEB -> relTarget(code, p, 1, "JMP", prefixes, start);
            case 0xE9 -> relTarget(code, p, 2, "JMP", prefixes, start);
            case 0xE8 -> relTarget(code, p, 2, "CALL", prefixes, start);
            case 0xEA -> absM16(code, p, "JMP", prefixes, start);
            case 0x9A -> absM16(code, p, "CALL", prefixes, start);
            case 0xC3 -> instr(code, start, 1, "RET", List.of(), prefixes);
            case 0xCA -> instr(code, start, 1, "RETF", List.of(), prefixes);
            case 0xCE -> instr(code, start, 1, "RETF", List.of(), prefixes);
            case 0xCF -> instr(code, start, 1, "IRET", List.of(), prefixes);
            case 0xC2 -> retImm16(code, p, "RET", prefixes, start);
            case 0xC5 -> retImm16(code, p, "RETF", prefixes, start);
            case 0xDC -> instr(code, start, 1, "XLAT", List.of(), prefixes);

            // --- Instrucciones de cadena (operandos implícitos) ---
            case 0xA4 -> instr(code, start, 1, "MOVSB", List.of(), prefixes);
            case 0xA5 -> instr(code, start, 1, "MOVSW", List.of(), prefixes);
            case 0xA6 -> instr(code, start, 1, "CMPSB", List.of(), prefixes);
            case 0xA7 -> instr(code, start, 1, "CMPSW", List.of(), prefixes);
            case 0xAA -> instr(code, start, 1, "STOSB", List.of(), prefixes);
            case 0xAB -> instr(code, start, 1, "STOSW", List.of(), prefixes);
            case 0xAC -> instr(code, start, 1, "LODSB", List.of(), prefixes);
            case 0xAD -> instr(code, start, 1, "LODSW", List.of(), prefixes);
            case 0xAE -> instr(code, start, 1, "SCASB", List.of(), prefixes);
            case 0xAF -> instr(code, start, 1, "SCASW", List.of(), prefixes);
            case 0xC8 -> cpu.is186Plus()
                    ? enter(code, p, prefixes, start)
                    : new Instr.Db(start, code[start]);
            case 0xC9 -> cpu.is186Plus()
                    ? instr(code, start, 1, "LEAVE", List.of(), prefixes)
                    : new Instr.Db(start, code[start]);

            // --- PUSH/POP de segmento: 06/07/0E/16/17/27 válidos en 8086 (D-14) ---
            case 0x06 -> instr(code, start, 1, "PUSH ES", List.of(), prefixes);
            case 0x07 -> instr(code, start, 1, "POP ES", List.of(), prefixes);
            case 0x17 -> instr(code, start, 1, "POP SS", List.of(), prefixes);
            case 0x27 -> instr(code, start, 1, "POP DS", List.of(), prefixes);
            // 0E/16 válidos en 8086 (PUSH CS / PUSH DS); PUSH SS no existe
            // como opcode en x86 (antes se mostraban con mnemónicos intercambiados)
            case 0x0E -> instr(code, start, 1, "PUSH CS", List.of(), prefixes);
            case 0x16 -> instr(code, start, 1, "PUSH DS", List.of(), prefixes);
            case 0x9C -> instr(code, start, 1, "PUSHF", List.of(), prefixes);
            case 0x9D -> instr(code, start, 1, "POPF", List.of(), prefixes);
            // --- PUSH/IMUL 60-6B: 80186+ (en 8086 undefined → DB) ---
            case 0x60 -> cpu.is186Plus() ? instr(code, start, 1, "PUSHA", List.of(), prefixes) : new Instr.Db(start, code[start]);
            case 0x61 -> cpu.is186Plus() ? instr(code, start, 1, "POPA", List.of(), prefixes) : new Instr.Db(start, code[start]);
            case 0x62 -> cpu.is186Plus() ? instr(code, start, 1, "PUSH", List.of(ES), prefixes) : new Instr.Db(start, code[start]);
            case 0x63, 0x64, 0x65, 0x66, 0x67 ->
                    cpu.is186Plus() ? instr(code, start, 1, "PUSH", List.of(REGS16[op - 0x63]), prefixes) : new Instr.Db(start, code[start]);
            case 0x68 -> cpu.is186Plus() ? pushImm16(code, p, prefixes, start) : new Instr.Db(start, code[start]);
            case 0x69 -> cpu.is186Plus() ? modrm2rev(code, p, "IMUL", false, cpu, prefixes, start) : new Instr.Db(start, code[start]);
            case 0x6A -> cpu.is186Plus() ? pushImm8(code, p, prefixes, start) : new Instr.Db(start, code[start]);
            case 0x6B -> cpu.is186Plus() ? modrm2rev(code, p, "IMUL", true, cpu, prefixes, start) : new Instr.Db(start, code[start]);

            // --- XCHG AX,reg / conversión / banderas ---
            case 0x91 -> instr(code, start, 1, "XCHG", List.of(AX, CX), prefixes);
            case 0x92 -> instr(code, start, 1, "XCHG", List.of(AX, DX), prefixes);
            case 0x93 -> instr(code, start, 1, "XCHG", List.of(AX, BX), prefixes);
            case 0x94 -> instr(code, start, 1, "XCHG", List.of(AX, SP), prefixes);
            case 0x95 -> instr(code, start, 1, "XCHG", List.of(AX, BP), prefixes);
            case 0x96 -> instr(code, start, 1, "XCHG", List.of(AX, SI), prefixes);
            case 0x97 -> instr(code, start, 1, "XCHG", List.of(AX, DI), prefixes);
            case 0x98 -> instr(code, start, 1, "CBW", List.of(), prefixes);
            case 0x99 -> instr(code, start, 1, "CWD", List.of(), prefixes);
            case 0x9B -> instr(code, start, 1, "FWAIT", List.of(), prefixes);
            case 0x9E -> instr(code, start, 1, "SAHF", List.of(), prefixes);
            case 0x9F -> instr(code, start, 1, "LAHF", List.of(), prefixes);
            case 0xD8 -> instr(code, start, 1, "DAA", List.of(), prefixes);
            case 0xD9 -> instr(code, start, 1, "DAS", List.of(), prefixes);
            case 0xDA -> instr(code, start, 1, "AAA", List.of(), prefixes);
            case 0xDB -> instr(code, start, 1, "AAS", List.of(), prefixes);

            // --- LOOP / IN / OUT / banderas / TEST r/m,imm ---
            case 0xE0 -> relTarget(code, p, 1, "LOOPNE", prefixes, start);
            case 0xE1 -> relTarget(code, p, 1, "LOOPE", prefixes, start);
            case 0xE2 -> relTarget(code, p, 1, "LOOP", prefixes, start);
            case 0xE3 -> relTarget(code, p, 1, "JCXZ", prefixes, start); // D-13: E3 consume rel8 (2 bytes)
            case 0xE4 -> inImm8(code, p, AL, prefixes, start);
            case 0xE5 -> inImm8(code, p, AX, prefixes, start);
            case 0xE6 -> outImm8(code, p, AL, prefixes, start);
            case 0xE7 -> outImm8(code, p, AX, prefixes, start);
            case 0xEC -> instr(code, start, 1, "IN", List.of(AL, DX), prefixes);
            case 0xED -> instr(code, start, 1, "IN", List.of(AX, DX), prefixes);
            case 0xEE -> instr(code, start, 1, "OUT", List.of(DX, AL), prefixes);
            case 0xEF -> instr(code, start, 1, "OUT", List.of(DX, AX), prefixes);
            case 0xF5 -> instr(code, start, 1, "CMC", List.of(), prefixes);
            case 0xF6, 0xF7 -> testImmModrm(code, p, op, cpu, prefixes, start);
            case 0xF8 -> instr(code, start, 1, "CLC", List.of(), prefixes);
            case 0xF9 -> instr(code, start, 1, "STC", List.of(), prefixes);
            case 0xFA -> instr(code, start, 1, "CLD", List.of(), prefixes);
            case 0xFB -> instr(code, start, 1, "STD", List.of(), prefixes);
            case 0xFC -> instr(code, start, 1, "CLI", List.of(), prefixes);
            case 0xFD -> instr(code, start, 1, "STI", List.of(), prefixes);

            // --- Con ModR/M (16 bits, sin SIB) ---
            case 0x84 -> modrm2(code, p, "TEST", true, cpu, prefixes, start);
            case 0x85 -> modrm2(code, p, "TEST", false, cpu, prefixes, start);
            case 0x86 -> modrm2(code, p, "XCHG", true, cpu, prefixes, start);
            case 0x87 -> modrm2(code, p, "XCHG", false, cpu, prefixes, start);
            case 0x88 -> modrm2(code, p, "MOV", true, cpu, prefixes, start);
            case 0x89 -> modrm2(code, p, "MOV", false, cpu, prefixes, start);
            case 0x8A -> modrm2rev(code, p, "MOV", true, cpu, prefixes, start);
            case 0x8B -> modrm2rev(code, p, "MOV", false, cpu, prefixes, start);
            case 0x8C -> movRmSreg(code, p, cpu, prefixes, start);   // MOV r/m16, Sreg
            case 0x8D -> lea(code, p, cpu, prefixes, start);
            case 0x8E -> movSregRm(code, p, cpu, prefixes, start);  // MOV Sreg, r/m16
            case 0x8F -> popRm16(code, p, cpu, prefixes, start);    // POP r/m16 (/0)
            case 0xA8 -> alImm8(code, p, "TEST", prefixes, start);  // TEST AL, inme8
            case 0xA9 -> axImm16(code, p, "TEST", prefixes, start); // TEST AX, inme16
            case 0xA0 -> movM16Al(code, p, false, false, prefixes, start);
            case 0xA1 -> movM16Al(code, p, true, false, prefixes, start);
            case 0xA2 -> movM16Al(code, p, false, true, prefixes, start);
            case 0xA3 -> movM16Al(code, p, true, true, prefixes, start);
            case 0xC0, 0xC1, 0xC6, 0xC7 -> modrmImm(code, p, op, cpu, prefixes, start);
            case 0x80, 0x81, 0x82, 0x83 -> grp1(code, p, op, cpu, prefixes, start);
            case 0xFE, 0xFF -> feff(code, p, op, cpu, prefixes, start);
            case 0xD0, 0xD1, 0xD2, 0xD3 -> shifts(code, p, op, cpu, prefixes, start);
            case 0xD4 -> instr(code, start, 1, "RAL", List.of(), prefixes);
            case 0xD5 -> instr(code, start, 1, "RAR", List.of(), prefixes);

            case 0x0F -> decode0F(code, p, cpu, prefixes, start);

            default -> new Instr.Db(start, code[start]);
        };
    }

    // ------------------------------------------------------------------
    // Opcodes de dos bytes (0F xx)
    // ------------------------------------------------------------------

    private static Instr decode0F(byte[] code, int p, Cpu cpu,
                                  List<String> prefixes, int start) {
        if (p >= code.length) return new Instr.Db(start, code[start]);
        int op2 = code[p] & 0xFF;
        p++;

        // 0F 01 grupo: /0-3 SLDT/STR/LLDT/LTR (186+) · /4 CLI · /5 STI · /6 PUSHF (186+) · /7 HLT
        if (op2 == 0x01) {
            if (p >= code.length) return new Instr.Db(start, code[start]);
            int reg = ((code[p] & 0xFF) >> 3) & 7;
            if (reg <= 3) {
                if (!cpu.is186Plus()) return new Instr.Db(start, code[start]);
                ModRm m = modrm(code, p, true, cpu);
                if (m == null) return new Instr.Db(start, code[start]);
                String mn = new String[]{"SLDT", "STR", "LLDT", "LTR"}[reg];
                return instr(code, start, m.nextPos() - start, mn, List.of(m.rm()), prefixes);
            }
            return switch (reg) {
                case 4 -> instr(code, start, 3, "CLI", List.of(), prefixes);
                case 5 -> instr(code, start, 3, "STI", List.of(), prefixes);
                case 6 -> cpu.is186Plus()
                        ? instr(code, start, 3, "PUSHF", List.of(), prefixes)
                        : new Instr.Db(start, code[start]);
                case 7 -> instr(code, start, 3, "HLT", List.of(), prefixes);
                default -> new Instr.Db(start, code[start]);
            };
        }

        // 0F 00: SLD r/m, inme8 (186+)
        if (op2 == 0x00) {
            if (!cpu.is186Plus()) return new Instr.Db(start, code[start]);
            ModRm m = modrm(code, p, true, cpu);
            if (m == null || m.nextPos() >= code.length) return new Instr.Db(start, code[start]);
            return instr(code, start, m.nextPos() + 1 - start, "SLD",
                    List.of(m.rm(), new Operand.Imm(code[m.nextPos()] & 0xFF, 8)), prefixes);
        }

        // 0F 02/03: LAR/LSL (186+)
        if (op2 == 0x02 || op2 == 0x03) {
            if (!cpu.is186Plus()) return new Instr.Db(start, code[start]);
            ModRm m = modrm(code, p, true, cpu);
            if (m == null) return new Instr.Db(start, code[start]);
            String mn = op2 == 0x02 ? "LAR" : "LSL";
            return instr(code, start, m.nextPos() - start, mn,
                    List.of(REGS16[m.reg()], m.rm()), prefixes);
        }

        // 0F 14: TSD (186+)
        if (op2 == 0x14) {
            if (!cpu.is186Plus()) return new Instr.Db(start, code[start]);
            return instr(code, start, 2, "TSD", List.of(), prefixes);
        }

        // 0F AF: IMUL r16, r/m16 (186+)
        if (op2 == 0xAF) {
            if (!cpu.is186Plus()) return new Instr.Db(start, code[start]);
            ModRm m = modrm(code, p, true, cpu);
            if (m == null) return new Instr.Db(start, code[start]);
            return instr(code, start, m.nextPos() - start, "IMUL",
                    List.of(REGS16[m.reg()], m.rm()), prefixes);
        }

        // 0F B6/B7/BE/BF: MOVZX/MOVSX r16, r/m (186+)
        if (op2 == 0xB6 || op2 == 0xB7 || op2 == 0xBE || op2 == 0xBF) {
            if (!cpu.is186Plus()) return new Instr.Db(start, code[start]);
            // B6/BE: r/m8 · B7/BF: r/m16 (el reg es siempre r16)
            boolean wide = (op2 == 0xB7 || op2 == 0xBF);
            ModRm m = modrm(code, p, wide, cpu);
            if (m == null) return new Instr.Db(start, code[start]);
            String mn = (op2 == 0xB6 || op2 == 0xB7) ? "MOVZX" : "MOVSX";
            return instr(code, start, m.nextPos() - start, mn,
                    List.of(REGS16[m.reg()], m.rm()), prefixes);
        }

        // 0F B0/B1: MOV Sreg, r16 / MOV r16, Sreg (8086)
        if (op2 == 0xB0 || op2 == 0xB1) {
            ModRm m = modrm(code, p, true, cpu);
            if (m == null || m.reg() > 3) return new Instr.Db(start, code[start]);
            if (!(m.rm() instanceof Operand.Reg r)) return new Instr.Db(start, code[start]);
            Operand.Reg sreg = new Operand.Reg[]{ES, CS, SS, DS}[m.reg()];
            List<Operand> ops = (op2 == 0xB0)
                    ? List.of(sreg, r)   // MOV Sreg, r16
                    : List.of(r, sreg);  // MOV r16, Sreg
            return instr(code, start, m.nextPos() - start, "MOV", ops, prefixes);
        }

        return new Instr.Db(start, code[start]);
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private static Instr instr(byte[] code, int start, int size, String mnemo,
                               List<Operand> operands, List<String> prefixes) {
        return new Instr.Mnemo(mnemo, operands, prefixes, start, size,
                Arrays.copyOfRange(code, start, start + size));
    }

    private static Instr regImm8(byte[] code, int p, String mnemo, Operand.Reg reg,
                                 List<String> prefixes, int start) {
        if (p >= code.length) return new Instr.Db(start, code[start]);
        return instr(code, start, 2, mnemo,
                List.of(reg, new Operand.Imm(code[p] & 0xFF, 8)), prefixes);
    }

    private static Instr regImm16(byte[] code, int p, String mnemo, Operand.Reg reg,
                                  List<String> prefixes, int start) {
        if (p + 1 >= code.length) return new Instr.Db(start, code[start]);
        return instr(code, start, 3, mnemo,
                List.of(reg, new Operand.Imm((code[p] & 0xFF) | ((code[p + 1] & 0xFF) << 8), 16)), prefixes);
    }

    private static Instr alImm8(byte[] code, int p, String mnemo, List<String> prefixes, int start) {
        return regImm8(code, p, mnemo, AL, prefixes, start);
    }

    private static Instr axImm16(byte[] code, int p, String mnemo, List<String> prefixes, int start) {
        return regImm16(code, p, mnemo, AX, prefixes, start);
    }

    private static Instr intImm8(byte[] code, int p, List<String> prefixes, int start) {
        if (p >= code.length) return new Instr.Db(start, code[start]);
        return instr(code, start, 2, "INT",
                List.of(new Operand.Imm(code[p] & 0xFF, 8)), prefixes);
    }

    /** PUSH inme16 (68; 80186+): un único operando inmediato. */
    private static Instr pushImm16(byte[] code, int p, List<String> prefixes, int start) {
        if (p + 1 >= code.length) return new Instr.Db(start, code[start]);
        return instr(code, start, 3, "PUSH",
                List.of(new Operand.Imm((code[p] & 0xFF) | ((code[p + 1] & 0xFF) << 8), 16)), prefixes);
    }

    /** PUSH inme8 (6A; 80186+): un único operando inmediato. */
    private static Instr pushImm8(byte[] code, int p, List<String> prefixes, int start) {
        if (p >= code.length) return new Instr.Db(start, code[start]);
        return instr(code, start, 2, "PUSH",
                List.of(new Operand.Imm(code[p] & 0xFF, 8)), prefixes);
    }

    // ------------------------------------------------------------------
    // Saltos y llamadas
    // ------------------------------------------------------------------

    private static Instr jccRel8(byte[] code, int p, String mnemo,
                                 List<String> prefixes, int start) {
        return relTarget(code, p, 1, mnemo, prefixes, start);
    }

    /**
     * Salto/llamada relativa (rel8 o rel16): el operando devuelto es el
     * DESTINO = fin de instrucción + desplazamiento, como offset 0-based dentro
     * del buffer, marcado {@code relative} (la capa de listado lo rebasa a
     * origin; CfgBuilder lo consume como offset interno — design D-07).
     */
    private static Instr relTarget(byte[] code, int p, int immLen, String mnemo,
                                   List<String> prefixes, int start) {
        if (p + immLen > code.length) return new Instr.Db(start, code[start]);
        int rel;
        if (immLen == 1) {
            rel = (int) (byte) code[p];
        } else {
            rel = (short) ((code[p] & 0xFF) | ((code[p + 1] & 0xFF) << 8));
        }
        int target = (p + immLen) + rel;
        if (target < 0 || target > 0xFFFF) return new Instr.Db(start, code[start]);
        // relative=true: la capa de listado rebasa a origin (design D-07);
        // CfgBuilder consume el valor 0-based sin cambios.
        return instr(code, start, p + immLen - start, mnemo,
                List.of(new Operand.Imm(target & 0xFFFF, 16, true)), prefixes);
    }

    /** Salto/llamada a dirección absoluta de 16 bits (EA/9A). */
    private static Instr absM16(byte[] code, int p, String mnemo,
                                List<String> prefixes, int start) {
        if (p + 2 > code.length) return new Instr.Db(start, code[start]);
        int disp = (code[p] & 0xFF) | ((code[p + 1] & 0xFF) << 8);
        return instr(code, start, p + 2 - start, mnemo,
                List.of(new Operand.Imm(disp, 16)), prefixes);
    }

    /** RET/RETF con desplazamiento (C2/C5). */
    private static Instr retImm16(byte[] code, int p, String mnemo,
                                  List<String> prefixes, int start) {
        if (p + 2 > code.length) return new Instr.Db(start, code[start]);
        int disp = (code[p] & 0xFF) | ((code[p + 1] & 0xFF) << 8);
        return instr(code, start, p + 2 - start, mnemo,
                List.of(new Operand.Imm(disp, 16)), prefixes);
    }

    /** ENTER imm8, imm8 (C8) — 80186 y posteriores. */
    private static Instr enter(byte[] code, int p, List<String> prefixes, int start) {
        if (p + 2 > code.length) return new Instr.Db(start, code[start]);
        return instr(code, start, p + 2 - start, "ENTER",
                List.of(new Operand.Imm(code[p] & 0xFF, 8), new Operand.Imm(code[p + 1] & 0xFF, 8)), prefixes);
    }

    /** IN AL/AX, inme8 (E4/E5). */
    private static Instr inImm8(byte[] code, int p, Operand.Reg reg, List<String> prefixes, int start) {
        if (p >= code.length) return new Instr.Db(start, code[start]);
        return instr(code, start, 2, "IN",
                List.of(reg, new Operand.Imm(code[p] & 0xFF, 8)), prefixes);
    }

    /** OUT inme8, AL/AX (E6/E7). */
    private static Instr outImm8(byte[] code, int p, Operand.Reg reg, List<String> prefixes, int start) {
        if (p >= code.length) return new Instr.Db(start, code[start]);
        return instr(code, start, 2, "OUT",
                List.of(new Operand.Imm(code[p] & 0xFF, 8), reg), prefixes);
    }

    /** TEST r/m, inme: F6 (8 bits) y F7 (16 bits). */
    private static Instr testImmModrm(byte[] code, int p, int op, Cpu cpu,
                                      List<String> prefixes, int start) {
        boolean wide = op == 0xF7;
        ModRm m = modrm(code, p, wide, cpu);
        if (m == null) return new Instr.Db(start, code[start]);
        int immPos = m.nextPos();
        if (immPos + (wide ? 2 : 1) > code.length) return new Instr.Db(start, code[start]);
        long imm = wide
                ? (code[immPos] & 0xFF) | ((code[immPos + 1] & 0xFF) << 8)
                : code[immPos] & 0xFF;
        return instr(code, start, immPos + (wide ? 2 : 1) - start, "TEST",
                List.of(m.rm(), new Operand.Imm(imm, wide ? 16 : 8)), prefixes);
    }

    // ------------------------------------------------------------------
    // ModR/M (16 bits)
    // ------------------------------------------------------------------

    /** Resultado del ModR/M: operando r/m, campo reg y nueva posición. */
    private record ModRm(Operand rm, int reg, int nextPos) {}

    private static final String[] SHIFT_MNEMOS = {"ROL", "ROR", "RCL", "RCR", "SHL", "SHR", "SAL", "SAR"};

    /**
     * Parsea un ModR/M en 16 bits (8 modos de direccionamiento).
     *
     * <p>En mod=11 el r/m es un registro: de 16 bits si {@code wide}, o de 8
     * bits si no (AL/CL/DL/BL/AH/CH/DH/BH, códigos 0-7; válidos en 8086 y
     * posteriores — el mismo campo {@code reg} usa esta codificación).
     *
     * @return null si la instrucción queda truncada (→ el llamador devuelve Db)
     */
    private static ModRm modrm(byte[] code, int p, boolean wide, Cpu cpu) {
        if (p >= code.length) return null;
        int b = code[p] & 0xFF;
        int mod = (b >> 6) & 3;
        int reg = (b >> 3) & 7;
        int rm = b & 7;
        if (mod == 3) {
            if (wide) {
                return new ModRm(REGS16[rm], reg, p + 1);
            }
            // 8 bits: AL/CL/DL/BL/AH/CH/DH/BH (0-7); SPL/BPL/SIL/DIL NO se
            // codifican aquí (los códigos 4-7 son AH/CH/DH/BH también en 80186+).
            return new ModRm(REGS8[rm], reg, p + 1);
        }
        // ModR/M 16 bits (tabla Intel 8086, spec com-disasm «Decodificación ModR/M de 16 bits»):
        //   mod=00: 000 [BX+SI] · 001 [BX+DI] · 010 [BP+SI] · 011 [BP+DI]
        //           100 [SI] · 101 [DI] · 110 [disp16] · 111 [BX]
        //   mod=01: pares base+index con disp8 · 100 [SI]+d8 · 101 [DI]+d8 · 110 [BP]+d8 · 111 [BX]+d8
        //   mod=10: pares base+index con disp16 · 100 [SI]+d16 · 101 [DI]+d16 · 110 [BP]+d16 · 111 [BX]+d16
        int extra = (mod == 1) ? 1 : (mod == 2) ? 2 : (rm == 6) ? 2 : 0;
        if (p + 1 + extra > code.length) return null;

        int disp = 0;
        if (mod == 1) {
            disp = (int) (byte) code[p + 1]; // sign-extended
        } else if (mod == 2 || (mod == 0 && rm == 6)) {
            disp = (code[p + 1] & 0xFF) | ((code[p + 2] & 0xFF) << 8);
        }
        Operand.Reg base = null, index = null;
        if (mod == 0) {
            switch (rm) {
                case 0 -> { base = BX; index = SI; }
                case 1 -> { base = BX; index = DI; }
                case 2 -> { base = BP; index = SI; }
                case 3 -> { base = BP; index = DI; }
                case 4 -> base = SI;
                case 5 -> base = DI;
                case 6 -> { /* [disp16]: base e index null */ }
                case 7 -> base = BX;
            }
        } else {
            switch (rm) {
                case 0 -> { base = BX; index = SI; }
                case 1 -> { base = BX; index = DI; }
                case 2 -> { base = BP; index = SI; }
                case 3 -> { base = BP; index = DI; }
                case 4 -> base = SI;
                case 5 -> base = DI;
                case 6 -> base = BP;
                case 7 -> base = BX;
            }
        }
        return new ModRm(new Operand.Mem(base, index, disp), reg, p + 1 + extra);
    }

    /** {mnemo} r/m, reg (p. ej. MOV r/m16, r16 o MOV r/m8, r8). */
    private static Instr modrm2(byte[] code, int p, String mnemo, boolean byteOp,
                                Cpu cpu, List<String> prefixes, int start) {
        ModRm m = modrm(code, p, !byteOp, cpu);
        if (m == null) return new Instr.Db(start, code[start]);
        var ops = new java.util.ArrayList<Operand>();
        ops.add(m.rm());
        ops.add(byteOp ? REGS8[m.reg()] : REGS16[m.reg()]);
        return instr(code, start, m.nextPos() - start, mnemo, ops, prefixes);
    }

    /** {mnemo} reg, r/m (p. ej. MOV r16, r/m16 o MOV r8, r/m8). */
    private static Instr modrm2rev(byte[] code, int p, String mnemo, boolean byteOp,
                                   Cpu cpu, List<String> prefixes, int start) {
        ModRm m = modrm(code, p, !byteOp, cpu);
        if (m == null) return new Instr.Db(start, code[start]);
        var ops = new java.util.ArrayList<Operand>();
        ops.add(byteOp ? REGS8[m.reg()] : REGS16[m.reg()]);
        ops.add(m.rm());
        return instr(code, start, m.nextPos() - start, mnemo, ops, prefixes);
    }

    private static Instr lea(byte[] code, int p, Cpu cpu, List<String> prefixes, int start) {
        ModRm m = modrm(code, p, true, cpu);
        if (m == null) return new Instr.Db(start, code[start]);
        return instr(code, start, m.nextPos() - start, "LEA",
                List.of(REGS16[m.reg()], m.rm()), prefixes);
    }

    /**
     * Aritmética/lógica r/m + r (00-3B). El mnemónico lo da {@code op/8};
     * 8/16 bits por {@code op&1} (0=8, 1=16); el destino por {@code op&2}
     * (0=r/m es destino: {@code mnemo r/m, reg}; 1=reg es destino: {@code mnemo reg, r/m}).
     * Verificado contra el mapa 8086 (Intel SDM Apéndice A): 00/08/10/18/20/28/30/38
     * → r/m,reg 8-bit; 01/09/11/19/21/29/31/39 → r/m,reg 16-bit;
     * 02/0A/12/1A/22/2A/32/3A → reg,r/m 8-bit; 03/0B/13/1B/23/2B/33/3B → reg,r/m 16-bit.
     */
    private static Instr arithModrm(byte[] code, int p, int op, Cpu cpu,
                                    List<String> prefixes, int start) {
        boolean wide = (op & 1) != 0;      // bit0: 0=8 bits, 1=16 bits
        ModRm m = modrm(code, p, wide, cpu);
        if (m == null) return new Instr.Db(start, code[start]);
        Operand.Reg reg = wide ? REGS16[m.reg()] : REGS8[m.reg()];
        String mnemo = AL_MNEMOS[op / 8];
        List<Operand> ops = (op & 2) == 0
                ? List.of(m.rm(), reg)     // bit1=0: r/m es destino (r/m, reg)
                : List.of(reg, m.rm());    // bit1=1: reg es destino (reg, r/m)
        return instr(code, start, m.nextPos() - start, mnemo, ops, prefixes);
    }

    /** 8C /r: MOV r/m16, Sreg (reg = origen: ES/CS/SS/DS; reg 4-7 inválido → Db). */
    private static Instr movRmSreg(byte[] code, int p, Cpu cpu,
                                   List<String> prefixes, int start) {
        ModRm m = modrm(code, p, true, cpu);
        if (m == null || m.reg() > 3) return new Instr.Db(start, code[start]);
        Operand.Reg sreg = new Operand.Reg[]{ES, CS, SS, DS}[m.reg()];
        return instr(code, start, m.nextPos() - start, "MOV",
                List.of(m.rm(), sreg), prefixes);
    }

    /** 8E /r: MOV Sreg, r/m16 (reg = destino: ES/CS/SS/DS). */
    private static Instr movSregRm(byte[] code, int p, Cpu cpu,
                                   List<String> prefixes, int start) {
        ModRm m = modrm(code, p, true, cpu);
        if (m == null || m.reg() > 3) return new Instr.Db(start, code[start]);
        Operand.Reg sreg = new Operand.Reg[]{ES, CS, SS, DS}[m.reg()];
        return instr(code, start, m.nextPos() - start, "MOV",
                List.of(sreg, m.rm()), prefixes);
    }

    /** 8F /0: POP r/m16 (los subopcodes /1-7 no existen en 8086). */
    private static Instr popRm16(byte[] code, int p, Cpu cpu,
                                 List<String> prefixes, int start) {
        ModRm m = modrm(code, p, true, cpu);
        if (m == null || m.reg() != 0) return new Instr.Db(start, code[start]);
        return instr(code, start, m.nextPos() - start, "POP",
                List.of(m.rm()), prefixes);
    }

    /** MOV AL/AX, m16 y MOV m16, AL/AX (desplazamiento directo de 16 bits). */
    private static Instr movM16Al(byte[] code, int p, boolean wide, boolean toMem,
                                  List<String> prefixes, int start) {
        if (p + 2 > code.length) return new Instr.Db(start, code[start]);
        int disp = (code[p] & 0xFF) | ((code[p + 1] & 0xFF) << 8);
        var mem = new Operand.Mem(null, null, disp);
        var reg = wide ? AX : AL;
        List<Operand> ops = toMem ? List.of(mem, reg) : List.of(reg, mem);
        return instr(code, start, 3, "MOV", ops, prefixes);
    }

    /** MOV r/m, inme: C0/C6 (8 bits) y C1/C7 (16 bits). */
    private static Instr modrmImm(byte[] code, int p, int op, Cpu cpu,
                                  List<String> prefixes, int start) {
        boolean wide = (op == 0xC1 || op == 0xC7);
        ModRm m = modrm(code, p, wide, cpu);
        if (m == null) return new Instr.Db(start, code[start]);
        int immPos = m.nextPos();
        if (immPos + (wide ? 2 : 1) > code.length) return new Instr.Db(start, code[start]);
        long imm = wide
                ? (code[immPos] & 0xFF) | ((code[immPos + 1] & 0xFF) << 8)
                : code[immPos] & 0xFF;
        return instr(code, start, immPos + (wide ? 2 : 1) - start, "MOV",
                List.of(m.rm(), new Operand.Imm(imm, wide ? 16 : 8)), prefixes);
    }

    /**
     * GRP1 r/m, inme (80-83): el mnemónico lo da el <b>campo reg</b> del
     * ModR/M (ADD/OR/ADC/SBB/AND/SUB/XOR/CMP), no el opcode. Ancho del r/m:
     * 80/82 → 8 bits (Eb), 81/83 → 16 bits (Ev). Inmediato: solo 81 usa inme16
     * (Iv); 80/82/83 usan inme8 con extensión de signo (Ib).
     * Verificado contra el mapa 8086 (Intel SDM Apéndice A):
     * 80=GRP1 Eb Ib · 81=GRP1 Ev Iv · 82=GRP1 Eb Ib · 83=GRP1 Ev Ib.
     */
    private static Instr grp1(byte[] code, int p, int op, Cpu cpu,
                                     List<String> prefixes, int start) {
        boolean wide = (op & 1) != 0;          // 81/83: r/m de 16 bits
        ModRm m = modrm(code, p, wide, cpu);
        if (m == null) return new Instr.Db(start, code[start]);
        boolean imm16 = (op == 0x81);          // solo 81: inme16; 80/82/83: inme8
        int immLen = imm16 ? 2 : 1;
        int immPos = m.nextPos();
        if (immPos + immLen > code.length) return new Instr.Db(start, code[start]);
        long imm = imm16
                ? (code[immPos] & 0xFF) | ((code[immPos + 1] & 0xFF) << 8)
                : (int) (byte) code[immPos];   // sign-extended (Ib)
        String mnemo = AL_MNEMOS[m.reg()];     // ADD/OR/ADC/SBB/AND/SUB/XOR/CMP
        return instr(code, start, immPos + immLen - start, mnemo,
                List.of(m.rm(), new Operand.Imm(imm, imm16 ? 16 : 8)), prefixes);
    }

    /**
     * FE (INC r/m8) y FF sobre r/m16, tabla del silicio 8086 (invariante en la
     * línea x86): /0 INC · /1 DEC · /2 CALL · /3 CALL FAR · /4 JMP ·
     * /5 JMP FAR · /6 PUSH · /7 POP (alias de 8F /0).
     */
    private static Instr feff(byte[] code, int p, int op, Cpu cpu,
                              List<String> prefixes, int start) {
        ModRm m = modrm(code, p, op == 0xFF, cpu);
        if (m == null) return new Instr.Db(start, code[start]);
        if (op == 0xFE) {
            return instr(code, start, m.nextPos() - start, "INC", List.of(m.rm()), prefixes);
        }
        return switch (m.reg()) {
            case 0 -> instr(code, start, m.nextPos() - start, "INC", List.of(m.rm()), prefixes);
            case 1 -> instr(code, start, m.nextPos() - start, "DEC", List.of(m.rm()), prefixes);
            case 2 -> instr(code, start, m.nextPos() - start, "CALL", List.of(m.rm()), prefixes);
            case 3 -> instr(code, start, m.nextPos() - start, "CALL FAR", List.of(m.rm()), prefixes);
            case 4 -> instr(code, start, m.nextPos() - start, "JMP", List.of(m.rm()), prefixes);
            case 5 -> instr(code, start, m.nextPos() - start, "JMP FAR", List.of(m.rm()), prefixes);
            case 6 -> instr(code, start, m.nextPos() - start, "PUSH", List.of(m.rm()), prefixes);
            case 7 -> instr(code, start, m.nextPos() - start, "POP", List.of(m.rm()), prefixes);
            default -> new Instr.Db(start, code[start]);   // inalcanzable: reg es 0..7
        };
    }

    /** D0-D3: ROL/ROR/RCL/RCR/SHL/SHR/SAL/SAR r/m, 1|CL. */
    private static Instr shifts(byte[] code, int p, int op, Cpu cpu,
                                List<String> prefixes, int start) {
        ModRm m = modrm(code, p, true, cpu);
        if (m == null) return new Instr.Db(start, code[start]);
        Operand count = (op == 0xD0 || op == 0xD1) ? new Operand.Imm(1, 8) : CL;
        return instr(code, start, m.nextPos() - start, SHIFT_MNEMOS[m.reg()],
                List.of(m.rm(), count), prefixes);
    }
}
