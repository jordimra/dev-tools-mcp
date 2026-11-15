# Tareas — fix-protocolo-mcp-tools-list

- [x] 1.1 Verificar la coherencia del delta con la implementación: `Main.tools()`
      registra 31 herramientas (incluida `browser`) y `McpServerProtocolTest.java:188`
      afirma 31; el delta declara 31 con `browser` en la lista. (Verificación:
      `grep` en `Main.java` y `McpServerProtocolTest.java`.)
- [x] 1.2 Ejecutar `mvn -o test` y confirmar suite verde (sin cambios de código;
      resumen pasados/fallados).
