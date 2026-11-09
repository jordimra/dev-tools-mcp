package com.example.mcp.x86;

/**
 * Operando de una instrucción 16 bits.
 *
 * <p>Sealed: solo {@link Reg} (registro o segmento), {@link Imm} (inmediato)
 * y {@link Mem} (memoria 16 bits, sin SIB). Se usa pattern matching en
 * {@code switch} por parte del decodificador y las tools.
 */
public sealed interface Operand permits Operand.Reg, Operand.Imm, Operand.Mem {

    /** Representación textual en lenguaje ensamblador (p. ej. {@code AX}, {@code 09h}, {@code [BX+SI]}). */
    String toAssembly();

    /** Registro de 16 bits (o registro de segmento: ES/CS/SS/DS). */
    record Reg(int reg, String name) implements Operand {
        @Override
        public String toAssembly() {
            return name;
        }
    }

    /**
     * Inmediato. {@code sizeBits} es 8 o 16 (afecta al formato hexadecimal).
     * {@code relative} marca un destino relativo (Jcc/JMP/CALL/LOOP*): el valor
     * es un offset 0-based dentro del buffer y la capa de listado lo rebasa a
     * {@code origin} (design D-07). Los demás inmediatos son absolutos.
     */
    record Imm(long value, int sizeBits, boolean relative) implements Operand {
        /** Inmediato absoluto (defecto). */
        public Imm(long value, int sizeBits) {
            this(value, sizeBits, false);
        }

        @Override
        public String toAssembly() {
            return String.format("%0" + (sizeBits == 8 ? 2 : 4) + "Xh", value);
        }
    }

    /**
     * Memoria 16 bits: base e index (pueden ser null) + desplazamiento.
     * Los 8 modos del ModR/M se expresan con estas tres componentes.
     */
    record Mem(Reg base, Reg index, int disp16) implements Operand {
        @Override
        public String toAssembly() {
            var sb = new StringBuilder("[");
            if (base == null && index == null) {
                sb.append(Integer.toHexString(disp16)).append('h');
            } else {
                if (base != null) sb.append(base.name());
                if (index != null) {
                    if (base != null) sb.append('+');
                    sb.append(index.name());
                }
                if (disp16 != 0) {
                    sb.append(disp16 >= 0 ? '+' : '-')
                      .append(Integer.toHexString(Math.abs(disp16))).append('h');
                }
            }
            sb.append(']');
            return sb.toString();
        }
    }
}
