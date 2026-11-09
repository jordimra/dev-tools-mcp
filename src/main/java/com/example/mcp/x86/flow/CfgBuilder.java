package com.example.mcp.x86.flow;

import com.example.mcp.x86.ComImage;
import com.example.mcp.x86.Cpu;
import com.example.mcp.x86.Instr;
import com.example.mcp.x86.Operand;
import com.example.mcp.x86.X86Decoder;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Construcción del CFG de un .COM por recursive descent (design D4).
 *
 * <p>Pila de trabajo de items {@code (offset, retorno, profundidad)}: cada
 * item es el inicio de un bloque por construir. Un bloque se desensambra
 * instrucción a instrucción hasta un terminador:
 * <ul>
 *   <li>{@code RET}/{@code RETF}/{@code HLT}/{@code INT} → fin (sin sucesores);</li>
 *   <li>{@code JMP} directo → sucesor; indirecto → {@link Unresolved};</li>
 *   <li>{@code CALL} directo → sucesores: llamado + punto de retorno (arista de
 *       retorno tras el {@code RET} del llamado); indirecto → {@link Unresolved}
 *       + punto de retorno;</li>
 *   <li>Jcc/{@code JCXZ}/{@code LOOP*} → sucesores: destino + caída (fall-through);</li>
 *   <li>fin de la entrada → fin.</li>
 * </ul>
 *
 * <p>Los back-edges (bucles) se detectan por el mapa de bloques: un destino
 * ya construido no se re-desensambra (no se duplica). Un opcode no reconocido
 * ({@link Instr.Db}) no interrumpe el bloque: el recorrido continúa.
 *
 * <p>Límites (spec seguridad-y-limites): {@code max_blocks} (def. 256, tope
 * 1024), {@code max_iterations} (def. 20 000), {@code max_call_depth} (def. 8,
 * tope 32). Al excederlos: grafo parcial + {@code truncated:true} + aviso, sin
 * interrumpir el servidor.
 */
public final class CfgBuilder {

    public static final int DEFAULT_MAX_BLOCKS = 256;
    public static final int LIMIT_MAX_BLOCKS = 1024;
    public static final int DEFAULT_MAX_ITERATIONS = 20_000;
    public static final int DEFAULT_MAX_CALL_DEPTH = 8;
    public static final int LIMIT_MAX_CALL_DEPTH = 32;

    /** Terminador: fin de la entrada. */
    public static final String FIN = "fin";
    /** Terminador: se agotó {@code max_iterations} a mitad de bloque. */
    public static final String TRUNCADO = "truncado";

    /** Saltos condicionales con caída (Jcc + JCXZ + LOOP*). */
    private static final Set<String> CONDITIONAL = Set.of(
            "JO", "JNO", "JB", "JAE", "JE", "JNE", "JBE", "JA",
            "JS", "JNS", "JP", "JNP", "JL", "JGE", "JLE", "JG",
            "JCXZ", "LOOP", "LOOPNE", "LOOPE");

    private CfgBuilder() {}

    /** Construye el CFG con los límites por defecto. */
    public static CfgResult build(ComImage image) {
        return build(image, DEFAULT_MAX_BLOCKS, DEFAULT_MAX_ITERATIONS, DEFAULT_MAX_CALL_DEPTH);
    }

    /**
     * Construye el CFG del .COM.
     *
     * @param maxBlocks     máximo de bloques (tope {@value #LIMIT_MAX_BLOCKS})
     * @param maxIterations máximo de instrucciones desensambladas
     * @param maxCallDepth  profundidad máxima de llamadas anidadas (tope {@value #LIMIT_MAX_CALL_DEPTH})
     */
    public static CfgResult build(ComImage image, int maxBlocks, int maxIterations, int maxCallDepth) {
        maxBlocks = Math.max(1, Math.min(maxBlocks, LIMIT_MAX_BLOCKS));
        maxCallDepth = Math.max(0, Math.min(maxCallDepth, LIMIT_MAX_CALL_DEPTH));
        if (maxIterations < 1) maxIterations = 1;

        byte[] code = image.bytes();
        Cpu cpu = image.cpu();
        int len = code.length;

        Map<Integer, BasicBlock> blocks = new LinkedHashMap<>();
        Map<Integer, List<Integer>> pendingPreds = new HashMap<>(); // destino → predecesores
        List<Unresolved> unresolved = new ArrayList<>();
        Set<Integer> pending = new HashSet<>(); // offsets ya en la pila de trabajo
        Deque<WorkItem> work = new ArrayDeque<>();

        boolean truncated = false;
        String warning = null;
        int instructions = 0;
        int calls = 0;

        work.push(new WorkItem(image.entryOffset(), -1, 0));
        pending.add(image.entryOffset());

        while (!work.isEmpty()) {
            WorkItem wi = work.pop();
            pending.remove(wi.offset);
            if (blocks.containsKey(wi.offset)) continue;  // back-edge: bloque ya conocido
            if (blocks.size() >= maxBlocks) {
                truncated = true;
                warning = "max_blocks (" + maxBlocks + ") alcanzado: grafo parcial";
                break;
            }
            if (instructions >= maxIterations) {
                truncated = true;
                warning = "max_iterations (" + maxIterations + ") alcanzado: grafo parcial";
                break;
            }

            Trace t = trace(image, wi, maxIterations - instructions);
            instructions += t.instructionsUsed;
            calls += t.calls;
            if (t.terminator.equals(TRUNCADO)) {
                truncated = true;
                warning = "max_iterations (" + maxIterations + ") alcanzado: grafo parcial";
            }

            blocks.put(wi.offset, new BasicBlock(
                    wi.offset, t.end, t.terminator, t.instructions, List.of(), t.successors));
            if (t.unresolved != null) {
                unresolved.add(t.unresolved);
            }

            // Apila los sucesores (LIFO): el orden de followups ya sitúa primero
            // lo que se procesará después (p. ej. punto de retorno antes que el llamado)
            for (WorkItem f : t.followups) {
                if (f.depth > maxCallDepth) {
                    // Solo esta llamada no se sigue; el resto del recorrido continúa
                    truncated = true;
                    if (warning == null) {
                        warning = "max_call_depth (" + maxCallDepth + ") alcanzado: llamada no seguida";
                    }
                    continue; // la arista queda en successors
                }
                if (f.offset < 0 || f.offset >= len) continue;   // fuera de la imagen
                pendingPreds.computeIfAbsent(f.offset, k -> new ArrayList<>()).add(wi.offset);
                if (blocks.containsKey(f.offset)) continue;      // back-edge: arista, sin re-trazado
                if (pending.add(f.offset)) {
                    work.push(f);
                }
            }
        }

        // Predecesores finales: se calculan al final, porque los back-edges
        // apuntan a bloques construidos antes que su predecesor
        List<BasicBlock> finalBlocks = new ArrayList<>(blocks.size());
        for (BasicBlock b : blocks.values()) {
            List<Integer> preds = pendingPreds.getOrDefault(b.start(), List.of());
            if (preds.isEmpty()) {
                finalBlocks.add(b);
            } else {
                finalBlocks.add(new BasicBlock(b.start(), b.end(), b.terminator(),
                        b.instructions(), preds, b.successors()));
            }
        }

        return new CfgResult(finalBlocks, unresolved, instructions, calls,
                truncated, truncated ? warning : null);
    }

