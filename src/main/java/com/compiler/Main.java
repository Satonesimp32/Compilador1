package com.compiler;
// PEDRO IVAN VELAZQUEZ DIAZ Y SAMUEL TORRES ROSAS
import java_cup.runtime.Symbol;
import java.lang.reflect.Field;
import java.io.FileReader;
import java.util.List;

public class Main {
    public static void main(String[] args) throws Exception {
        String archivo = args.length > 0 ? args[0] : "entrada.txt";

        // Comentar y descomentar para depurar
        // probarLexer(archivo);
        probarParser(archivo);
    }

    public static void probarLexer(String archivo) {
        try (FileReader reader = new FileReader(archivo)) {
            Lexer lexer = new Lexer(reader);
            Symbol token;

            while ((token = lexer.next_token()).sym != sym.EOF) {
                String nombreToken = obtenerNombreToken(token.sym);
                String valor = (token.value != null) ? token.value.toString() : "-";

                System.out.printf("Línea %-3d | Col %-3d | Token: %-15s | Valor: %s%n",
                        token.left, token.right, nombreToken, valor);
            }

            for (String err : lexer.errores) {
                System.err.println("[ERROR LÉXICO] " + err);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private static String obtenerNombreToken(int id) {
        for (Field f : sym.class.getFields()) {
            try {
                if (f.getInt(null) == id) {
                    return f.getName();
                }
            } catch (Exception ignored) {}
        }
        return "DESCONOCIDO (" + id + ")";
    }

    /** Léxico + sintáctico + semántico (tabla de símbolos y verificación de tipos). */
    public static void probarParser(String archivo) {
        Lexer lexer = null;
        try (FileReader reader = new FileReader(archivo)) {
            lexer = new Lexer(reader);
            Parser parser = new Parser(lexer);

            parser.parse();   // además construye el AST y ejecuta el AnalizadorSemantico

            for (String err : lexer.errores) {
                System.err.println("[ERROR LÉXICO] " + err);
            }

            List<String> errores = parser.getErrores();
            for (String err : errores) {
                System.err.println("[ERROR SEMÁNTICO] " + err.replaceFirst("^Error semántico ", ""));
            }
            if (errores.isEmpty() && lexer.errores.isEmpty()) {
                System.out.println("Análisis semántico: sin errores.");
            }

            System.out.println("\n=== TABLA DE SÍMBOLOS ===");
            imprimirTabla(parser.getTablaGlobal(), "");
        } catch (Exception e) {
            System.err.println("[ERROR SINTÁCTICO] " + e.getMessage());
            if (lexer != null) {
                for (String err : lexer.errores) {
                    System.err.println("[ERROR LÉXICO] " + err);
                }
            }
        }
    }

    private static void imprimirTabla(TablaSimbolos tabla, String sangria) {
        for (Simbolo s : tabla.getSimbolos().values()) {
            System.out.printf("%s%-7s %-12s %s%n", sangria, s.getTipo(), s.getNombre(), s.getTipoDato());
            if (s.getScopeInterno() != null) {
                imprimirTabla(s.getScopeInterno(), sangria + "    ");
            }
        }
    }
}
