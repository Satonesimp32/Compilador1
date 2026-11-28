package com.compiler;
// PEDRO IVAN VELAZQUEZ DIAZ Y SAMUEL TORRES ROSAS
import java.util.List;

/** Árbol de sintaxis abstracta (AST) de Mote. Lo construye el parser CUP. */
public class Ast {

    public static abstract class Nodo {
        public final int linea;
        protected Nodo(int linea) { this.linea = linea; }
    }

    // ---------------- Nivel superior ----------------
    public static class Programa extends Nodo {
        public final List<Nodo> decls;
        public Programa(int linea, List<Nodo> decls) { super(linea); this.decls = decls; }
    }

    /** Parámetro de función o campo de record. */
    public static class Param extends Nodo {
        public final String nombre, tipo;
        public Param(int linea, String nombre, String tipo) {
            super(linea); this.nombre = nombre; this.tipo = tipo;
        }
    }

    public static class FuncDecl extends Nodo {
        public final String nombre, tipoRet;      // tipoRet = "void" si no se declara
        public final List<Param> params;
        public final List<Stmt> cuerpo;
        public FuncDecl(int linea, String nombre, List<Param> params, String tipoRet, List<Stmt> cuerpo) {
            super(linea); this.nombre = nombre; this.params = params;
            this.tipoRet = tipoRet; this.cuerpo = cuerpo;
        }
    }

    public static class RecordDecl extends Nodo {
        public final String nombre;
        public final List<Param> campos;
        public RecordDecl(int linea, String nombre, List<Param> campos) {
            super(linea); this.nombre = nombre; this.campos = campos;
        }
    }

    // ---------------- Sentencias ----------------
    public static abstract class Stmt extends Nodo {
        protected Stmt(int linea) { super(linea); }
    }

    public static class VarDecl extends Stmt {
        public final boolean esLet;
        public final String nombre, tipo;
        public final Expr init;                   // puede ser null
        public VarDecl(int linea, boolean esLet, String nombre, String tipo, Expr init) {
            super(linea); this.esLet = esLet; this.nombre = nombre; this.tipo = tipo; this.init = init;
        }
    }

    public static class Asignacion extends Stmt {
        public final Expr destino, valor;
        public Asignacion(int linea, Expr destino, Expr valor) {
            super(linea); this.destino = destino; this.valor = valor;
        }
    }

    /** Una rama "if cond then cuerpo" o "elif cond then cuerpo". */
    public static class Rama {
        public final Expr cond;
        public final List<Stmt> cuerpo;
        public Rama(Expr cond, List<Stmt> cuerpo) { this.cond = cond; this.cuerpo = cuerpo; }
    }

    public static class If extends Stmt {
        public final List<Rama> ramas;            // if + elifs
        public final List<Stmt> sino;             // null si no hay else
        public If(int linea, List<Rama> ramas, List<Stmt> sino) {
            super(linea); this.ramas = ramas; this.sino = sino;
        }
    }

    public static class While extends Stmt {
        public final Expr cond;
        public final List<Stmt> cuerpo;
        public While(int linea, Expr cond, List<Stmt> cuerpo) {
            super(linea); this.cond = cond; this.cuerpo = cuerpo;
        }
    }

    public static class For extends Stmt {
        public final String var;
        public final Expr desde, hasta;
        public final List<Stmt> cuerpo;
        public For(int linea, String var, Expr desde, Expr hasta, List<Stmt> cuerpo) {
            super(linea); this.var = var; this.desde = desde; this.hasta = hasta; this.cuerpo = cuerpo;
        }
    }

    public static class Return extends Stmt {
        public final Expr valor;                  // puede ser null
        public Return(int linea, Expr valor) { super(linea); this.valor = valor; }
    }

    public static class Print extends Stmt {
        public final Expr expr;
        public Print(int linea, Expr expr) { super(linea); this.expr = expr; }
    }

    public static class ExprStmt extends Stmt {
        public final Expr expr;
        public ExprStmt(int linea, Expr expr) { super(linea); this.expr = expr; }
    }

    // ---------------- Expresiones ----------------
    public static abstract class Expr extends Nodo {
        /** Lo llena el analizador semántico (anotación de tipo). */
        public String tipo;
        protected Expr(int linea) { super(linea); }
    }

    public static class Lit extends Expr {
        public final Object valor;
        public Lit(int linea, String tipo, Object valor) {
            super(linea); this.tipo = tipo; this.valor = valor;
        }
    }

    public static class Ident extends Expr {
        public final String nombre;
        public Ident(int linea, String nombre) { super(linea); this.nombre = nombre; }
    }

    public static class Indice extends Expr {
        public final Expr base, indice;
        public Indice(int linea, Expr base, Expr indice) { super(linea); this.base = base; this.indice = indice; }
    }

    public static class Campo extends Expr {
        public final Expr base;
        public final String nombre;
        public Campo(int linea, Expr base, String nombre) { super(linea); this.base = base; this.nombre = nombre; }
    }

    public static class Llamada extends Expr {
        public final String nombre;
        public final List<Expr> args;
        public Llamada(int linea, String nombre, List<Expr> args) { super(linea); this.nombre = nombre; this.args = args; }
    }

    public static class ArrayLit extends Expr {
        public final List<Expr> elems;
        public ArrayLit(int linea, List<Expr> elems) { super(linea); this.elems = elems; }
    }

    public static class Bin extends Expr {
        public final String op;                   // + - * / % = <> < <= > >= and or
        public final Expr izq, der;
        public Bin(int linea, String op, Expr izq, Expr der) {
            super(linea); this.op = op; this.izq = izq; this.der = der;
        }
    }

    public static class Un extends Expr {
        public final String op;                   // "-" o "not"
        public final Expr e;
        public Un(int linea, String op, Expr e) { super(linea); this.op = op; this.e = e; }
    }
}
