# Analizador lexico y semantico (Automatas 3)

Proyecto en Java que implementa un analizador lexico y un analizador semantico basico para un lenguaje educativo con prefijos en identificadores.

## Requisitos

- Java 8 o superior

## Estructura

- `AnalizadorLexico.java`: contiene el analizador lexico, el analizador semantico y las tablas de simbolos/direcciones.
- `prueba1.txt`, `prueba2.txt`, `prueba4.txt`, `prueba5.txt`: programas de prueba.

## Compilacion

```bash
javac AnalizadorLexico.java
```

## Ejecucion

```bash
java AnalizadorLexico prueba1.txt
```

Si no se pasa un archivo, se ejecutan pruebas internas.

## Caracteristicas del lenguaje

- Palabras reservadas: `clase`, `leer`, `switch`, `posxy`, `entero`, `var`, `escribir`, `encaso`, `limpiar`, `real`, `vacio`, `si`, `repite`, `ejecutar`, `regresar`, `metodo`, `sino`, `mientras`, `cadena`, `salir`.
- Operadores aritmeticos: `+`, `-`, `*`, `/`, `%`, `=`, `++`, `--`, `+=`, `-=`, `/=`, `*=`.
- Operadores relacionales: `<`, `<=`, `!=`, `>`, `>=`, `==`.
- Operadores logicos: `!`, `&&`, `||`.
- Separadores: `;`, `[`, `]`, `,`, `:`, `(`, `)`, `{`, `}`.
- Comentarios: inician con `//` y terminan al final de la linea.

## Convenciones de identificadores

- Prefijos:
  - `@` para clase o metodo
  - `$` para cadena
  - `&` para entero
  - `%` para real
- Longitud: 2 a 8 caracteres incluyendo el prefijo.
- Letras y digitos despues del prefijo.

## Notas

- El analizador semantico valida declaraciones, uso de variables, tipos y llamadas a metodos.
- Se generan tablas de simbolos y direcciones en la salida.
