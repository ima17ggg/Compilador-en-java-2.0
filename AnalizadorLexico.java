import java.util.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.io.IOException;

// ═══════════════════════════════════════════════════════════════
//  TOKEN
// ═══════════════════════════════════════════════════════════════
class Token {
    String lexema;
    int    token;
    int    posicion;
    int    linea;

    public Token(String lexema, int token, int posicion, int linea) {
        this.lexema   = lexema;
        this.token    = token;
        this.posicion = posicion;
        this.linea    = linea;
    }

    @Override
    public String toString() {
        return String.format("%-22s %-8d %-12d %-6d", lexema, token, posicion, linea);
    }
}

// ═══════════════════════════════════════════════════════════════
//  TIPO DE DATO
// ═══════════════════════════════════════════════════════════════
enum TipoDato {
    ENTERO, REAL, CADENA, VACIO, BOOLEANO, CLASE, ERROR
}

// ═══════════════════════════════════════════════════════════════
//  CATEGORÍA DE SÍMBOLO
// ═══════════════════════════════════════════════════════════════
enum Categoria {
    VAR_LOCAL,    // prefijo @
    VAR_GLOBAL,   // prefijo $
    PARAMETRO,    // prefijo &
    ARREGLO,      // prefijo %
    METODO,
    CLASE
}

// ═══════════════════════════════════════════════════════════════
//  SÍMBOLO EXTENDIDO
//  Columnas: ID | Token | Valor | D1 | D2 | PTR | Ámbito
//           | Tipo | Categoría | Línea | Inicializado
// ═══════════════════════════════════════════════════════════════
class Simbolo {
    // ── identificación ──────────────────────────────────────────
    int      id;          // número de entrada en la tabla
    String   lexema;      // nombre del símbolo
    int      tokenNum;    // número de token
    String   valor;       // valor literal si fue inicializado, o "" si no
    // ── campos de acceso / dirección ────────────────────────────
    int      d1;          // desplazamiento / tamaño base (0 por defecto)
    int      d2;          // dimensión 2 para arreglos  (0 si no aplica)
    int      ptr;         // puntero (índice) a otro símbolo relacionado; -1 si N/A
    // ── semántica ───────────────────────────────────────────────
    TipoDato tipo;
    Categoria categoria;
    String   ambito;
    boolean  inicializado;
    int      linea;
    // ── solo para METODO ────────────────────────────────────────
    TipoDato         tipoRetorno;
    List<TipoDato>   tiposParams   = new ArrayList<>();
    List<String>     nombresParams = new ArrayList<>();
    // ── solo para CLASE ─────────────────────────────────────────
    List<String>     miembros      = new ArrayList<>(); // lexemas de vars/métodos

    // Constructor para variables / parámetros / arreglos
    public Simbolo(int id, String lexema, int tokenNum, TipoDato tipo,
                   Categoria categoria, String ambito,
                   boolean inicializado, int linea) {
        this.id           = id;
        this.lexema       = lexema;
        this.tokenNum     = tokenNum;
        this.tipo         = tipo;
        this.tipoRetorno  = tipo;
        this.categoria    = categoria;
        this.ambito       = ambito;
        this.inicializado = inicializado;
        this.linea        = linea;
        this.valor        = "";
        this.d1           = tamanioPorTipo(tipo);
        this.d2           = 0;
        this.ptr          = -1;
    }

    // Constructor para métodos
    public Simbolo(int id, String lexema, int tokenNum, TipoDato tipoRetorno,
                   String ambito, int linea) {
        this.id           = id;
        this.lexema       = lexema;
        this.tokenNum     = tokenNum;
        this.tipo         = TipoDato.VACIO;
        this.tipoRetorno  = tipoRetorno;
        this.categoria    = Categoria.METODO;
        this.ambito       = ambito;
        this.inicializado = true;
        this.linea        = linea;
        this.valor        = "";
        this.d1           = 0;
        this.d2           = 0;
        this.ptr          = -1;
    }

    // Constructor para clases
    public Simbolo(int id, String lexema, int tokenNum, String ambito, int linea) {
        this.id           = id;
        this.lexema       = lexema;
        this.tokenNum     = tokenNum;
        this.tipo         = TipoDato.CLASE;
        this.tipoRetorno  = TipoDato.CLASE;
        this.categoria    = Categoria.CLASE;
        this.ambito       = ambito;
        this.inicializado = true;
        this.linea        = linea;
        this.valor        = "";
        this.d1           = 0;
        this.d2           = 0;
        this.ptr          = -1;
    }

    private int tamanioPorTipo(TipoDato t) {
        switch (t) {
            case ENTERO:  return 2;
            case REAL:    return 4;
            case CADENA:  return 256;
            default:      return 0;
        }
    }

    public void setValor(String v) { this.valor = v; }

    /** Fila completa para la tabla de símbolos */
    public String toRowTablaSimbolos() {
        String ini  = inicializado ? "sí" : "no";
        String ptrS = (ptr == -1) ? "N/A" : String.valueOf(ptr);
        String catStr = categoria.toString();
        if (categoria == Categoria.METODO)
            catStr += "(ret=" + tipoRetorno + ",p=" + tiposParams.size() + ")";
        return String.format("%-4d %-20s %-6d %-12s %-6d %-6d %-5s %-22s %-10s %-12s %-5s %-4d",
            id, lexema, tokenNum, valor.isEmpty() ? "-" : valor,
            d1, d2, ptrS, ambito, tipo, catStr, ini, linea);
    }
}

// ═══════════════════════════════════════════════════════════════
//  ENTRADA DE LA TABLA DE DIRECCIONES
//  Columnas: ID | Token | #Lin | VCI | Ámbito | Tipo instrucción
// ═══════════════════════════════════════════════════════════════
class EntradaDirecciones {
    int    id;
    String lexema;
    int    tokenNum;
    int    numLinea;
    int    vci;          // virtual code index (posición secuencial de uso)
    String ambito;
    String tipoUso;      // "declaración" | "asignación" | "lectura" | "llamada" | "retorno" | ...

    public EntradaDirecciones(int id, String lexema, int tokenNum,
                               int numLinea, int vci, String ambito, String tipoUso) {
        this.id       = id;
        this.lexema   = lexema;
        this.tokenNum = tokenNum;
        this.numLinea = numLinea;
        this.vci      = vci;
        this.ambito   = ambito;
        this.tipoUso  = tipoUso;
    }

    public String toRow() {
        return String.format("%-4d %-20s %-6d %-5d %-5d %-22s %-14s",
            id, lexema, tokenNum, numLinea, vci, ambito, tipoUso);
    }
}

// ═══════════════════════════════════════════════════════════════
//  TABLA DE SÍMBOLOS EXTENDIDA
// ═══════════════════════════════════════════════════════════════
class TablaSimbolos {

    private final Deque<Map<String, Simbolo>> pila     = new ArrayDeque<>();
    private final List<Simbolo>               todos    = new ArrayList<>();
    private int contadorId = 0;

    public void entrarAmbito() { pila.push(new LinkedHashMap<>()); }

    public void salirAmbito()  { if (!pila.isEmpty()) pila.pop(); }

    /** Crea un símbolo con ID único y lo inserta. Devuelve false si ya existe. */
    public boolean insertar(Simbolo s) {
        if (pila.isEmpty()) return false;
        Map<String, Simbolo> actual = pila.peek();
        if (actual.containsKey(s.lexema)) return false;
        s.id = ++contadorId;
        actual.put(s.lexema, s);
        todos.add(s);
        return true;
    }

    /** Inserta en el nivel global (para clases y métodos pre-scaneados). */
    public boolean insertarGlobal(Simbolo s) {
        if (pila.isEmpty()) return false;
        // Insertar en el nivel más externo (fondo de la pila)
        Map<String, Simbolo> global = null;
        for (Map<String, Simbolo> nivel : pila) global = nivel; // último = más externo
        if (global == null || global.containsKey(s.lexema)) return false;
        s.id = ++contadorId;
        global.put(s.lexema, s);
        todos.add(s);
        return true;
    }

    public Simbolo buscar(String lexema) {
        for (Map<String, Simbolo> nivel : pila)
            if (nivel.containsKey(lexema)) return nivel.get(lexema);
        return null;
    }

    public boolean existeEnActual(String lexema) {
        if (pila.isEmpty()) return false;
        return pila.peek().containsKey(lexema);
    }

    public void marcarInicializado(String lexema) {
        Simbolo s = buscar(lexema);
        if (s != null) s.inicializado = true;
    }

    public void setValor(String lexema, String valor) {
        Simbolo s = buscar(lexema);
        if (s != null) s.setValor(valor);
    }

