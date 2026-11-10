package com.example.mcp.x86.flow;

import com.example.mcp.x86.ComImage;
import com.example.mcp.x86.Instr;
import com.example.mcp.x86.Operand;
import com.example.mcp.x86.X86Decoder;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Clasificación código/data de un .COM (design D1, cambio
 * fix-com-annotate-strings-defects; specs com-annotate «Clasificación
 * código/data de las interrupciones» y com-strings «Referencias desde el
 * código»).
 *
 * <p>Calcula el conjunto de offsets de buffer (0-based) que son <b>código</b>:
 * alcanzables desde el punto de entrada por worklist + barrido lineal con
 * {@link X86Decoder}:
 * <ul>
 *   <li>{@code INT} es <b>fall-through</b>: NO termina el camino; la ejecución
 *       continúa en la instrucción siguiente (a diferencia de {@link CfgBuilder},
 *       donde {@code INT} termina el bloque — semántica de spec com-cfg). Sin
 *       fall-through, el código tras la primera INT de un bloque quedaría
 *       «no alcanzable» y se clasificaría data (p. ej. {@code INT 10h; …; INT 16h});</li>
 *   <li>{@code RET}/{@code RETF}/{@code HLT} terminan el camino;</li>
 *   <li>los destinos de {@code JMP}/{@code CALL}/Jcc directos ({@code Imm} con
 *       {@code relative()==true}, offset de buffer 0-based como en
 *       {@code CfgBuilder}) entran en la worklist, con chequeo {@code [0, len)};
 *       {@code JMP} adicionalmente termina el camino; {@code CALL}/Jcc continúan
 *       por caída;</li>
 *   <li>{@link Instr.Db} (byte desconocido) termina el camino: se ha alcanzado
 *       data.</li>
 * </ul>
 *
 * <p>Limitación documentada: código no alcanzable estáticamente desde la
 * entrada (p. ej. handlers instalados en runtime) se clasifica como data.
 */
public final class CodeMap {

    /** Terminadores de camino: fin de función/programa. */
    private static final Set<String> TERMINATORS = Set.of("RET", "RETF", "HLT");

    private final boolean[] code;

    private CodeMap(boolean[] code) {
        this.code = code;
    }

    /**
     * Calcula el mapa de código de la imagen (código alcanzable desde la
     * entrada). Operación O(n) sobre el buffer (≤64 KB); apta para el bucle
     * monohilo del servidor.
     */
    public static CodeMap compute(ComImage image) {
        byte[] bytes = image.bytes();
        int len = bytes.length;
        boolean[] code = new boolean[len];

        Set<Integer> visited = new HashSet<>();
        Deque<Integer> work = new ArrayDeque<>();
        int entry = image.entryOffset();
        if (entry >= 0 && entry < len) {
            work.add(entry);
        }

        while (!work.isEmpty()) {
            int start = work.poll();
            if (start < 0 || start >= len || !visited.add(start)) {
                continue;
            }
            int pos = start;
            while (pos < len) {
                Instr in = X86Decoder.decode(bytes, pos, image.cpu());
                if (in instanceof Instr.Db) {
                    break; // byte desconocido: se ha alcanzado data
                }
                Instr.Mnemo m = (Instr.Mnemo) in;
                // La instrucción es código: se marca su tramo completo
                for (int k = in.offset(); k < in.offset() + in.size() && k < len; k++) {
                    code[k] = true;
                }

                String mn = m.mnemo();
                if (TERMINATORS.contains(mn)) {
                    break; // fin del camino (RET/RETF/HLT)
                }
                // INT: fall-through (design D1) — no termina el camino

                List<Operand> ops = m.operands();
                if (ops.size() >= 1 && ops.get(0) instanceof Operand.Imm imm && imm.relative()) {
                    int target = (int) (imm.value() & 0xFFFF);
                    if (target >= 0 && target < len && !visited.contains(target)) {
                        work.add(target);
                    }
                    if (mn.equals("JMP")) {
                        break; // salto incondicional: este camino termina
                    }
                    // CALL/Jcc/LOOP*: la caída continúa este camino
                }
                pos += in.size();
            }
        }
        return new CodeMap(code);
    }

    /** ¿El offset de buffer (0-based) está cubierto por código alcanzable? */
    public boolean isCode(int offset) {
        return offset >= 0 && offset < code.length && code[offset];
    }
}
