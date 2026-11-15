package com.example.mcp;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Ejecución de procesos externos compartida por las herramientas que
 * delegan en binarios de Windows (git, mvn, reg, sc, tasklist, powershell).
 *
 * Propiedades (design D2):
 *   - argv por lista (sin interpolar por shell → evita inyección vía argumentos).
 *   - timeout con destroyForcibly().
 *   - stdout y stderr capturados por separado.
 *   - Decodificación UTF-8 explícita (lección D-04: mojibake con windows-1252).
 *   - Reporte del código de salida.
 *   - stdin del hijo redirigido a entrada nula (EOF inmediato): un hijo que
 *     lee stdin (p. ej. soffice en pipe) no cuelga esperando al usuario; el
 *     servidor hereda el stdin del protocolo MCP, que nunca llega a EOF.
 *
 * No escribe en System.out (stdout es exclusivo del protocolo MCP).
 */
public class ExternalProcess {

    /** Resultado de una ejecución: salidas separadas, código de salida y timeout. */
    public record Result(int exitCode, String stdout, String stderr, boolean timedOut) {

        public boolean success() { return !timedOut && exitCode == 0; }

        /** Mensaje de error estándar para las herramientas (isError). */
        public String errorMessage() {
            if (timedOut) {
                return "Timeout: el proceso no terminó en el tiempo límite" +
                    (stderr.isBlank() ? "" : " — stderr: " + stderr.strip());
            }
            return "Exit code: " + exitCode +
                (stderr.isBlank() ? "" : " — stderr: " + stderr.strip());
        }
    }

    private ExternalProcess() {}

    /**
     * En Windows, ProcessBuilder (CreateProcess) no puede ejecutar scripts batch
     * (.cmd/.bat) directamente: `mvn` es un .cmd, mientras que `git`/`sc`/`reg`
     * son .exe.
     *
     * Busca el comando en el PATH por extensión (.exe, .cmd, .bat):
     *   1) <cmd>.exe → se usa por ruta completa (sin pasar por cmd).
     *   2) <cmd>.cmd / <cmd>.bat → `cmd /c <ruta completa> [args…]`.
     *   3) No encontrado → se devuelve el argv original: ProcessBuilder lanza
     *      IOException y la herramienta reporta el binario como no disponible.
     */
    private static List<String> resolve(List<String> argv) {
        String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
        if (!os.contains("win")) return argv;
        String cmd = argv.get(0);
        if (cmd.toLowerCase(java.util.Locale.ROOT).endsWith(".exe") || cmd.indexOf('\\') >= 0 || cmd.indexOf('/') >= 0)
            return argv; // ya es .exe o una ruta explícita

        String pathVar = System.getenv("PATH");
        if (pathVar != null) {
            String[] dirs = pathVar.split(";");
            for (String ext : new String[]{".exe", ".cmd", ".bat"}) {
                for (String dir : dirs) {
                    if (dir.isEmpty()) continue;
                    java.nio.file.Path p = java.nio.file.Path.of(dir, cmd + ext);
                    if (java.nio.file.Files.isRegularFile(p)) {
                        if (ext.equals(".exe")) {
                            var out = new java.util.ArrayList<String>(argv);
                            out.set(0, p.toString());
                            return out;
                        }
                        var wrapped = new java.util.ArrayList<String>(argv.size() + 2);
                        wrapped.add("cmd");
                        wrapped.add("/c");
                        wrapped.add(p.toString());
                        for (int i = 1; i < argv.size(); i++) wrapped.add(argv.get(i));
                        return wrapped;
                    }
                }
            }
        }
        return argv;
    }

    /**
     * Ejecuta el comando con el argv dado.
     *
     * @param argv     programa + argumentos por separado (sin shell).
     * @param timeoutMs límite de tiempo.
     * @param workDir   directorio de trabajo (null → por defecto).
     * @return Result con stdout/stderr separados, exit code y flag de timeout.
     * @throws IOException si no se puede arrancar el proceso (p. ej. binario inexistente).
     */
    public static Result run(List<String> argv, long timeoutMs, String workDir) throws IOException {
        var pb = new ProcessBuilder(resolve(argv));
        if (workDir != null) pb.directory(new java.io.File(workDir));
        Process process = pb.start();
        // stdin del hijo: EOF inmediato (cerrar el pipe tras el arranque).
        // Evita cuelgues de hijos que leen stdin (p. ej. soffice): el stdin
        // del servidor es el del protocolo MCP y nunca llegará a EOF.
        process.getOutputStream().close();
        try {
            // Lectura concurrente de ambas salidas para evitar bloqueos por buffers.
            var stdoutTask = java.util.concurrent.ForkJoinPool.commonPool()
                .submit(() -> readAll(process.getInputStream()));
            var stderrTask = java.util.concurrent.ForkJoinPool.commonPool()
                .submit(() -> readAll(process.getErrorStream()));

            boolean finished = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS);
            if (!finished) {
                process.destroyForcibly();
                process.waitFor(2, TimeUnit.SECONDS);
                return new Result(-1,
                    drainQuietly(stdoutTask), drainQuietly(stderrTask), true);
            }

            int exitCode = process.exitValue();
            return new Result(exitCode,
                drainQuietly(stdoutTask), drainQuietly(stderrTask), false);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
            throw new IOException("Interrumpido al ejecutar: " + argv.get(0), e);
        }
    }

    private static String drainQuietly(java.util.concurrent.Future<String> task) {
        try {
            return task.get(2, TimeUnit.SECONDS);
        } catch (Exception e) {
            return "";
        }
    }

    /** Lee todo el flujo decodificando como UTF-8 (lección D-04). */
    private static String readAll(InputStream in) {
        try (var reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            var sb = new StringBuilder();
            char[] buf = new char[8192];
            int n;
            while ((n = reader.read(buf)) != -1) sb.append(buf, 0, n);
            return sb.toString();
        } catch (IOException e) {
            return "";
        }
    }
}