    public List<Simbolo> todos() { return todos; }

    public void imprimir() {
        String linea = "─".repeat(130);
        String doble = "═".repeat(130);
        System.out.println("\n" + doble);
        System.out.println("  TABLA DE SÍMBOLOS");
        System.out.println(doble);
        System.out.printf("%-4s %-20s %-6s %-12s %-6s %-6s %-5s %-22s %-10s %-22s %-5s %-4s%n",
            "ID", "Lexema", "Token", "Valor", "D1", "D2", "PTR", "Ámbito",
            "Tipo", "Categoría", "Inic", "Lín");
        System.out.println(linea);
        for (Simbolo s : todos) System.out.println("  " + s.toRowTablaSimbolos());
        System.out.println(doble);
    }
}

// ═══════════════════════════════════════════════════════════════
//  TABLA DE DIRECCIONES
// ═══════════════════════════════════════════════════════════════
class TablaDirecciones {
    private final List<EntradaDirecciones> entradas = new ArrayList<>();
    private int contadorId  = 0;
    private int contadorVCI = 0;

    public void registrar(String lexema, int tokenNum, int linea,
                           String ambito, String tipoUso) {
        entradas.add(new EntradaDirecciones(
            ++contadorId, lexema, tokenNum, linea, ++contadorVCI, ambito, tipoUso));
    }

    public List<EntradaDirecciones> getEntradas() { return entradas; }

    public void imprimir() {
        String doble = "═".repeat(90);
        String linea = "─".repeat(90);
        System.out.println("\n" + doble);
        System.out.println("  TABLA DE DIRECCIONES");
        System.out.println(doble);
        System.out.printf("%-4s %-20s %-6s %-5s %-5s %-22s %-14s%n",
            "ID", "Lexema", "Token", "#Lin", "VCI", "Ámbito", "Tipo Uso");
        System.out.println(linea);
        for (EntradaDirecciones e : entradas) System.out.println("  " + e.toRow());
        System.out.println(doble);
    }
}

// ═══════════════════════════════════════════════════════════════
//  ANALIZADOR SEMÁNTICO  (con registro en ambas tablas)
// ═══════════════════════════════════════════════════════════════
class AnalizadorSemantico {

    // ── constantes de tokens ────────────────────────────────────
    static final int TK_CLASE    = -1;
    static final int TK_LEER     = -2;
    static final int TK_SWITCH   = -3;
    static final int TK_POSXY    = -4;
    static final int TK_ENTERO   = -5;
    static final int TK_VAR      = -6;
    static final int TK_ESCRIBIR = -7;
    static final int TK_ENCASO   = -8;
    static final int TK_LIMPIAR  = -9;
    static final int TK_REAL     = -10;
    static final int TK_VACIO    = -11;
    static final int TK_SI       = -12;
    static final int TK_REPITE   = -13;
    static final int TK_EJECUTAR = -14;
    static final int TK_REGRESAR = -15;
    static final int TK_METODO   = -16;
    static final int TK_SINO     = -17;
    static final int TK_MIENTRAS = -18;
    static final int TK_CADENA_T = -19;
    static final int TK_SALIR    = -20;
    static final int TK_PLUS     = -21;
    static final int TK_MINUS    = -22;
    static final int TK_MUL      = -23;
    static final int TK_DIV      = -24;
    static final int TK_MOD      = -25;
    static final int TK_ASIG     = -26;
    static final int TK_INC      = -27;
    static final int TK_DEC      = -28;
    static final int TK_PLUS_EQ  = -29;
    static final int TK_MINUS_EQ = -30;
    static final int TK_DIV_EQ   = -31;
    static final int TK_MUL_EQ   = -32;
    static final int TK_LT       = -33;
    static final int TK_LE       = -34;
    static final int TK_NE       = -35;
    static final int TK_GT       = -36;
    static final int TK_GE       = -37;
    static final int TK_EQ       = -38;
    static final int TK_NOT      = -39;
    static final int TK_AND      = -40;
    static final int TK_OR       = -41;
    static final int TK_SEMI     = -42;
    static final int TK_LBRAK    = -43;
    static final int TK_RBRAK    = -44;
    static final int TK_COMMA    = -45;
    static final int TK_COLON    = -46;
    static final int TK_LPAREN   = -47;
    static final int TK_RPAREN   = -48;
    static final int TK_LBRACE   = -49;
    static final int TK_RBRACE   = -50;
    static final int TK_ID          = -60;
    static final int TK_CTTE_ENTERA = -61;
    static final int TK_CTTE_REAL   = -62;
    static final int TK_CTTE_STRING = -63;
    static final int TK_ERROR       = -99;

    // ── estado ──────────────────────────────────────────────────
    private List<Token>      tokens;
    private int              pos;
    private TablaSimbolos    tabla;
    private TablaDirecciones tablaDirec;
    private List<String>     errores;
    private List<String>     advertencias;
    private String           ambitoActual;
    private TipoDato         tipoRetornoMetodoActual;
    private boolean          hayRetorno;
    private Set<String>      metodosVisitados;
    private String           claseActual;   // ← NUEVO: clase en curso

    public AnalizadorSemantico(List<Token> tokens) {
        this.tokens       = tokens;
        this.tabla        = new TablaSimbolos();
        this.tablaDirec   = new TablaDirecciones();
        this.errores      = new ArrayList<>();
        this.advertencias = new ArrayList<>();
        this.ambitoActual = "global";
        this.claseActual  = "";
        this.tipoRetornoMetodoActual = TipoDato.VACIO;
        this.metodosVisitados = new HashSet<>();
    }

    // ── API pública ──────────────────────────────────────────────
    public void analizar() {
        tabla.entrarAmbito();
        preScan();
        pos = 0;
        analizarPrograma();
    }

    // ── PRE-SCAN: registra clases y métodos antes del análisis ──
    private void preScan() {
        for (int i = 0; i < tokens.size(); i++) {
            Token t = tokens.get(i);

            // ── detectar clase ──────────────────────────────────
            if (t.token == TK_CLASE) {
                int j = i + 1;
                if (j < tokens.size() && esNombreValido(tokens.get(j))) {
                    String nomClase = tokens.get(j).lexema;
                    if (tabla.buscar(nomClase) == null) {
                        Simbolo sc = new Simbolo(0, nomClase, TK_CLASE, "global", t.linea);
                        tabla.insertar(sc);
                    }
                }
                continue;
            }

            // ── detectar metodo ─────────────────────────────────
            if (t.token != TK_METODO) continue;

            int j = i + 1;
            if (j >= tokens.size() || !esTipoDatoToken(tokens.get(j))) continue;
            TipoDato tipoRet = tokenATipo(tokens.get(j).token);
            j++;

            if (j >= tokens.size()) continue;
            Token nomTk = tokens.get(j);
            if (!esNombreValido(nomTk)) continue;
            String nombre = nomTk.lexema;
            j++;

            if (j >= tokens.size() || tokens.get(j).token != TK_LPAREN) continue;
            j++;

            if (tabla.buscar(nombre) != null) {
                errores.add("Línea " + t.linea + ": método '" + nombre +
                            "' ya fue declarado (declaración duplicada)");
                continue;
            }

            Simbolo sim = new Simbolo(0, nombre, TK_METODO, tipoRet, "global", t.linea);

            while (j < tokens.size() && tokens.get(j).token != TK_RPAREN) {
                Token tk = tokens.get(j);
                if (esTipoDatoToken(tk)) {
                    TipoDato tp = tokenATipo(tk.token);
                    j++;
                    if (j < tokens.size() && tokens.get(j).token == TK_ID) {
                        sim.tiposParams.add(tp);
                        sim.nombresParams.add(tokens.get(j).lexema);
                        j++;
                    }
                } else { j++; }
            }
            tabla.insertar(sim);
        }
    }

    private boolean esTipoDatoToken(Token t) {
        return t.token == TK_ENTERO || t.token == TK_REAL ||
               t.token == TK_CADENA_T || t.token == TK_VACIO;
    }

    private boolean esNombreValido(Token t) {
        if (t == null) return false;
        return (t.token == TK_ERROR || t.token == TK_ID) &&
               !t.lexema.isEmpty() && Character.isLetter(t.lexema.charAt(0));
    }

    public void imprimirResultados() {
        tabla.imprimir();
        tablaDirec.imprimir();

        if (!advertencias.isEmpty()) {
            System.out.println("\n⚠  Advertencias semánticas (" + advertencias.size() + "):");
            for (String a : advertencias) System.out.println("   " + a);
        }

        if (!errores.isEmpty()) {
            System.out.println("\n✖  Errores semánticos (" + errores.size() + "):");
            for (String e : errores) System.out.println("   " + e);
        } else {
            System.out.println("\n✔  Sin errores semánticos.");
        }
    }

