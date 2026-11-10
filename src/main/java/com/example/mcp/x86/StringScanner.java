package com.example.mcp.x86;

import com.example.mcp.x86.flow.CodeMap;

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
 * <p>Las referencias a una cadena incluyen las directas
 * ({@code LEA}/{@code MOV}, {@link #findRefs}) y las indirectas: palabras de
 * 16 bits en regiones de data (tablas de punteros) cuyo valor sea la
 * dirección absoluta de la cadena ({@link #findIndirectRefs}, D-12) — no
 * solo instrucciones {@code LEA}/{@code MOV}.
 *
 * <p>Los offsets son relativos al buffer (0-based); la capa de tool los
 * convierte a direcciones absolutas.
 */
public final class StringScanner {

    /** Corrida detectada. */
    public record Hit(int offset, int length, boolean dollarTerminated, String text) {
    }

    /**
     * Referencia indirecta a una corrida (design D-D, D-16): offset de buffer
     * (0-based) de la palabra puntero y desplazamiento dentro de la corrida
     * ({@code 0} si apunta al inicio, {@code >0} si apunta a su interior).
     */
    public record IndirectRef(int offset, int accessOffset) {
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

    /**
     * Referencias indirectas a la dirección absoluta dada (design D1/D6, spec
     * com-strings «Referencias desde el código»): palabras de 16 bits
     * little-endian en <b>todos</b> los offsets {@code 0..len-2} que estén en
     * data (no alcanzables desde la entrada, según {@code cm}) cuyo valor
     * coincida con {@code absoluteAddr & 0xFFFF} (p. ej. tablas de punteros).
     *
     * <p>Alineadas y no alineadas: los casos reales (p. ej. {@code MOONBUGS.COM}
     * 0x07D7) aparecen en offsets impares. Se restringe a data para no
     * duplicar el inmediato de 16 bits de {@code LEA}/{@code MOV} (que ya
     * figura como referencia directa).
     *
     * @param code         bytes del binario
     * @param absoluteAddr dirección absoluta de la cadena
     * @param cm           mapa código/data de la imagen
     * @return offsets de buffer (0-based) de las palabras que la apuntan
     */
    public static List<Integer> findIndirectRefs(byte[] code, int absoluteAddr, CodeMap cm) {
        int addr16 = absoluteAddr & 0xFFFF;
        var refs = new ArrayList<Integer>();
        for (int off = 0; off + 1 < code.length; off++) {
            if (cm.isCode(off)) {
                continue; // en código: el inmediato ya es una referencia directa
            }
            int word = (code[off] & 0xFF) | ((code[off + 1] & 0xFF) << 8);
            if (word == addr16) {
                refs.add(off);
            }
        }
        return refs;
    }

    /** Imprimible ASCII (0x20–0x7E) o tabulador (0x09). */
    private static boolean isPrintable(byte b) {
        int v = b & 0xFF;
        return v == 0x09 || (v >= 0x20 && v <= 0x7E);
    }

    /**
     * Referencias indirectas a **cualquier punto** de una corrida máxima
     * (design D-D, D-16, residual de D-12; spec com-strings «Referencias
     * indirectas a mitad de corrida»): una pasada por todas las palabras de
     * 16 bits en data (offsets con {@code !cm.isCode(off)}, alineados e
     * impares, como {@link #findIndirectRefs}); para cada valor
     * {@code P16 = palabra & 0xFFFF} (dirección absoluta) se localiza por
     * búsqueda binaria la corrida cuyo span absoluto
     * {@code [origin + start, origin + start + len)} la contiene, y se emite
     * {@code (corrida, off, accessOffset = P16 - (origin + start))}.
     *
     * <p>Cada palabra apunta a como máximo una corrida (las corridas máximas
     * no se solapan). Coste: O(palabras · log corridas + nº de refs).
     *
     * <p>Limitación documentada: sin manejo de rebobinado de 16 bits en spans
     * junto a {@code 0x10000} (caso degenerado en un .COM, donde
     * {@code origin + tamaño ≤ 64 KB}).
     *
     * @param code   bytes del binario
     * @param origin origen de la imagen (dirección absoluta de {@code code[0]})
     * @param hits   corridas detectadas (ordenadas por offset, como las devuelve {@link #scan})
     * @param cm     mapa código/data de la imagen
     * @return corridas con al menos una referencia → lista de referencias
     */
    public static java.util.Map<Hit, List<IndirectRef>> findMidRunRefs(
            byte[] code, int origin, List<Hit> hits, CodeMap cm) {
        int n = hits.size();
        int[] starts = new int[n]; // inicio absoluto de cada corrida
        int[] ends = new int[n];   // fin absoluto exclusivo
        for (int i = 0; i < n; i++) {
            starts[i] = origin + hits.get(i).offset();
            ends[i] = starts[i] + hits.get(i).length();
        }
        var byHit = new java.util.IdentityHashMap<Hit, List<IndirectRef>>();
        for (int off = 0; off + 1 < code.length; off++) {
            if (cm.isCode(off)) {
                continue; // en código: el inmediato ya es una referencia directa
            }
            int p16 = (code[off] & 0xFF) | ((code[off + 1] & 0xFF) << 8);
            // Última corrida con start <= P16 (starts ascendentes)
            int idx = Arrays.binarySearch(starts, p16);
            if (idx < 0) {
                idx = -idx - 2;
            }
            if (idx >= 0 && p16 < ends[idx]) {
                byHit.computeIfAbsent(hits.get(idx), h -> new ArrayList<>())
                        .add(new IndirectRef(off, p16 - starts[idx]));
            }
        }
        return byHit;
    }
}
