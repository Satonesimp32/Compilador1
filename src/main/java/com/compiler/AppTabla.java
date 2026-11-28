package com.compiler;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.util.HashMap;
import java.util.Map;
import javax.swing.JFileChooser;
import java.io.FileReader;

public class AppTabla extends JFrame {
    private TablaSimbolos tablaGlobal;
    private Map<String, TablaSimbolos> scopes;
    private Map<Integer, Object[]> itemMap; // Para ubicar el símbolo al borrar filas

    // Componentes de Interfaz
    private JComboBox<String> cbScope;
    private JComboBox<String> cbTipo;
    private JTextField eNombre;
    private JComboBox<String> cbTipoDato;
    private JTable treeTable;
    private DefaultTableModel tableModel;

    public AppTabla() {
        setTitle("Tabla de Símbolos - Mote");
        setSize(1000, 500);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLocationRelativeTo(null);

        tablaGlobal = new TablaSimbolos(null);
        scopes = new HashMap<>();
        scopes.put("global", tablaGlobal);
        itemMap = new HashMap<>();

        crearFormulario();
        crearTabla();
        refrescar();
    }

    private void crearFormulario() {
        JPanel panelArriba = new JPanel(new FlowLayout());
        panelArriba.setBorder(BorderFactory.createTitledBorder("Nuevo Símbolo"));

        cbScope = new JComboBox<>(new String[]{"global"});
        cbTipo = new JComboBox<>(new String[]{"fn", "var", "let", "param", "record"});
        eNombre = new JTextField(12);
        cbTipoDato = new JComboBox<>(new String[]{"int", "float", "bool", "string", "void"});

        JButton btnAgregar = new JButton("Agregar Manual");
        JButton btnCargar = new JButton("Cargar Archivo Mote");

        panelArriba.add(new JLabel("Ámbito:"));
        panelArriba.add(cbScope);
        panelArriba.add(new JLabel("Clase:"));
        panelArriba.add(cbTipo);
        panelArriba.add(new JLabel("Nombre:"));
        panelArriba.add(eNombre);
        panelArriba.add(new JLabel("Tipo:"));
        panelArriba.add(cbTipoDato);
        panelArriba.add(btnAgregar);
        panelArriba.add(btnCargar);

        add(panelArriba, BorderLayout.NORTH);

        // Eventos
        btnAgregar.addActionListener(e -> agregar());
        eNombre.addActionListener(e -> agregar());
        btnCargar.addActionListener(e -> cargarArchivo());
    }

    private void cargarArchivo() {
        JFileChooser fileChooser = new JFileChooser();
        int seleccion = fileChooser.showOpenDialog(this);

        if (seleccion == JFileChooser.APPROVE_OPTION) {
            String ruta = fileChooser.getSelectedFile().getAbsolutePath();

            try (FileReader lector = new FileReader(ruta)) {
                Lexer lexer = new Lexer(lector);
                Parser parser = new Parser(lexer);
                parser.parse();

                // Extrae la tablaGlobal usando el getter generado en parser code
                this.tablaGlobal = parser.getTablaGlobal();
                refrescar();

                JOptionPane.showMessageDialog(this, "Archivo analizado y símbolos generados correctamente.");

            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this, "Error en código: " + ex.getMessage(), "Fallo sintáctico/semántico", JOptionPane.ERROR_MESSAGE);
            }
        }
    }

    private void crearTabla() {
        tableModel = new DefaultTableModel(new Object[]{"Ruta / Ámbito", "Nombre", "Clase", "Tipo"}, 0) {
            @Override
            public boolean isCellEditable(int row, int column) { return false; }
        };
        treeTable = new JTable(tableModel);

        add(new JScrollPane(treeTable), BorderLayout.CENTER);

        JButton btnEliminar = new JButton("Eliminar seleccionado");
        btnEliminar.addActionListener(e -> eliminar());

        JPanel panelAbajo = new JPanel();
        panelAbajo.add(btnEliminar);
        add(panelAbajo, BorderLayout.SOUTH);
    }

    private void agregar() {
        String scopeNombre = (String) cbScope.getSelectedItem();
        String tipo = (String) cbTipo.getSelectedItem();
        String nombre = eNombre.getText().trim();
        String tipoDato = (String) cbTipoDato.getSelectedItem();

        if (nombre.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Escribe un nombre válido.", "Faltan datos", JOptionPane.WARNING_MESSAGE);
            return;
        }

        if (tipo.equals("param") && scopeNombre.equals("global")) {
            JOptionPane.showMessageDialog(this, "Un parámetro debe pertenecer a una función.", "Ámbito inválido", JOptionPane.WARNING_MESSAGE);
            return;
        }

        TablaSimbolos tablaDestino = scopes.get(scopeNombre);
        Simbolo sym = new Simbolo(tipo, nombre, tipoDato);

        if (tipo.equals("fn") || tipo.equals("record")) {
            sym.setScopeInterno(new TablaSimbolos(tablaDestino));
        }

        try {
            tablaDestino.define(sym);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Duplicado", JOptionPane.ERROR_MESSAGE);
            return;
        }

        eNombre.setText("");
        refrescar();
        eNombre.requestFocus();
    }

    private void eliminar() {
        int filaSel = treeTable.getSelectedRow();
        if (filaSel == -1) return;

        Object[] ref = itemMap.get(filaSel);
        TablaSimbolos tabla = (TablaSimbolos) ref[0];
        String nombre = (String) ref[1];

        tabla.remover(nombre);
        refrescar();
    }

    private void refrescar() {
        tableModel.setRowCount(0);
        itemMap.clear();
        scopes.clear();
        scopes.put("global", tablaGlobal);

        _llenar(tablaGlobal, "global");

        String actual = (String) cbScope.getSelectedItem();
        cbScope.removeAllItems();
        for (String ruta : scopes.keySet()) {
            cbScope.addItem(ruta);
        }
        cbScope.setSelectedItem(scopes.containsKey(actual) ? actual : "global");
    }

    private void _llenar(TablaSimbolos tabla, String prefijoRuta) {
        for (Simbolo sym : tabla.getSimbolos().values()) {
            tableModel.addRow(new Object[]{prefijoRuta, sym.getNombre(), sym.getTipo(), sym.getTipoDato()});
            itemMap.put(tableModel.getRowCount() - 1, new Object[]{tabla, sym.getNombre()});

            if (sym.getScopeInterno() != null) {
                String nuevaRuta = prefijoRuta + "." + sym.getNombre();
                scopes.put(nuevaRuta, sym.getScopeInterno());
                _llenar(sym.getScopeInterno(), nuevaRuta);
            }
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            new AppTabla().setVisible(true);
        });
    }
}