    public TablaSimbolos    getTablaSimbolos()    { return tabla; }
    public TablaDirecciones getTablaDirecciones() { return tablaDirec; }
    public List<String>     getErrores()          { return errores; }
    public List<String>     getAdvertencias()     { return advertencias; }

    // ── navegación ───────────────────────────────────────────────
    private Token actual()  { return pos < tokens.size() ? tokens.get(pos) : null; }
    private Token consumir() { Token t = actual(); pos++; return t; }
    private boolean esToken(int tk) { return actual() != null && actual().token == tk; }
    private boolean esIdentificadorONombre() {
        if (actual() == null) return false;
        if (actual().token == TK_ID) return true;
        return actual().token == TK_ERROR && !actual().lexema.isEmpty() &&
               Character.isLetter(actual().lexema.charAt(0));
    }
    private boolean match(int tk) { if (esToken(tk)) { consumir(); return true; } return false; }
    private Token esperar(int tk, String descripcion) {
        if (esToken(tk)) return consumir();
        Token t = actual();
        int linea = (t != null) ? t.linea : -1;
        error("Se esperaba " + descripcion + " pero se encontró '" +
              (t != null ? t.lexema : "EOF") + "'", linea);
        return t;
    }
    private void error(String msg, int linea)       { errores.add("Línea " + linea + ": " + msg); }
    private void advertencia(String msg, int linea) { advertencias.add("Línea " + linea + ": " + msg); }

    // ── registro en tabla de direcciones ─────────────────────────
    private void registrarUso(String lexema, int tokenNum, int linea, String tipoUso) {
        tablaDirec.registrar(lexema, tokenNum, linea, ambitoActual, tipoUso);
    }

    // ── tipos ────────────────────────────────────────────────────
    private TipoDato tokenATipo(int tk) {
        switch (tk) {
            case TK_ENTERO:   return TipoDato.ENTERO;
            case TK_REAL:     return TipoDato.REAL;
            case TK_CADENA_T: return TipoDato.CADENA;
            case TK_VACIO:    return TipoDato.VACIO;
            default:          return TipoDato.ERROR;
        }
    }
    private boolean esTipoDato(Token t) {
        if (t == null) return false;
        return t.token == TK_ENTERO || t.token == TK_REAL ||
               t.token == TK_CADENA_T || t.token == TK_VACIO;
    }
    private boolean compatibleAsignacion(TipoDato destino, TipoDato origen) {
        if (destino == origen) return true;
        if (destino == TipoDato.REAL && origen == TipoDato.ENTERO) return true;
        return false;
    }

    private TipoDato tipoPorPrefijo(char prefijo, int linea) {
        switch (prefijo) {
            case '&': return TipoDato.ENTERO;
            case '%': return TipoDato.REAL;
            case '$': return TipoDato.CADENA;
            case '@':
                error("El prefijo '@' es para clases/metodos, no para variables", linea);
                return TipoDato.ERROR;
            default:
                error("Identificador sin prefijo valido (@, $, &, %)", linea);
                return TipoDato.ERROR;
        }
    }

    private Categoria categoriaPorPrefijo(char prefijo) {
        switch (prefijo) {
            case '$': return Categoria.VAR_GLOBAL;
            case '&': return Categoria.PARAMETRO;
            case '%': return Categoria.VAR_LOCAL;
            case '@': return Categoria.VAR_LOCAL;
            default:  return Categoria.VAR_LOCAL;
        }
    }
    private TipoDato tipoOperacion(TipoDato t1, TipoDato t2, int opTk, int linea) {
        if (opTk == TK_MOD) {
            if (t1 == TipoDato.ENTERO && t2 == TipoDato.ENTERO) return TipoDato.ENTERO;
            error("El operador '%' solo está definido para entero × entero", linea);
            return TipoDato.ERROR;
        }
        if (t1 == TipoDato.CADENA || t2 == TipoDato.CADENA) {
            if (opTk == TK_PLUS && t1 == TipoDato.CADENA && t2 == TipoDato.CADENA)
                return TipoDato.CADENA;
            error("Operación aritmética no válida con cadena", linea);
            return TipoDato.ERROR;
        }
        if (t1 == TipoDato.REAL || t2 == TipoDato.REAL) return TipoDato.REAL;
        return TipoDato.ENTERO;
    }
    private TipoDato tipoRelacional(TipoDato t1, TipoDato t2, int opTk, int linea) {
        if (opTk == TK_EQ || opTk == TK_NE) {
            if (t1 == t2) return TipoDato.BOOLEANO;
            if ((t1 == TipoDato.ENTERO || t1 == TipoDato.REAL) &&
                (t2 == TipoDato.ENTERO || t2 == TipoDato.REAL)) return TipoDato.BOOLEANO;
            error("Tipos incompatibles en comparación '==' o '!='", linea);
            return TipoDato.ERROR;
        }
        if (t1 == TipoDato.CADENA || t2 == TipoDato.CADENA) {
            error("Operador relacional no aplicable a cadena", linea);
            return TipoDato.ERROR;
        }
        if ((t1 == TipoDato.ENTERO || t1 == TipoDato.REAL) &&
            (t2 == TipoDato.ENTERO || t2 == TipoDato.REAL)) return TipoDato.BOOLEANO;
        error("Tipos incompatibles en operación relacional", linea);
        return TipoDato.ERROR;
    }

    // ═══════════════════════════════════════════════════════════
    //  GRAMÁTICA
    // ═══════════════════════════════════════════════════════════
    private void analizarPrograma() {
        while (actual() != null) {
            if (esToken(TK_CLASE))        analizarClase();
            else if (esToken(TK_METODO))  analizarMetodo();
            else                          analizarSentencia();
        }
    }

    // ── clase ─────────────────────────────────────────────────────
    private void analizarClase() {
        int lineaClase = actual().linea;
        consumir(); // 'clase'

        String nombreClase = "";
        if (esIdentificadorONombre()) {
            nombreClase = actual().lexema;
            registrarUso(nombreClase, TK_CLASE, lineaClase, "declaración-clase");
            consumir();
        }

        // Actualizar/insertar símbolo de clase
        Simbolo sc = tabla.buscar(nombreClase);
        if (sc == null) {
            sc = new Simbolo(0, nombreClase, TK_CLASE, "global", lineaClase);
            tabla.insertar(sc);
        }

        claseActual  = nombreClase;
        ambitoActual = nombreClase;

        esperar(TK_LBRACE, "'{'");
        tabla.entrarAmbito();

        while (!esToken(TK_RBRACE) && actual() != null) {
            if (esToken(TK_VAR))          { analizarDeclaracionVar(); if (sc != null) sc.miembros.add("var"); }
            else if (esToken(TK_METODO))  analizarMetodo();
            else {
                error("Declaración inválida dentro de clase", actual().linea);
                consumir();
            }
        }

        esperar(TK_RBRACE, "'}'");
        tabla.salirAmbito();
        claseActual  = "";
        ambitoActual = "global";
    }

