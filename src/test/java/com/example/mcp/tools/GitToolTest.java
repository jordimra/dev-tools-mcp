package com.example.mcp.tools;

import com.example.mcp.ExternalProcess;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Herramienta git (spec git). Repo sintético en @TempDir (git init + commits
 * vacíos), sin red. Solo Windows (entorno objetivo).
 */
@EnabledOnOs(OS.WINDOWS)
class GitToolTest {

    private final GitTool tool = new GitTool();

    @TempDir
    Path tmp;

    private Path newRepo(int commits) throws Exception {
        Path repo = tmp.resolve("repo");
        Files.createDirectories(repo);
        run(repo, "git", "init", "-q");
        run(repo, "git", "config", "user.email", "test@test");
        run(repo, "git", "config", "user.name", "Test");
        for (int i = 1; i <= commits; i++)
            run(repo, "git", "commit", "-q", "--allow-empty", "-m", "commit-" + i);
        return repo;
    }

    private void run(Path dir, String... cmd) throws Exception {
        var r = ExternalProcess.run(List.of(cmd), 30_000, dir.toString());
        if (!r.success()) throw new IllegalStateException("Fallo: " + String.join(" ", cmd) + " — " + r.stderr());
    }

    @Test
    @DisplayName("status: árbol limpio → sin cambios pendientes")
    void statusClean() throws Exception {
        Path repo = newRepo(1);
        String out = tool.execute(Map.of("action", "status", "path", repo.toString()));
        assertTrue(out.contains("Sin cambios pendientes"), out);
    }

    @Test
    @DisplayName("log: 25 commits → 20 entradas por defecto + aviso de límite")
    void logDefault20() throws Exception {
        Path repo = newRepo(25);
        String out = tool.execute(Map.of("action", "log", "path", repo.toString()));
        assertTrue(out.contains("Test"), "autor: " + out);
        assertTrue(out.contains("commit-1"), "mensaje: " + out);
        assertTrue(out.contains("20 entrada(s)"), out);
        assertTrue(out.contains("límite de 20 alcanzado"), out);
        assertTrue(out.contains("commit-6"), "la 20ª visible (la más vieja) debe ser commit-6");
        assertTrue(!out.contains("commit-5"), "commit-5 queda fuera de las 20 más recientes");
    }

    @Test
    @DisplayName("log: max_entries 200 → todas las entradas, sin aviso")
    void logMaxEntries() throws Exception {
        Path repo = newRepo(25);
        String out = tool.execute(Map.of(
            "action", "log", "path", repo.toString(), "max_entries", 200));
        assertTrue(out.contains("25 entrada(s)"), out);
        assertTrue(out.contains("commit-25"), out);
        assertTrue(!out.contains("alcanzado"), out);
    }

    @Test
    @DisplayName("diff: muestra los cambios del working tree")
    void diffShowsChanges() throws Exception {
        Path repo = newRepo(1);
        Path f = repo.resolve("a.txt");
        Files.writeString(f, "linea1\nlinea2\n");
        run(repo, "git", "add", "a.txt");
        run(repo, "git", "commit", "-q", "-m", "add a");
        Files.writeString(f, "linea1\nlinea2-mod\n");

        String out = tool.execute(Map.of("action", "diff", "path", repo.toString()));
        assertTrue(out.contains("-linea2"), out);
        assertTrue(out.contains("+linea2-mod"), out);
    }

    @Test
    @DisplayName("diff: árbol limpio → sin cambios")
    void diffClean() throws Exception {
        Path repo = newRepo(1);
        String out = tool.execute(Map.of("action", "diff", "path", repo.toString()));
        assertTrue(out.contains("Sin cambios pendientes"), out);
    }

    @Test
    @DisplayName("status: lista ficheros modificados")
    void statusWithChanges() throws Exception {
        Path repo = newRepo(1);
        Files.writeString(repo.resolve("nuevo.txt"), "x");

        String out = tool.execute(Map.of("action", "status", "path", repo.toString()));
        assertTrue(out.contains("nuevo.txt"), out);
    }

    @Test
    @DisplayName("branch: crear y listar")
    void branchCreateAndList() throws Exception {
        Path repo = newRepo(1);
        String out = tool.execute(Map.of(
            "action", "branch", "path", repo.toString(), "sub", "create", "name", "feature-x"));
        assertTrue(out.contains("feature-x"), out);

        String list = tool.execute(Map.of(
            "action", "branch", "path", repo.toString(), "sub", "list"));
        assertTrue(list.contains("feature-x"), list);
    }

    @Test
    @DisplayName("branch: switch a rama creada")
    void branchSwitch() throws Exception {
        Path repo = newRepo(1);
        tool.execute(Map.of(
            "action", "branch", "path", repo.toString(), "sub", "create", "name", "feature-y"));
        String out = tool.execute(Map.of(
            "action", "branch", "path", repo.toString(), "sub", "switch", "name", "feature-y"));
        assertTrue(out.contains("feature-y"), out);
    }

