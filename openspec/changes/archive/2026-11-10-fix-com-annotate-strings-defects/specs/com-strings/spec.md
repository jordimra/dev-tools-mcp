# Spec Delta

## MODIFIED Requirements

### Requirement: Referencias desde el código
La herramienta SHALL asociar a cada cadena detectada sus referencias: las directas (`LEA` o `MOV` con inmediato de 16 bits o desplazamiento de memoria que apunten al offset de la cadena) y las indirectas (palabras de 16 bits en regiones de data cuyo valor coincida con la dirección absoluta de la cadena, p. ej. tablas de punteros). Cada referencia SHALL informar su offset y, en el caso directa, el mnemónico y los operandos; todas llevan `kind` (`"directa"` o `"indirecta"`). Las cadenas sin ninguna referencia SHALL marcarse con la lista vacía. (Requirement modificado — propuesta fix-com-annotate-strings-defects; evidencia: D-12, MOONBUGS.COM 2026-11-10: 168 strings con `refs` vacíos, referenciados solo por tablas de punteros.)

#### Scenario: LEA a la cadena
- **WHEN** el binario contiene `LEA DX,012Ch` y la cadena `$` está en `012Ch`
- **THEN** la entrada de la cadena incluye la referencia directa con el offset, el mnemónico `LEA`, los operandos y `kind:"directa"`

#### Scenario: referencia indirecta (tabla de punteros)
- **WHEN** el binario contiene una palabra de 16 bits en una región de data cuyo valor es `012Ch` y la cadena `$` está en `012Ch`
- **THEN** la entrada de la cadena incluye la referencia indirecta con el offset de la palabra y `kind:"indirecta"`

#### Scenario: cadena sin referencia
- **WHEN** ninguna instrucción directa ni palabra de puntero en data apunta al offset de la cadena
- **THEN** la cadena figura con la lista de referencias vacía
