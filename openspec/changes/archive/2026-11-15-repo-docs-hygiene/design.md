# Design — repo-docs-hygiene

## Decisiones

- **D1 — `.gitignore` propio (español).** Entradas que se conservan porque hay
  directorios ignorados presentes en el repo: `target/` (Maven), `driver/`
  (binarios WebDriver ~48 MB), `node_modules/` (por si reaparece), `.agents/`
  (skills de agentes), `.vscode/` (config local), logs (`*.log`, `logs/`),
  temporales de editor/OS (`.idea/`, `*.swp`, `*.swo`, `.DS_Store`,
  `Thumbs.db`). Se descartan las entradas de la otra extensión (`build/`,
  `extension/`, `sandbox/`, `dev-dist/`, `.vscode-test/`, `.env`,
  `*.prefactpro.json`, `windowbuilder`, `coverage/`, `dist*`). `.atl/` queda
  fuera: se auto-ignora con su propio `.gitignore` (`*`). Verificación:
  `git status --ignored` debe seguir mostrando `!!` para `.agents/`, `.atl/`,
  `.vscode/`, `driver/`, `target/` tras el cambio.

- **D2 — README.md** (español, ~100 líneas): resumen, tabla de las 31
  herramientas (nombre + descripción de una línea, tomada de `Main.tools()` y
  de las descripciones de cada `Tool`), arquitectura en 5 líneas, requisitos
  (JDK 21 + Maven + repositorio local offline), build/tests/smoke, snippet de
  registro en cliente MCP (`java -jar target\mcp-server.jar` sobre stdio),
  restricciones de diseño (stdout/stderr, DEC-4, offline) y apunte a
  `docs/openspec/`. Sin inventar comportamientos: solo lo verificado.

- **D3 — Comentario `Main.java:91`** →
  `// image, pdf, available (Tika Parser OCR 3.3.0 delega en Tesseract; solo lectura)`.

- **D4 — Eliminación del residuo npm [APROBACIÓN].** `git rm package.json
  package-lock.json` + `Remove-Item node_modules -Recurse -Force`. Verificación
  previa (ya hecha en la planificación): `grep` de `uv|npm|node_modules` en
  `src/` y `pom.xml` → 0 referencias; solo citas históricas en
  `docs/openspec/` (no se modifican). Impacto: nulo en build/tests (Maven es
  la única fuente de dependencias).

## Impacto

- Bucle monohilo: sin impacto.
- stdout/stderr: sin impacto.
- Riesgo: bajo; el único paso destructivo (D4) está verificado y aprobado.