    @Test
    @DisplayName("stash: push → list → pop")
    void stashPushPop() throws Exception {
        Path repo = newRepo(1);
        Path f = repo.resolve("s.txt");
        Files.writeString(f, "base\n");
        run(repo, "git", "add", "s.txt");
        run(repo, "git", "commit", "-q", "-m", "add s");
        Files.writeString(f, "modificado\n");

        String push = tool.execute(Map.of(
            "action", "stash", "path", repo.toString(), "sub", "push", "message", "wip"));
        assertTrue(push.contains("Stash creado"), push);

        String list = tool.execute(Map.of(
            "action", "stash", "path", repo.toString(), "sub", "list"));
        assertTrue(list.contains("wip"), list);

        String pop = tool.execute(Map.of(
            "action", "stash", "path", repo.toString(), "sub", "pop"));
        assertTrue(pop.contains("aplicado"), pop);
        assertTrue(Files.readString(f).contains("modificado"));
    }

    @Test
    @DisplayName("stash: pop sin stashes → error indicando que no hay")
    void stashPopEmpty() throws Exception {
        Path repo = newRepo(1);
        var e = assertThrows(IllegalArgumentException.class, () -> tool.execute(Map.of(
            "action", "stash", "path", repo.toString(), "sub", "pop")));
        assertTrue(e.getMessage().contains("No hay stashes"), e.getMessage());
    }

    @Test
    @DisplayName("add con paths: indexa un fichero modificado y la respuesta lo lista")
    void addPathsIndexesModifiedFile() throws Exception {
        Path repo = newRepo(1);
        Path f = repo.resolve("a.txt");
        Files.writeString(f, "base\n");
        run(repo, "git", "add", "a.txt");
        run(repo, "git", "commit", "-q", "-m", "add a");
        Files.writeString(f, "modificado\n");

        String out = tool.execute(Map.of(
            "action", "add", "path", repo.toString(), "paths", List.of("a.txt")));
        assertTrue(out.contains("a.txt"), out);
        // Comprobación directa: el fichero queda en el índice (staged)
        var r = ExternalProcess.run(List.of("git", "-C", repo.toString(),
            "diff", "--cached", "--name-only"), 30_000, null);
        assertEquals("a.txt", r.stdout().strip());
    }