    // ── metodo ────────────────────────────────────────────────────
    private void analizarMetodo() {
        int lineaMetodo = actual().linea;
        consumir(); // 'metodo'

        TipoDato tipoRet = TipoDato.ERROR;
        if (esTipoDato(actual())) { tipoRet = tokenATipo(actual().token); consumir(); }
        else error("Se esperaba tipo de retorno después de 'metodo'", lineaMetodo);

        String nombreMetodo = "";
        if (esIdentificadorONombre()) {
            nombreMetodo = actual().lexema;
            consumir();
        }

        if (!nombreMetodo.isEmpty() && !metodosVisitados.add(nombreMetodo)) {
            error("Método '" + nombreMetodo + "' declarado más de una vez", lineaMetodo);
            saltarHastaFinBloque();
            return;
        }

        registrarUso(nombreMetodo, TK_METODO, lineaMetodo, "declaración-método");

        // Actualizar símbolo del método
        Simbolo simMetodo = tabla.buscar(nombreMetodo);
        if (simMetodo == null) {
            simMetodo = new Simbolo(0, nombreMetodo, TK_METODO, tipoRet,
                                    claseActual.isEmpty() ? "global" : claseActual, lineaMetodo);
            tabla.insertar(simMetodo);
        }

        // Si pertenece a una clase, registrarlo como miembro
        if (!claseActual.isEmpty()) {
            Simbolo sClase = tabla.buscar(claseActual);
            if (sClase != null) sClase.miembros.add(nombreMetodo);
        }

        esperar(TK_LPAREN, "'('");
        tabla.entrarAmbito();
        String ambitoAnterior = ambitoActual;
        ambitoActual = nombreMetodo;
        tipoRetornoMetodoActual = tipoRet;
        hayRetorno = false;

        int paramIdx = 0;
        while (!esToken(TK_RPAREN) && actual() != null) {
            TipoDato tipoParam = TipoDato.ERROR;
            if (esTipoDato(actual())) {
                tipoParam = tokenATipo(actual().token);
                consumir();
            }

            if (actual() != null && actual().token == TK_ID) {
                Token paramTk = consumir();
                char prefijo = paramTk.lexema.charAt(0);
                if (tipoParam == TipoDato.ERROR) {
                    tipoParam = tipoPorPrefijo(prefijo, paramTk.linea);
                } else if (prefijo != '&') {
                    advertencia("El parámetro '" + paramTk.lexema +
                                "' debería usar prefijo '&'", paramTk.linea);
                }

                if (paramIdx < simMetodo.tiposParams.size()) {
                    if (simMetodo.tiposParams.get(paramIdx) != tipoParam)
                        error("Tipo de parámetro " + (paramIdx + 1) +
                              " no coincide con la declaración", paramTk.linea);
                } else {
                    simMetodo.tiposParams.add(tipoParam);
                }

                Simbolo sp = new Simbolo(0, paramTk.lexema, TK_ID, tipoParam,
                        Categoria.PARAMETRO, nombreMetodo, true, paramTk.linea);
                registrarUso(paramTk.lexema, TK_ID, paramTk.linea, "declaración-param");
                if (!tabla.insertar(sp))
                    error("Parámetro duplicado: '" + paramTk.lexema + "'", paramTk.linea);
                paramIdx++;
            }
            if (!match(TK_COMMA)) break;
        }
        esperar(TK_RPAREN, "')'");

        esperar(TK_LBRACE, "'{'");
        while (!esToken(TK_RBRACE) && actual() != null) analizarSentencia();
        esperar(TK_RBRACE, "'}'");

        if (tipoRet != TipoDato.VACIO && !hayRetorno)
            advertencia("El método '" + nombreMetodo +
                        "' no garantiza un 'regresar' en todos los caminos", lineaMetodo);

        tabla.salirAmbito();
        ambitoActual = ambitoAnterior;
        tipoRetornoMetodoActual = TipoDato.VACIO;
    }

    private void saltarHastaFinBloque() {
        while (actual() != null && !esToken(TK_RPAREN)) consumir();
        match(TK_RPAREN);
        if (!esToken(TK_LBRACE)) return;
        int profundidad = 0;
        while (actual() != null) {
            if      (esToken(TK_LBRACE)) { profundidad++; consumir(); }
            else if (esToken(TK_RBRACE)) { profundidad--; consumir(); if (profundidad == 0) break; }
            else consumir();
        }
    }

    // ── sentencia ─────────────────────────────────────────────────
    private void analizarSentencia() {
        if (actual() == null) return;
        Token t = actual();
        switch (t.token) {
            case TK_VAR:      analizarDeclaracionVar(); break;
            case TK_SI:       analizarSi();             break;
            case TK_MIENTRAS: analizarMientras();       break;
            case TK_REPITE:   analizarRepite();         break;
            case TK_SWITCH:   analizarSwitch();         break;
            case TK_REGRESAR: analizarRegresar();       break;
            case TK_LEER:     analizarLeer();           break;
            case TK_ESCRIBIR: analizarEscribir();       break;
            case TK_POSXY:    analizarPosxy();          break;
            case TK_LIMPIAR:  analizarLimpiar();        break;
            case TK_SALIR:
                registrarUso("salir", TK_SALIR, t.linea, "instrucción");
                consumir(); match(TK_SEMI);
                break;
            case TK_EJECUTAR:
                error("'ejecutar' solo puede aparecer al final de un bloque 'repite'", t.linea);
                consumir(); break;
            case TK_LBRACE:
                consumir(); tabla.entrarAmbito();
                while (!esToken(TK_RBRACE) && actual() != null) analizarSentencia();
                esperar(TK_RBRACE, "'}'");
                tabla.salirAmbito();
                break;
            case TK_ID:
                analizarAsignacionOLlamada(); break;
            default:
                if (esIdentificadorONombre()) analizarAsignacionOLlamada();
                else consumir();
                break;
        }
    }

    // ── var declaración ──────────────────────────────────────────
    private void analizarDeclaracionVar() {
        int linea = actual().linea;
        consumir(); // 'var'
        boolean tipoExpl = false;
        TipoDato tipo = TipoDato.ERROR;

        if (esTipoDato(actual())) {
            tipoExpl = true;
            tipo = tokenATipo(actual().token);
            consumir();
            if (tipo == TipoDato.VACIO) {
                error("El tipo 'vacio' no puede usarse para variables", linea);
                tipo = TipoDato.ERROR;
            }
        }

        if (actual() == null || actual().token != TK_ID) {
            error("Se esperaba identificador en declaración de variable", linea);
            return;
        }

        while (actual() != null && actual().token == TK_ID) {
            Token idTk = consumir();
            String lexema = idTk.lexema;
            char prefijo  = lexema.charAt(0);

            TipoDato tipoPref = tipoPorPrefijo(prefijo, idTk.linea);
            TipoDato tipoFinal = tipoExpl ? tipo : tipoPref;
            if (tipoExpl && tipoPref != TipoDato.ERROR && tipoPref != tipo) {
                error("Prefijo no coincide con el tipo declarado en '" + lexema + "'", idTk.linea);
            }

            Categoria cat = categoriaPorPrefijo(prefijo);
            if (prefijo == '&') {
                advertencia("Parámetros se declaran en la firma del método, no con 'var'", idTk.linea);
            }

            String valorLiteral = "";
            boolean inicializado = false;

            if (match(TK_ASIG)) {
                if (actual() != null && (actual().token == TK_CTTE_ENTERA ||
                    actual().token == TK_CTTE_REAL || actual().token == TK_CTTE_STRING)) {
                    valorLiteral = actual().lexema;
                }
                TipoDato tipoExpr = analizarExpresion(linea);
                inicializado = true;
                if (!compatibleAsignacion(tipoFinal, tipoExpr)) {
                    if (tipoFinal == TipoDato.ENTERO && tipoExpr == TipoDato.REAL)
                        error("Posible pérdida de precisión: asignando real a entero '" + lexema + "'", idTk.linea);
                    else
                        error("Tipos incompatibles: no se puede asignar " + tipoExpr +
                              " a variable de tipo " + tipoFinal + " ('" + lexema + "')", idTk.linea);
                }
            }

            Simbolo s = new Simbolo(0, lexema, TK_ID, tipoFinal, cat, ambitoActual, inicializado, idTk.linea);
            if (!valorLiteral.isEmpty()) s.setValor(valorLiteral);

            registrarUso(lexema, TK_ID, idTk.linea, "declaración-var");

            if (!tabla.insertar(s))
                error("Variable '" + lexema + "' ya declarada en este ámbito", idTk.linea);

            if (!match(TK_COMMA)) break;
        }

        esperar(TK_SEMI, "';'");
    }

