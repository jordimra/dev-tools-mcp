package com.example.mcp.x86;

/**
 * CPU objetivo para el desensamblado de .COM (16 bits).
 *
 * <p>El gating de opcodes (design D3) se basa en {@link #is186Plus()}:
 * las instrucciones nuevas del 80186/V20 (PUSHA/POPA, la familia {@code 60h-6Bh},
 * ENTER, LEAVE y los subopcodes {@code 0F} de 80186) solo se reconocen con esas
 * CPUs; en 8086 producen {@code DB}. Los PUSH/POP de segmento básicos
 * (PUSH ES/CS/DS, POP ES/SS/DS) y PUSHF/POPF son válidos también en 8086 (D-14).
 */
public enum Cpu {

    CPU_8086("8086"),
    CPU_80186("80186"),
    CPU_V20("v20");

    private final String name;

    Cpu(String name) {
        this.name = name;
    }

    /** Nombre canónico (el que se muestra en la salida). */
    public String label() {
        return name;
    }

    /**
     * Parsea el nombre de la CPU (insensible a mayúsculas y espacios).
     *
     * @throws IllegalArgumentException si el valor no está soportado
     */
    public static Cpu parse(String raw) {
        String r = raw == null ? "" : raw.trim().toLowerCase();
        return switch (r) {
            case "8086", "8088" -> CPU_8086;
            case "80186", "186" -> CPU_80186;
            case "v20", "v30", "nec v20", "nec v30" -> CPU_V20;
            default -> throw new IllegalArgumentException(
                "CPU no soportada: '" + raw + "'. Soportadas: 8086, 80186, v20");
        };
    }

    /**
     * True si la CPU soporta opcodes del 80186 o posteriores.
     * El V20/V30 se tratan con el ISA de 16 bits del 80186 (design D3).
     */
    public boolean is186Plus() {
        return this == CPU_80186 || this == CPU_V20;
    }
}
