# Tareas — repo-docs-hygiene

- [x] 1.1 Crear `README.md` según D2 (31 herramientas, arquitectura,
      build/tests/smoke, registro en cliente, restricciones).
- [x] 1.2 Sustituir `.gitignore` según D1 y verificar con
      `git status --ignored --short` que `target/`, `driver/`, `node_modules/`,
      `.agents/`, `.atl/`, `.vscode/` siguen ignorados.
      Nota: en el worktree de ejecución solo existe `target/` de los
      directorios ignorados (los gitignored no se materializan en un worktree
      nuevo), así que `git status --ignored` muestra `!! target/`; el resto se
      verifica por las entradas de `.gitignore` (patrón presente en cada caso).
- [x] 1.3 Corregir el comentario de `Main.java:91` (D3).
- [x] 4.1 [APROBACIÓN — decisión delegada por el usuario (revisión
      2026-11-15), cierra DEC-7/R-11] Eliminar `package.json`,
      `package-lock.json` y `node_modules/` (residuo npm deprecated, D4).
      Verificación: `git rm` de los dos ficheros y borrado del directorio;
      `mvn -o test` verde tras la eliminación.
