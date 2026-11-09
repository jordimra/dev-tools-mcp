package com.example.mcp.x86;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Map;

/**
 * Imagen .COM cargada para su análisis (design D9/D10).
 *
 * <p>{@code origin} es la dirección absoluta de {@code bytes[0]} (defecto 256 =
 * 0x100, carga clásica de .COM). {@code entry} es la dirección absoluta del
 * punto de entrada (defecto: {@code origin}). El decodificador trabaja con
 * offsets de buffer (0-based); la conversión a direcciones la hace la capa de
 * tools con {@link #addressOf(int)} / {@link #entryOffset()}.
 *
 * <p>La validación (tamaño ≤ 64 KB, rangos de origin/entry, cpu) se hace en el
 * constructor compacto: cualquier instancia es válida por construcción.
 */
public record ComImage(byte[] bytes, int origin, int entry, Cpu cpu) {

    /** Tamaño máximo de un .COM: 64 KB (65 536 bytes). */
    public static final int MAX_SIZE = 65536;

    public ComImage {
        if (bytes == null || bytes.length == 0) {
            throw new IllegalArgumentException("El .COM está vacío: se requieren al menos 1 byte");
        }
        if (bytes.length > MAX_SIZE) {
            throw new IllegalArgumentException(
                "El .COM supera 64 KB: " + bytes.length + " bytes (máximo " + MAX_SIZE + ")");
        }
        if (cpu == null) {
            throw new IllegalArgumentException("Falta la cpu (8086, 80186 o v20)");
        }
        if (origin < 0 || origin > 0xFFFF || origin + (long) bytes.length > MAX_SIZE) {
            throw new IllegalArgumentException(
                "origin " + origin + " fuera de rango: la imagen de " + bytes.length
                + " bytes debe caber en el segmento de 64 KB (origin + tamaño <= 65536)");
        }
        if (entry < origin || entry >= origin + bytes.length) {
            throw new IllegalArgumentException(
                "entry " + entry + " fuera de rango: debe estar en ["
                + origin + ", " + (origin + bytes.length - 1) + "]");
        }
        bytes = bytes.clone(); // copia defensiva
    }

    /** Offset de entrada dentro del buffer (0-based). */
    public int entryOffset() {
        return entry - origin;
    }

    /** Dirección absoluta de un offset de buffer (0-based). */
    public int addressOf(int offset) {
        return origin + offset;
    }

    /**
     * Carga un .COM a partir de los argumentos de una tool (design D9):
     * exactamente uno de {@code path}/{@code bytes_b64}; opcionales
     * {@code origin} (defecto 256), {@code entry} (defecto origin) y
     * {@code cpu} (defecto 8086). Las claves adicionales de cada tool
     * (p. ej. {@code start}, {@code max_instructions}) se ignoran.
     *
     * @throws IllegalArgumentException si falta la entrada, se dan ambas a la vez,
     *         el base64 es corrupto, el tamaño supera 64 KB, los rangos son
     *         inválidos o la cpu no está soportada
     */
    public static ComImage load(Map<String, Object> args) {
        Object path = args == null ? null : args.get("path");
        Object b64 = args == null ? null : args.get("bytes_b64");
        boolean hasPath = path != null && !path.toString().isBlank();
        boolean hasB64 = b64 != null && !b64.toString().isBlank();
        if (hasPath && hasB64) {
            throw new IllegalArgumentException(
                "Indica exactamente uno de 'path' o 'bytes_b64' (se han dado ambos)");
        }
        if (!hasPath && !hasB64) {
            throw new IllegalArgumentException(
                "Indica exactamente uno de 'path' o 'bytes_b64' (no se ha dado ninguno)");
        }

        byte[] data;
        if (hasPath) {
            Path p = Path.of(path.toString());
            if (!Files.isRegularFile(p)) {
                throw new IllegalArgumentException("El fichero no existe o no es regular: " + p);
            }
            try {
                data = Files.readAllBytes(p);
            } catch (java.io.IOException e) {
                throw new IllegalArgumentException("Error leyendo " + p + ": " + e.getMessage());
            }
        } else {
            // Decodificador estricto (padding estándar): un base64 corrupto
            // lanza IllegalArgumentException, que reenviamos con contexto
            try {
                data = Base64.getDecoder().decode(b64.toString());
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("Base64 corrupto en 'bytes_b64': " + e.getMessage());
            }
        }

        int origin = optInt(args, "origin", 256);
        int entry = optInt(args, "entry", origin);
        Object cpuRaw = args == null ? null : args.get("cpu");
        Cpu cpu = (cpuRaw == null || cpuRaw.toString().isBlank())
                ? Cpu.CPU_8086
                : Cpu.parse(cpuRaw.toString());

        return new ComImage(data, origin, entry, cpu);
    }

    /** Entero opcional (Number o String numérico) con valor por defecto. */
    private static int optInt(Map<String, Object> args, String key, int defaultVal) {
        Object v = args == null ? null : args.get(key);
        if (v == null) return defaultVal;
        if (v instanceof Number n) return n.intValue();
        try {
            return Integer.parseInt(v.toString().trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("El valor de '" + key + "' debe ser un entero: " + v);
        }
    }
}
