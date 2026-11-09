package com.example.mcp.x86.dos;

import com.example.mcp.x86.Instr;
import com.example.mcp.x86.Operand;

import java.util.List;

/**
 * Rastreo local de AH/AX antes de una `INT` (design D5, spec com-annotate).
 *
 * <p>Recorre las instrucciones de un bloque hasta la `INT` y conserva la
 * última definición del número de función:
 * <ul>
 *   <li>{@code MOV AH,imm8} → AH = inme8;</li>
 *   <li>{@code MOV AX,imm16} → AH = inme16 &gt;&gt; 8 (solo válida si no hay
 *       escritura posterior a AL/AX);</li>
 *   <li>cualquier otra escritura a AL o AX entre la definición y la `INT`
 *       → no determinable.</li>
 * </ul>
 *
 * <p>Sin análisis de vivo entre bloques (limitación declarada en D5).
 */
public final class AhTracker {

    /**
     * @param determinable true si AH se pudo determinar
     * @param ah           valor de AH (0-255) si determinable
     * @param defKind      {@code "AH"} (MOV AH,inme8) o {@code "AX"} (MOV AX,inme16)
     * @param defOffset    offset de buffer de la instrucción definitoria
     * @param defImm       inme8 (AH) o inme16 (AX) original
     */
    public record Result(boolean determinable, Integer ah, String defKind,
                         int defOffset, long defImm) {

        public static Result unknown() {
            return new Result(false, null, null, -1, 0);
        }
    }

    private AhTracker() {}

    /**
     * Analiza las instrucciones (orden de ejecución) hasta la primera `INT`.
     *
     * @param instructions instrucciones del bloque (incluida la INT, opcional)
     */
    public static Result trace(List<Instr> instructions) {
        Integer ah = null;
        boolean valid = false;
        String defKind = null;
        int defOffset = -1;
        long defImm = 0;

        for (Instr in : instructions) {
            if (!(in instanceof Instr.Mnemo m)) continue; // DB: no interfiere
            if (m.mnemo().equals("INT")) break; // la INT en sí no define AH

            List<Operand> ops = m.operands();
            if (ops.size() == 2 && m.mnemo().equals("MOV")) {
                Operand dst = ops.get(0);
                Operand src = ops.get(1);
                if (dst instanceof Operand.Reg r && src instanceof Operand.Imm imm) {
                    if (r.name().equals("AH")) {
                        ah = (int) (imm.value() & 0xFF);
                        valid = true;
                        defKind = "AH";
                        defOffset = in.offset();
                        defImm = imm.value() & 0xFF;
                        continue;
                    }
                    if (r.name().equals("AX")) {
                        ah = (int) ((imm.value() >> 8) & 0xFF);
                        valid = true;
                        defKind = "AX";
                        defOffset = in.offset();
                        defImm = imm.value() & 0xFFFF;
                        continue;
                    }
                }
            }
            // Escritura a AL/AX (destino = primer operando) → invalida
            if (!ops.isEmpty()
                    && ops.get(0) instanceof Operand.Reg r
                    && (r.name().equals("AL") || r.name().equals("AX"))) {
                valid = false;
            }
        }

        if (!valid) return Result.unknown();
        return new Result(true, ah, defKind, defOffset, defImm);
    }
}
