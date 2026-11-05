# Utilidad JSON (JsonUtil)

## Purpose
Define el parser y serializador JSON sin dependencias que soporta el protocolo y los argumentos de las herramientas, incluyendo la gramática admitida, las reglas de escape, las semánticas conocidas de números y claves duplicadas, y los errores de parseo.

## Requirements

### Requirement: Serialización de valores
El serializador SHALL convertir null, booleanos, números, strings, objetos y arrays a JSON válido, escapando comillas, barras invertidas, saltos de línea, tabulaciones y demás caracteres de control (como secuencias `\uXXXX`).

#### Scenario: string con caracteres especiales
- **WHEN** se serializa un string que contiene comillas, barras invertidas, saltos de línea y tabulaciones
- **THEN** la salida contiene `\"`, `\\`, `\n` y `\t` y el resultado es JSON válido

#### Scenario: estructura anidada
- **WHEN** se serializa un objeto que contiene arrays de objetos
- **THEN** la salida conserva la estructura y el orden de inserción de las claves

### Requirement: Parsing de JSON
El parser SHALL aceptar objetos, arrays, strings con escapes (`\"`, `\\`, `\/`, `\n`, `\r`, `\t`, `\uXXXX`), números, `true`, `false` y `null`, y SHALL devolver estructuras navegables (mapas con orden de inserción, listas, cadenas, números, booleanos).

#### Scenario: objeto con escapes
- **WHEN** se parsea `{"s":"hola \u00e1n"}`
- **THEN** el valor de `s` es la cadena `hola án`

#### Scenario: número entero y decimal
- **WHEN** se parsean `42` y `3.14`
- **THEN** se obtiene un entero y un decimal respectivamente

### Requirement: Semántica de claves duplicadas
Cuando un objeto JSON contiene claves duplicadas, el último valor SHALL prevalecer.

#### Scenario: clave repetida
- **WHEN** se parsea `{"a":1,"a":2}`
- **THEN** el valor de `a` es `2`

### Requirement: Errores de parseo
El parser SHALL producir un error de parseo (que el protocolo responde como `-32700`) ante JSON vacío, strings sin cerrar o estructuras malformadas.

#### Scenario: string no cerrado
- **WHEN** se parsea `{"a":"sin cerrar}`
- **THEN** se lanza un error de parseo con información de posición
