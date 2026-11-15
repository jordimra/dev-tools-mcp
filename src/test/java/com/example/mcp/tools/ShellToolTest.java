package com.example.mcp.tools;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Herramienta shell (spec shell). Tests de caracterización SOLO en scratch
 * @TempDir y con comandos inertes (echo, ping corto). El timeout se verifica
 * con ping de ~5 s y timeout: 2. La acción powershell se salta (Assumptions)
 * si powershell.exe no está en PATH del entorno.
 */
class ShellToolTest {

    private final ShellTool tool = new ShellTool();

    @TempDir
    Path tmp;

    private static Map<String, Object> args(Object... kv) {
        var m = new HashMap<String, Object>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    /** powershell.exe resolvable vía PATH (igual que lo hace el ProcessBuilder del tool). */
    private static boolean powershellDisponible() {
        try {
            Process p = new ProcessBuilder("powershell.exe", "-NoProfile", "-Command", "exit 0").start();
            p.waitFor();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    @Test
    @DisplayName("cmd: echo → exit 0 y stdout capturado")
    void cmdEcho() {
        String out = tool.execute(args("action", "cmd", "command", "echo hola-shell"));
        assertTrue(out.contains("Exit code: 0"), out);
        assertTrue(out.contains("hola-shell"), out);
        assertTrue(out.contains("--- stdout ---"), out);
    }

    @Test
    @DisplayName("cmd: exit 3 → exit code 3 (isError solo si el tool lanza; aquí no)")
    void cmdExitCode() {
        String out = tool.execute(args("action", "cmd", "command", "exit 3"));
        assertTrue(out.contains("Exit code: 3"), out);
    }

    @Test
    @DisplayName("powershell: Write-Output → stdout (requiere powershell.exe en PATH)")
    void powershellWriteOutput() {
        Assumptions.assumeTrue(powershellDisponible(),
                "powershell.exe no disponible en PATH (entorno sin PowerShell clásico)");
        String out = tool.execute(args("action", "powershell", "command", "Write-Output ps-ok"));
        assertTrue(out.contains("Exit code: 0"), out);
        assertTrue(out.contains("ps-ok"), out);
    }

    @Test
    @DisplayName("run: ejecutable directo con argumentos (cmd.exe /c echo)")
    void runDirecto() {
        String out = tool.execute(args("action", "run", "command", "cmd.exe", "args", List.of("/c", "echo run-ok")));
        assertTrue(out.contains("Exit code: 0"), out);
        assertTrue(out.contains("run-ok"), out);
    }

    @Test
    @DisplayName("timeout: ping de ~5 s con timeout: 2 → excepción «Timeout» (isError)")
    void timeoutProceso() {
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> tool.execute(args("action", "cmd", "command", "ping -n 6 127.0.0.1", "timeout", 2)));
        assertTrue(e.getMessage().contains("Timeout"), e.getMessage());
        assertTrue(e.getMessage().contains("no terminó en 2s"), e.getMessage());
    }

    @Test
    @DisplayName("truncado a 50 000 caracteres con aviso")
    void salidaTruncada() {
        // 6000 líneas × 10 chars = 66 000 > 50 000 (y < 100 000: el lector termina de leer)
        String out = tool.execute(args("action", "cmd",
                "command", "for /L %i in (1,1,6000) do @echo ABCDEFGHIJ"));
        assertTrue(out.contains("salida truncada a 50000 caracteres"), "longitud=" + out.length());
        assertTrue(out.contains("ABCDEFGHIJ"), out);
        assertTrue(out.length() < 60000, "la salida debe truncarse; longitud=" + out.length());
    }

    @Test
    @DisplayName("merge_stderr=false: stderr en su propia sección")
    void mergeStderrSeparado() {
        String out = tool.execute(args("action", "cmd", "command", "echo err-line 1>&2", "merge_stderr", false));
        assertTrue(out.contains("--- stderr ---"), out);
        assertTrue(out.contains("err-line"), out);
        assertFalse(out.contains("(sin salida)"), out);
    }

    @Test
    @DisplayName("env: variable inyectada visible desde el proceso")
    void envInyectada() {
        String out = tool.execute(args("action", "cmd", "command", "echo %MI_VAR%",
                "env", Map.of("MI_VAR", "valor-test")));
        assertTrue(out.contains("valor-test"), out);
    }

    @Test
    @DisplayName("working_dir: el proceso hereda el directorio indicado")
    void workingDir() {
        String out = tool.execute(args("action", "cmd", "command", "cd", "working_dir", tmp.toString()));
        assertTrue(out.contains(tmp.toString()), out);
    }

    @Test
    @DisplayName("working_dir inexistente → error")
    void workingDirNoExiste() {
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> tool.execute(args("action", "cmd", "command", "echo hola",
                        "working_dir", tmp.resolve("no_existe").toString())));
        assertTrue(e.getMessage().contains("working_dir no existe"), e.getMessage());
    }

    @Test
    @DisplayName("sin salida: (sin salida) en la respuesta")
    void sinSalida() {
        String out = tool.execute(args("action", "cmd", "command", "exit 0"));
        assertTrue(out.contains("(sin salida)"), out);
    }

    @Test
    @DisplayName("falta command → IllegalArgumentException")
    void faltaCommand() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> tool.execute(args("action", "cmd")));
        assertTrue(e.getMessage().contains("Falta el parámetro 'command'"), e.getMessage());
    }

    @Test
    @DisplayName("acción desconocida → IllegalArgumentException")
    void accionDesconocida() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> tool.execute(args("action", "bash", "command", "echo x")));
        assertTrue(e.getMessage().contains("Acción desconocida"), e.getMessage());
    }
}