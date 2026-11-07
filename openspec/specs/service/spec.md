# Herramienta Servicios de Windows (service)

## Purpose
Listado, inicio y parada de servicios de Windows, expuestos como herramienta `service`.

## Requirements

### Requirement: Listado de servicios
La acción `list` SHALL devolver una tabla de servicios (nombre, nombre para mostrar, estado, tipo de arranque) con filtros opcionales por estado o nombre y un límite de 200 entradas con aviso de truncamiento. (Requirement nuevo — propuesta add-tool-suite; convención de línea base de salidas acotadas: diagnóstico §1.)

#### Scenario: listado completo
- **WHEN** se invoca `list` sin filtros
- **THEN** la respuesta es una tabla de servicios con estado y tipo de arranque

#### Scenario: filtro por estado
- **WHEN** se invoca `list` con `state:RUNNING`
- **THEN** solo se devuelven los servicios en ejecución

### Requirement: Inicio y parada de servicios
Las acciones `start` y `stop` SHALL aplicar la acción a un único servicio identificado por nombre, reportar el estado resultante, y SHALL responder `isError:true` cuando el servicio no existe o la operación falla por privilegios. (Requirement nuevo — propuesta add-tool-suite; alcance DEC-4 extendido a herramientas de sistema por la propuesta, riesgo declarado.)

#### Scenario: parada de servicio
- **WHEN** se invoca `stop` sobre un servicio existente y en ejecución, con privilegios suficientes
- **THEN** el servicio queda parado y la respuesta confirma el estado STOPPED

#### Scenario: servicio inexistente
- **WHEN** se invoca `start` sobre un servicio desconocido
- **THEN** el resultado es `isError:true` indicando el nombre consultado

### Requirement: Alcance sin instalación
La herramienta `service` SHALL NO exponer acciones de instalación, desinstalación ni modificación de configuración de servicios. (Requirement nuevo — propuesta add-tool-suite; decisión de alcance.)

#### Scenario: sin acciones de instalación
- **WHEN** el cliente consulta `tools/list`
- **THEN** el `inputSchema` de `service` no incluye acciones install ni remove
