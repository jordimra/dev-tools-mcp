# Design

## Context

Dos problemas documentales independientes detectados en la revisión de mejoras
2026-11-15 (M04+M05; ver proposal.md — Por qué): un bloque de comentario
obsoleto y contradictorio en `pom.xml` sobre la dependencia OCR, y la ausencia
de spec para la herramienta `system_info`. Ambos son cambios de documentación
pura (sin código de producción modificado).

## Goals / Non-Goals

**Goals:**
- `pom.xml` sin auto-contradicción sobre la dependencia OCR declarada.
- Trazabilidad spec→implementación completa: 31/31 herramientas con spec.

**Non-Goals:**
- No modificar dependencias, versiones ni plugins.
- No cambiar el comportamiento de `system_info`.

## Decisions

### D1 — Comentario de `pom.xml`: eliminar el bloque obsoleto
Se elimina el primer bloque (líneas ~86-94, que afirma "se usa `tika-parsers`
que contiene el código real de OCR") y se conserva el segundo (líneas
~95-104), que describe correctamente `tika-parser-ocr-module` + `tika-core` —
las dependencias efectivamente declaradas (verificadas en el build offline
actual). Alternativa: redactar un bloque único fusionado — descartada por
minimizar el diff; el bloque conservado ya es completo y correcto.

### D2 — Spec `system-info`: capacidad nueva con 2 requirements ADDED
- **Información de sistema sin argumentos**: sin argumentos; salida de texto
  con OS (nombre, versión, arquitectura), Java (versión, vendor),
  procesadores y memoria JVM (MB usados/totales). Escenarios: llamada sin
  argumentos con las 4 etiquetas; `Procesadores:N` coherente con
  `Runtime.availableProcessors()`.
- **Salida estable y acotada**: formato estable entre llamadas repetidas y
  longitud acotada; sin escritura en stdout fuera de la respuesta del
  protocolo. Escenarios: etiquetas presentes en dos llamadas consecutivas;
  longitud < 2000 caracteres (coherente con
  `SystemInfoToolTest.salidaAcotada`).
Fuente de los requirements: evidencia observada — código
(`SystemInfoTool.java:38-53`) y tests de caracterización
(`SystemInfoToolTest`); el diagnóstico inicial no registró salida en vivo de
esta herramienta (fuera de las 8 de 9 observadas en vivo). Alternativa: un
requisito único fusionado — rechazada (son dos comportamientos observables
distintos: contenido y estabilidad/límite).

## Risks / Trade-offs

- [La spec quede desfasada si la herramienta cambia] → es una caracterización
  de línea base; cualquier cambio futuro de `system_info` deberá traer su
  delta de spec (flujo OpenSpec estándar).
- [Errores de edición del comentario rompan el pom] → el diff solo toca
  líneas de comentario; verificar con `mvn -o compile` tras la edición.

## Migration Plan

Sin migración. Rollback: `git revert`. El archivo del pom sigue siendo
funcionalmente idéntico (comentarios).