    // ── asignación o llamada ─────────────────────────────────────
    private void analizarAsignacionOLlamada() {
        Token idTk = consumir();
        String lexema = idTk.lexema;
        int linea = idTk.linea;

        if (idTk.token == TK_ERROR && esToken(TK_LPAREN)) {
            registrarUso(lexema, TK_ERROR, linea, "llamada");
            analizarLlamadaMetodo(lexema, linea);
            esperar(TK_SEMI, "';'"); return;
        }
        if (esToken(TK_LPAREN)) {
            registrarUso(lexema, TK_ID, linea, "llamada");
            analizarLlamadaMetodo(lexema, linea);
            esperar(TK_SEMI, "';'"); return;
        }

        Simbolo s = tabla.buscar(lexema);
        if (s == null) {
            error("Variable '" + lexema + "' no declarada", linea);
            while (!esToken(TK_SEMI) && actual() != null) consumir();
            match(TK_SEMI); return;
        }

        if (esToken(TK_INC) || esToken(TK_DEC)) {
            if (s.tipo == TipoDato.CADENA)
                error("Operador '" + actual().lexema + "' no aplica a cadena '" + lexema + "'", linea);
            registrarUso(lexema, TK_ID, linea, "incremento/decremento");
            consumir();
            tabla.marcarInicializado(lexema);
            esperar(TK_SEMI, "';'"); return;
        }

        int opAsig = -1;
        if (esToken(TK_ASIG) || esToken(TK_PLUS_EQ) || esToken(TK_MINUS_EQ) ||
            esToken(TK_MUL_EQ) || esToken(TK_DIV_EQ)) {
            opAsig = actual().token; consumir();
        } else {
            error("Se esperaba operador de asignación después de '" + lexema + "'", linea);
            while (!esToken(TK_SEMI) && actual() != null) consumir();
            match(TK_SEMI); return;
        }

        // capturar valor literal si es simple
        String nuevoValor = "";
        if (opAsig == TK_ASIG && actual() != null &&
            (actual().token == TK_CTTE_ENTERA || actual().token == TK_CTTE_REAL ||
             actual().token == TK_CTTE_STRING)) {
            nuevoValor = actual().lexema;
        }

        TipoDato tipoExpr = analizarExpresion(linea);

        if (opAsig == TK_ASIG) {
            if (!compatibleAsignacion(s.tipo, tipoExpr)) {
                if (s.tipo == TipoDato.ENTERO && tipoExpr == TipoDato.REAL)
                    error("Posible pérdida de precisión: asignando real a entero '" + lexema + "'", linea);
                else
                    error("Tipos incompatibles en asignación a '" + lexema + "': " +
                          tipoExpr + " → " + s.tipo, linea);
            }
            if (!nuevoValor.isEmpty()) tabla.setValor(lexema, nuevoValor);
        } else {
            if (s.tipo == TipoDato.CADENA) {
                if (opAsig == TK_PLUS_EQ && tipoExpr == TipoDato.CADENA) { /* OK */ }
                else error("Operador de asignación compuesta no aplicable a cadena '" + lexema + "'", linea);
            } else {
                tipoOperacion(s.tipo, tipoExpr,
                    opAsig == TK_PLUS_EQ  ? TK_PLUS  :
                    opAsig == TK_MINUS_EQ ? TK_MINUS :
                    opAsig == TK_MUL_EQ   ? TK_MUL   : TK_DIV, linea);
            }
        }

        registrarUso(lexema, TK_ID, linea, "asignación");
        tabla.marcarInicializado(lexema);
        esperar(TK_SEMI, "';'");
    }

    // ── si / sino ────────────────────────────────────────────────
    private void analizarSi() {
        int linea = actual().linea;
        registrarUso("si", TK_SI, linea, "control");
        consumir();
        esperar(TK_LPAREN, "'('");
        TipoDato tipoCond = analizarCondicion(linea);
        validarCondicionBooleana(tipoCond, "si", linea);
        esperar(TK_RPAREN, "')'");
        tabla.entrarAmbito();
        esperar(TK_LBRACE, "'{'");
        while (!esToken(TK_RBRACE) && actual() != null) analizarSentencia();
        esperar(TK_RBRACE, "'}'");
        tabla.salirAmbito();
        if (match(TK_SINO)) {
            tabla.entrarAmbito();
            esperar(TK_LBRACE, "'{'");
            while (!esToken(TK_RBRACE) && actual() != null) analizarSentencia();
            esperar(TK_RBRACE, "'}'");
            tabla.salirAmbito();
        }
    }

    // ── mientras ─────────────────────────────────────────────────
    private void analizarMientras() {
        int linea = actual().linea;
        registrarUso("mientras", TK_MIENTRAS, linea, "control");
        consumir();
        esperar(TK_LPAREN, "'('");
        TipoDato tipoCond = analizarCondicion(linea);
        validarCondicionBooleana(tipoCond, "mientras", linea);
        esperar(TK_RPAREN, "')'");
        tabla.entrarAmbito();
        esperar(TK_LBRACE, "'{'");
        while (!esToken(TK_RBRACE) && actual() != null) analizarSentencia();
        esperar(TK_RBRACE, "'}'");
        tabla.salirAmbito();
    }

    // ── repite / ejecutar ────────────────────────────────────────
    private void analizarRepite() {
        registrarUso("repite", TK_REPITE, actual().linea, "control");
        consumir();
        tabla.entrarAmbito();
        esperar(TK_LBRACE, "'{'");
        while (!esToken(TK_RBRACE) && actual() != null) analizarSentencia();
        esperar(TK_RBRACE, "'}'");
        tabla.salirAmbito();
        int linea = actual() != null ? actual().linea : -1;
        esperar(TK_EJECUTAR, "'ejecutar'");
        esperar(TK_LPAREN, "'('");
        TipoDato tipoCond = analizarCondicion(linea);
        validarCondicionBooleana(tipoCond, "ejecutar", linea);
        esperar(TK_RPAREN, "')'");
        esperar(TK_SEMI, "';'");
    }

    private void validarCondicionBooleana(TipoDato tipo, String estructura, int linea) {
        if (tipo == TipoDato.BOOLEANO || tipo == TipoDato.ERROR) return;
        String detalle = "";
        if      (tipo == TipoDato.ENTERO) detalle = " (entero no es booleano; use p.ej. 'var > 0')";
        else if (tipo == TipoDato.REAL)   detalle = " (real no es booleano)";
        else if (tipo == TipoDato.CADENA) detalle = " (cadena no puede ser condición)";
        error("La condición de '" + estructura + "' debe ser booleana, se obtuvo " + tipo + detalle, linea);
    }

    // ── switch ───────────────────────────────────────────────────
    private void analizarSwitch() {
        int linea = actual().linea;
        registrarUso("switch", TK_SWITCH, linea, "control");
        consumir();
        esperar(TK_LPAREN, "'('");
        TipoDato tipoSwitch = analizarExpresion(linea);
        if (tipoSwitch == TipoDato.REAL)    error("La expresión de 'switch' no puede ser real", linea);
        if (tipoSwitch == TipoDato.BOOLEANO) error("La expresión de 'switch' no puede ser booleana", linea);
        esperar(TK_RPAREN, "')'");
        esperar(TK_LBRACE, "'{'");
        Set<String> etiquetas = new HashSet<>();
        while (!esToken(TK_RBRACE) && actual() != null) {
            if (esToken(TK_ENCASO)) {
                int lineaCase = actual().linea;
                consumir();
                Token etiqueta = actual();
                String valEtiqueta = ""; TipoDato tipoEtiqueta = TipoDato.ERROR;
                if (etiqueta != null) {
                    if (etiqueta.token == TK_CTTE_ENTERA) {
                        tipoEtiqueta = TipoDato.ENTERO; valEtiqueta = etiqueta.lexema; consumir();
                    } else if (etiqueta.token == TK_CTTE_STRING) {
                        tipoEtiqueta = TipoDato.CADENA; valEtiqueta = etiqueta.lexema; consumir();
                    } else {
                        error("Etiqueta de 'encaso' debe ser constante entera o cadena", lineaCase);
                        consumir();
                    }
                }
                if (tipoEtiqueta != TipoDato.ERROR && tipoSwitch != TipoDato.ERROR &&
                    !compatibleAsignacion(tipoSwitch, tipoEtiqueta))
                    error("Tipo de etiqueta incompatible con expresión del switch", lineaCase);
                if (!valEtiqueta.isEmpty() && !etiquetas.add(valEtiqueta))
                    error("Etiqueta duplicada en switch: " + valEtiqueta, lineaCase);
                esperar(TK_COLON, "':'");
                while (!esToken(TK_ENCASO) && !esToken(TK_RBRACE) && actual() != null)
                    analizarSentencia();
            } else { analizarSentencia(); }
        }
        esperar(TK_RBRACE, "'}'");
    }

    // ── regresar ─────────────────────────────────────────────────
    private void analizarRegresar() {
        int linea = actual().linea;
        registrarUso("regresar", TK_REGRESAR, linea, "retorno");
        consumir();
        hayRetorno = true;
        if (esToken(TK_SEMI)) {
            consumir();
            if (tipoRetornoMetodoActual != TipoDato.VACIO)
                error("Método de tipo " + tipoRetornoMetodoActual + " debe retornar un valor", linea);
            return;
        }
        TipoDato tipoExpr = analizarExpresion(linea);
        if (tipoRetornoMetodoActual == TipoDato.VACIO)
            error("Método vacio no puede retornar un valor", linea);
        else if (!compatibleAsignacion(tipoRetornoMetodoActual, tipoExpr))
            error("Tipo de retorno incorrecto: se esperaba " + tipoRetornoMetodoActual +
                  " pero se encontró " + tipoExpr, linea);
        esperar(TK_SEMI, "';'");
    }

