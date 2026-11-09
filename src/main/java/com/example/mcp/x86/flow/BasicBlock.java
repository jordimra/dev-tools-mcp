package com.example.mcp.x86.flow;

import com.example.mcp.x86.Instr;

import java.util.List;

/**
 * Bloque básico del CFG (design D4).
 *
 * <p>Todos los offsets son relativos al buffer (0-based); la capa de tools
 * los convierte a direcciones absolutas con {@code origin + offset}.
 *
 * @param start        offset de la primera instrucción del bloque
 * @param end          offset siguiente a la última instrucción (fin del bloque)
 * @param terminator   mnemónico del terminador: {@code RET/RETF/JMP/CALL/HLT/INT},
 *                     un Jcc (p. ej. {@code JNE}), {@code "fin"} o {@code "truncado"}
 * @param instructions instrucciones del bloque (orden de ejecución)
 * @param predecessors bloques que saltan/llaman a este (offsets de inicio)
 * @param successors   destinos de salto/llamada/retorno de este bloque
 */
public record BasicBlock(
        int start,
        int end,
        String terminator,
        List<Instr> instructions,
        List<Integer> predecessors,
        List<Integer> successors) {

    public BasicBlock {
        instructions = List.copyOf(instructions);
        predecessors = List.copyOf(predecessors);
        successors = List.copyOf(successors);
    }

    /** Número de instrucciones del bloque. */
    public int count() {
        return instructions.size();
    }
}
