package com.example.mcp.x86;

import com.example.mcp.x86.flow.BasicBlock;
import com.example.mcp.x86.flow.CfgBuilder;
import com.example.mcp.x86.flow.CfgResult;

import java.util.ArrayList;
import java.util.List;

/**
 * Desensamblador de .COM (design D9, spec com-disasm).
 *
 * <p>Dos modos de recorrido:
 * <ul>
 *   <li>{@code linear}: N instrucciones consecutivas desde {@code start},
 *       sin seguir saltos;</li>
 *   <li>{@code recursive}: recursive descent desde la entrada (reutiliza
 *       {@link CfgBuilder}), siguiendo saltos/llamadas directos y deteniéndose
 *       en terminadores ({@code RET}/{@code HLT}/{@code INT}/indirectos/fin).</li>
 * </ul>
 *
 * <p>Un opcode no reconocido produce una línea {@code DB} con el byte suelto
 * y el recorrido continúa (nunca lanza excepción).
 */
public final class Disassembler {

    public static final int DEFAULT_MAX_INSTRUCTIONS = 2000;
    public static final int LIMIT_MAX_INSTRUCTIONS = 10_000;

    /** Límite de salida de texto: 100 000 caracteres (spec seguridad-y-limites). */
    public static final int MAX_TEXT_CHARS = 100_000;

    public static final String MODE_LINEAR = "linear";
    public static final String MODE_RECURSIVE = "recursive";

    /**
     * Línea de listado. {@code offset} es relativo al buffer (0-based);
     * la capa de tool añade {@code origin} para la dirección absoluta.
     * Los destinos relativos de salto/llamada ya vienen rebasados a
     * {@code origin} (design D-07, spec «Formato del listado»).
     */
    public record Item(int offset, int size, String mnemo, List<String> operands,
                       List<String> prefixes, byte[] raw) {
        public Item {
            operands = List.copyOf(operands);
            prefixes = List.copyOf(prefixes);
            raw = raw.clone();
        }

        /** Bytes en hexadecimal mayúscula separados por espacios ("B4 09"). */
        public String bytes() {
            var sb = new StringBuilder();
            for (int i = 0; i < raw.length; i++) {
                if (i > 0) sb.append(' ');
                sb.append(String.format("%02X", raw[i] & 0xFF));
            }
            return sb.toString();
        }
    }

    /** Resultado del recorrido: líneas, truncamiento y aviso. */
    public record Result(String mode, List<Item> items, boolean truncated, String warning) {
        public Result {
            items = List.copyOf(items);
        }
    }

    private Disassembler() {}

    /**
     * Modo lineal: hasta {@code maxInstructions} instrucciones desde
     * {@code start} (offset de buffer, 0-based).
     */
    public static Result linear(ComImage image, int start, int maxInstructions) {
        byte[] code = image.bytes();
        Cpu cpu = image.cpu();
        List<Item> items = new ArrayList<>();
        int pos = start;
        while (pos < code.length && items.size() < maxInstructions) {
            Instr in = X86Decoder.decode(code, pos, cpu);
            items.add(toItem(in, image.origin()));
            pos += in.size();
        }
        boolean truncated = items.size() >= maxInstructions && pos < code.length;
        String warning = truncated
                ? "max_instructions (" + maxInstructions + ") alcanzado: listado acotado"
                : null;
        return new Result(MODE_LINEAR, items, truncated, warning);
    }

    /** Modo recursivo con los límites de {@link CfgBuilder} por defecto. */
    public static Result recursive(ComImage image, int maxInstructions) {
        return recursive(image, maxInstructions,
                CfgBuilder.DEFAULT_MAX_BLOCKS, CfgBuilder.DEFAULT_MAX_ITERATIONS,
                CfgBuilder.DEFAULT_MAX_CALL_DEPTH);
    }

    /**
     * Modo recursivo: bloques en orden de construcción (DFS); las instrucciones
     * se listan por bloque, acotadas a {@code maxInstructions}.
     */
    public static Result recursive(ComImage image, int maxInstructions, int maxBlocks,
                                   int maxIterations, int maxCallDepth) {
        CfgResult cfg = CfgBuilder.build(image, maxBlocks, maxIterations, maxCallDepth);
        List<Item> items = new ArrayList<>();
        boolean truncated = cfg.truncated();
        String warning = cfg.warning();
        outer:
        for (BasicBlock b : cfg.blocks()) {
            for (Instr in : b.instructions()) {
                if (items.size() >= maxInstructions) {
                    truncated = true;
                    if (warning == null) {
                        warning = "max_instructions (" + maxInstructions + ") alcanzado: listado acotado";
                    }
                    break outer;
                }
                items.add(toItem(in, image.origin()));
            }
        }
        return new Result(MODE_RECURSIVE, items, truncated, truncated ? warning : null);
    }

    /**
     * Listado de texto legible (UTF-8):
     * {@code "0100: B4 09       MOV AH,09h"}.
     */
    public static String renderText(ComImage image, Result r) {
        var sb = new StringBuilder();
        for (Item it : r.items()) {
            int addr = image.origin() + it.offset();
            sb.append(String.format("%04X: ", addr));
            String bytes = it.bytes();
            sb.append(bytes);
            for (int i = bytes.length(); i < 12; i++) sb.append(' ');
            sb.append(it.mnemo());
            if (!it.operands().isEmpty()) {
                sb.append(' ').append(String.join(",", it.operands()));
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    private static Item toItem(Instr in, int origin) {
        if (in instanceof Instr.Db db) {
            // Línea DB: el byte suelto como operando ("06h")
            return new Item(db.offset(), 1, "DB",
                    List.of(String.format("%02Xh", db.value() & 0xFF)),
                    List.of(), new byte[]{db.value()});
        }
        Instr.Mnemo m = (Instr.Mnemo) in;
        List<String> ops = m.operands().stream().map(op -> render(op, origin)).toList();
        return new Item(m.offset(), m.size(), m.mnemo(), ops, m.prefixes(), m.raw());
    }

    /**
     * Render de operando para el listado. Los destinos relativos de
     * salto/llamada (Jcc/JMP/CALL/LOOP*) se rebasan a {@code origin}
     * (design D-07, spec «Formato del listado»); el resto (inmediatos
     * absolutos, registros, memoria) se muestra sin cambios.
     */
    private static String render(Operand op, int origin) {
        if (op instanceof Operand.Imm imm && imm.relative()) {
            int abs = (origin + (int) imm.value()) & 0xFFFF;
            return String.format("%04Xh", abs);
        }
        return op.toAssembly();
    }
}
