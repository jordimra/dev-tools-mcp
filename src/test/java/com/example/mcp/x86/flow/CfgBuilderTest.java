package com.example.mcp.x86.flow;

import com.example.mcp.x86.ComImage;
import com.example.mcp.x86.Cpu;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * CFG por recursive descent (tarea 3.1, design D4).
 *
 * <p>Fixture principal (offsets relativos al buffer, origin 256):
 * <pre>
 *  00: CMP AL,01h        [L : 0..4  ] JNE → 8 (entonces) / 4 (caída)
 *  02: JNE 0008h
 *  04: SHL AL,CL         [L2: 4..8  ] JMP → 0 (back-edge)
 *  06: JMP 0000h
 *  08: CALL 000Ch        [P : 8..11 ] → llamado 12, retorno 11
 *  11: RET               [R : 11..12] (punto de retorno)
 *  12: MOV AL,41h        [F : 12..15] RET (llamado)
 *  14: RET
 * </pre>
 */
class CfgBuilderTest {

    private static final byte[] IMAGE = {
            (byte) 0x3C, 0x01,          // 00: CMP AL,01h
            (byte) 0x75, 0x04,          // 02: JNE 0008h
            (byte) 0xD2, (byte) 0xE0,   // 04: SHL AL,CL
            (byte) 0xEB, (byte) 0xF8,   // 06: JMP 0000h
            (byte) 0xE8, 0x01, 0x00,    // 08: CALL 000Ch
            (byte) 0xC3,                // 11: RET
            (byte) 0xB0, 0x41,          // 12: MOV AL,41h
            (byte) 0xC3                 // 14: RET
    };

    // Dos llamadas anidadas: A(0) → B(8) → C(16), con retorno a cada nivel
    private static final byte[] NESTED = {
            (byte) 0xE8, 0x05, 0x00,    // 00: CALL 0008h
            (byte) 0xC3,                // 03: RET
            (byte) 0x90, (byte) 0x90, (byte) 0x90, (byte) 0x90,
            (byte) 0xE8, 0x05, 0x00,    // 08: CALL 0010h
            (byte) 0xC3,                // 11: RET
            (byte) 0x90, (byte) 0x90, (byte) 0x90, (byte) 0x90,
            (byte) 0xC3                 // 16: RET
    };

    private static ComImage image(byte[] code) {
        return new ComImage(code, 256, 256, Cpu.CPU_8086);
    }

