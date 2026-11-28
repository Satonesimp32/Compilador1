package com.compiler;

import com.compiler.Ast.*;
import java.util.*;
// PEDRO IVAN VELAZQUEZ DIAZ Y SAMUEL TORRES ROSAS
/**
 * Analizador semántico de Mote.
 *  1. Tabla de símbolos con ámbitos anidados (un ámbito por función, record y bloque).
 *  2. Verificación de tipos estática, sin coerción implícita.
 *
 * Pasadas:
 *   1. records (nombres, luego campos) y firmas de funciones  -> permite usarlos antes de su definición
 *   2. variables globales, en orden
 *   3. cuerpos de las funciones
 */
public class AnalizadorSemantico {

    /** Spec §6: int -> float solo si la cátedra lo agrega. Ponlo en true para activarlo. */
    public static final boolean INT_A_FLOAT = false;

    /** Tipo de una expresión que ya produjo un error; es compatible con todo para no encadenar errores. */
    private static final String ERR = "<error>";
    private static final Set<String> PRIMITIVOS =
            new HashSet<>(Arrays.asList("int", "float", "bool", "string"));

    // ------------------------------------------------------------------
    //  Estructuras internas
    // ------------------------------------------------------------------
    private static class Info {
        final String clase;                       // let, var, param, fn, record
        final String tipo;                        // tipo de la variable / de retorno de la fn
        final String visible;                     // lo que se muestra en la tabla (el tipo tal como se escribió)
        final List<String> paramTipos = new ArrayList<>();
        final Map<String, String> campos = new LinkedHashMap<>();
        Nodo decl;                                // nodo que declaró el símbolo (fn / record)
        Simbolo simbolo;
        Info(String clase, String tipo) { this(clase, tipo, tipo); }
        Info(String clase, String tipo, String visible) { this.clase = clase; this.tipo = tipo; this.visible = visible; }
    }

    private static class Ambito {
        final Ambito padre;
        final TablaSimbolos tabla;
        final Map<String, Info> infos = new HashMap<>();
        Ambito(Ambito padre, TablaSimbolos tabla) { this.padre = padre; this.tabla = tabla; }

        Info buscarLocal(String n) { return infos.get(n); }

        Info buscar(String n) {
            for (Ambito a = this; a != null; a = a.padre) {
                Info i = a.infos.get(n);
                if (i != null) return i;
            }
            return null;
        }
    }

    private static class Mensaje {
        final int linea; final String texto;
        Mensaje(int linea, String texto) { this.linea = linea; this.texto = texto; }
    }

    // ------------------------------------------------------------------
    //  Estado
    // ------------------------------------------------------------------
    private final List<Mensaje> mensajes = new ArrayList<>();
    private final TablaSimbolos tablaGlobal = new TablaSimbolos(null);
    private Ambito global;
    private String retActual = "void";            // tipo de retorno de la función en curso
    private String funcActual = "";
    private int contBloques = 0;

    public TablaSimbolos getTablaGlobal() { return tablaGlobal; }

    public boolean hayErrores() { return !mensajes.isEmpty(); }

    /** Errores ordenados por línea. */
    public List<String> getErrores() {
        List<Mensaje> orden = new ArrayList<>(mensajes);
        Collections.sort(orden, (a, b) -> Integer.compare(a.linea, b.linea));
        List<String> res = new ArrayList<>();
        for (Mensaje m : orden) res.add("Error semántico en línea " + m.linea + ": " + m.texto);
        return res;
    }

    private void error(int linea, String texto) { mensajes.add(new Mensaje(linea, texto)); }

    // ------------------------------------------------------------------
    //  Punto de entrada
    // ------------------------------------------------------------------
    public void analizar(Programa p) {
        global = new Ambito(null, tablaGlobal);

        // Pasada 1: records y firmas de funciones
        for (Nodo n : p.decls) if (n instanceof RecordDecl) declararRecord((RecordDecl) n);
        for (Nodo n : p.decls) if (n instanceof RecordDecl) completarRecord((RecordDecl) n);
        for (Nodo n : p.decls) if (n instanceof FuncDecl)   declararFuncion((FuncDecl) n);

        // Pasada 2: variables globales (en orden de aparición)
        for (Nodo n : p.decls) if (n instanceof VarDecl) declararVar((VarDecl) n, global);

        // Pasada 3: cuerpos de funciones
        for (Nodo n : p.decls) if (n instanceof FuncDecl) verificarFuncion((FuncDecl) n);
    }

