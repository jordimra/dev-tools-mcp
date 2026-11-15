# Propuesta: Sincronizar el contexto de `openspec/config.yaml` con la arquitectura actual

## Por qué

Las secciones `context` y `rules.design` de `openspec/config.yaml` describen la
arquitectura **pre-migración al SDK** y una orden de defectos obsoleta. Este
fichero es la restricción obligatoria de todos los artefactos OpenSpec; su
contenido desactualizado expone a cada propuesta futura a diseñarse contra una
arquitectura inexistente o a "corregir" defectos ya corregidos:

1. **"JSON-RPC 2.0 línea a línea implementado a mano (JsonUtil, sin
   framework)"** (`config.yaml:9`): obsoleto desde el cambio archivado
   `migrate-to-official-mcp-sdk`; el protocolo lo gestiona el SDK oficial
   (`mcp-core` 2.1.0) y `JsonUtil` solo lo usa el pre-filtro
   `StdioProtocolGuard` y los tests.
2. **"Defectos conocidos que DEBEN resolverse en el primer cambio: D-01 y
   D-02"** (`config.yaml:23-26`): ambos corregidos con tests de regresión —
   D-01 por P-09/P-10 en `McpServerProtocolTest.java:226-248` y la spec
   `protocolo-mcp` («Parámetros de tipo incorrecto…», "corrige el defecto
   D-01 de la línea base", DEC-1); D-02 por F-06 en
   `FileToolFindFilesTest.java` (DEC-2).
3. **Regla «respetar la arquitectura existente (Main → McpServer → Tool +
   JsonUtil)»** (`config.yaml:60-61`): `McpServer.java` ya no existe; la
   arquitectura actual es `Main → McpServerFactory → StdioProtocolGuard →
   transporte stdio del SDK mcp-core 2.1.0 → ToolAdapter → Tool`
   (documentada en `README.md` y `McpServerFactory.java`).

## Qué cambios

- `openspec/config.yaml` → `context`: sustituir la línea de arquitectura por la
  actual (SDK oficial + pre-filtro `StdioProtocolGuard` conservando las
  semánticas de línea base) y sustituir el bloque «Defectos conocidos que
  DEBEN resolverse en el primer cambio» por una nota de que D-01 y D-02 están
  **resueltos** (referencia al cambio que corrigió cada uno y a su test de
  regresión).
- `openspec/config.yaml` → `rules.design`: actualizar la referencia de
  arquitectura a `Main → McpServerFactory → StdioProtocolGuard → SDK →
  ToolAdapter → Tool`.
- Sin cambios de código, specs, tests ni dependencias.

## Capacidades

### Nuevas capacidades

(ninguna)

### Capacidades modificadas

(ninguna — cambio de documentación pura: sin cambios de requisitos de
comportamiento; el cambio declara `skip_specs: true`, precedente
`repo-docs-hygiene`)

## Impacto

Solo `openspec/config.yaml` (secciones `context` y `rules.design`). Sin efecto
sobre `src/`, `openspec/specs/`, `mvn -o test` ni sobre el fat JAR.

## Fuera de alcance

- No se modifica `openspec/specs/`, `src/`, `pom.xml`, `README.md` ni
  `docs/openspec/`.
- No se altera ningún comportamiento observable, quirk congelado (DEC-3) ni el
  alcance de desarrollo local (DEC-4).
- No se tocan `rules.proposal`, `rules.specs`, `rules.tasks` ni `operations`
  (solo la línea de arquitectura de `rules.design` y la sección `context`).