    private static BasicBlock block(CfgResult r, int start) {
        return r.blocks().stream().filter(b -> b.start() == start).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("grafo completo: 5 bloques, predecesores/sucesores, 8 instrucciones, 1 llamada")
    void loopAndCallGraph() {
        CfgResult r = CfgBuilder.build(image(IMAGE));
        assertEquals(List.of(0, 8, 12, 11, 4),
                r.blocks().stream().map(BasicBlock::start).toList(), "orden de construcción (DFS)");
        assertEquals(8, r.instructions());
        assertEquals(1, r.calls());
        assertTrue(r.unresolved().isEmpty());
        assertFalse(r.truncated());
        assertEquals(null, r.warning());

        var l = block(r, 0);
        assertEquals(4, l.end());
        assertEquals("JNE", l.terminator());
        assertEquals(2, l.count());
        assertEquals(List.of(4), l.predecessors());
        assertEquals(List.of(4, 8), l.successors());

        var l2 = block(r, 4);
        assertEquals(8, l2.end());
        assertEquals("JMP", l2.terminator());
        assertEquals(2, l2.count());
        assertEquals(List.of(0), l2.predecessors());
        assertEquals(List.of(0), l2.successors());

        var p = block(r, 8);
        assertEquals(11, p.end());
        assertEquals("CALL", p.terminator());
        assertEquals(1, p.count());
        assertEquals(List.of(0), p.predecessors());
        assertEquals(List.of(11, 12), p.successors());

        var ret = block(r, 11);
        assertEquals(12, ret.end());
        assertEquals("RET", ret.terminator());
        assertEquals(1, ret.count());
        assertEquals(List.of(8, 12), ret.predecessors(), "P (caída de llamada) + F (retorno)");
        assertTrue(ret.successors().isEmpty());

        var f = block(r, 12);
        assertEquals(15, f.end());
        assertEquals("RET", f.terminator());
        assertEquals(2, f.count());
        assertEquals(List.of(8), f.predecessors());
        assertEquals(List.of(11), f.successors(), "arista de retorno");
    }

    @Test
    @DisplayName("back-edge: un solo bloque en 0; L2 figura como predecesor de L")
    void backEdgeNotDuplicated() {
        CfgResult r = CfgBuilder.build(image(IMAGE));
        long n = r.blocks().stream().filter(b -> b.start() == 0).count();
        assertEquals(1, n, "el bloque del bucle no se duplica");
        assertTrue(block(r, 0).predecessors().contains(4));
        assertTrue(block(r, 4).successors().contains(0));
    }

    @Test
    @DisplayName("llamada directa: bloque del llamado + arista de retorno del llamador")
    void callWithReturnEdge() {
        CfgResult r = CfgBuilder.build(image(IMAGE));
        assertTrue(block(r, 8).successors().contains(12), "arista de llamada P→F");
        assertTrue(block(r, 12).predecessors().contains(8), "F alcanzable desde P");
        assertTrue(block(r, 11).predecessors().contains(12), "retorno F→R");
    }

    @Test
    @DisplayName("JMP indirecto (FF 27 → JMP [BX], FF /4, mod=00 rm=111): no resuelto, el bloque termina ahí")
    void unresolvedJmp() {
        CfgResult r = CfgBuilder.build(image(new byte[]{(byte) 0xFF, 0x27, (byte) 0xC3}));
        var b = block(r, 0);
        assertEquals("JMP", b.terminator());
        assertEquals(2, b.end());
        var u = r.unresolved();
        assertEquals(1, u.size());
        assertEquals(0, u.get(0).offset());
        assertEquals("JMP", u.get(0).mnemo());
        assertEquals("[BX]", u.get(0).operand());
        assertEquals(0, u.get(0).block());
    }

    @Test
    @DisplayName("CALL indirecto (FF 17 → CALL [BX], FF /2, mod=00 rm=111): no resuelto + se continúa por el retorno")
    void unresolvedCall() {
        CfgResult r = CfgBuilder.build(image(new byte[]{(byte) 0xFF, 0x17, (byte) 0xC3}));
        assertEquals(2, r.blocks().size());
        assertEquals("CALL", block(r, 0).terminator());
        assertEquals("[BX]", r.unresolved().get(0).operand());
        assertEquals(List.of(2), block(r, 0).successors(), "punto de retorno tras CALL indirecta");
        assertEquals("RET", block(r, 2).terminator());
        assertEquals(List.of(0), block(r, 2).predecessors());
    }

    @Test
    @DisplayName("max_blocks=2: grafo parcial + aviso + truncado")
    void maxBlocks() {
        CfgResult r = CfgBuilder.build(image(IMAGE), 2, 20000, 8);
        assertTrue(r.truncated());
        assertNotNull(r.warning());
        assertTrue(r.warning().contains("max_blocks"));
        assertEquals(2, r.blocks().size());
    }

    @Test
    @DisplayName("max_iterations=5: bloque acotado a 5 instrucciones + aviso")
    void maxIterations() {
        byte[] nops = new byte[20];
        Arrays.fill(nops, (byte) 0x90);
        CfgResult r = CfgBuilder.build(image(nops), 256, 5, 8);
        assertTrue(r.truncated());
        assertNotNull(r.warning());
        assertEquals(5, r.instructions());
        var b = block(r, 0);
        assertEquals(5, b.count());
        assertEquals("truncado", b.terminator());
    }

    @Test
    @DisplayName("llamadas anidadas (defecto 8): se recorren las 3 capas")
    void nestedCallsDefault() {
        CfgResult r = CfgBuilder.build(image(NESTED));
        assertFalse(r.truncated());
        assertEquals(5, r.blocks().size());
        assertEquals(2, r.calls());
        assertEquals(List.of(11), block(r, 16).successors(), "retorno de C");
        assertEquals(List.of(8), block(r, 16).predecessors());
    }

    @Test
    @DisplayName("max_call_depth=1: la segunda llamada no se sigue + aviso")
    void maxCallDepth() {
        CfgResult r = CfgBuilder.build(image(NESTED), 256, 20000, 1);
        assertTrue(r.truncated());
        assertNotNull(r.warning());
        assertTrue(r.warning().contains("max_call_depth"));
        // A(0), B(8) y los puntos de retorno (11, 3); C(16) no se construye
        assertEquals(List.of(0, 8, 11, 3),
                r.blocks().stream().map(BasicBlock::start).toList());
        assertFalse(r.blocks().stream().anyMatch(b -> b.start() == 16));
    }

    @Test
    @DisplayName("opcode no reconocido (62h) no interrumpe el bloque")
    void dbDoesNotStopBlock() {
        CfgResult r = CfgBuilder.build(image(new byte[]{(byte) 0x90, (byte) 0x62, (byte) 0xC3}));
        var b = block(r, 0);
        assertEquals(3, b.count());
        assertEquals("RET", b.terminator());
        assertEquals(3, b.end());
    }

    @Test
    @DisplayName("JMP a destino fuera de la imagen: arista registrada, sin bloque destino")
    void jumpOutOfImage() {
        CfgResult r = CfgBuilder.build(image(new byte[]{(byte) 0xEB, 0x01}));
        var b = block(r, 0);
        assertEquals("JMP", b.terminator());
        assertEquals(List.of(3), b.successors(), "destino fuera de imagen");
        assertEquals(1, r.blocks().size(), "no se construye bloque fuera de la imagen");
    }

    @Test
    @DisplayName("fin de la entrada como terminador (sin salto)")
    void endOfInput() {
        CfgResult r = CfgBuilder.build(image(new byte[]{(byte) 0x90, (byte) 0xC3}));
        // NOP, RET: un bloque; una imagen sin terminador termina en 'fin'
        var b = block(r, 0);
        assertEquals("RET", b.terminator());
        CfgResult r2 = CfgBuilder.build(image(new byte[]{(byte) 0x90, (byte) 0x90}));
        assertEquals(CfgBuilder.FIN, block(r2, 0).terminator());
        assertTrue(block(r2, 0).successors().isEmpty());
    }
}