    // ------------------------------------------------------------------
    //  Declaraciones
    // ------------------------------------------------------------------
    private Simbolo declarar(Ambito amb, String nombre, Info info, int linea) {
        if (amb.infos.containsKey(nombre)) {
            error(linea, "'" + nombre + "' ya está declarado en este ámbito");
            return null;
        }
        Simbolo s = new Simbolo(info.clase, nombre, info.visible);
        try { amb.tabla.define(s); } catch (Exception ex) { /* duplicado ya reportado arriba */ }
        amb.infos.put(nombre, info);
        info.simbolo = s;
        return s;
    }

    private Ambito abrirAmbito(Ambito padre, String etiqueta) {
        TablaSimbolos t = new TablaSimbolos(padre.tabla);
        Simbolo s = new Simbolo("bloque", etiqueta + "#" + (++contBloques), "-");
        s.setScopeInterno(t);
        try { padre.tabla.define(s); } catch (Exception ex) { }
        return new Ambito(padre, t);
    }

    private void declararRecord(RecordDecl r) {
        Info info = new Info("record", "record");
        info.decl = r;
        Simbolo s = declarar(global, r.nombre, info, r.linea);
        if (s != null) s.setScopeInterno(new TablaSimbolos(global.tabla));
    }

    private void completarRecord(RecordDecl r) {
        Info info = global.buscarLocal(r.nombre);
        if (info == null || info.decl != r) return;      // duplicado: ya reportado
        for (Param c : r.campos) {
            if (info.campos.containsKey(c.nombre)) {
                error(c.linea, "campo '" + c.nombre + "' duplicado en el record '" + r.nombre + "'");
                continue;
            }
            boolean ok = tipoValido(c.tipo, c.linea);
            if (ok && baseTipo(c.tipo).equals(r.nombre))
                error(c.linea, "el record '" + r.nombre + "' no puede contener un campo de su propio tipo");
            String t = ok ? c.tipo : ERR;
            info.campos.put(c.nombre, t);
            try { info.simbolo.getScopeInterno().define(new Simbolo("campo", c.nombre, c.tipo)); }
            catch (Exception ex) { }
        }
    }

    private String retDe(FuncDecl f) {
        return (f.tipoRet.equals("void") || existeTipo(f.tipoRet)) ? f.tipoRet : ERR;
    }

    private void declararFuncion(FuncDecl f) {
        Info info = new Info("fn", retDe(f));
        info.decl = f;
        for (Param p : f.params) info.paramTipos.add(existeTipo(p.tipo) ? p.tipo : ERR);
        Simbolo s = declarar(global, f.nombre, info, f.linea);
        if (s != null) s.setScopeInterno(new TablaSimbolos(global.tabla));
    }

    private void declararVar(VarDecl v, Ambito amb) {
        boolean ok = tipoValido(v.tipo, v.linea);
        String tipo = ok ? v.tipo : ERR;
        if (v.init != null) {
            String ti = tipoDe(v.init, amb);
            if (!compatible(tipo, ti))
                error(v.linea, "no se puede inicializar '" + v.nombre + "' (" + v.tipo
                        + ") con una expresión de tipo " + ti);
        } else if (v.esLet) {
            error(v.linea, "'let " + v.nombre + "' debe inicializarse (no admite asignación posterior)");
        }
        declarar(amb, v.nombre, new Info(v.esLet ? "let" : "var", tipo, v.tipo), v.linea);
    }

    private void verificarFuncion(FuncDecl f) {
        Info info = global.buscarLocal(f.nombre);
        boolean propia = info != null && info.decl == f;
        TablaSimbolos t = propia ? info.simbolo.getScopeInterno() : new TablaSimbolos(global.tabla);
        Ambito amb = new Ambito(global, t);

        if (!f.tipoRet.equals("void")) tipoValido(f.tipoRet, f.linea);
        retActual = retDe(f);
        funcActual = f.nombre;

        for (Param p : f.params) {
            boolean ok = tipoValido(p.tipo, p.linea);
            declarar(amb, p.nombre, new Info("param", ok ? p.tipo : ERR, p.tipo), p.linea);
        }
        verificarBloque(f.cuerpo, amb);

        if (!retActual.equals("void") && !retActual.equals(ERR) && !siempreRetorna(f.cuerpo))
            error(f.linea, "la función '" + f.nombre + "' devuelve " + retActual
                    + " pero puede terminar sin 'return'");
    }

