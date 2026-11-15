# Spec Delta

## ADDED Requirements

### Requirement: Espera explícita (wait_for)
La acción `wait_for` con `browser` SHALL esperar, con polling fijo de 250 ms y primera comprobación inmediata (DEC-W2), hasta cumplir el objetivo `target` o agotar `timeout_seconds` (defecto 10 s, máximo 60 s; fuera de 1-60 → `isError:true`, DEC-W1). Objetivos: `selector` (defecto), `url`, `title`, `js` y `negate` en `selector` (semántica de cada objetivo en escenarios; DEC-W3 a DEC-W5). (Requirement nuevo — propuesta add-browser-wait-for.)

#### Scenario: esperar a que aparezca un selector
- **WHEN** `wait_for` con `target:selector` y un selector que no coincide al inicio y pasa a coincidir unos segundos después
- **THEN** la respuesta confirma el objetivo cumplido, el tiempo transcurrido en segundos y el número de comprobaciones

#### Scenario: selector con XPath
- **WHEN** `wait_for` con `target:selector` y `using:xpath` sobre un elemento que aparece
- **THEN** el objetivo se evalúa con XPath y la respuesta confirma el objetivo cumplido

#### Scenario: url contiene el valor
- **WHEN** `wait_for` con `target:url` y un valor que la URL actual no contiene todavía
- **THEN** cuando la URL actual contiene el valor (substring case-sensitive, DEC-W3) la respuesta confirma el objetivo cumplido

#### Scenario: title contiene el valor
- **WHEN** `wait_for` con `target:title` y un valor que el título actual no contiene todavía
- **THEN** cuando el título contiene el valor (substring case-sensitive, DEC-W3) la respuesta confirma el objetivo cumplido

#### Scenario: js evalúa a truthy
- **WHEN** `wait_for` con `target:js` y un script que al inicio evalúa a valor falsy y después a truthy
- **THEN** cuando el resultado, evaluado con el mismo mecanismo que la acción `script` (DEC-W5), es truthy la respuesta confirma el objetivo cumplido

#### Scenario: error de JavaScript durante el polling
- **WHEN** el script de `target:js` lanza una excepción durante parte del polling
- **THEN** el error se trata como "no cumplido" y se sigue polling, y si antes del timeout el resultado es truthy se confirma el objetivo

#### Scenario: negate en selector
- **WHEN** `wait_for` con `target:selector` y `negate:true` sobre un selector que ahora coincide
- **THEN** cuando el selector deja de coincidir la respuesta confirma el objetivo cumplido

#### Scenario: negate con otro objetivo
- **WHEN** `wait_for` con `negate:true` y `target:url`
- **THEN** la respuesta es `isError:true` indicando que `negate` solo es válido con `target:selector` (DEC-W4)

#### Scenario: timeout
- **WHEN** el objetivo no se cumple dentro de `timeout_seconds`
- **THEN** la respuesta es `isError:true` indicando objetivo, valor, timeout y cómo verificar el estado (`find`/`source`)

#### Scenario: timeout_seconds fuera de rango
- **WHEN** `wait_for` se invoca con `timeout_seconds` menor que 1 o mayor que 60
- **THEN** la respuesta es `isError:true` indicando el rango válido (1-60)

#### Scenario: sesión muerta durante la espera
- **WHEN** el navegador de la sesión muere externamente mientras `wait_for` hace polling
- **THEN** la respuesta es `isError:true` indicando sesión muerta, la sesión se limpia y `status` ya no la lista (Requirement "Errores y limpieza de sesiones")

#### Scenario: bloquea el bucle monohilo
- **WHEN** `wait_for` con `timeout_seconds:60` está en curso
- **THEN** las peticiones `tools/call` siguientes esperan a su finalización (bucle monohilo de línea base, spec `seguridad-y-limites` "Procesamiento secuencial")

## MODIFIED Requirements

### Requirement: Interacción con elementos
Las acciones `click`, `fill`, `text` y `attribute` SHALL operar sobre el
primer elemento que coincida con `selector` (CSS por defecto o
`using:xpath`): `click` pulsa, `fill` (con `text`) limpia y escribe,
`text` devuelve el texto visible (acotado según seguridad-y-limites) y
`attribute` (con `name`) el atributo o su ausencia. Sin coincidencias o
elemento stale → `isError:true` sugiriendo `wait_for` si el elemento puede
aparecer o `find` para inspeccionar la página. (Requirement modificado —
origen: propuesta add-browser-control DEC-B1; modificado por
add-browser-wait-for: la acción `wait_for` (Requirement "Espera explícita
(wait_for)") permite esperar antes de interactuar.)

#### Scenario: click sobre un elemento
- **WHEN** se invoca `click` con el selector de un botón presente
- **THEN** el elemento es pulsado y la respuesta lo confirma

#### Scenario: fill en un campo
- **WHEN** se invoca `fill` con el selector de un campo de texto y `text:"hola"`
- **THEN** el campo queda limpiado y contiene "hola"

#### Scenario: elemento no encontrado
- **WHEN** se invoca `click` con un selector sin coincidencias
- **THEN** la respuesta es `isError:true` sugiriendo `wait_for` o revisar con `find`