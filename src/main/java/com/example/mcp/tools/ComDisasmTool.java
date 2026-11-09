package com.example.mcp.tools;

import com.example.mcp.JsonUtil;
import com.example.mcp.Tool;
import com.example.mcp.x86.ComImage;
import com.example.mcp.x86.Disassembler;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Herramienta `disasm_com` (design D9, spec com-disasm):
 * desensamblado de .COM de DOS (8088/8086/80186/NEC V20) en modo lineal
 * o recursivo, desde ruta o bytes base64.
 *
 * <p>Los errores de entrada son {@link IllegalArgumentException}; el
 * servidor los responde con {@code isError:true}.
 */
public class ComDisasmTool implements Tool {

    @Override
    public String name() { return "disasm_com"; }

    @Override
    public String description() {
        return "Desensambula un ejecutable .COM de DOS (8088/8086/80186/NEC V20) por ruta de " +
               "fichero o bytes base64, en modo lineal (secuencial desde 'start') o recursivo " +
               "(recursive descent desde la entrada, siguiendo JMP/CALL directos). Devuelve " +
               "el listado JSON + texto legible. Opcodes no reconocidos → línea DB (sin abortar).";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return new LinkedHashMap<>(Map.of(
            "type", "object",
            "properties", new LinkedHashMap<>(Map.of(
                "path",             Map.of("type", "string",
                                           "description", "Ruta del .COM (alternativa a bytes_b64)"),
                "bytes_b64",        Map.of("type", "string",
                                           "description", "Bytes del .COM en base64 (alternativa a path)"),
                "origin",           Map.of("type", "integer",
                                           "description", "Origen de carga (defecto 256 = 0x100)"),
                "entry",            Map.of("type", "integer",
                                           "description", "Punto de entrada (defecto: origin)"),
                "cpu",              Map.of("type", "string", "enum", List.of("8086", "80186", "v20"),
                                           "description", "CPU objetivo (defecto 8086)"),
                "mode",             Map.of("type", "string", "enum", List.of("linear", "recursive"),
                                           "description", "Recorrido (defecto recursive)"),
                "start",            Map.of("type", "integer",
                                           "description", "Dirección de inicio en modo lineal (defecto: entry)"),
                "max_instructions", Map.of("type", "integer",
                                           "description", "Máx. instrucciones (defecto 2000, tope 10000)")
            )),
            "required", List.of()
        ));
    }

    @Override
    public String execute(Map<String, Object> args) {
        // Entrada común (path|bytes_b64, ≤64 KB, origin/entry/cpu): lanza IAE
        ComImage image = ComImage.load(args);

        String mode = str(args, "mode", Disassembler.MODE_RECURSIVE);
        if (!Disassembler.MODE_LINEAR.equals(mode) && !Disassembler.MODE_RECURSIVE.equals(mode)) {
            throw new IllegalArgumentException(
                "mode inválido: '" + mode + "'. Admitidos: linear, recursive");
        }
        int maxInstructions = Math.max(1, Math.min(
            optInt(args, "max_instructions", Disassembler.DEFAULT_MAX_INSTRUCTIONS),
            Disassembler.LIMIT_MAX_INSTRUCTIONS));

        Disassembler.Result r = switch (mode) {
            case Disassembler.MODE_LINEAR -> {
                int start = optInt(args, "start", image.entry());
                int off = start - image.origin();
                if (start < image.origin() || start >= image.origin() + image.bytes().length) {
                    throw new IllegalArgumentException(
                        "start " + start + " fuera de rango: debe estar en ["
                        + image.origin() + ", " + (image.origin() + image.bytes().length - 1) + "]");
                }
                yield Disassembler.linear(image, off, maxInstructions);
            }
            default -> Disassembler.recursive(image, maxInstructions);
        };

        // Texto legible acotado a 100 000 caracteres (spec seguridad-y-limites)
        String text = Disassembler.renderText(image, r);
        List<String> warnings = new ArrayList<>();
        if (r.warning() != null) warnings.add(r.warning());
        boolean textTruncated = false;
        if (text.length() > Disassembler.MAX_TEXT_CHARS) {
            text = text.substring(0, Disassembler.MAX_TEXT_CHARS);
            textTruncated = true;
            warnings.add("texto acotado a " + Disassembler.MAX_TEXT_CHARS + " caracteres");
        }
        boolean truncated = r.truncated() || textTruncated;
        String warning = warnings.isEmpty() ? null : String.join("; ", warnings);

        var out = new LinkedHashMap<String, Object>();
        out.put("mode", r.mode());
        out.put("origin", image.origin());
        out.put("entry", image.entry());
        out.put("cpu", image.cpu().label());
        out.put("truncated", truncated);
        if (warning != null) out.put("warning", warning);
        out.put("instructions", instructions(image, r));
        out.put("text", text);
        return JsonUtil.toJson(out);
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    /**
     * Lista de instrucciones (design D-10): {@code off} = offset en el fichero
     * (0-based) y {@code addr} = {@code origin + off}; los destinos relativos
     * de salto/llamada ya figuran rebasados a origin (D-07).
     */
    private static List<Map<String, Object>> instructions(ComImage image, Disassembler.Result r) {
        List<Map<String, Object>> list = new ArrayList<>(r.items().size());
        for (Disassembler.Item it : r.items()) {
            int abs = image.origin() + it.offset();
            var m = new LinkedHashMap<String, Object>();
            m.put("off", it.offset());
            m.put("addr", String.format("%04Xh", abs & 0xFFFF));
            m.put("bytes", it.bytes());
            m.put("mnemo", it.mnemo());
            m.put("operands", it.operands());
            m.put("prefixes", it.prefixes());
            list.add(m);
        }
        return list;
    }

    private static String str(Map<String, Object> args, String key, String def) {
        Object v = args == null ? null : args.get(key);
        if (v == null) return def;
        String s = v.toString().trim();
        return s.isEmpty() ? def : s;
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
