package com.example.mcp.x86;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Detector de cadenas de un .COM (design D6, spec com-strings).
 *
 * <p>Escaneo lineal de corridas de imprimibles ASCII (0x20–0x7E) + tab:
 * <ul>
 *   <li>una corrida terminada en {@code $} (0x24) se marca {@code $-terminada}
 *       (convención de {@code INT 21h/09h});</li>
 *   <li>el resto se reporta si su longitud es ≥ {@code min_len}
 *       (corridas genéricas).</li>
 * </ul>
 *
 * <p>Cada corrida máxima se clasifica una sola vez, por lo que una cadena
 * {@code $-terminada} no se duplica como corrida genérica al solaparse
 * (spec com-strings «Corridas ASCII»).
 *
 * <p>Los offsets son relativos al buffer (0-based); la capa de tool los
 * convierte a direcciones absolutas.
 */
public final class StringScanner {

    /** Corrida detectada. */
    public record Hit(int offset, int length, boolean dollarTerminated, String text) {
    }

    private StringScanner() {}

    /**
     * Detecta las corridas de la imagen.
     *
     * @param code   bytes del binario
     * @param minLen longitud mínima de corrida genérica (debe ser &gt; 0)
     * @throws IllegalArgumentException si {@code minLen} no es positivo
     */
    public static List<Hit> scan(byte[] code, int minLen) {
        if (minLen < 1) {
            throw new IllegalArgumentException(
                "min_len debe ser un entero positivo (se indicó " + minLen + ")");
        }
        var hits = new ArrayList<Hit>();
        int i = 0;
        while (i < code.length) {
            if (isPrintable(code[i])) {
                int start = i;
                while (i < code.length && isPrintable(code[i])) i++;
                int end = i;              // exclusivo
                int len = end - start;
                boolean dollar = len > 0 && (code[end - 1] & 0xFF) == 0x24;
                if (dollar || len >= minLen) {
                    byte[] slice = Arrays.copyOfRange(code, start, end);
                    hits.add(new Hit(start, len, dollar,
                            new String(slice, StandardCharsets.UTF_8)));
                }
            } else {
                i++;
            }
        }
        return hits;
    }

    /**
     * Referencias (instrucciones {@code LEA}/{@code MOV}) que apuntan a la
     * dirección absoluta dada: inmediato de 16 bits o desplazamiento de memoria
     * (sin base/índice) igual a la dirección (design D6).
     *
     * @param instructions listado completo (recorrido lineal)
     * @param absoluteAddr dirección absoluta de la cadena
     */
    public static List<Instr> findRefs(List<Instr> instructions, int absoluteAddr) {
        int addr16 = absoluteAddr & 0xFFFF;
        var refs = new ArrayList<Instr>();
        for (Instr in : instructions) {
            if (!(in instanceof Instr.Mnemo m)) continue;
            String mn = m.mnemo();
            if (!mn.equals("LEA") && !mn.equals("MOV")) continue;
            for (Operand op : m.operands()) {
                if (op instanceof Operand.Imm imm
                        && imm.sizeBits() == 16
                        && (imm.value() & 0xFFFF) == addr16) {
                    refs.add(m);
                    break;
                }
                if (op instanceof Operand.Mem mem
                        && mem.base() == null && mem.index() == null
                        && (mem.disp16() & 0xFFFF) == addr16) {
                    refs.add(m);
                    break;
                }
            }
        }
        return refs;
    }

    /** Imprimible ASCII (0x20–0x7E) o tabulador (0x09). */
    private static boolean isPrintable(byte b) {
        int v = b & 0xFF;
        return v == 0x09 || (v >= 0x20 && v <= 0x7E);
    }
}
