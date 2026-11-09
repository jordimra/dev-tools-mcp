package com.example.mcp.x86.flow;

/**
 * Destino de salto/llamada no resuelto: indirecto (por registro o por
 * memoria, p. ej. {@code JMP BX}, {@code CALL [DI]}) — spec com-cfg
 * «Destinos no resueltos». El bloque termina en esa instrucción y el
 * recorrido continúa con el resto de bloques alcanzables.
 *
 * @param offset  offset de la instrucción (relativo al buffer)
 * @param mnemo   mnemónico: {@code JMP} o {@code CALL}
 * @param operand operando indirecto (p. ej. {@code BX}, {@code [DI]})
 * @param block   offset de inicio del bloque que contiene la instrucción
 */
public record Unresolved(int offset, String mnemo, String operand, int block) {
}
