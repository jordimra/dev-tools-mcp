# Proposal

## Why

El servidor expone solo 9 herramientas (diagnóstico §1) y no cubre git, Maven, datos estructurados, procesos/servicios/registro de Windows ni utilidades comunes (fechas, encoding, hashing, ZIP, plantillas). Este cambio amplía el catálogo en 16 herramientas para cubrir el ciclo de desarrollo local sin salir del harness.

## What Changes

- **16 herramientas nuevas** que implementan `Tool` y se registran en `Main.java`, en cuatro grupos: productividad/código (`git`, `maven`, `clipboard`, `diff`), datos/documentos (`csv`, `xml`, `json`, `properties`), sistema (`process`, `registry`, `service`) y utilidades (`datetime`, `encoding`, `hash`, `template`, `zip`).
- **Sin dependencias de runtime nuevas:** solo JDK 21 y binarios de Windows vía `ProcessBuilder` (git, mvn, reg, sc, tasklist, powershell); si un binario falta, respuesta `isError:true` clara. (`clipboard` figura dos veces en la petición del usuario; se implementa una sola vez.)
- Se extienden a las nuevas herramientas los límites de salida y el alcance de desarrollo local documentado (DEC-4), que pasa a cubrir también `process`, `service` y `registry` (alto privilegio, riesgo declarado en la spec).
- **Prerrequisito de línea base (config + DEC-1/DEC-2):** al ser el primer cambio OpenSpec, incluye los fixes D-01 (`McpServer` responde -32602 en vez de crash) y D-02 (glob `find_files`) con tests de regresión (P-09/P-10, F-06) y la infraestructura de tests JUnit 5 de DEC-5.

## Fuera de alcance

- Allow-lists, sandboxes o restricciones de rutas: se mantiene el alcance DEC-4 (dev local de confianza).
- Dependencias de runtime nuevas; cambios de protocolo (prompts, resources, structuredContent).
- JSONPath y JSON Schema completos: solo el subconjunto documentado en `json`.
- Quirks congelados Q-01…Q-06; soporte operativo en Unix/macOS (Windows-first).

## Capabilities

### New Capabilities

- `git`: repos locales: log, diff, status, blame, stash, branch.
- `maven`: goals, pom.xml, dependencias del repo local.
- `clipboard`: leer/escribir portapapeles de Windows (texto).
- `diff`: comparar ficheros/strings; generar y aplicar patches.
- `csv`: leer, filtrar, transformar, escribir CSV.
- `xml`: parse, XPath, validación XSD, formateo.
- `json`: parse, JSONPath, validación de schema, formateo.
- `properties`: .properties, .ini, .env (leer/escribir).
- `process`: listar, matar por PID/nombre, puertos ocupados.
- `registry`: leer claves y valores del registro de Windows.
- `service`: listar, iniciar, detener servicios de Windows.
- `datetime`: zonas horarias, formateo, diferencias.
- `encoding`: Base64, URL, hex, charset.
- `hash`: MD5, SHA-1, SHA-256, HMAC (texto o fichero).
- `template`: plantillas Mustache-style sin dependencias.
- `zip`: crear, listar, extraer ZIP y JAR.

### Modified Capabilities

- `protocolo-mcp`: el requirement «Enumaración de herramientas» pasa de 9 a 25 herramientas.
- `seguridad-y-limites`: los requirements «Límites de salida por herramienta» y «Alcance de desarrollo local» se extienden a las nuevas herramientas y sus límites.

## Impact

- **Nuevos:** 16 clases en `com.example.mcp.tools`, registro en `Main.java`, JUnit 5 + maven-surefire-plugin 3.2.5 (solo scope de test; DEC-5, verificado offline).
- **Modificados:** `McpServer.java` (D-01), `FileTool.java` (D-02, FileTool.java:357-358), `pom.xml` (solo dependencias de test).
- **Canal de protocolo:** sin cambios; stdout solo JSON-RPC, logs en stderr (seguridad-y-limites).
