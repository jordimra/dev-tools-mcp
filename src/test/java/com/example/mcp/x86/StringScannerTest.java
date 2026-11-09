package com.example.mcp.x86;

import com.example.mcp.x86.StringScanner.Hit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Detector de cadenas (tarea 7.1, design D6, spec com-strings).
 *
 * <p>Fixture principal (origin 256): {@code LEA DX,012Ch} en offset 0 y la
 * cadena {@code "Hello, world$"} en offset 44 (dirección absoluta 012Ch).
 */
class StringScannerTest {

    private static byte[] helloWorldBinary() {
        byte[] code = new byte[57];
        // offset 0: LEA DX,012Ch (8D /1, mod=00 reg=DX(2) rm=6 → [disp16]; tabla Intel 8086)
        code[0] = (byte) 0x8D;
        code[1] = 0x16;
        code[2] = 0x2C;
        code[3] = 0x01;
        code[4] = (byte) 0xB4; code[5] = 0x09;   // MOV AH,09h
        code[6] = (byte) 0xCD; code[7] = 0x21;   // INT 21h
        code[8] = (byte) 0xC3;                   // RET
        // offsets 9..43: relleno 0x00 (no imprimible)
        System.arraycopy("Hello, world$".getBytes(java.nio.charset.StandardCharsets.US_ASCII),
                0, code, 44, 13);
        return code;
    }

    private static List<Instr> decodeAll(byte[] code) {
        var out = new java.util.ArrayList<Instr>();
        int pos = 0;
        while (pos < code.length) {
            Instr in = X86Decoder.decode(code, pos, Cpu.CPU_8086);
            out.add(in);
            pos += in.size();
        }
        return out;
    }

    @Test
    @DisplayName("Hello, world$ detectada con offset/longitud/tipo (spec «cadena $ de Hello World»)")
    void helloWorldDollar() {
        var hits = StringScanner.scan(helloWorldBinary(), 4);
        assertEquals(1, hits.size());
        Hit h = hits.get(0);
        assertEquals(44, h.offset());
        assertEquals(13, h.length(), "12 caracteres + $");
        assertTrue(h.dollarTerminated());
        assertEquals("Hello, world$", h.text());
    }

    @Test
    @DisplayName("bytes no imprimibles antes de la cadena: solo la corrida imprimible (spec «varios bytes no imprimibles»)")
    void nonPrintableBefore() {
        byte[] code = {0x01, 0x02, (byte) 'H', (byte) 'i', (byte) '$'};
        var hits = StringScanner.scan(code, 4);
        assertEquals(1, hits.size());
        assertEquals(2, hits.get(0).offset());
        assertEquals(3, hits.get(0).length());
        assertEquals("Hi$", hits.get(0).text());
        assertTrue(hits.get(0).dollarTerminated());
    }

    @Test
    @DisplayName("corrida menor que min_len (4) descartada (spec «corrida corta descartada»)")
    void shortRunDiscarded() {
        byte[] code = {(byte) 'A', (byte) 'B', (byte) 'C', 0x00};
        assertTrue(StringScanner.scan(code, 4).isEmpty(), "3 < 4 → descartada");
        assertEquals(1, StringScanner.scan(code, 3).size(), "3 ≥ 3 → reportada");
    }

    @Test
    @DisplayName("min_len:2 respeta el umbral (spec «min_len explícito»)")
    void minLenTwo() {
        byte[] code = {(byte) 'A', (byte) 'B', 0x00, (byte) 'C', (byte) 'D', (byte) 'E', 0x00};
        var hits = StringScanner.scan(code, 2);
        assertEquals(2, hits.size(), "ambas corridas (2 y 3) reportadas");
        assertEquals(0, hits.get(0).offset());
        assertEquals(2, hits.get(0).length());
        assertEquals(3, hits.get(1).offset());
        assertEquals(3, hits.get(1).length());
    }

    @Test
    @DisplayName("cadena $ no se duplica como corrida genérica al solaparse")
    void dollarNotDuplicated() {
        byte[] code = {(byte) 'A', (byte) 'B', (byte) 'C', (byte) '$', 0x00};
        var hits = StringScanner.scan(code, 2);
        assertEquals(1, hits.size(), "una sola entrada para la corrida ABC$");
        assertTrue(hits.get(0).dollarTerminated());
        assertEquals(4, hits.get(0).length());
    }

    @Test
    @DisplayName("tabulador cuenta como imprimible (corrida a\\tb de 3 con min_len 3)")
    void tabIsPrintable() {
        byte[] code = {(byte) 'a', 0x09, (byte) 'b', 0x00};
        assertEquals(0, StringScanner.scan(code, 4).size(), "3 < 4 → descartada");
        assertEquals(1, StringScanner.scan(code, 3).size(), "3 ≥ 3 → reportada");
        assertEquals("a\tb", StringScanner.scan(code, 3).get(0).text());
    }

    @Test
    @DisplayName("min_len ≤ 0 → IllegalArgumentException (spec «min_len inválido»)")
    void minLenInvalid() {
        assertThrows(IllegalArgumentException.class, () -> StringScanner.scan(new byte[]{1}, 0));
        var ex = assertThrows(IllegalArgumentException.class, () -> StringScanner.scan(new byte[]{1}, -3));
        assertTrue(ex.getMessage().contains("-3"), ex.getMessage());
    }

    @Test
    @DisplayName("LEA DX,012Ch → referencia asociada a la cadena en 012Ch (spec «LEA a la cadena»)")
    void leaReference() {
        byte[] code = helloWorldBinary();
        var refs = StringScanner.findRefs(decodeAll(code), 256 + 44);
        assertEquals(1, refs.size());
        var r = (Instr.Mnemo) refs.get(0);
        assertEquals("LEA", r.mnemo());
        assertEquals(0, r.offset());
    }

    @Test
    @DisplayName("MOV DX,inme16 que apunta a la cadena → referencia asociada")
    void movImmReference() {
        byte[] code = new byte[50];
        code[0] = (byte) 0xBA; code[1] = 0x2C; code[2] = 0x01; // MOV DX,012Ch
        code[3] = (byte) 0xC3;                                  // RET
        System.arraycopy("hi$".getBytes(java.nio.charset.StandardCharsets.US_ASCII),
                0, code, 44, 3);                                 // cadena en offset 44 → 012Ch
        var refs = StringScanner.findRefs(decodeAll(code), 256 + 44);
        assertEquals(1, refs.size(), "el inme16 012Ch apunta a la cadena");
        assertEquals("MOV", ((Instr.Mnemo) refs.get(0)).mnemo());
        // Y NO referencia otra dirección
        assertTrue(StringScanner.findRefs(decodeAll(code), 256 + 45).isEmpty());
    }

    @Test
    @DisplayName("cadena sin referencia conocida → refs vacía (spec «cadena sin referencia»)")
    void noReference() {
        byte[] code = new byte[20];
        System.arraycopy("hello$".getBytes(java.nio.charset.StandardCharsets.US_ASCII),
                0, code, 10, 6);
        assertTrue(StringScanner.findRefs(decodeAll(code), 256 + 10).isEmpty());
    }
}
