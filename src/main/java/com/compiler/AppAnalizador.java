package com.compiler;
// PEDRO IVAN VELAZQUEZ DIAZ Y SAMUEL TORRES ROSAS
import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.text.BadLocationException;
import javax.swing.text.DefaultHighlighter;
import javax.swing.text.Highlighter;
import java.awt.*;
import java.io.File;
import java.io.IOException;
import java.io.StringReader;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java_cup.runtime.Symbol;
/**
 * Interfaz gráfica del compilador MOTE: el usuario elige un archivo, lo ve con números de línea,
 * y el programa muestra los errores (léxicos, sintácticos y semánticos) y la tabla de símbolos.
 */
public class AppAnalizador extends JFrame {

    private static final Pattern LINEA = Pattern.compile("l[ií]nea (\\d+)", Pattern.CASE_INSENSITIVE);

    private final JTextArea txtCodigo = new JTextArea();
    private final JTextArea numeros = new JTextArea("  1 ");
    private final DefaultTableModel modeloTabla =
            new DefaultTableModel(new Object[]{"Ámbito", "Clase", "Nombre", "Tipo"}, 0) {
                @Override public boolean isCellEditable(int r, int c) { return false; }
            };
    private final JTable tabla = new JTable(modeloTabla);
    private final DefaultListModel<String> modeloErrores = new DefaultListModel<>();
    private final JList<String> listaErrores = new JList<>(modeloErrores);
    private final JLabel lblArchivo = new JLabel("Ningún archivo seleccionado");
    private final JLabel lblEstado = new JLabel(" ");
    private File ultimoDirectorio = new File(System.getProperty("user.dir"));

    public AppAnalizador() {
        super("Compilador MOTE — Analizador semántico");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(1150, 700);
        setLocationRelativeTo(null);

        add(crearBarra(), BorderLayout.NORTH);
        add(crearCentro(), BorderLayout.CENTER);
        add(lblEstado, BorderLayout.SOUTH);
        lblEstado.setBorder(BorderFactory.createEmptyBorder(4, 10, 4, 10));
    }

