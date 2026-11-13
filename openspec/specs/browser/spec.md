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
elemento stale → `isError:true` sugiriendo `find`. (Requirement nuevo —
propuesta add-browser-control; DEC-B1.)

#### Scenario: click sobre un elemento
- **WHEN** se invoca `click` con el selector de un botón presente
- **THEN** el elemento es pulsado y la respuesta lo confirma

#### Scenario: fill en un campo
- **WHEN** se invoca `fill` con el selector de un campo de texto y `text:"hola"`
- **THEN** el campo queda limpiado y contiene "hola"

#### Scenario: elemento no encontrado
- **WHEN** se invoca `click` con un selector sin coincidencias
- **THEN** la respuesta es `isError:true` sugiriendo revisar con `find`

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
`args` (valores primitivos) pasados a la función. El resultado serializable
SHALL devolverse como texto (JSON si no es cadena), acotado según
seguridad-y-limites. Un error de JavaScript o de evaluación SHALL responder
`isError:true` con el mensaje del error. (Requirement nuevo — propuesta
add-browser-control; DEC-B1.)

#### Scenario: script con valor de retorno
- **WHEN** se invoca `script` con código que devuelve una expresión
- **THEN** la respuesta incluye el valor devuelto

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
