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