    // ------------------------------------------------------------------ interfaz
    private JComponent crearBarra() {
        JButton btnAbrir = new JButton("Abrir archivo…");
        JButton btnAnalizar = new JButton("Analizar");
        btnAbrir.addActionListener(e -> elegirArchivo());
        btnAnalizar.addActionListener(e -> analizar());

        JPanel barra = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 6));
        barra.add(btnAbrir);
        barra.add(btnAnalizar);
        barra.add(lblArchivo);
        return barra;
    }

    private JComponent crearCentro() {
        Font mono = new Font(Font.MONOSPACED, Font.PLAIN, 14);

        // Editor con números de línea
        txtCodigo.setFont(mono);
        txtCodigo.setTabSize(2);
        numeros.setFont(mono);
        numeros.setEditable(false);
        numeros.setBackground(new Color(240, 240, 240));
        numeros.setForeground(Color.GRAY);
        txtCodigo.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { actualizarNumeros(); }
            public void removeUpdate(DocumentEvent e) { actualizarNumeros(); }
            public void changedUpdate(DocumentEvent e) { actualizarNumeros(); }
        });
        JScrollPane scrollCodigo = new JScrollPane(txtCodigo);
        scrollCodigo.setRowHeaderView(numeros);
        scrollCodigo.setBorder(BorderFactory.createTitledBorder("Código (se puede editar y volver a analizar)"));

        // Tabla de símbolos
        tabla.setRowHeight(22);
        tabla.setFillsViewportHeight(true);
        tabla.getColumnModel().getColumn(0).setPreferredWidth(130);
        tabla.getColumnModel().getColumn(1).setPreferredWidth(70);
        tabla.getColumnModel().getColumn(2).setPreferredWidth(170);
        tabla.getColumnModel().getColumn(3).setPreferredWidth(80);
        tabla.setDefaultRenderer(Object.class, new RenderizadorClase());
        JScrollPane scrollTabla = new JScrollPane(tabla);
        scrollTabla.setBorder(BorderFactory.createTitledBorder("Tabla de símbolos"));

        JSplitPane arriba = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, scrollCodigo, scrollTabla);
        arriba.setResizeWeight(0.55);

        // Lista de errores (doble clic = ir a la línea)
        listaErrores.setForeground(new Color(170, 0, 0));
        listaErrores.setFont(mono.deriveFont(13f));
        listaErrores.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2) irAlError(listaErrores.getSelectedValue());
            }
        });
        JScrollPane scrollErrores = new JScrollPane(listaErrores);
        scrollErrores.setBorder(BorderFactory.createTitledBorder("Errores (doble clic para ir a la línea)"));

        JSplitPane todo = new JSplitPane(JSplitPane.VERTICAL_SPLIT, arriba, scrollErrores);
        todo.setResizeWeight(0.72);
        return todo;
    }

    private void actualizarNumeros() {
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i <= txtCodigo.getLineCount(); i++) sb.append(String.format("%3d ", i)).append('\n');
        numeros.setText(sb.toString());
    }

    /** Colorea cada fila según la clase del símbolo. */
    private static class RenderizadorClase extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean foco, int fila, int col) {
            Component c = super.getTableCellRendererComponent(t, v, sel, foco, fila, col);
            if (!sel) {
                String clase = String.valueOf(t.getValueAt(fila, 1));
                Color color = Color.BLACK;
                switch (clase) {
                    case "fn":     color = new Color(0, 70, 170);  break;
                    case "param":  color = new Color(0, 120, 0);   break;
                    case "record": color = new Color(130, 0, 160); break;
                    case "campo":  color = new Color(0, 110, 110); break;
                    case "bloque": color = Color.GRAY;             break;
                    default: break;
                }
                c.setForeground(color);
            }
            return c;
        }
    }

    // ------------------------------------------------------------------ archivo
    private void elegirArchivo() {
        JFileChooser fc = new JFileChooser(ultimoDirectorio);
        fc.setDialogTitle("Selecciona el archivo MOTE a analizar");
        fc.addChoosableFileFilter(new FileNameExtensionFilter("Archivos de texto (*.txt)", "txt"));
        fc.addChoosableFileFilter(new FileNameExtensionFilter("Archivos MOTE (*.mote)", "mote"));
        if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            cargar(fc.getSelectedFile());
        }
    }

    /** Carga el archivo en el editor y lo analiza. */
    void cargar(File archivo) {
        try {
            String texto = leer(archivo);
            ultimoDirectorio = archivo.getParentFile() != null ? archivo.getParentFile() : ultimoDirectorio;
            txtCodigo.setText(texto);
            txtCodigo.setCaretPosition(0);
            lblArchivo.setText(archivo.getAbsolutePath());
            analizar();
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this, "No se pudo leer el archivo:\n" + ex.getMessage(),
                    "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    /** Lee en UTF-8 (o Windows-1252 si no lo es) y quita el BOM que agrega el Bloc de notas. */
    private static String leer(File f) throws IOException {
        byte[] bytes = Files.readAllBytes(f.toPath());
        String s;
        try {
            s = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            s = new String(bytes, Charset.forName("windows-1252"));
        }
        return s.startsWith("\uFEFF") ? s.substring(1) : s;
    }

    // ------------------------------------------------------------------ análisis
    void analizar() {
        modeloTabla.setRowCount(0);
        modeloErrores.clear();
        txtCodigo.getHighlighter().removeAllHighlights();

        Lexer lexer = new Lexer(new StringReader(txtCodigo.getText()));
        Parser parser = new Parser(lexer);
        List<String> errores = new ArrayList<>();
        boolean fallaSintaxis = false;

        try {
            parser.parse();
        } catch (Throwable ex) {
            fallaSintaxis = true;
        }

        for (String e : lexer.errores) errores.add("[Léxico] " + e);

        if (fallaSintaxis) {
            errores.add("[Sintáctico] " + describirErrorSintactico(parser.tokenError));
        } else {
            for (String e : parser.getErrores())
                errores.add("[Semántico] " + e.replaceFirst("^Error semántico ", ""));
            if (parser.getTablaGlobal() != null) llenarTabla(parser.getTablaGlobal(), "global", 0);
        }

        for (String e : errores) {
            modeloErrores.addElement(e);
            marcarLinea(e);
        }

        if (errores.isEmpty()) {
            lblEstado.setForeground(new Color(0, 120, 0));
            lblEstado.setText("✔ Análisis correcto: sin errores léxicos, sintácticos ni semánticos");
        } else {
            lblEstado.setForeground(new Color(253, 127, 127));
            lblEstado.setText("✘ " + errores.size() + " error(es)"
                    + (fallaSintaxis ? " — hay un error sintáctico: no se pudo construir la tabla de símbolos" : ""));
        }
    }

    private void llenarTabla(TablaSimbolos t, String ambito, int nivel) {
        StringBuilder sangria = new StringBuilder();
        for (int i = 0; i < nivel; i++) sangria.append("    ");
        for (Simbolo s : t.getSimbolos().values()) {
            modeloTabla.addRow(new Object[]{
                    ambito, s.getTipo(), sangria + (nivel > 0 ? "└ " : "") + s.getNombre(), s.getTipoDato()});
            if (s.getScopeInterno() != null) {
                String sub = ambito.equals("global") ? s.getNombre() : ambito + " › " + s.getNombre();
                llenarTabla(s.getScopeInterno(), sub, nivel + 1);
            }
        }
    }

    private String describirErrorSintactico(Symbol token) {
        if (token == null) return "El código no tiene una estructura válida.";
        String nombre = nombreToken(token.sym);
        if (token.sym == sym.EOF) return "Error sintáctico en línea " + token.left + ": fin de archivo inesperado (¿falta un 'end'?)";
        String valor = token.value != null ? " ('" + token.value + "')" : "";
        return "Error sintáctico en línea " + token.left + ": token inesperado " + nombre + valor;
    }

    private static String nombreToken(int id) {
        for (Field f : sym.class.getFields()) {
            try {
                if (f.getInt(null) == id) return f.getName();
            } catch (Exception ignored) { }
        }
        return "#" + id;
    }

    // ------------------------------------------------------------------ errores <-> código
    private static Integer lineaDe(String mensaje) {
        if (mensaje == null) return null;
        Matcher m = LINEA.matcher(mensaje);
        return m.find() ? Integer.valueOf(m.group(1)) : null;
    }

    private void marcarLinea(String mensaje) {
        Integer linea = lineaDe(mensaje);
        if (linea == null) return;
        try {
            int ini = txtCodigo.getLineStartOffset(linea - 1);
            int fin = txtCodigo.getLineEndOffset(linea - 1);
            txtCodigo.getHighlighter().addHighlight(ini, fin,
                    new DefaultHighlighter.DefaultHighlightPainter(new Color(255, 215, 215)));
        } catch (BadLocationException ignored) { }
    }

    private void irAlError(String mensaje) {
        Integer linea = lineaDe(mensaje);
        if (linea == null) return;
        try {
            int ini = txtCodigo.getLineStartOffset(linea - 1);
            int fin = txtCodigo.getLineEndOffset(linea - 1);
            txtCodigo.requestFocusInWindow();
            txtCodigo.setCaretPosition(ini);
            txtCodigo.moveCaretPosition(Math.max(ini, fin - 1));
        } catch (BadLocationException ignored) { }
    }

    // ------------------------------------------------------------------ main
    public static void main(String[] args) {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) { }
        SwingUtilities.invokeLater(() -> new AppAnalizador().setVisible(true));
    }
}
