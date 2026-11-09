# Spec Delta

## Purpose

Detección de interrupciones DOS/BIOS (`INT`) en un `.COM` y anotación de su función cuando el número de función (AH o AX) es determinable por análisis local del mismo bloque, expuesto como herramienta `annotate_dos_calls`.

## MODIFIED Requirements

### Requirement: Detección de interrupciones
La herramienta `annotate_dos_calls` SHALL localizar todas las instrucciones `INT` del binario (desde el origen, recorrido completo) mediante escaneo de bytes en crudo —pares `CD xx` y el byte `CC` (INT 3)—, de forma independiente de la alineación del desensamblado, y, para cada una, SHALL informar el offset, el vector de interrupción y, cuando el número de función sea determinable, el número y su significado según la tabla de funciones soportada. La resolución de AH/AX seguirá realizándose por desensamblado local del bloque; si la alineación no permite resolverla, la entrada figurará con `determinable:false` sin fallar. (Requirement modificado — propuesta fix-com-x86-decoder-defects; evidencia: D-08, `MOONBUGS.COM` 2026-11-09: 8 de 18 `CD 0B` perdidos con detección dependiente de alineación.)

#### Scenario: INT 21h detectada
- **WHEN** el binario contiene `CD 21`
- **THEN** la respuesta incluye una entrada con el offset de la instrucción y el vector `21h`

#### Scenario: varios vectores
- **WHEN** el binario contiene `INT 21h`, `INT 10h` y `INT 16h`
- **THEN** cada interrupción figura como una entrada independiente con su vector

#### Scenario: detección independiente de la alineación
- **WHEN** el binario contiene 15 pares consecutivos `CD 0B`
- **THEN** las 15 interrupciones figuran como entradas `0Bh`

#### Scenario: INT 3
- **WHEN** el binario contiene el byte `CC`
- **THEN** figura una entrada con el vector `03h` (limitación conocida: un `CC` dentro de datos puede reportarse como INT 3; ver propuesta, Fuera de alcance)

### Requirement: Tabla de funciones inicial
La tabla de anotaciones SHALL cubrir como mínimo: `INT 21h` funciones 00h, 01h, 02h, 03h, 09h, 25h, 35h, 3Dh, 3Eh, 3Fh, 40h y 4Ch; `INT 10h` funciones 00h, 01h, 02h, 03h y 0Eh; `INT 16h` funciones 00h, 01h, 02h y 03h; `INT 2Ah` funciones 00h, 01h y 03h; `INT 33h` funciones 00h, 01h y 02h. Las funciones no incluidas en la tabla SHALL anotar el número con «función desconocida». (Requirement modificado — propuesta fix-com-x86-decoder-defects; evidencia: D-09, `INT 10h/0Eh` → «función desconocida» en `MOONBUGS.COM` 2026-11-09.)

#### Scenario: función de la tabla
- **WHEN** se anota `INT 21h` con `AH=3Dh`
- **THEN** el significado indica la apertura de fichero (DOS function 3Dh)

#### Scenario: teletype de vídeo
- **WHEN** se anota `INT 10h` con `AH=0Eh`
- **THEN** el significado indica la escritura de carácter teletype (DL=carácter, BH=página)

#### Scenario: función no incluida en la tabla
- **WHEN** se anota `INT 21h` con `AH=AAh` (no incluida en la tabla)
- **THEN** la entrada figura con el número `AAh` y el texto «función desconocida»