    // ── leer ─────────────────────────────────────────────────────
    private void analizarLeer() {
        int linea = actual().linea;
        registrarUso("leer", TK_LEER, linea, "entrada");
        consumir();
        esperar(TK_LPAREN, "'('");
        if (actual() == null || actual().token != TK_ID) {
            error("'leer' requiere un identificador de variable como argumento", linea);
            if (actual() != null && !esToken(TK_RPAREN)) consumir();
        } else {
            Token idTk = consumir();
            registrarUso(idTk.lexema, TK_ID, idTk.linea, "lectura");
            Simbolo s = tabla.buscar(idTk.lexema);
            if (s == null) error("Variable '" + idTk.lexema + "' no declarada", idTk.linea);
            else if (s.categoria == Categoria.METODO) error("'" + idTk.lexema + "' es un método, no una variable", idTk.linea);
            else tabla.marcarInicializado(idTk.lexema);
            if (esToken(TK_COMMA)) { error("'leer' solo acepta un argumento", linea); while (!esToken(TK_RPAREN) && actual() != null) consumir(); }
        }
        esperar(TK_RPAREN, "')'");
        esperar(TK_SEMI, "';'");
    }

    // ── escribir ─────────────────────────────────────────────────
    private void analizarEscribir() {
        int linea = actual().linea;
        registrarUso("escribir", TK_ESCRIBIR, linea, "salida");
        consumir();
        esperar(TK_LPAREN, "'('");
        while (!esToken(TK_RPAREN) && actual() != null) {
            TipoDato t = analizarExpresion(linea);
            if (t == TipoDato.VACIO) error("No se puede escribir el resultado de un método vacio", linea);
            if (!match(TK_COMMA)) break;
        }
        esperar(TK_RPAREN, "')'");
        esperar(TK_SEMI, "';'");
    }

    // ── posxy ────────────────────────────────────────────────────
    private void analizarPosxy() {
        int linea = actual().linea;
        registrarUso("posxy", TK_POSXY, linea, "cursor");
        consumir();
        esperar(TK_LPAREN, "'('");
        TipoDato col = analizarExpresion(linea);
        if (col != TipoDato.ENTERO) error("'posxy': el primer argumento (columna) debe ser entero", linea);
        esperar(TK_COMMA, "','");
        TipoDato fila = analizarExpresion(linea);
        if (fila != TipoDato.ENTERO) error("'posxy': el segundo argumento (fila) debe ser entero", linea);
        esperar(TK_RPAREN, "')'");
        esperar(TK_SEMI, "';'");
    }

    // ── limpiar ──────────────────────────────────────────────────
    private void analizarLimpiar() {
        int linea = actual().linea;
        registrarUso("limpiar", TK_LIMPIAR, linea, "pantalla");
        consumir();
        esperar(TK_LPAREN, "'('");
        if (!esToken(TK_RPAREN)) { error("'limpiar' no acepta argumentos", linea); while (!esToken(TK_RPAREN) && actual() != null) consumir(); }
        esperar(TK_RPAREN, "')'");
        esperar(TK_SEMI, "';'");
    }

    // ═══════════════════════════════════════════════════════════
    //  EXPRESIONES
    // ═══════════════════════════════════════════════════════════
    private TipoDato analizarExpresion(int lineaCtx)   { return analizarOr(lineaCtx); }
    private TipoDato analizarCondicion(int lineaCtx)   { return analizarExpresion(lineaCtx); }

    private TipoDato analizarOr(int lineaCtx) {
        TipoDato t = analizarAnd(lineaCtx);
        while (esToken(TK_OR)) {
            int linea = actual().linea; consumir();
            TipoDato t2 = analizarAnd(lineaCtx);
            if (t != TipoDato.BOOLEANO || t2 != TipoDato.BOOLEANO) { error("Operador '||' requiere operandos booleanos", linea); t = TipoDato.ERROR; }
            else t = TipoDato.BOOLEANO;
        }
        return t;
    }

    private TipoDato analizarAnd(int lineaCtx) {
        TipoDato t = analizarIgualdad(lineaCtx);
        while (esToken(TK_AND)) {
            int linea = actual().linea; consumir();
            TipoDato t2 = analizarIgualdad(lineaCtx);
            if (t != TipoDato.BOOLEANO || t2 != TipoDato.BOOLEANO) { error("Operador '&&' requiere operandos booleanos", linea); t = TipoDato.ERROR; }
            else t = TipoDato.BOOLEANO;
        }
        return t;
    }

    private TipoDato analizarIgualdad(int lineaCtx) {
        TipoDato t = analizarRelacional(lineaCtx);
        while (esToken(TK_EQ) || esToken(TK_NE)) {
            int opTk = actual().token, linea = actual().linea; consumir();
            TipoDato t2 = analizarRelacional(lineaCtx);
            t = tipoRelacional(t, t2, opTk, linea);
        }
        return t;
    }

    private TipoDato analizarRelacional(int lineaCtx) {
        TipoDato t = analizarAditivo(lineaCtx);
        while (esToken(TK_LT) || esToken(TK_GT) || esToken(TK_LE) || esToken(TK_GE)) {
            int opTk = actual().token, linea = actual().linea; consumir();
            TipoDato t2 = analizarAditivo(lineaCtx);
            t = tipoRelacional(t, t2, opTk, linea);
        }
        return t;
    }

    private TipoDato analizarAditivo(int lineaCtx) {
        TipoDato t = analizarMultiplicativo(lineaCtx);
        while (esToken(TK_PLUS) || esToken(TK_MINUS)) {
            int opTk = actual().token, linea = actual().linea; consumir();
            TipoDato t2 = analizarMultiplicativo(lineaCtx);
            t = tipoOperacion(t, t2, opTk, linea);
        }
        return t;
    }

    private TipoDato analizarMultiplicativo(int lineaCtx) {
        TipoDato t = analizarUnario(lineaCtx);
        while (esToken(TK_MUL) || esToken(TK_DIV) || esToken(TK_MOD)) {
            int opTk = actual().token, linea = actual().linea;
            if (opTk == TK_DIV || opTk == TK_MOD) {
                Token sig = (pos + 1 < tokens.size()) ? tokens.get(pos + 1) : null;
                if (sig != null && sig.token == TK_CTTE_ENTERA && sig.lexema.equals("0"))
                    advertencia("Posible división por cero constante", linea);
                if (sig != null && sig.token == TK_MINUS) {
                    Token sigSig = (pos + 2 < tokens.size()) ? tokens.get(pos + 2) : null;
                    if (sigSig != null && sigSig.token == TK_CTTE_ENTERA && sigSig.lexema.equals("0"))
                        advertencia("Posible división por cero constante (negativo)", linea);
                }
            }
            consumir();
            TipoDato t2 = analizarUnario(lineaCtx);
            t = tipoOperacion(t, t2, opTk, linea);
        }
        return t;
    }

    private TipoDato analizarUnario(int lineaCtx) {
        if (esToken(TK_NOT)) {
            int linea = actual().linea; consumir();
            TipoDato t = analizarPrimario(lineaCtx);
            if (t != TipoDato.BOOLEANO && t != TipoDato.ERROR)
                error("Operador '!' requiere operando booleano", linea);
            return TipoDato.BOOLEANO;
        }
        if (esToken(TK_MINUS)) { consumir(); return analizarPrimario(lineaCtx); }
        return analizarPrimario(lineaCtx);
    }

    private TipoDato analizarPrimario(int lineaCtx) {
        if (actual() == null) return TipoDato.ERROR;
        Token t = actual();

        if (t.token == TK_CTTE_ENTERA) { consumir(); return TipoDato.ENTERO; }
        if (t.token == TK_CTTE_REAL)   { consumir(); return TipoDato.REAL;   }
        if (t.token == TK_CTTE_STRING) { consumir(); return TipoDato.CADENA; }

        if (t.token == TK_ID) {
            consumir();
            if (esToken(TK_LPAREN)) {
                registrarUso(t.lexema, TK_ID, t.linea, "llamada");
                return analizarLlamadaMetodo(t.lexema, t.linea);
            }
            Simbolo s = tabla.buscar(t.lexema);
            if (s == null) { error("Variable '" + t.lexema + "' no declarada", t.linea); return TipoDato.ERROR; }
            if (!s.inicializado) advertencia("Variable '" + t.lexema + "' puede no estar inicializada", t.linea);
            registrarUso(t.lexema, TK_ID, t.linea, "lectura");
            return s.tipo;
        }

        if (t.token == TK_ERROR && !t.lexema.isEmpty() && Character.isLetter(t.lexema.charAt(0))) {
            consumir();
            if (esToken(TK_LPAREN)) {
                registrarUso(t.lexema, TK_ERROR, t.linea, "llamada");
                return analizarLlamadaMetodo(t.lexema, t.linea);
            }
            error("Identificador '" + t.lexema + "' sin prefijo válido (@, $, &, %)", t.linea);
            return TipoDato.ERROR;
        }

        if (t.token == TK_LPAREN) {
            consumir();
            TipoDato tipo = analizarExpresion(lineaCtx);
            esperar(TK_RPAREN, "')'");
            return tipo;
        }

        error("Token inesperado en expresión: '" + t.lexema + "'", t.linea);
        consumir();
        return TipoDato.ERROR;
    }

