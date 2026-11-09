package com.example.mcp.x86.dos;

import java.util.HashMap;
import java.util.Map;

/**
 * Tabla de funciones DOS/BIOS para la anotación de `INT` (design D5, spec com-annotate).
 *
 * <p>Clave canónica: {@code (vector << 8) | fn}. Cubre como mínimo las
 * funciones exigidas por la spec: INT 21h (00h,01h,02h,03h,09h,25h,35h,3Dh,
 * 3Eh,3Fh,40h,4Ch), INT 10h (00h–03h,0Eh), INT 16h (00h–03h),
 * INT 2Ah (00h,01h,03h), INT 33h (00h–02h).
 *
 * <p>Las funciones no incluidas devuelven {@code null} (el llamador anota
 * «función desconocida» con el número).
 */
public final class DosFunctions {

    private static final Map<Long, String> TABLE = new HashMap<>();

    static {
        // --- INT 21h: funciones de DOS ---
        put(0x21, 0x00, "Termina el proceso (EXIT)");
        put(0x21, 0x01, "Lee un carácter desde la entrada estándar (con eco)");
        put(0x21, 0x02, "Escribe un carácter en la salida estándar (DL=carácter)");
        put(0x21, 0x03, "Lee un carácter de la entrada estándar sin eco (AL=carácter)");
        put(0x21, 0x09, "Escribe cadena terminada en $ (DX=dir. de cadena)");
        put(0x21, 0x25, "Fija un vector de interrupción (N=vector, DS:DX=dir.)");
        put(0x21, 0x35, "Lee un vector de interrupción (N=vector)");
        put(0x21, 0x3D, "Abre un fichero (DX=nombre ASCIZ, AL=modo)");
        put(0x21, 0x3E, "Cierra un fichero (BX=mango)");
        put(0x21, 0x3F, "Lee de un fichero (BX=mango, CX=bytes, DX=buffer)");
        put(0x21, 0x40, "Escribe en un fichero (BX=mango, CX=bytes, DX=buffer)");
        put(0x21, 0x4C, "Termina el proceso con código de retorno (AL=código)");

        // --- INT 10h: BIOS vídeo ---
        put(0x10, 0x00, "Fija el modo de vídeo (AL=modo)");
        put(0x10, 0x01, "Fija la posición del cursor (DH/DL=fila/col, BH=página)");
        put(0x10, 0x02, "Lee la posición del cursor (BH=página)");
        put(0x10, 0x03, "Lee los atributos del cursor (BH=página)");
        put(0x10, 0x0E, "Teletype: escribe carácter en vídeo (DL=carácter, BH=página)");

        // --- INT 16h: BIOS teclado ---
        put(0x16, 0x00, "Comprueba si hay una tecla en el buffer");
        put(0x16, 0x01, "Lee una tecla (esperando; retorno en AL)");
        put(0x16, 0x02, "Lee una tecla (sin esperar)");
        put(0x16, 0x03, "Estado del teclado (teclas de modificación en AL)");

        // --- INT 2Ah: BIOS fecha/hora ---
        put(0x2A, 0x00, "Lee la fecha (año/mes/día/día de semana)");
        put(0x2A, 0x01, "Fija la fecha");
        put(0x2A, 0x03, "Fija la hora (hora/minuto/segundo)");

        // --- INT 33h: ratón ---
        put(0x33, 0x00, "Inicializa el ratón");
        put(0x33, 0x01, "Muestra/oculta el cursor (BX=0 oculta, 1 muestra)");
        put(0x33, 0x02, "Lee posición y botones (CX=X, DX=Y, BX=botones)");
    }

    private DosFunctions() {}

    private static void put(int vector, int fn, String meaning) {
        TABLE.put(key(vector, fn), meaning);
    }

    /** Clave canónica {@code (vector << 8) | fn}. */
    public static long key(int vector, int fn) {
        return ((long) vector << 8) | (fn & 0xFF);
    }

    /**
     * Significado de una función (vector, número).
     *
     * @return el significado, o {@code null} si la función no está en la tabla
     */
    public static String meaning(int vector, int fn) {
        return TABLE.get(key(vector, fn));
    }

    /** True si la tabla contiene la función. */
    public static boolean has(int vector, int fn) {
        return TABLE.containsKey(key(vector, fn));
    }

    /** Número de entradas de la tabla (para tests). */
    public static int size() {
        return TABLE.size();
    }
}