    @Test
    @DisplayName("add sin paths ni all → isError indicando el uso")
    void addSinParametrosIsError() throws Exception {
        Path repo = newRepo(1);
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "add", "path", repo.toString())));
        assertTrue(e.getMessage().contains("paths"), e.getMessage());
        assertTrue(e.getMessage().contains("all:true"), e.getMessage());
    }

    @Test
    @DisplayName("add all:true indexa ficheros nuevos, modificados y eliminados")
    void addAllIndexesNuevosModificadosEliminados() throws Exception {
        Path repo = newRepo(1);
        Files.writeString(repo.resolve("a.txt"), "a\n");
        Files.writeString(repo.resolve("b.txt"), "b\n");
        run(repo, "git", "add", "-A");
        run(repo, "git", "commit", "-q", "-m", "base");
        Files.writeString(repo.resolve("a.txt"), "a-mod\n");          // modificado
        Files.delete(repo.resolve("b.txt"));                        // eliminado
        Files.writeString(repo.resolve("c.txt"), "c\n");            // nuevo

        String out = tool.execute(Map.of(
            "action", "add", "path", repo.toString(), "all", true));
        assertTrue(out.contains("a.txt"), out);
        assertTrue(out.contains("b.txt"), out);
        assertTrue(out.contains("c.txt"), out);
        // Comprobación directa: los tres cambios quedan en el índice
        var r = ExternalProcess.run(List.of("git", "-C", repo.toString(),
            "diff", "--cached", "--name-only"), 30_000, null);
        assertTrue(r.stdout().contains("a.txt") && r.stdout().contains("b.txt")
            && r.stdout().contains("c.txt"), r.stdout());
    }

    @Test
    @DisplayName("add con paths y all a la vez → solo se indexan paths (all se ignora)")
    void addPathsPrevaleceSobreAll() throws Exception {
        Path repo = newRepo(1);
        Files.writeString(repo.resolve("a.txt"), "a\n");
        Files.writeString(repo.resolve("b.txt"), "b\n");
        run(repo, "git", "add", "-A");
        run(repo, "git", "commit", "-q", "-m", "base");
        Files.writeString(repo.resolve("a.txt"), "a-mod\n");   // modificado (en paths)
        Files.writeString(repo.resolve("c.txt"), "c\n");       // nuevo (fuera de paths)

        String out = tool.execute(Map.of(
            "action", "add", "path", repo.toString(),
            "paths", List.of("a.txt"), "all", true));
        assertTrue(out.contains("a.txt"), out);
        assertTrue(out.contains("c.txt"), "c.txt aparece como sin rastrear (??): " + out);
        // Comprobación directa: solo a.txt queda indexado (all se ignoró)
        var r = ExternalProcess.run(List.of("git", "-C", repo.toString(),
            "diff", "--cached", "--name-only"), 30_000, null);
        assertEquals("a.txt", r.stdout().strip());
    }

    @Test
    @DisplayName("add con más de 200 ficheros → 200 entradas con aviso de truncamiento")
    void addMasDe200FicherosTruncado() throws Exception {
        Path repo = newRepo(1);
        for (int i = 1; i <= 205; i++)
            Files.writeString(repo.resolve("f" + String.format("%03d", i) + ".txt"), "x\n");

        String out = tool.execute(Map.of(
            "action", "add", "path", repo.toString(), "all", true));
        assertTrue(out.contains("(estado truncado a 200 entradas — límite alcanzado)"), out);
        long lineas = out.lines().count();
        assertEquals(201L, lineas, "200 entradas + línea de aviso: " + lineas);
    }

    @Test
    @DisplayName("add con ruta inexistente en paths → isError (pathspec)")
    void addRutaInexistenteIsError() throws Exception {
        Path repo = newRepo(1);
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of(
                "action", "add", "path", repo.toString(),
                "paths", List.of("no-existe.txt"))));
        assertTrue(e.getMessage().contains("pathspec"), e.getMessage());
        assertTrue(e.getMessage().contains("no-existe.txt"), e.getMessage());
    }

    @Test
    @DisplayName("commit con índice: hash de 40 hex en la respuesta + shortstat de ficheros/líneas")
    void commitIndexadoHashEShortstat() throws Exception {
        Path repo = newRepo(1);
        Path f = repo.resolve("a.txt");
        Files.writeString(f, "linea1\nlinea2\nlinea3\n");
        run(repo, "git", "add", "a.txt");

        String out = tool.execute(Map.of(
            "action", "commit", "path", repo.toString(), "message", "cambio X"));
        assertTrue(out.matches("(?s)^Commit [0-9a-f]{40}\n.*"), "hash completo: " + out);
        assertTrue(out.contains("1 file changed"), out);
        assertTrue(out.contains("3 insertions"), out);
        // El commit queda en el historial con su mensaje
        String log = tool.execute(Map.of(
            "action", "log", "path", repo.toString()));
        assertTrue(log.contains("cambio X"), log);
    }

    @Test
    @DisplayName("commit con índice vacío → isError sugiriendo add (sin --allow-empty)")
    void commitIndiceVacioSugiereAdd() throws Exception {
        Path repo = newRepo(1);
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of(
                "action", "commit", "path", repo.toString(), "message", "cambio")));
        assertTrue(e.getMessage().contains("Nada que commitear"), e.getMessage());
        assertTrue(e.getMessage().contains("'add'"), e.getMessage());
    }

    @Test
    @DisplayName("commit: message multilinea → isError indicando que debe ser de una línea")
    void commitMessageMultilineaIsError() throws Exception {
        Path repo = newRepo(1);
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of(
                "action", "commit", "path", repo.toString(),
                "message", "linea1\nlinea2")));
        assertTrue(e.getMessage().contains("una línea"), e.getMessage());
    }

    @Test
    @DisplayName("commit sin message → isError por argumento faltante")
    void commitSinMessageIsError() throws Exception {
        Path repo = newRepo(1);
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "commit", "path", repo.toString())));
        assertTrue(e.getMessage().contains("Falta el argumento 'message'"), e.getMessage());
    }

    @Test
    @DisplayName("commit con paths: commit parcial del fichero modificado sin indexar (working tree)")
    void commitParcialConPaths() throws Exception {
        Path repo = newRepo(1);
        Path f = repo.resolve("a.txt");
        Files.writeString(f, "base\n");
        run(repo, "git", "add", "a.txt");
        run(repo, "git", "commit", "-q", "-m", "base a");
        Files.writeString(f, "contenido nuevo\n"); // modificado SIN indexar

        String out = tool.execute(Map.of(
            "action", "commit", "path", repo.toString(), "message", "parcial",
            "paths", List.of("a.txt")));
        assertTrue(out.matches("(?s)^Commit [0-9a-f]{40}\n.*"), "hash completo: " + out);
        // El commit contiene el contenido del working tree de esa ruta (bypass del índice)
        var r = ExternalProcess.run(List.of("git", "-C", repo.toString(),
            "show", "HEAD:a.txt"), 30_000, null);
        assertEquals("contenido nuevo", r.stdout().strip());
        // working tree e índice limpios tras el commit parcial
        String status = tool.execute(Map.of("action", "status", "path", repo.toString()));
        assertTrue(status.contains("Sin cambios pendientes"), status);
    }

    @Test
    @DisplayName("no-repo → error indicando que no es repositorio git con la ruta")
    void notARepo() throws Exception {
        Path dir = tmp.resolve("sin-git");
        Files.createDirectories(dir);
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "status", "path", dir.toString())));
        assertTrue(e.getMessage().contains("No es un repositorio git"), e.getMessage());
        assertTrue(e.getMessage().contains("sin-git"), e.getMessage());
    }
}