    private boolean siempreRetorna(List<Stmt> bloque) {
        for (Stmt s : bloque) {
            if (s instanceof Return) return true;
            if (s instanceof If) {
                If i = (If) s;
                if (i.sino == null) continue;
                boolean todas = siempreRetorna(i.sino);
                for (Rama r : i.ramas) todas &= siempreRetorna(r.cuerpo);
                if (todas) return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------
    //  Tipos
    // ------------------------------------------------------------------
    private static boolean esArreglo(String t) { return t.startsWith("["); }

    private static String elemTipo(String t) { return t.substring(t.indexOf(']') + 1); }

    private static int tamArreglo(String t) { return Integer.parseInt(t.substring(1, t.indexOf(']'))); }

    private static String baseTipo(String t) {
        while (esArreglo(t)) t = elemTipo(t);
        return t;
    }

    private boolean existeTipo(String t) {
        String b = baseTipo(t);
        if (PRIMITIVOS.contains(b)) return true;
        Info i = global.buscarLocal(b);
        return i != null && i.clase.equals("record");
    }

    private boolean tipoValido(String t, int linea) {
        if (existeTipo(t)) return true;
        error(linea, "el tipo '" + baseTipo(t) + "' no está definido");
        return false;
    }

    private boolean compatible(String esperado, String real) {
        if (esperado.equals(ERR) || real.equals(ERR)) return true;
        if (esperado.equals(real)) return true;
        return INT_A_FLOAT && esperado.equals("float") && real.equals("int");
    }

    private static boolean esNumerico(String t) { return t.equals("int") || t.equals("float"); }

    // ------------------------------------------------------------------
    //  Sentencias
    // ------------------------------------------------------------------
    private void verificarBloque(List<Stmt> bloque, Ambito amb) {
        for (Stmt s : bloque) verificarStmt(s, amb);
    }

    private void exigirBool(Expr cond, Ambito amb, String contexto) {
        String t = tipoDe(cond, amb);
        if (!t.equals("bool") && !t.equals(ERR))
            error(cond.linea, "la condición de '" + contexto + "' debe ser bool, no " + t);
    }

    private void exigirInt(Expr e, Ambito amb, String contexto) {
        String t = tipoDe(e, amb);
        if (!t.equals("int") && !t.equals(ERR))
            error(e.linea, contexto + " debe ser int, no " + t);
    }

    private void verificarStmt(Stmt s, Ambito amb) {
        if (s instanceof VarDecl) {
            declararVar((VarDecl) s, amb);

        } else if (s instanceof Asignacion) {
            Asignacion a = (Asignacion) s;
            String td = tipoDe(a.destino, amb);
            String tv = tipoDe(a.valor, amb);
            if (!compatible(td, tv))
                error(a.linea, "no se puede asignar un valor de tipo " + tv + " a un destino de tipo " + td);
            Expr raiz = a.destino;
            while (raiz instanceof Indice || raiz instanceof Campo)
                raiz = (raiz instanceof Indice) ? ((Indice) raiz).base : ((Campo) raiz).base;
            if (raiz instanceof Ident) {
                Info i = amb.buscar(((Ident) raiz).nombre);
                if (i != null && i.clase.equals("let"))
                    error(a.linea, "'" + ((Ident) raiz).nombre + "' es inmutable (let) y no admite reasignación");
            }

        } else if (s instanceof If) {
            If i = (If) s;
            int k = 0;
            for (Rama r : i.ramas) {
                exigirBool(r.cond, amb, k == 0 ? "if" : "elif");
                verificarBloque(r.cuerpo, abrirAmbito(amb, k == 0 ? "if" : "elif"));
                k++;
            }
            if (i.sino != null) verificarBloque(i.sino, abrirAmbito(amb, "else"));

        } else if (s instanceof While) {
            While w = (While) s;
            exigirBool(w.cond, amb, "while");
            verificarBloque(w.cuerpo, abrirAmbito(amb, "while"));

        } else if (s instanceof For) {
            For f = (For) s;
            exigirInt(f.desde, amb, "el límite inferior del 'for'");
            exigirInt(f.hasta, amb, "el límite superior del 'for'");
            Ambito hijo = abrirAmbito(amb, "for");
            declarar(hijo, f.var, new Info("let", "int"), f.linea);   // variable del ciclo: int inmutable
            verificarBloque(f.cuerpo, hijo);

        } else if (s instanceof Return) {
            Return r = (Return) s;
            if (r.valor == null) {
                if (!retActual.equals("void") && !retActual.equals(ERR))
                    error(r.linea, "la función '" + funcActual + "' debe devolver un valor de tipo " + retActual);
            } else {
                String t = tipoDe(r.valor, amb);
                if (retActual.equals("void"))
                    error(r.linea, "la función '" + funcActual + "' no devuelve valor, pero 'return' lleva una expresión");
                else if (!compatible(retActual, t))
                    error(r.linea, "'return' devuelve " + t + " pero la función '" + funcActual
                            + "' declara " + retActual);
            }

        } else if (s instanceof Print) {
            String t = tipoDe(((Print) s).expr, amb);
            if (t.equals("void")) error(s.linea, "no se puede imprimir una expresión de tipo void");

        } else if (s instanceof ExprStmt) {
            tipoDe(((ExprStmt) s).expr, amb);
        }
    }

    // ------------------------------------------------------------------
    //  Expresiones
    // ------------------------------------------------------------------
    private String tipoDe(Expr e, Ambito amb) {
        String t = calcular(e, amb);
        e.tipo = t;
        return t;
    }

    private String calcular(Expr e, Ambito amb) {
        if (e instanceof Lit) return e.tipo;

        if (e instanceof Ident) {
            Ident id = (Ident) e;
            Info i = amb.buscar(id.nombre);
            if (i == null) { error(id.linea, "identificador '" + id.nombre + "' no declarado"); return ERR; }
            if (i.clase.equals("fn") || i.clase.equals("record")) {
                error(id.linea, "'" + id.nombre + "' es " + (i.clase.equals("fn") ? "una función" : "un record")
                        + ", no una variable");
                return ERR;
            }
            return i.tipo;
        }

        if (e instanceof Indice) {
            Indice ix = (Indice) e;
            String tb = tipoDe(ix.base, amb);
            exigirInt(ix.indice, amb, "el índice");
            if (tb.equals(ERR)) return ERR;
            if (!esArreglo(tb)) { error(ix.linea, "no se puede indexar un valor de tipo " + tb); return ERR; }
            if (ix.indice instanceof Lit && ((Lit) ix.indice).valor instanceof Integer) {
                int k = (Integer) ((Lit) ix.indice).valor;
                if (k >= tamArreglo(tb))
                    error(ix.linea, "índice " + k + " fuera de rango para el tipo " + tb);
            }
            return elemTipo(tb);
        }

        if (e instanceof Campo) {
            Campo c = (Campo) e;
            String tb = tipoDe(c.base, amb);
            if (tb.equals(ERR)) return ERR;
            Info r = (PRIMITIVOS.contains(tb) || esArreglo(tb)) ? null : global.buscarLocal(tb);
            if (r == null || !r.clase.equals("record")) {
                error(c.linea, "el tipo " + tb + " no tiene campos");
                return ERR;
            }
            String ft = r.campos.get(c.nombre);
            if (ft == null) {
                error(c.linea, "el record '" + tb + "' no tiene el campo '" + c.nombre + "'");
                return ERR;
            }
            return ft;
        }

        if (e instanceof Llamada) {
            Llamada ll = (Llamada) e;
            List<String> targs = new ArrayList<>();
            for (Expr a : ll.args) targs.add(tipoDe(a, amb));
            Info f = amb.buscar(ll.nombre);
            if (f == null) { error(ll.linea, "función '" + ll.nombre + "' no declarada"); return ERR; }
            if (!f.clase.equals("fn")) { error(ll.linea, "'" + ll.nombre + "' no es una función"); return ERR; }
            if (targs.size() != f.paramTipos.size()) {
                error(ll.linea, "la función '" + ll.nombre + "' espera " + f.paramTipos.size()
                        + " argumento(s) pero recibió " + targs.size());
            } else {
                for (int k = 0; k < targs.size(); k++)
                    if (!compatible(f.paramTipos.get(k), targs.get(k)))
                        error(ll.args.get(k).linea, "argumento " + (k + 1) + " de '" + ll.nombre
                                + "': se esperaba " + f.paramTipos.get(k) + " pero se encontró " + targs.get(k));
            }
            return f.tipo;
        }

        if (e instanceof ArrayLit) {
            ArrayLit a = (ArrayLit) e;
            if (a.elems.isEmpty()) {
                error(a.linea, "no se puede determinar el tipo de un arreglo vacío");
                return ERR;
            }
            String ref = null;
            for (Expr el : a.elems) {
                String t = tipoDe(el, amb);
                if (t.equals(ERR)) continue;
                if (t.equals("void")) { error(el.linea, "un elemento de arreglo no puede ser void"); continue; }
                if (ref == null) ref = t;
                else if (!ref.equals(t))
                    error(el.linea, "los elementos del arreglo deben tener el mismo tipo: se encontró "
                            + t + " y antes " + ref);
            }
            return ref == null ? ERR : "[" + a.elems.size() + "]" + ref;
        }

        if (e instanceof Un) {
            Un u = (Un) e;
            String t = tipoDe(u.e, amb);
            if (u.op.equals("not")) {
                if (!t.equals("bool") && !t.equals(ERR)) error(u.linea, "'not' requiere bool, no " + t);
                return "bool";
            }
            if (u.op.equals("-")) {
                if (esNumerico(t) || t.equals(ERR)) return t;
                error(u.linea, "el '-' unario requiere int o float, no " + t);
                return ERR;
            }
            error(u.linea, "el operador unario '" + u.op + "' no existe en Mote");
            return ERR;
        }

        if (e instanceof Bin) return calcularBin((Bin) e, amb);

        return ERR;
    }

    private String calcularBin(Bin b, Ambito amb) {
        String a = tipoDe(b.izq, amb), c = tipoDe(b.der, amb);
        boolean err = a.equals(ERR) || c.equals(ERR);

        switch (b.op) {
            case "and":
            case "or":
                if (!err && !(a.equals("bool") && c.equals("bool")))
                    error(b.linea, "'" + b.op + "' requiere operandos bool, se encontró " + a + " y " + c);
                return "bool";

            case "+": case "-": case "*": case "/":
                return aritmetico(b, a, c, false);
            case "%":
                return aritmetico(b, a, c, true);

            case "=": case "<>":
                if (!err) {
                    boolean ok = (a.equals(c) && PRIMITIVOS.contains(a)) || numericosCompatibles(a, c);
                    if (!ok) error(b.linea, "no se pueden comparar con '" + b.op + "' valores de tipo " + a + " y " + c);
                }
                return "bool";

            case "<": case "<=": case ">": case ">=":
                if (!err && !numericosCompatibles(a, c))
                    error(b.linea, "'" + b.op + "' requiere operandos numéricos del mismo tipo, se encontró "
                            + a + " y " + c);
                return "bool";

            default:
                error(b.linea, "operador binario desconocido '" + b.op + "'");
                return ERR;
        }
    }

    private boolean numericosCompatibles(String a, String c) {
        return esNumerico(a) && esNumerico(c) && (a.equals(c) || INT_A_FLOAT);
    }

    private String aritmetico(Bin b, String a, String c, boolean soloInt) {
        if (a.equals(ERR) || c.equals(ERR)) return ERR;
        if (!esNumerico(a) || !esNumerico(c)) {
            error(b.linea, "el operador '" + b.op + "' requiere operandos numéricos, se encontró " + a + " y " + c);
            return ERR;
        }
        if (a.equals(c)) {
            if (soloInt && !a.equals("int")) {
                error(b.linea, "'%' solo está definido para int, no para " + a);
                return ERR;
            }
            return a;
        }
        if (INT_A_FLOAT && !soloInt) return "float";
        error(b.linea, "no hay coerción implícita entre int y float en '" + b.op + "'");
        return ERR;
    }
}
