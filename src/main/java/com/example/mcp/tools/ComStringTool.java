package com.example.mcp.tools;

import com.example.mcp.JsonUtil;
import com.example.mcp.Tool;
import com.example.mcp.x86.ComImage;
import com.example.mcp.x86.Instr;
import com.example.mcp.x86.StringScanner;
import com.example.mcp.x86.X86Decoder;
import com.example.mcp.x86.flow.CodeMap;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Herramienta `string_scan` (design D6/D9, spec com-strings):
 * cadenas terminadas en {@code $} y corridas ASCII de un .COM, con sus
 * referencias: directas ({@code LEA}/{@code MOV}, {@code kind:"directa"})
 * e indirectas (palabras de 16 bits en data, p. ej. tablas de punteros,
 * {@code kind:"indirecta"} — design D1/D6, D-12). Con {@code include_mid_run:true}
 * (defecto {@code false}) las indirectas incluyen los punteros a la mitad
 * de una corrida, con {@code access_offset} (design D-D, D-16).
 *
 * <p>Los errores de entrada son {@link IllegalArgumentException}; el
 * servidor los responde con {@code isError:true}.
 */
public class ComStringTool implements Tool {

    public static final int DEFAULT_MIN_LEN = 4;
    public static final int DEFAULT_MAX_STRINGS = 500;
    public static final int LIMIT_MAX_STRINGS = 5000;

    @Override
    public String name() { return "string_scan"; }

    @Override
    public String description() {
        return "Localiza cadenas de un ejecutable .COM de DOS: secuencias terminadas en $ " +
               "(convención INT 21h/09h) y corridas ASCII imprimibles de longitud mínima " +
               "configurable (min_len, def. 4), cada una con offset, longitud, texto y sus " +
               "referencias (si las hay): directas LEA/MOV (kind:directa, con mnemónico y " +
               "operandos) e indirectas desde tablas de punteros en data (kind:indirecta). " +
               "Con include_mid_run:true (defecto false) se incluyen también los punteros " +
               "a la mitad de una corrida, con access_offset (desplazamiento dentro de la corrida).";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return new LinkedHashMap<>(Map.of(
            "type", "object",
            "properties", new LinkedHashMap<>(Map.of(
                "path",        Map.of("type", "string",
                                      "description", "Ruta del .COM (alternativa a bytes_b64)"),
                "bytes_b64",   Map.of("type", "string",
                                      "description", "Bytes del .COM en base64 (alternativa a path)"),
                "origin",      Map.of("type", "integer", "description", "Defecto 256"),
                "min_len",     Map.of("type", "integer",
                                      "description", "Longitud mínima de corrida ASCII (defecto 4)"),
                "max_strings", Map.of("type", "integer",
                                      "description", "Defecto 500, tope 5000"),
                "include_mid_run", Map.of("type", "boolean",
                                      "description",
                                      "Defecto false. Con true, las referencias indirectas incluyen " +
                                          "los punteros a la mitad de una corrida " +
                                          "(access_offset = P - start; 0 al inicio)")
            )),
            "required", List.of()
        ));
    }

