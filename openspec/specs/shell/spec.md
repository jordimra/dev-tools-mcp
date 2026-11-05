# Herramienta de shell

## Purpose
Define la ejecución de comandos del sistema a través de la herramienta `shell` (cmd, powershell, run), su captura de salida, timeouts y codificación, y declara explícitamente su alcance de desarrollo local sin sandbox (riesgo aceptado, DEC-4).

## Requirements

### Requirement: Ejecución por shell
La acción `cmd` SHALL ejecutar el comando con `cmd.exe /c`; la acción `powershell` SHALL usar `powershell.exe -NoProfile -NonInteractive -ExecutionPolicy Bypass -Command`; la acción `run` SHALL lanzar el ejecutable directamente con sus argumentos, sin shell intermedio.

#### Scenario: comando cmd
- **WHEN** `action:cmd` con `command:"echo hola"`
- **THEN** la salida incluye "Exit code: 0" y el texto `hola`

#### Scenario: powershell
- **WHEN** `action:powershell` con un comando
- **THEN** se ejecuta sin cargar perfiles de usuario ni permitir interacción

### Requirement: Informe de ejecución
La respuesta SHALL incluir el código de salida, la duración en milisegundos y la salida; si no hay salida SHALL indicar "(sin salida)".

#### Scenario: sin salida
- **WHEN** el comando termina sin producir salida
- **THEN** la respuesta contiene "(sin salida)"

#### Scenario: stderr separado
- **WHEN** `merge_stderr:false` y el comando escribe en stderr
- **THEN** la respuesta muestra las secciones `--- stdout ---` y `--- stderr ---` separadas

### Requirement: Timeout
El servidor SHALL aplicar un timeout de 30 s por defecto y 300 s como máximo; al agotarse SHALL terminar el proceso de forma forzada y SHALL reportar error con la salida parcial capturada.

#### Scenario: timeout alcanzado
- **WHEN** el comando no termina dentro del timeout indicado
- **THEN** el resultado es un error "Timeout: el proceso no terminó en <n>s" con la salida parcial

### Requirement: Truncado de salida
La salida capturada SHALL truncarse a 50 000 caracteres con un aviso explícito del truncamiento.

#### Scenario: salida excesiva
- **WHEN** la salida supera 50 000 caracteres
- **THEN** se devuelven los primeros 50 000 caracteres con el aviso de truncado

### Requirement: Entorno y directorio
La herramienta SHALL respetar `working_dir` (respondiendo error si no existe) e inyectar las variables de entorno indicadas en `env` en el proceso hijo.

#### Scenario: working_dir inválido
- **WHEN** `working_dir` no existe
- **THEN** el resultado es un error indicando que el directorio no existe

### Requirement: Codificación por defecto
En Windows, la codificación por defecto de la salida SHALL ser windows-1252 y en otros sistemas UTF-8; el parámetro `encoding` SHALL permitir sobrescribirla (comportamiento de línea base congelado, D-04).

#### Scenario: encoding explícito
- **WHEN** se envía `encoding:"UTF-8"`
- **THEN** la salida se decodifica como UTF-8

### Requirement: Alcance sin sandbox (riesgo aceptado)
La herramienta SHALL ejecutar comandos con los permisos del usuario del servidor, sin allow-list de comandos ni restricciones de directorio; este alcance de solo desarrollo local es un riesgo documentado y aceptado (DEC-4, R-01).

#### Scenario: comando arbitrario permitido
- **WHEN** el cliente pide ejecutar un comando arbitrario
- **THEN** el servidor lo ejecuta (no existe allow-list)
