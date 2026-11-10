package com.example.mcp.tools;

import com.example.mcp.JsonUtil;
import com.example.mcp.Tool;
import com.example.mcp.x86.ComImage;
import com.example.mcp.x86.Instr;
import com.example.mcp.x86.X86Decoder;
import com.example.mcp.x86.dos.AhTracker;
import com.example.mcp.x86.dos.DosFunctions;
import com.example.mcp.x86.flow.CodeMap;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Herramienta `annotate_dos_calls` (design D5/D9, spec com-annotate):
 * localiza las `INT` del .COM por escaneo de bytes en crudo (pares
 * {@code CD xx} y el byte {@code CC}=INT 3), independiente de la alineación
 * del desensamblado (design D-08), y anota el vector y, cuando es
 * determinable por análisis local del bloque (AH/AX), el número de función
 * y su significado.
 *
 * <p>Clasificación código/data (design D1, spec com-annotate «Clasificación
 * código/data de las interrupciones»): cada {@code CD xx}/{@code CC} detectado
 * se resuelve contra {@link CodeMap} — alcanzable desde la entrada →
 * {@code int_calls} (anotada con AH/AX); no alcanzable (data) →
 * {@code suspected_data}, con {@code function}/{@code meaning}/{@code ah}
 * nulos y {@code determinable:false}.
 *
 * <p>Vía de promoción local independiente de CodeMap (doc 11 Fija 1, D-15):
 * una INT en data se promueve a {@code int_calls} si su vector está en
 * {@link #KNOWN_DOS_BIOS_VECTORS} (lista curada DOS/BIOS 1983) y, además, o
 * bien el vector no lleva número de función en AH ({@link #NO_AH_VECTORS}), o
 * bien AH es determinable por dataflow local (mismo bloque básico, ventana
 * ≤{@value #LOCAL_WINDOW_BYTES} bytes anteriores a la INT). El resto queda en
 * {@code suspected_data}.
 *
 * <p>Los errores de entrada son {@link IllegalArgumentException}; el servidor
 * los responde con {@code isError:true}.
 */
public class ComAnnotateTool implements Tool {

    /** Terminadores de bloque básico (acotan la ventana de análisis local de AH). */
    private static final Set<String> TERMINATORS =
            Set.of("RET", "RETF", "JMP", "CALL", "HLT", "INT");

    /** Lista curada de vectores DOS/BIOS (época 1983) para la promoción local (doc 11 Fija 1). */
    static final Set<Integer> KNOWN_DOS_BIOS_VECTORS = Set.of(
            0x10, 0x16, 0x1A, 0x1C, 0x1D, 0x1E, 0x1F,
            0x20, 0x21, 0x22, 0x2A, 0x2B, 0x2C, 0x2D);

    /** Vectores de la lista que no llevan número de función en AH (DEC-6). */
    static final Set<Integer> NO_AH_VECTORS = Set.of(0x20, 0x22, 0x2A, 0x2B, 0x2C, 0x2D);

    /** Ventana (bytes) anteriores a la INT para el dataflow local de AH (doc 11 Fija 1). */
    private static final int LOCAL_WINDOW_BYTES = 16;

    @Override
    public String name() { return "annotate_dos_calls"; }

    @Override
    public String description() {
        return "Anota las interrupciones DOS/BIOS (INT) de un ejecutable .COM: vector de " +
               "interrupción y, cuando el número de función (AH/AX) es determinable por análisis " +
               "local del mismo bloque, el número, su significado y la instrucción que fijó AH. " +
               "Salida: int_calls (INTs en código alcanzable desde la entrada, más las INTs en " +
               "data promovidas por la vía local: vector DOS/BIOS curado con AH determinable en " +
               "la ventana de 16 bytes previas o vector sin AH) + suspected_data (resto de pares " +
               "CD/CC en data: sin función resuelta, determinable:false). " +
               "Funciones cubiertas: INT 21h/10h/16h/2Ah/33h (tabla limitada; el resto → «función desconocida»).";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return new LinkedHashMap<>(Map.of(
            "type", "object",
            "properties", new LinkedHashMap<>(Map.of(
                "path",      Map.of("type", "string",
                                    "description", "Ruta del .COM (alternativa a bytes_b64)"),
                "bytes_b64", Map.of("type", "string",
                                    "description", "Bytes del .COM en base64 (alternativa a path)"),
                "origin",    Map.of("type", "integer", "description", "Defecto 256"),
                "cpu",       Map.of("type", "string", "enum", List.of("8086", "80186", "v20"),
                                    "description", "Defecto 8086")
            )),
            "required", List.of()
        ));
    }

    @Override
    public String execute(Map<String, Object> args) {
        // Entrada común (path|bytes_b64, ≤64 KB, origin/cpu): lanza IAE
        ComImage image = ComImage.load(args);

        byte[] code = image.bytes();
        List<Instr> all = decodeAll(image);
        CodeMap cm = CodeMap.compute(image);

        // INT alineadas en la secuencia de instrucciones (offset → índice)
        Map<Integer, Integer> aligned = new HashMap<>();
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i) instanceof Instr.Mnemo m && m.mnemo().equals("INT")) {
                aligned.put(m.offset(), i);
            }
        }

        // Detección por escaneo de bytes en crudo (design D-08): CD xx / CC,
        // independiente de la alineación del desensamblado; clasificación
        // código/data (design D1): código → int_calls, data → suspected_data
        List<Map<String, Object>> calls = new ArrayList<>();
        List<Map<String, Object>> suspected = new ArrayList<>();
        for (int i = 0; i < code.length; i++) {
            int b = code[i] & 0xFF;
            int vector;
            if (b == 0xCC) {
                vector = 3;
            } else if (b == 0xCD && i + 1 < code.length) {
                vector = code[i + 1] & 0xFF;
            } else {
                continue;
            }
            if (cm.isCode(i) || localPromotes(all, aligned.get(i), i, vector)) {
                calls.add(annotation(image, all, aligned.get(i), i, vector));
            } else {
                suspected.add(suspectedEntry(image, i, vector));
            }
        }

        var out = new LinkedHashMap<String, Object>();
        out.put("origin", image.origin());
        out.put("cpu", image.cpu().label());
        out.put("int_calls", calls);
        out.put("suspected_data", suspected);
        return JsonUtil.toJson(out);
    }

    /**
     * Entrada para una `INT` detectada en una región de data (no alcanzable
     * desde la entrada): sin AH/AX resuelta (design D1, spec com-annotate
     * «Clasificación código/data de las interrupciones»).
     */
    private static Map<String, Object> suspectedEntry(ComImage image, int off, int vector) {
        int abs = image.addressOf(off);
        var e = new LinkedHashMap<String, Object>();
        // D-10: off = offset en el fichero (0-based) · addr = origin + off
        e.put("off", off);
        e.put("addr", String.format("%04Xh", abs & 0xFFFF));
        e.put("vector", String.format("%02Xh", vector));
        e.put("function", null);
        e.put("meaning", null);
        e.put("ah", null);
        e.put("ah_source", null);
        e.put("determinable", false);
        return e;
    }

    // -------------------------------------------------------------------------
    // Vía local de promoción (doc 11 Fija 1, D-15)
    // -------------------------------------------------------------------------

    /**
     * Promoción local de una INT en data (independiente de {@link CodeMap}):
     * se promueve si el vector está en {@link #KNOWN_DOS_BIOS_VECTORS} y, además,
     * o bien el vector no lleva número de función en AH ({@link #NO_AH_VECTORS}),
     * o bien AH es determinable por dataflow local: {@link AhTracker} sobre el
     * mismo bloque básico (desde el último terminador) recortado a la ventana de
     * {@value #LOCAL_WINDOW_BYTES} bytes anteriores a la INT. Una INT no alineada
     * con vector que lleva AH no se promueve (sin alineación no hay dataflow).
     */
    private static boolean localPromotes(List<Instr> all, Integer alignedIdx,
                                         int off, int vector) {
        if (!KNOWN_DOS_BIOS_VECTORS.contains(vector)) {
            return false;
        }
        if (NO_AH_VECTORS.contains(vector)) {
            return true;
        }
        if (alignedIdx == null) {
            return false; // INT no alineada: AH/AX no resoluble localmente
        }
        // Ventana: mismo bloque básico (desde el último terminador anterior)...
        int windowStart = 0;
        for (int j = alignedIdx - 1; j >= 0; j--) {
            if (all.get(j) instanceof Instr.Mnemo tm && TERMINATORS.contains(tm.mnemo())) {
                windowStart = j + 1;
                break;
            }
        }
        // ...recortada a las instrucciones con offset >= off - LOCAL_WINDOW_BYTES
        int shortStart = windowStart;
        while (shortStart < all.size() && all.get(shortStart).offset() < off - LOCAL_WINDOW_BYTES) {
            shortStart++;
        }
        if (shortStart > alignedIdx) {
            shortStart = alignedIdx; // solo la propia INT: sin definición de AH
        }
        return AhTracker.trace(all.subList(shortStart, alignedIdx + 1)).determinable();
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    /**
     * Anota una `INT` localizada en el offset de fichero {@code off}.
     * Si la INT está alineada en la secuencia de instrucciones
     * ({@code alignedIdx} != null), resuelve AH/AX por análisis local del
     * bloque; si no lo está, la entrada figura con {@code determinable:false}
     * sin fallar (design D-08).
     */
    private static Map<String, Object> annotation(ComImage image, List<Instr> all,
                                                  Integer alignedIdx, int off, int vector) {
        int abs = image.addressOf(off);
        var e = new LinkedHashMap<String, Object>();
        // D-10: off = offset en el fichero (0-based) · addr = origin + off
        e.put("off", off);
        e.put("addr", String.format("%04Xh", abs & 0xFFFF));
        e.put("vector", String.format("%02Xh", vector));

        if (alignedIdx == null) {
            // INT en bytes crudos no alineada: AH/AX no resoluble localmente
            e.put("function", null);
            e.put("meaning", null);
            e.put("ah", null);
            e.put("ah_source", null);
            e.put("determinable", false);
            return e;
        }

        // Ventana: desde el último terminador anterior (inicio de bloque) hasta la INT
        int windowStart = 0;
        for (int j = alignedIdx - 1; j >= 0; j--) {
            if (all.get(j) instanceof Instr.Mnemo tm && TERMINATORS.contains(tm.mnemo())) {
                windowStart = j + 1;
                break;
            }
        }
        List<Instr> window = all.subList(windowStart, alignedIdx + 1);
        AhTracker.Result ah = AhTracker.trace(window);

        if (ah.determinable()) {
            int fn = ah.ah();
            e.put("function", String.format("%02Xh", fn));
            String meaning = DosFunctions.meaning(vector, fn);
            e.put("meaning", meaning != null ? meaning : "función desconocida");
            e.put("ah", fn);
            e.put("ah_source", ahSource(image, ah));
            e.put("determinable", true);
        } else {
            e.put("function", null);
            e.put("meaning", null);
            e.put("ah", null);
            e.put("ah_source", null);
            e.put("determinable", false);
        }
        return e;
    }

    private static String ahSource(ComImage image, AhTracker.Result ah) {
        int defAbs = image.addressOf(ah.defOffset());
        String addr = String.format("%04Xh", defAbs & 0xFFFF);
        if ("AH".equals(ah.defKind())) {
            return "MOV AH," + String.format("%02Xh", ah.defImm()) + " @" + addr;
        }
        return "MOV AX," + String.format("%04Xh", ah.defImm()) + " @" + addr
                + " (AH=" + String.format("%02Xh", ah.ah()) + ")";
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
}
