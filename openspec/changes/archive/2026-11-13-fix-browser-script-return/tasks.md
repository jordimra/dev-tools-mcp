# Tasks

## 1. Soporte de tests: simulación del retorno W3C en el driver sintético

- [x] 1.1 Añadir a `FakeWebDriver` el accesor `lastScript()` (último script recibido en `/execute/sync`) y el modo `setStrictScriptReturn(boolean)` (defecto `false`; en modo estricto el handler solo devuelve valor si el script recibido contiene `return`, y `null` en caso contrario), y el test de verificación en `W3cClientTest` (estricto: script sin `return` → valor `null`; con `return` → valor; modo por defecto: comportamiento actual invariado). Verificación: `mvn -o test -Dtest=W3cClientTest` verde.

## 2. Fix: envoltorio en `BrowserTool.script` + tests de regresión

- [x] 2.1 En `BrowserTool.script` (BrowserTool.java:421-427) envolver el código del usuario antes de llamar a `executeScript` con `return (function(){<code>}).apply(null, arguments)`, y actualizar la descripción del parámetro `code` en `inputSchema()` («Código JavaScript a ejecutar (script); basta una expresión final o un return explícito»). Incluir en la misma tarea los tests de regresión en `BrowserToolTest` (modo estricto activado): expresión suelta (`navigator.userAgent`) → valor y no `(sin valor)`; `return num` → `42`; `code:"arguments[0]"` con `args:[7]` → el script enviado (vía `lastScript()`) contiene el envoltorio con `.apply(null, arguments)` y sin error. Verificación: `mvn -o test -Dtest=BrowserToolTest` verde, con el test de expresión suelta fallando si el envoltorio se quita.

## 3. Verificación final

- [x] 3.1 Ejecutar la suite completa y el build: `mvn -o test` verde (línea base de caracterización intacta: tests existentes de `browser` y del resto sin modificaciones) y `mvn -o package` genera `target/mcp-server.jar` sin errores.

## Workflow follow-up

- Archivar el cambio tras la verificación (guiance de `archive`: comprobar que la línea base de caracterización sigue coincidiendo con el código, salvo este cambio aprobado, y resumir el resultado del archive).
