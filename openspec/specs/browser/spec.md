# Browser Specification

## Purpose

Control de los navegadores Chrome, Edge y Firefox del equipo mediante sus
ejecutables WebDriver (protocolo W3C), expuesto como herramienta `browser`
para navegar, leer páginas, interactuar con elementos, tomar screenshots y
ejecutar JavaScript desde el servidor MCP.

## Requirements

### Requirement: Gestión de sesiones multi-navegador
La herramienta `browser` SHALL mantener como máximo una sesión activa por
navegador (`chrome`, `edge`, `firefox`) y las sesiones de navegadores
distintos SHALL poder coexistir (DEC-B2). `start` abre la sesión, `close` la
cierra terminando los procesos de driver y navegador, y `status` lista las
sesiones activas (navegador, URL actual y modo). Una acción sobre un
navegador sin sesión activa SHALL responder `isError:true`. (Requirement
nuevo — propuesta add-browser-control; DEC-B2.)

#### Scenario: abrir sesión de chrome
- **WHEN** se invoca `start` con `browser:chrome`
- **THEN** se abre una sesión de chrome y la respuesta lo confirma

#### Scenario: sesiones concurrentes
- **WHEN** hay sesión activa de `chrome` y se invoca `start` con `browser:firefox`
- **THEN** ambas sesiones quedan activas y `status` lista las dos

#### Scenario: acción sin sesión activa
- **WHEN** se invoca `open` con `browser:edge` sin sesión previa de edge
- **THEN** la respuesta es `isError:true` indicando que no hay sesión activa de edge

### Requirement: Reposición de sesión repetida
Invocar `start` sobre un navegador con sesión activa SHALL cerrar la sesión
previa y abrir una nueva, sin dejar procesos huérfanos. (Requirement nuevo —
propuesta add-browser-control; DEC-B2.)

#### Scenario: reiniciar sesión de firefox
- **WHEN** hay sesión activa de `firefox` y se invoca `start` con `browser:firefox`
- **THEN** la sesión previa se cierra (driver y navegador terminados) y se abre una nueva

### Requirement: Modo headless por defecto
La acción `start` SHALL aceptar `headless` (booleano) con valor por defecto
`true` (DEC-B4). Con `headless:false` el navegador se abre con ventana
visible. El modo elegido SHALL figurar en `status`. (Requirement nuevo —
propuesta add-browser-control; DEC-B4.)

#### Scenario: headless por defecto
- **WHEN** se invoca `start` sin parámetro `headless`
- **THEN** la sesión se abre sin ventanas visibles

#### Scenario: modo visible
- **WHEN** se invoca `start` con `headless:false`
- **THEN** el navegador abre una ventana visible y `status` lo indica

### Requirement: Resolución del ejecutable del driver
El ejecutable del driver SHALL resolverse en este orden: parámetro
`driver_path` explícito en `start`, directorio `driver/` junto al directorio
de trabajo del servidor (`chromedriver`, `msedgedriver`, `geckodriver`, con
extensión `.exe` en Windows), y `PATH`. Si no se resuelve, `start` SHALL
responder `isError:true` listando las ubicaciones probadas. (Requirement
nuevo — propuesta add-browser-control; DEC-B3.)

#### Scenario: driver del directorio driver
- **WHEN** se invoca `start` sin `driver_path` y existe `driver/chromedriver.exe`
- **THEN** la sesión usa ese ejecutable

#### Scenario: driver_path explícito
- **WHEN** se invoca `start` con `driver_path` apuntando a un chromedriver válido
- **THEN** la sesión usa ese ejecutable en lugar del de `driver/`

#### Scenario: driver no encontrado
- **WHEN** no hay driver de firefox en ninguna de las ubicaciones buscadas
- **THEN** la respuesta es `isError:true` con las ubicaciones probadas

### Requirement: Navegación
Las acciones `open` (con `url`), `back`, `forward`, `refresh`, `url` y
`title` SHALL navegar la sesión indicada y devolver la URL o el título de
la página. `open` espera a que termine la carga (esquemas `http`, `https` y
`about:blank`); el tiempo máximo de carga SHALL ser configurable en `start`
con `timeout_seconds` (defecto 30, máximo 120) y superarlo SHALL responder
`isError:true`. (Requirement nuevo — propuesta add-browser-control; DEC-B1.)

#### Scenario: abrir una página
- **WHEN** se invoca `open` con `url` de una página disponible
- **THEN** la navegación completa y la respuesta incluye la URL y el título resultantes

#### Scenario: url y title
- **WHEN** tras `open` se invocan `url` y `title`
- **THEN** se devuelve la URL cargada y el título de la página

#### Scenario: timeout de carga
- **WHEN** `open` apunta a una URL que no responde dentro de `timeout_seconds`
- **THEN** la respuesta es `isError:true` indicando timeout de carga

### Requirement: Fuente HTML de la página
La acción `source` SHALL devolver el HTML completo de la página actual de la
sesión indicada, acotado según el límite definido en la spec
`seguridad-y-limites` (con aviso explícito al truncar). (Requirement nuevo —
propuesta add-browser-control; DEC-B1.)

#### Scenario: source de una página pequeña
- **WHEN** se invoca `source` sobre una página cuyo HTML es menor que el límite
- **THEN** se devuelve el HTML completo sin aviso

#### Scenario: source truncado
- **WHEN** el HTML de la página supera el límite de la spec seguridad-y-limites
- **THEN** se devuelve el contenido acotado con aviso del límite alcanzado

