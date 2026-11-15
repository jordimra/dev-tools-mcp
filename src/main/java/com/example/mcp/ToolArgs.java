package com.example.mcp;

import java.util.List;
import java.util.Map;

/**
 * Utilidad compartida de extracción de argumentos para las herramientas
 * (change shared-tool-args-helper, design D1). Sustituye a los helpers
 * privados canónicos preexistentes de cada tool (req/opt/intArg/boolArg).
 *
 * Semántica idéntica a los helpers de línea base que sustituye:
 *   - Si {@code args} es null (el SDK no envió argumentos) la llamada a
 *     {@code args.get} lanza NPE: comportamiento línea base conservado.
 *   - Argumento ausente en un required → IllegalArgumentException con el
 *     wording del tool: «Falta el argumento '…'» ({@link #requiredStr},
 *     línea base P-08) o «Falta el parámetro '…'» ({@link #requiredParam},
 *     wording congelado por caracterización).
 *   - Los enteros se leen vía {@code Number} (Integer/Long), contrato
 *     documentado en {@link ToolAdapter}; no-Number → default.
 *
 * Los helpers con semántica no canónica (tolerantes a args null, parseo de
 * strings a entero/booleano) permanecen locales en su tool (design D3).
 */
public final class ToolArgs {

    private ToolArgs() {
    }

    /**
     * String requerido. Ausente → {@code IllegalArgumentException}
     * «Falta el argumento 'key'».
     */
    public static String requiredStr(Map<String, Object> args, String key) {
        Object v = args.get(key);
        if (v == null) throw new IllegalArgumentException("Falta el argumento '" + key + "'");
        return v.toString();
    }

    /**
     * String requerido. Ausente → {@code IllegalArgumentException}
     * «Falta el parámetro 'key'».
     */
    public static String requiredParam(Map<String, Object> args, String key) {
        Object v = args.get(key);
        if (v == null) throw new IllegalArgumentException("Falta el parámetro '" + key + "'");
        return v.toString();
    }

    /** String opcional (null si ausente). */
    public static String optStr(Map<String, Object> args, String key) {
        Object v = args.get(key);
        return v == null ? null : v.toString();
    }

    /** Lista de strings opcional (null si ausente o si no es lista). */
    @SuppressWarnings("unchecked")
    public static List<String> optStrList(Map<String, Object> args, String key) {
        Object v = args.get(key);
        return v instanceof List<?> l ? (List<String>) l : null;
    }

    /**
     * Entero vía {@code Number} (Integer/Long). Ausente o no-Number →
     * {@code def}.
     */
    public static int intVal(Map<String, Object> args, String key, int def) {
        Object v = args.get(key);
        return v instanceof Number n ? n.intValue() : def;
    }

    /** Booleano: {@code Boolean.TRUE} → true; resto (incl. null) → false. */
    public static boolean boolVal(Map<String, Object> args, String key) {
        return Boolean.TRUE.equals(args.get(key));
    }
}