    private TipoDato analizarLlamadaMetodo(String nombre, int linea) {
        esperar(TK_LPAREN, "'('");
        List<TipoDato> argsActuales = new ArrayList<>();
        while (!esToken(TK_RPAREN) && actual() != null) {
            argsActuales.add(analizarExpresion(linea));
            if (!match(TK_COMMA)) break;
        }
        esperar(TK_RPAREN, "')'");

        Simbolo metodo = tabla.buscar(nombre);
        if (metodo == null) { error("Método '" + nombre + "' no declarado", linea); return TipoDato.ERROR; }
        if (metodo.categoria != Categoria.METODO) { error("'" + nombre + "' no es un método", linea); return TipoDato.ERROR; }
        if (argsActuales.size() != metodo.tiposParams.size()) {
            error("Método '" + nombre + "' espera " + metodo.tiposParams.size() +
                  " argumento(s), se proporcionaron " + argsActuales.size(), linea);
        } else {
            for (int i = 0; i < argsActuales.size(); i++) {
                if (!compatibleAsignacion(metodo.tiposParams.get(i), argsActuales.get(i)))
                    error("Argumento " + (i+1) + " de '" + nombre + "': se esperaba " +
                          metodo.tiposParams.get(i) + " pero se recibió " + argsActuales.get(i), linea);
            }
        }
        return metodo.tipoRetorno;
    }
}

// ═══════════════════════════════════════════════════════════════
//  ANALIZADOR LÉXICO  (sin cambios en la lógica base)
// ═══════════════════════════════════════════════════════════════
public class AnalizadorLexico {

    static final Map<String, Integer> tablaTokens = new LinkedHashMap<>();

    static {
        tablaTokens.put("clase",     -1);
        tablaTokens.put("leer",      -2);
        tablaTokens.put("switch",    -3);
        tablaTokens.put("posxy",     -4);
        tablaTokens.put("entero",    -5);
        tablaTokens.put("var",       -6);
        tablaTokens.put("escribir",  -7);
        tablaTokens.put("encaso",    -8);
        tablaTokens.put("limpiar",   -9);
        tablaTokens.put("real",     -10);
        tablaTokens.put("vacio",    -11);
        tablaTokens.put("si",       -12);
        tablaTokens.put("repite",   -13);
        tablaTokens.put("ejecutar", -14);
        tablaTokens.put("regresar", -15);
        tablaTokens.put("metodo",   -16);
        tablaTokens.put("sino",     -17);
        tablaTokens.put("mientras", -18);
        tablaTokens.put("cadena",   -19);
        tablaTokens.put("salir",    -20);
        tablaTokens.put("++", -27);
        tablaTokens.put("--", -28);
        tablaTokens.put("+=", -29);
        tablaTokens.put("-=", -30);
        tablaTokens.put("/=", -31);
        tablaTokens.put("*=", -32);
        tablaTokens.put("+",  -21);
        tablaTokens.put("-",  -22);
        tablaTokens.put("*",  -23);
        tablaTokens.put("/",  -24);
        tablaTokens.put("%",  -25);
        tablaTokens.put("=",  -26);
        tablaTokens.put("<=", -34);
        tablaTokens.put("!=", -35);
        tablaTokens.put(">=", -37);
        tablaTokens.put("==", -38);
        tablaTokens.put("<",  -33);
        tablaTokens.put(">",  -36);
        tablaTokens.put("&&", -40);
        tablaTokens.put("||", -41);
        tablaTokens.put("!",  -39);
        tablaTokens.put(";", -42);
        tablaTokens.put("[", -43);
        tablaTokens.put("]", -44);
        tablaTokens.put(",", -45);
        tablaTokens.put(":", -46);
        tablaTokens.put("(", -47);
        tablaTokens.put(")", -48);
        tablaTokens.put("{", -49);
        tablaTokens.put("}", -50);
    }

    static final int TK_ID          = -60;
    static final int TK_CTTE_ENTERA = -61;
    static final int TK_CTTE_REAL   = -62;
    static final int TK_CTTE_STRING = -63;
    static final int TK_ERROR       = -99;
    static final int TK_RPAREN      = -48;
    static final int TK_RBRAK       = -44;
    static final int TK_RBRACE      = -50;
    static final int POS_NO_APLICA   = -1;
    static final int POS_VAR_USUARIO = -2;

    static final List<Token>  lista   = new ArrayList<>();
    static final List<String> errores = new ArrayList<>();

    private static boolean puedeSerSignoUnario(Token previo) {
        if (previo == null) return true;
        int tk = previo.token;
        if (tk == TK_ID || tk == TK_CTTE_ENTERA || tk == TK_CTTE_REAL || tk == TK_CTTE_STRING ||
            tk == TK_RPAREN || tk == TK_RBRAK || tk == TK_RBRACE) {
            return false;
        }
        return true;
    }

    // ── análisis léxico ──────────────────────────────────────────
    public static void analizar(String codigo) {
        lista.clear();
        errores.clear();

        String[] lineas = codigo.split("\n", -1);

        for (int nLinea = 0; nLinea < lineas.length; nLinea++) {
            String linea = lineas[nLinea];
            int col = 0;
            Token ultimoToken = null;

            while (col < linea.length()) {
                if (Character.isWhitespace(linea.charAt(col))) { col++; continue; }
                if (col + 1 < linea.length() && linea.charAt(col) == '/' && linea.charAt(col + 1) == '/') break;

                // ── cadena literal ──────────────────────────────
                if (linea.charAt(col) == '"') {
                    col++;
                    StringBuilder sb = new StringBuilder("\"");
                    boolean cerrada = false;
                    while (col < linea.length()) {
                        char c = linea.charAt(col); sb.append(c); col++;
                        if (c == '"') { cerrada = true; break; }
                    }
                    if (!cerrada) {
                        lista.add(new Token(sb.toString(), TK_ERROR, POS_NO_APLICA, nLinea + 1));
                        errores.add("Línea " + (nLinea + 1) + ": string no cerrada: " + sb);
                    } else {
                        lista.add(new Token(sb.toString(), TK_CTTE_STRING, POS_NO_APLICA, nLinea + 1));
                    }
                    ultimoToken = lista.get(lista.size() - 1);
                    continue;
                }

                // ── identificadores con prefijo (@, $, &, %) ────
                char primerChar = linea.charAt(col);
                if (primerChar == '@' || primerChar == '$' || primerChar == '&' ||
                    (primerChar == '%' && col + 1 < linea.length() && Character.isLetter(linea.charAt(col + 1)))) {
                    col++;
                    StringBuilder sb = new StringBuilder(String.valueOf(primerChar));
                    while (col < linea.length() && Character.isLetterOrDigit(linea.charAt(col)))
                        sb.append(linea.charAt(col++));
                    String lex = sb.toString();
                    int longLetras = lex.length() - 1;
                    if (longLetras < 1 || longLetras > 7) {
                        lista.add(new Token(lex, TK_ERROR, POS_NO_APLICA, nLinea + 1));
                        errores.add("Línea " + (nLinea + 1) + ": identificador con longitud inválida: " + lex);
                    } else {
                        lista.add(new Token(lex, TK_ID, POS_VAR_USUARIO, nLinea + 1));
                    }
                    ultimoToken = lista.get(lista.size() - 1);
                    continue;
                }

                // ── números (con signo opcional) ───────────────
                boolean posibleSigno = (primerChar == '+' || primerChar == '-') && puedeSerSignoUnario(ultimoToken);
                boolean iniciaNumero = Character.isDigit(primerChar) ||
                    (primerChar == '.' && col + 1 < linea.length() && Character.isDigit(linea.charAt(col + 1))) ||
                    (posibleSigno && col + 1 < linea.length() &&
                        (Character.isDigit(linea.charAt(col + 1)) ||
                         (linea.charAt(col + 1) == '.' && col + 2 < linea.length() &&
                          Character.isDigit(linea.charAt(col + 2)))));

                if (iniciaNumero) {
                    StringBuilder sb = new StringBuilder();
                    boolean esReal = false;
                    if (primerChar == '+' || primerChar == '-') {
                        sb.append(linea.charAt(col++));
                    }
                    while (col < linea.length() && Character.isDigit(linea.charAt(col))) sb.append(linea.charAt(col++));
                    if (col < linea.length() && linea.charAt(col) == '.') {
                        if (col + 1 < linea.length() && Character.isDigit(linea.charAt(col + 1))) {
                            esReal = true; sb.append(linea.charAt(col++));
                            while (col < linea.length() && Character.isDigit(linea.charAt(col))) sb.append(linea.charAt(col++));
                        } else {
                            sb.append(linea.charAt(col++));
                            String lex = sb.toString();
                            lista.add(new Token(lex, TK_ERROR, POS_NO_APLICA, nLinea + 1));
                            errores.add("Línea " + (nLinea + 1) + ": real mal formado (termina con punto): " + lex);
                            ultimoToken = lista.get(lista.size() - 1);
                            continue;
                        }
                    }
                    String lex = sb.toString();
                    if (esReal) {
                        lista.add(new Token(lex, TK_CTTE_REAL, POS_NO_APLICA, nLinea + 1));
                    } else {
                        try {
                            long val = Long.parseLong(lex);
                            if (val >= -32768 && val <= 32767)
                                lista.add(new Token(lex, TK_CTTE_ENTERA, POS_NO_APLICA, nLinea + 1));
                            else
                                lista.add(new Token(lex, TK_CTTE_REAL, POS_NO_APLICA, nLinea + 1));
                        } catch (NumberFormatException e) {
                            lista.add(new Token(lex, TK_CTTE_REAL, POS_NO_APLICA, nLinea + 1));
                        }
                    }
                    ultimoToken = lista.get(lista.size() - 1);
                    continue;
                }

                // ── palabras clave e identificadores sin prefijo ─
                if (Character.isLetter(primerChar)) {
                    StringBuilder sb = new StringBuilder();
                    while (col < linea.length() && Character.isLetterOrDigit(linea.charAt(col)))
                        sb.append(linea.charAt(col++));
                    String lex = sb.toString();
                    if (tablaTokens.containsKey(lex)) {
                        lista.add(new Token(lex, tablaTokens.get(lex), POS_NO_APLICA, nLinea + 1));
                    } else {
                        lista.add(new Token(lex, TK_ERROR, POS_NO_APLICA, nLinea + 1));
                        errores.add("Línea " + (nLinea + 1) + ": identificador sin prefijo válido: " + lex);
                    }
                    ultimoToken = lista.get(lista.size() - 1);
                    continue;
                }

                if (primerChar == '.') { col++; continue; }

                // ── operadores / puntuación ──────────────────────
                boolean encontrado = false;
                if (col + 1 < linea.length()) {
                    String doble = linea.substring(col, col + 2);
                    if (tablaTokens.containsKey(doble)) {
                        lista.add(new Token(doble, tablaTokens.get(doble), POS_NO_APLICA, nLinea + 1));
                        ultimoToken = lista.get(lista.size() - 1);
                        col += 2; encontrado = true;
                    }
                }
                if (!encontrado) {
                    String simple = String.valueOf(linea.charAt(col));
                    if (tablaTokens.containsKey(simple)) {
                        lista.add(new Token(simple, tablaTokens.get(simple), POS_NO_APLICA, nLinea + 1));
                        ultimoToken = lista.get(lista.size() - 1);
                    } else if (!simple.equals(".")) {
                        lista.add(new Token(simple, TK_ERROR, POS_NO_APLICA, nLinea + 1));
                        errores.add("Línea " + (nLinea + 1) + ": carácter desconocido: '" + simple + "'");
                        ultimoToken = lista.get(lista.size() - 1);
                    }
                    col++;
                }
            }
        }
    }

