package com.example.mcp.x86.flow;

import java.util.List;

/**
 * Resultado de la construcción del CFG (design D4).
 *
 * <p>Los offsets de {@link #blocks()} y {@link #unresolved()} son relativos al
 * buffer (0-based).
 *
 * @param blocks       bloques en orden de construcción
 * @param unresolved   destinos de salto/llamada indirectos
 * @param instructions total de instrucciones desensambladas
 * @param calls        número de {@code CALL} encontradas
 * @param truncated    true si el recorrido se acotó por alguno de los límites
 * @param warning      aviso de truncamiento (null si no se truncó)
 */
public record CfgResult(List<BasicBlock> blocks, List<Unresolved> unresolved,
                        int instructions, int calls, boolean truncated, String warning) {

    public CfgResult {
        blocks = List.copyOf(blocks);
        unresolved = List.copyOf(unresolved);
    }
}
