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
 *       {@code relative()==true}, offset de buffer 0-based como in
 *       {@code CfgBuilder}) entran en la worklist, con chequeo {@code [0, len)};
 *       {@code JMP} adicionalmente termina el camino; {@code CALL}/Jcc continúan
 *       por caída;</li>
 *   <li>los destinos <b>far absolutos</b> de {@code JMP}/{@code CALL}
 *       ({@code EA}/{@code 9A} y {@code FF /2}/{@code FF /3} con {@code [disp16]}
 *       sin base/índice) se encolan como siembras (multi-entrada, design D-E,
 *       doc 11 Fija 3c): en un .COM (un segmento, CS=DS) el IP de destino son
 *       los 16 bits bajos del valor; {@code off = (valor & 0xFFFF) - origin},
 *       acotado a {@code [0, len)} (destinos fuera de la imagen se ignoran).
 *       Aproximación documentada: para {@code FF /2}/{@code FF /3} se toma
 *       {@code disp16} como el IP de destino;</li>
 *   <li>{@link Instr.Db} (byte desconocido) termina el camino: se ha alcanzado
 *       data.</li>
 * </ul>
 *
 * <p>Multi-entrada (design D-E, doc 11 Fija 3c): además del punto de
 * entrada, la worklist se siembra con (a) los destinos far absolutos de
 * {@code JMP}/{@code CALL} y (b) siembras heurísticas por <b>prólogo</b>: al
 * detenerse un camino en {@code RET}/{@code RETF}/{@code HLT}, si la
 * instrucción siguiente se decodifica como {@code PUSH}/{@code MOV}/{@code LEA}
 * (patrón de prólogo Borland {@code 55 8B EC}) y no está visitada, se siembra —
 * hasta {@value #SEED_CAP} siembras heurísticas (los destinos estructurales
 * no cuentan) — y con un presupuesto global de {@code 4 × len} instrucciones
 * decodificadas entre todos los caminos: al agotarse no se sacan nuevos items
 * de la worklist (los caminos en curso se completan).
 *
 * <p>Limitaciones documentadas: (1) el código no alcanzable estáticamente y
 * no cubierto por las siembras anteriores (p. ej. handlers instalados en
 * runtime, o funciones cuyo prólogo no se decodifique como
 * {@code PUSH}/{@code MOV}/{@code LEA}) se clasifica como data; (2) la
 * heurística de prólogo puede clasificar data como código si tras un
 * terminador la data se decodifica como {@code PUSH}/{@code MOV}/{@code LEA}
 * (el daño queda acotado por el presupuesto).
 */
public final class CodeMap {

    /** Terminadores de camino: fin de función/programa. */
    private static final Set<String> TERMINATORS = Set.of("RET", "RETF", "HLT");

    /**
     * Mnemónicos que siembran un camino nuevo tras un terminador (design
     * D-E.2, doc 11 Fija 3c): patrón heurístico de prólogo de función
     * Borland ({@code 55 8B EC} = {@code PUSH BP; MOV BP,SP}).
     */
    private static final Set<String> PROLOGUE_MNEMOS = Set.of("PUSH", "MOV", "LEA");

    /**
     * Tope de siembras heurísticas por prólogo (design D-E.3); los destinos
     * estructurales (JMP/CALL relativos y far) no lo consumen.
     */
    static final int SEED_CAP = 512;

    private final boolean[] code;

    private CodeMap(boolean[] code) {
        this.code = code;
    }

    /**
     * Calcula el mapa de código de la imagen (código alcanzable desde la
     * entrada más las siembras multi-entrada: destinos far absolutos y
     * prólogos tras terminadores — design D-E). Coste de peor caso O(4n)
     * decodificaciones sobre el buffer (≤64 KB); apto para el bucle monohilo
     * del servidor.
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

        // Presupuesto (design D-E.3): 4 × len instrucciones decodificadas en
        // total entre todos los caminos; al agotarse, no se inician items
        // nuevos (los caminos en curso se completan)
        long budget = 4L * len;
        long decoded = 0;
        int heuristicSeeds = 0;

        while (!work.isEmpty()) {
            int start = work.poll();
            if (start < 0 || start >= len || visited.contains(start)) {
                continue;
            }
            if (decoded >= budget) {
                continue; // presupuesto agotado: no se inician caminos nuevos
            }
            visited.add(start);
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
                decoded++;

                String mn = m.mnemo();
                if (TERMINATORS.contains(mn)) {
                    // Siembra heurística por prólogo (design D-E.2): si la
                    // instrucción siguiente se decodifica como PUSH/MOV/LEA y
                    // no está visitada, se siembra (hasta SEED_CAP)
                    int next = in.offset() + in.size();
                    if (next < len && !visited.contains(next)
                            && heuristicSeeds < SEED_CAP) {
                        Instr n = X86Decoder.decode(bytes, next, image.cpu());
                        if (n instanceof Instr.Mnemo nm
                                && PROLOGUE_MNEMOS.contains(nm.mnemo())) {
                            work.add(next);
                            heuristicSeeds++;
                        }
                    }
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
                } else if ((mn.equals("JMP") || mn.equals("CALL"))
                        && ops.size() >= 1) {
                    // Destino far absoluto (EA/9A; FF /2 / FF /3 con [disp16]):
                    // en un .COM (un segmento) el IP de destino son los 16 bits
                    // bajos del valor (design D-E, doc 11 Fija 3c)
                    Integer far = farAbsolute(ops.get(0));
                    if (far != null) {
                        int target = far - image.origin();
                        if (target >= 0 && target < len && !visited.contains(target)) {
                            work.add(target);
                        }
                        if (mn.equals("JMP")) {
                            break; // salto far incondicional: este camino termina
                        }
                        // CALL far (9A / FF /3): la caída continúa este camino
                    }
                }
                pos += in.size();
            }
        }
        return new CodeMap(code);
    }

    /**
     * Valor absoluto (16 bits bajos) de un destino far de
     * {@code JMP}/{@code CALL} (design D-E, doc 11 Fija 3c):
     * <ul>
     *   <li>{@code EA}/{@code 9A}: {@link Operand.Imm} no relativo de 16 bits;</li>
     *   <li>{@code FF /2}/{@code FF /3} con {@code [disp16]} sin base/índice:
     *       el {@code disp16} (aproximación: se toma como el IP de destino).</li>
     * </ul>
     *
     * @return el valor absoluto, o {@code null} si el operando no es un
     *         destino far absoluto (p. ej. {@code JMP [BX]} o {@code JMP AX})
     */
    private static Integer farAbsolute(Operand op) {
        if (op instanceof Operand.Imm imm && !imm.relative() && imm.sizeBits() == 16) {
            return (int) (imm.value() & 0xFFFF);
        }
        if (op instanceof Operand.Mem mem && mem.base() == null && mem.index() == null) {
            return mem.disp16() & 0xFFFF;
        }
        return null;
    }

    /** ¿El offset de buffer (0-based) está cubierto por código alcanzable? */
    public boolean isCode(int offset) {
        return offset >= 0 && offset < code.length && code[offset];
    }
}