    // ── impresión del análisis léxico ────────────────────────────
    public static void imprimirLexico() {
        System.out.println("\n" + "═".repeat(60));
        System.out.println("  ANÁLISIS LÉXICO");
        System.out.println("═".repeat(60));
        System.out.printf("%-22s %-8s %-14s %-6s%n", "Lexema", "Token", "Pos.Tabla", "Línea");
        System.out.println("─".repeat(60));
        System.out.println("  (Pos.Tabla: -1=no identificador | -2=Identificador de usuario)");
        System.out.println("─".repeat(60));
        for (Token t : lista) System.out.println(t);
        if (!errores.isEmpty()) {
            System.out.println("\n⚠  Errores léxicos:");
            errores.forEach(e -> System.out.println("   " + e));
        } else {
            System.out.println("\n✔  Sin errores léxicos.");
        }
    }

    // ── main ─────────────────────────────────────────────────────
    public static void main(String[] args) {
        if (args.length == 0) {
            System.out.println("Uso: java AnalizadorLexico <archivo.txt>");
            System.out.println("\n── Ejecutando código de prueba interno ──\n");
            ejecutarPrueba();
            return;
        }
        Path ruta = Path.of(args[0]);
        if (!ruta.toString().toLowerCase().endsWith(".txt")) {
            System.out.println("Error: el archivo debe tener extensión .txt (recibido: " + ruta + ")");
            return;
        }
        if (!Files.exists(ruta)) {
            System.out.println("Error: el archivo no existe: " + ruta);
            return;
        }
        try {
            String codigo = Files.readString(ruta);
            System.out.println("Leyendo archivo: " + ruta.toAbsolutePath());
            ejecutarFases(codigo);
        } catch (IOException e) {
            System.out.println("Error al leer el archivo: " + e.getMessage());
        }
    }

    private static void ejecutarFases(String codigo) {
        analizar(codigo);
        imprimirLexico();
        if (!errores.isEmpty())
            System.out.println("\n⚠  Hay errores léxicos. Se intentará el análisis semántico de todas formas.");
        AnalizadorSemantico semantico = new AnalizadorSemantico(lista);
        semantico.analizar();
        semantico.imprimirResultados();
    }

    // ── código de prueba ─────────────────────────────────────────
    private static void ejecutarPrueba() {
        String codigoPrueba =
            "clase @Calculadora {\n" +
            "\n" +
            "  var entero $contador = 0;\n" +
            "\n" +
            "  metodo entero @sumar(entero &a, entero &b) {\n" +
            "    var entero @resultado;\n" +
            "    @resultado = &a + &b;\n" +
            "    $contador++;\n" +
            "    regresar @resultado;\n" +
            "  }\n" +
            "\n" +
            "  metodo real @promedio(entero &x, entero &y) {\n" +
            "    var real @prom = 0.0;\n" +
            "    @prom = (&x + &y) / 2;\n" +
            "    regresar @prom;\n" +
            "  }\n" +
            "\n" +
            "  metodo vacio @mostrar(cadena &msg) {\n" +
            "    escribir(&msg, $contador);\n" +
            "    limpiar();\n" +
            "    posxy(0, 0);\n" +
            "  }\n" +
            "\n" +
            "  metodo vacio @inicio() {\n" +
            "    var entero @n1 = 10;\n" +
            "    var entero @n2 = 20;\n" +
            "    var entero @res;\n" +
            "    var cadena @txt = \"Resultado:\";\n" +
            "    @res = @sumar(@n1, @n2);\n" +
            "    si (@res > 0) {\n" +
            "      @mostrar(@txt);\n" +
            "    } sino {\n" +
            "      escribir(\"negativo\");\n" +
            "    }\n" +
            "    var entero @i = 0;\n" +
            "    mientras (@i < 5) {\n" +
            "      @i++;\n" +
            "    }\n" +
            "    switch (@n1) {\n" +
            "      encaso 10: escribir(\"diez\");\n" +
            "      encaso 20: escribir(\"veinte\");\n" +
            "    }\n" +
            "    salir;\n" +
            "  }\n" +
            "}\n";

        System.out.println("Código de prueba:");
        System.out.println("─".repeat(60));
        System.out.println(codigoPrueba);
        ejecutarFases(codigoPrueba);

        // ── prueba con errores ────────────────────────────────────
        System.out.println("\n\n" + "═".repeat(60));
        System.out.println("  PRUEBA CON ERRORES SEMÁNTICOS");
        System.out.println("═".repeat(60));
        String codigoConErrores =
            "clase @EjemploErrores {\n" +
            "  metodo entero @calcular(real &val) {\n" +
            "    var cadena @msg = \"ok\";\n" +
            "    @msg++;\n" +
            "    si (&val) {\n" +
            "      @noDecl = 5;\n" +
            "    }\n" +
            "    regresar &val;\n" +
            "  }\n" +
            "  metodo vacio @inicio() {\n" +
            "    var entero @x;\n" +
            "    escribir(@x);\n" +
            "    @x = 3.14;\n" +
            "    leer(42);\n" +
            "    var entero @x;\n" +
            "  }\n" +
            "  metodo entero @duplicado() { regresar 1; }\n" +
            "  metodo entero @duplicado() { regresar 2; }\n" +
            "}\n";
        System.out.println(codigoConErrores);
        ejecutarFases(codigoConErrores);
    }
}
