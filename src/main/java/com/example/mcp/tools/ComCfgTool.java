package com.example.mcp.tools;

import com.example.mcp.JsonUtil;
import com.example.mcp.Tool;
import com.example.mcp.x86.ComImage;
import com.example.mcp.x86.flow.BasicBlock;
import com.example.mcp.x86.flow.CfgBuilder;
import com.example.mcp.x86.flow.CfgResult;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Herramienta `cfg_com` (design D4/D9, spec com-cfg):
 * bloques básicos y grafo de control de un .COM por recursive descent.
 *
 * <p>Los errores de entrada son {@link IllegalArgumentException}; el
 * servidor los responde con {@code isError:true}.
 */
public class ComCfgTool implements Tool {

    @Override
    public String name() { return "cfg_com"; }

    @Override
    public String description() {
        return "Construye el grafo de control de un ejecutable .COM de DOS (8088/8086/80186/NEC V20) " +
               "por recursive descent desde la entrada: bloques básicos (start/end/terminador/instrucciones, " +
               "predecesores y sucesores), destinos de JMP/CALL indirectos no resueltos y estadísticas. " +
               "Límites: max_blocks (def. 256, tope 1024), max_iterations (def. 20000), max_call_depth (def. 8, tope 32).";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return new LinkedHashMap<>(Map.of(
            "type", "object",
            "properties", new LinkedHashMap<>(Map.of(
                "path",           Map.of("type", "string",
                                         "description", "Ruta del .COM (alternativa a bytes_b64)"),
                "bytes_b64",      Map.of("type", "string",
                                         "description", "Bytes del .COM en base64 (alternativa a path)"),
                "origin",         Map.of("type", "integer", "description", "Defecto 256"),
                "entry",          Map.of("type", "integer", "description", "Defecto: origin"),
                "cpu",            Map.of("type", "string", "enum", List.of("8086", "80186", "v20"),
                                         "description", "Defecto 8086"),
                "max_blocks",     Map.of("type", "integer", "description", "Defecto 256, tope 1024"),
                "max_iterations", Map.of("type", "integer", "description", "Defecto 20000"),
                "max_call_depth", Map.of("type", "integer", "description", "Defecto 8, tope 32")
            )),
            "required", List.of()
        ));
    }

    @Override
    public String execute(Map<String, Object> args) {
        // Entrada común (path|bytes_b64, ≤64 KB, origin/entry/cpu): lanza IAE
        ComImage image = ComImage.load(args);

        int maxBlocks = optInt(args, "max_blocks", CfgBuilder.DEFAULT_MAX_BLOCKS);
        int maxIterations = optInt(args, "max_iterations", CfgBuilder.DEFAULT_MAX_ITERATIONS);
        int maxCallDepth = optInt(args, "max_call_depth", CfgBuilder.DEFAULT_MAX_CALL_DEPTH);

        CfgResult r = CfgBuilder.build(image, maxBlocks, maxIterations, maxCallDepth);

        var out = new LinkedHashMap<String, Object>();
        out.put("entry", image.entry());
        out.put("truncated", r.truncated());
        if (r.warning() != null) out.put("warning", r.warning());
        out.put("blocks", blocks(image, r));
        out.put("unresolved", unresolved(image, r));
        var stats = new LinkedHashMap<String, Object>();
        stats.put("blocks", r.blocks().size());
        stats.put("instructions", r.instructions());
        stats.put("calls", r.calls());
        stats.put("unresolved", r.unresolved().size());
        out.put("stats", stats);
        return JsonUtil.toJson(out);
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    /** Bloques con direcciones absolutas (design D9: start/end/preds/succs = origin + offset). */
    private static List<Map<String, Object>> blocks(ComImage image, CfgResult r) {
        List<Map<String, Object>> list = new ArrayList<>(r.blocks().size());
        for (BasicBlock b : r.blocks()) {
            var m = new LinkedHashMap<String, Object>();
            m.put("start", image.addressOf(b.start()));
            m.put("end", image.addressOf(b.end()));
            m.put("terminator", b.terminator());
            m.put("instructions", b.count());
            m.put("preds", abs(image, b.predecessors()));
            m.put("succs", abs(image, b.successors()));
            list.add(m);
        }
        return list;
    }

    /** Destinos no resueltos con direcciones absolutas. */
    private static List<Map<String, Object>> unresolved(ComImage image, CfgResult r) {
        List<Map<String, Object>> list = new ArrayList<>(r.unresolved().size());
        for (var u : r.unresolved()) {
            int off = image.addressOf(u.offset());
            var m = new LinkedHashMap<String, Object>();
            m.put("off", off);
            m.put("addr", String.format("%04Xh", off & 0xFFFF));
            m.put("mnemo", u.mnemo());
            m.put("operand", u.operand());
            m.put("block", image.addressOf(u.block()));
            list.add(m);
        }
        return list;
    }

    private static List<Integer> abs(ComImage image, List<Integer> offsets) {
        List<Integer> out = new ArrayList<>(offsets.size());
        for (int o : offsets) out.add(image.addressOf(o));
        return out;
    }

    /** Entero opcional (Number o String numérico) con valor por defecto. */
    private static int optInt(Map<String, Object> args, String key, int def) {
        Object v = args == null ? null : args.get(key);
        if (v == null) return def;
        if (v instanceof Number n) return n.intValue();
        try {
            return Integer.parseInt(v.toString().trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("El valor de '" + key + "' debe ser un entero: " + v);
        }
    }
}