    @Override
    public String execute(Map<String, Object> args) {
        // Entrada común (path|bytes_b64, ≤64 KB, origin): lanza IAE
        ComImage image = ComImage.load(args);

        int minLen = optInt(args, "min_len", DEFAULT_MIN_LEN);
        if (minLen < 1) {
            throw new IllegalArgumentException(
                "min_len debe ser un entero positivo (se indicó " + minLen + ")");
        }
        int maxStrings = Math.max(1, Math.min(
            optInt(args, "max_strings", DEFAULT_MAX_STRINGS), LIMIT_MAX_STRINGS));
        boolean includeMidRun = optBool(args, "include_mid_run", false);

        // Corridas (valida min_len > 0 como defensa en profundidad)
        List<StringScanner.Hit> all = StringScanner.scan(image.bytes(), minLen);

        boolean truncated = all.size() > maxStrings;
        List<StringScanner.Hit> hits = truncated
                ? all.subList(0, maxStrings)
                : all;

        // Listado completo para asociar referencias (design D6)
        List<Instr> instructions = decodeAll(image);
        // Código/data para las referencias indirectas (design D1, D-12)
        CodeMap cm = CodeMap.compute(image);
        // Referencias a mitad de corrida (design D-D, D-16): una pasada por
        // palabras de data sobre TODAS las corridas (incluso las truncadas)
        Map<StringScanner.Hit, List<StringScanner.IndirectRef>> midRunRefs = includeMidRun
                ? StringScanner.findMidRunRefs(image.bytes(), image.origin(), all, cm)
                : Map.of();

        List<Map<String, Object>> strings = new ArrayList<>(hits.size());
        for (StringScanner.Hit h : hits) {
            int abs = image.origin() + h.offset();
            var s = new LinkedHashMap<String, Object>();
            // D-10: off = offset en el fichero (0-based) · addr = origin + off
            s.put("off", h.offset());
            s.put("addr", String.format("%04Xh", abs & 0xFFFF));
            s.put("kind", h.dollarTerminated() ? "$-terminada" : "ascii");
            s.put("length", h.length());
            s.put("text", h.text());
            s.put("refs", refs(image, instructions, cm, h, abs, includeMidRun, midRunRefs));
            strings.add(s);
        }

        var out = new LinkedHashMap<String, Object>();
        out.put("origin", image.origin());
        out.put("cpu", image.cpu().label());
        out.put("truncated", truncated);
        if (truncated) {
            out.put("warning", "max_strings (" + maxStrings + ") alcanzado: "
                    + "se reportan las primeras " + maxStrings + " de " + all.size());
        }
        out.put("strings", strings);
        return JsonUtil.toJson(out);
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    /**
     * Referencias de la cadena (spec com-strings «Referencias desde el
     * código»): directas ({@code LEA}/{@code MOV} con {@code kind:"directa"}
     * y mnemónico/operandos) + indirectas (palabras de 16 bits en data con
     * {@code kind:"indirecta"}). Con {@code includeMidRun}, las indirectas
     * incluyen los punteros a la mitad de la corrida, con
     * {@code access_offset} (design D-D, D-16); sin él, solo los punteros al
     * inicio (comportamiento actual, sin campo {@code access_offset}).
     */
    private static List<Map<String, Object>> refs(ComImage image, List<Instr> instructions,
                                                   CodeMap cm, StringScanner.Hit hit,
                                                   int absoluteAddr, boolean includeMidRun,
                                                   Map<StringScanner.Hit, List<StringScanner.IndirectRef>> midRunRefs) {
        List<Map<String, Object>> list = new ArrayList<>();
        for (Instr ref : StringScanner.findRefs(instructions, absoluteAddr)) {
            if (ref instanceof Instr.Mnemo m) {
                int abs = image.addressOf(m.offset());
                var r = new LinkedHashMap<String, Object>();
                // D-10: off = offset en el fichero (0-based) · addr = origin + off
                r.put("off", m.offset());
                r.put("addr", String.format("%04Xh", abs & 0xFFFF));
                r.put("mnemo", m.mnemo());
                r.put("operands", m.operands().stream()
                        .map(com.example.mcp.x86.Operand::toAssembly).toList());
                r.put("kind", "directa");
                list.add(r);
            }
        }
        if (includeMidRun) {
            // Indirectas al inicio (access_offset:0) y a la mitad de la corrida
            for (StringScanner.IndirectRef r : midRunRefs.getOrDefault(hit, List.of())) {
                int abs = image.addressOf(r.offset());
                var e = new LinkedHashMap<String, Object>();
                e.put("off", r.offset());
                e.put("addr", String.format("%04Xh", abs & 0xFFFF));
                e.put("kind", "indirecta");
                e.put("access_offset", r.accessOffset());
                list.add(e);
            }
        } else {
            for (int off : StringScanner.findIndirectRefs(image.bytes(), absoluteAddr, cm)) {
                int abs = image.addressOf(off);
                var r = new LinkedHashMap<String, Object>();
                r.put("off", off);
                r.put("addr", String.format("%04Xh", abs & 0xFFFF));
                r.put("kind", "indirecta");
                list.add(r);
            }
        }
        return list;
    }

    /** Recorrido lineal completo de la imagen (desde el origen). */
    private static List<Instr> decodeAll(ComImage image) {
        byte[] code = image.bytes();
        var out = new ArrayList<Instr>();
        int pos = 0;
        while (pos < code.length) {
            Instr in = X86Decoder.decode(code, pos, image.cpu());
            out.add(in);
            pos += in.size();
        }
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

    /** Booleano opcional (Boolean o String "true"/"false") con valor por defecto. */
    private static boolean optBool(Map<String, Object> args, String key, boolean def) {
        Object v = args == null ? null : args.get(key);
        if (v == null) return def;
        if (v instanceof Boolean b) return b;
        String s = v.toString().trim();
        if (s.equalsIgnoreCase("true")) return true;
        if (s.equalsIgnoreCase("false")) return false;
        throw new IllegalArgumentException("El valor de '" + key + "' debe ser true/false: " + v);
    }
}