    /** Item de la pila de trabajo: bloque por construir, destino de retorno y profundidad de llamada. */
    private record WorkItem(int offset, int retTarget, int depth) {}

    /** Resultado de desensamblar un bloque. */
    private record Trace(int end, String terminator, List<Instr> instructions,
                         List<WorkItem> followups, List<Integer> successors,
                         Unresolved unresolved, int calls, int instructionsUsed) {}

    /**
     * Desensambra un bloque desde {@code wi.offset()} hasta su terminador.
     * Un {@code Db} no interrumpe el recorrido (spec com-disasm).
     */
    private static Trace trace(ComImage image, WorkItem wi, int budget) {
        byte[] code = image.bytes();
        Cpu cpu = image.cpu();
        int len = code.length;
        int pos = wi.offset;
        List<Instr> insns = new ArrayList<>();
        List<WorkItem> followups = new ArrayList<>();
        List<Integer> succs = new ArrayList<>();
        String terminator = FIN;
        Unresolved unres = null;
        int calls = 0;

        while (pos < len) {
            if (budget <= 0) {
                terminator = TRUNCADO;
                break;
            }
            Instr in = X86Decoder.decode(code, pos, cpu);
            insns.add(in);
            pos += in.size();
            budget--;
            if (in instanceof Instr.Db) continue; // byte suelto: se continúa

            Instr.Mnemo m = (Instr.Mnemo) in;
            String mn = m.mnemo();
            List<Operand> ops = m.operands();

            if (mn.equals("RET") || mn.equals("RETF")) {
                terminator = mn;
                if (wi.retTarget >= 0) {
                    followup(followups, succs, new WorkItem(wi.retTarget, -1, wi.depth));
                }
                break;
            }
            if (mn.equals("HLT") || mn.equals("INT")) {
                terminator = mn;
                break;
            }
            if (mn.equals("JMP") || mn.equals("CALL")) {
                if (ops.isEmpty()) {
                    terminator = mn;
                    break;
                }
                if (ops.get(0) instanceof Operand.Imm imm) {
                    terminator = mn;
                    int target = (int) (imm.value() & 0xFFFF);
                    if (mn.equals("CALL")) {
                        calls++;
                        int ret = pos; // punto de retorno: la instrucción siguiente
                        followup(followups, succs, new WorkItem(ret, -1, wi.depth));
                        followup(followups, succs, new WorkItem(target, ret, wi.depth + 1));
                    } else {
                        followup(followups, succs, new WorkItem(target, -1, wi.depth));
                    }
                    break;
                }
                // Indirecto (JMP BX / CALL [DI]): no resuelto, el bloque termina aquí
                terminator = mn;
                unres = new Unresolved(in.offset(), mn, ops.get(0).toAssembly(), wi.offset);
                if (mn.equals("CALL")) {
                    followup(followups, succs, new WorkItem(pos, -1, wi.depth)); // retorno
                }
                break;
            }
            if (CONDITIONAL.contains(mn) && !ops.isEmpty() && ops.get(0) instanceof Operand.Imm imm) {
                terminator = mn;
                int target = (int) (imm.value() & 0xFFFF);
                followup(followups, succs, new WorkItem(pos, -1, wi.depth));    // caída
                followup(followups, succs, new WorkItem(target, -1, wi.depth)); // destino
                break;
            }
            // Cualquier otra instrucción: el bloque continúa
        }

        return new Trace(pos, terminator, List.copyOf(insns), List.copyOf(followups),
                List.copyOf(succs), unres, calls, insns.size());
    }

    /** Añade un sucesor deduplicado a followups y a la lista de offsets. */
    private static void followup(List<WorkItem> followups, List<Integer> succs, WorkItem f) {
        followups.add(f);
        if (!succs.contains(f.offset)) {
            succs.add(f.offset);
        }
    }
}
