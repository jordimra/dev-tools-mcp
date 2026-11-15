# Spec Delta

## ADDED Requirements

### Requirement: Registro de peticiones
El servidor SHALL registrar en stderr, por cada `tools/call` atendido, el nombre de la herramienta, la duración en milisegundos y el resultado (éxito o error), sin escribir nada en stdout (canal exclusivo del protocolo, requirement «Canal stdout exclusivo»). (Requirement nuevo — propuesta add-request-logging-smoke; la línea base solo registraba los errores de herramienta en stderr, `ToolAdapter`.)

#### Scenario: petición registrada en stderr
- **WHEN** el cliente invoca `echo` con éxito
- **THEN** stderr contiene una línea con el nombre de la herramienta, la duración en ms y el resultado, y stdout solo contiene la respuesta JSON-RPC

#### Scenario: petición fallida registrada
- **WHEN** la herramienta lanzada responde con error
- **THEN** stderr registra la herramienta y el resultado de error (el mensaje ya se devuelve al cliente como `isError:true`)
