package com.example.mcp.x86;

import java.util.List;

/**
 * Instrucción desensamblada de un .COM.
 *
 * <p>Sealed: {@link Mnemo} (mnemónico reconocido) o {@link Db} (opcode no
 * reconocido, byte suelto). Un opcode desconocido NO lanza excepción:
 * produce {@link Db} y el recorrido continúa (spec com-disasm «Opcode no reconocido»).
 */
public sealed interface Instr permits Instr.Mnemo, Instr.Db {

    /** Offset (bytes desde el inicio del binario) donde empieza la instrucción. */
    int offset();

    /** Tamaño en bytes de la instrucción. */
    int size();

    /** Instrucción reconocida: mnemónico, operandos y prefijos aplicados. */
    record Mnemo(String mnemo, List<Operand> operands, List<String> prefixes,
                 int offset, int size, byte[] raw) implements Instr {
        public Mnemo {
            operands = List.copyOf(operands);
            prefixes = List.copyOf(prefixes);
            raw = raw.clone();
        }
    }

    /** Opcode no reconocido: byte suelto. */
    record Db(int offset, byte value) implements Instr {
        @Override
        public int offset() {
            return offset;
        }

        @Override
        public int size() {
            return 1;
        }
    }
}