### Requirement: Búsqueda de elementos
La acción `find` con `selector` SHALL localizar elementos en la página actual
usando CSS por defecto o XPath con `using:xpath`, y SHALL devolver hasta
`limit` coincidencias (defecto 10, máximo 50) como lista de referencia, tag y
texto visible acotado a 100 caracteres, con aviso al truncar la lista. Sin
coincidencias, la respuesta lo indica sin ser un error. (Requirement nuevo —
propuesta add-browser-control; DEC-B1.)

#### Scenario: find con CSS
- **WHEN** se invoca `find` con `selector:"h1"` sobre una página con dos títulos
- **THEN** la respuesta lista dos elementos con su tag y texto

#### Scenario: find con XPath
- **WHEN** se invoca `find` con `using:xpath` y un XPath válido
- **THEN** la respuesta lista las coincidencias del XPath

#### Scenario: find sin coincidencias
- **WHEN** el selector no coincide con ningún elemento
- **THEN** la respuesta indica que no hay coincidencias sin `isError`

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

### Requirement: Captura de pantalla
La acción `screenshot` SHALL capturar la ventana visible de la sesión
indicada, guardarla como PNG en `path` si se indica o en un fichero
`browser-<browser>-<marca temporal>.png` junto al directorio de trabajo del
servidor, y SHALL devolver la ruta guardada y el tamaño en bytes. (Requirement
nuevo — propuesta add-browser-control; DEC-B1.)

#### Scenario: screenshot con ruta por defecto
- **WHEN** se invoca `screenshot` sin `path`
- **THEN** el PNG se guarda con el nombre por defecto y la respuesta incluye la ruta y el tamaño

#### Scenario: screenshot con ruta explícita
- **WHEN** se invoca `screenshot` con `path` hacia un fichero nuevo
- **THEN** el PNG se guarda en esa ruta y la respuesta lo confirma

### Requirement: Ejecución de JavaScript
La acción `script` con `code` SHALL ejecutar JavaScript síncrono en el
contexto de la página de la sesión indicada, con argumentos opcionales
`args` (valores primitivos) expuestos al código vía `arguments`. El código
se ejecuta de modo que la última sentencia devuelva su valor de completado
(una expresión suelta final, sin `return`, SHALL devolver su valor, incluida
la forma multi-sentencia) y los `return` explícitos SHALL ser legales. El
resultado serializable SHALL devolverse como texto (JSON si no es cadena),
acotado según seguridad-y-limites. Un error de JavaScript o de evaluación
SHALL responder `isError:true` con el mensaje del error.
(Requirement modificado — origen: propuesta add-browser-control DEC-B1.
Defecto 1: expresión suelta descartada en silencio porque W3C exige
`return` explícito y `W3cClient` envía el código tal cual,
W3cClient.java:210-218 — corregido en fix-browser-script-return.
Defecto 2: el envoltorio IIFE de ese cambio devolvía `undefined` para
expresiones sueltas (el cuerpo de bloque de la IIFE descarta la última
expresión; design D2 erróneo, demostrado en E2E con Chrome real) —
sustituido en fix-browser-script-eval-wrapper por envoltorio `eval` (valor
de completado de la última sentencia, con acceso a `arguments`) y fallback
IIFE con `.apply(null, arguments)` solo para `return` a nivel superior.)

#### Scenario: script con valor de retorno
- **WHEN** se invoca `script` con código que devuelve una expresión
- **THEN** la respuesta incluye el valor devuelto

#### Scenario: expresión suelta sin return
- **WHEN** se invoca `script` con una expresión suelta sin instrucción `return` (p. ej. `navigator.userAgent`)
- **THEN** la respuesta incluye el valor de la expresión y no es `(sin valor)`

#### Scenario: return explícito
- **WHEN** se invoca `script` con código que contiene un `return` explícito
- **THEN** la respuesta incluye el valor del `return`

#### Scenario: argumentos vía arguments
- **WHEN** se invoca `script` con `code:"arguments[0] + arguments[1]"` y `args:[1, 2]`
- **THEN** la respuesta incluye el valor `3`

#### Scenario: multi-sentencia con expresión final
- **WHEN** se invoca `script` con `code:"var x = 1;\nx"`
- **THEN** la respuesta incluye el valor `1`

#### Scenario: error de JavaScript
- **WHEN** el código lanza una excepción de JavaScript
- **THEN** la respuesta es `isError:true` con el mensaje del error de JS

### Requirement: Errores y limpieza de sesiones
Toda acción SHALL responder `isError:true` con un mensaje claro ante cualquier
fallo (driver o navegador ausente, timeout, sesión muerta, red). Si una
sesión muere de forma externa, la siguiente acción sobre ella SHALL
detectarlo, limpiarla y reportarlo sin dejar procesos huérfanos. Al
finalizar el servidor, las sesiones activas SHALL cerrarse (driver y
navegador terminados). (Requirement nuevo — propuesta add-browser-control;
DEC-B2.)

#### Scenario: sesión muerta externamente
- **WHEN** el navegador de una sesión es cerrado a mano y se invoca `title`
- **THEN** la respuesta es `isError:true` indicando sesión muerta, la sesión se limpia y `status` ya no la lista

#### Scenario: fallo reportado
- **WHEN** una acción falla (p. ej. timeout de comando)
- **THEN** la respuesta es `isError:true` con un mensaje que describe el fallo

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
