# Spec Delta

## Purpose

Hashing criptográfico (MD5, SHA-1, SHA-256) y HMAC sobre texto o ficheros, expuestos como herramienta `hash`.

## ADDED Requirements

### Requirement: Hash de texto o fichero
La acción `hash` SHALL calcular MD5, SHA-1 o SHA-256 de un texto (`text`) o de un fichero (`path`, leído en streaming sin límite de tamaño) y SHALL devolver el digest en hexadecimal minúsculo, respondiendo `isError:true` cuando el fichero no existe o el algoritmo no está reconocido. (Requirement nuevo — propuesta add-tool-suite; config: MessageDigest del JDK, sin dependencias nuevas.)

#### Scenario: hash de fichero
- **WHEN** se invoca `hash` con `algorithm:sha256, path:<fichero>`
- **THEN** la respuesta es el digest hexadecimal del fichero

#### Scenario: fichero inexistente
- **WHEN** la ruta no existe
- **THEN** el resultado es `isError:true` incluyendo la ruta (convención de línea base: R-09, diagnóstico §4)

#### Scenario: algoritmo no soportado
- **WHEN** se indica `algorithm:md4`
- **THEN** el resultado es `isError:true` listando los algoritmos soportados

### Requirement: HMAC
La acción `hmac` SHALL calcular el HMAC (HmacSHA1, HmacSHA256, HmacSHA512) de un texto o fichero con la clave del argumento `key` (obligatorio) y SHALL devolver el digest en hexadecimal minúsculo, respondiendo `isError:true` cuando falta la clave o el algoritmo no está soportado. (Requirement nuevo — propuesta add-tool-suite.)

#### Scenario: HMAC con clave
- **WHEN** se invoca `hmac` con `algorithm:HmacSHA256, key:k, text:hola`
- **THEN** la respuesta es el digest hexadecimal del HMAC

#### Scenario: clave ausente
- **WHEN** se invoca `hmac` sin el argumento `key`
- **THEN** el resultado es `isError:true` indicando el argumento que falta
