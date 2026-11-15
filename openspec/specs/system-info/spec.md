# system-info Specification

## Purpose
Define el comportamiento observable de la herramienta `system_info`: la información básica del sistema donde se ejecuta el servidor (SO, JVM, procesadores y memoria) y el formato estable y acotado de su salida.

## Requirements

### Requirement: Información de sistema sin argumentos
La herramienta `system_info` SHALL no requerir argumentos y su invocación SHALL devolver en texto plano la información básica del sistema donde corre el servidor: SO (nombre, versión, arquitectura), Java (versión, vendor), número de procesadores y memoria JVM (MB usados/totales). (Fuente: evidencia observada de línea base — `SystemInfoTool` y test de caracterización `SystemInfoToolTest`.)

#### Scenario: llamada sin argumentos
- **WHEN** el cliente invoca `tools/call` con `name:"system_info"` y sin argumentos
- **THEN** el resultado es un único contenido de texto con `isError:false` que contiene las etiquetas `OS:`, `Java:`, `Procesadores:` y `Memoria:`

#### Scenario: procesadores coherentes con el entorno
- **WHEN** el cliente invoca `system_info` en una máquina con N procesadores disponibles
- **THEN** la salida contiene `Procesadores:N` (N = procesadores disponibles del `Runtime`)

### Requirement: Salida estable y acotada
La salida de `system_info` SHALL mantener un formato estable entre invocaciones repetidas (mismas etiquetas y estructura) y SHALL ser acotada en longitud (un número pequeño de líneas, sin crecimiento ilimitado), sin escribir nada en stdout salvo la respuesta del protocolo. (Fuente: evidencia observada de línea base — `SystemInfoToolTest` «formato estable en llamadas repetidas» y «salida acotada»; spec `seguridad-y-limites`, requirement «Canal stdout exclusivo».)

#### Scenario: llamadas repetidas
- **WHEN** el cliente invoca `system_info` dos veces consecutivas
- **THEN** ambas salidas contienen las etiquetas `OS:`, `Java:`, `Procesadores:` y `Memoria:` con la misma estructura

#### Scenario: longitud acotada
- **WHEN** el cliente invoca `system_info`
- **THEN** la salida es de un número pequeño de líneas (la caracterización actual asera longitud < 2000 caracteres)
