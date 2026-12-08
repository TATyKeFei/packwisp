package icu.tatyrealms.tatykefei.packwisp.ui;

import icu.tatyrealms.tatykefei.packwisp.update.OptionalMod;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.TableColumn;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Frame;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 可选模组选择窗口
 */
public final class OptionalModsDialog extends JDialog {
    private final List<OptionalMod> mods;
    private final boolean[] enabled;
    private final ModTableModel model;
    private boolean confirmed;

    public OptionalModsDialog(Frame owner, List<OptionalMod> mods, Map<String, Boolean> previous) {
        super(owner, "选择可选模组", true);
        this.mods = mods;
        this.enabled = new boolean[mods.size()];
        for (int i = 0; i < mods.size(); i++) {
            OptionalMod mod = mods.get(i);
            Boolean value = previous == null ? null : previous.get(mod.metaPath);
            this.enabled[i] = value == null ? mod.defaultEnabled : value.booleanValue();
        }
        this.model = new ModTableModel();
        buildUi();
    }

    private void buildUi() {
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        setLayout(new BorderLayout(8, 8));
        ((JComponent) getContentPane()).setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));

        JLabel title = new JLabel("勾选需要安装的可选模组");
        title.setFont(title.getFont().deriveFont(title.getFont().getStyle() | java.awt.Font.BOLD, 15f));
        add(title, BorderLayout.NORTH);

        JTable table = new JTable(model);
        table.setRowHeight(26);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setFillsViewportHeight(true);
        table.getTableHeader().setReorderingAllowed(false);
        table.getColumnModel().getColumn(0).setPreferredWidth(50);
        table.getColumnModel().getColumn(0).setMaxWidth(60);
        table.getColumnModel().getColumn(1).setPreferredWidth(220);
        table.getColumnModel().getColumn(2).setPreferredWidth(380);
        TableColumn descriptionColumn = table.getColumnModel().getColumn(2);
        descriptionColumn.setCellRenderer(new TooltipCellRenderer());

        JScrollPane scrollPane = new JScrollPane(table);
        scrollPane.setPreferredSize(new Dimension(680, Math.max(160, Math.min(420, 80 + mods.size() * 26))));
        add(scrollPane, BorderLayout.CENTER);

        JPanel south = new JPanel(new BorderLayout());
        JLabel hint = new JLabel("取消勾选会删除之前由 Packwisp 安装的对应文件", SwingConstants.LEFT);
        hint.setFont(hint.getFont().deriveFont(hint.getFont().getSize2D() - 1f));
        south.add(hint, BorderLayout.NORTH);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        JButton selectAll = new JButton("全选");
        selectAll.addActionListener(e -> setAll(true));
        JButton selectNone = new JButton("全不选");
        selectNone.addActionListener(e -> setAll(false));
        JButton ok = new JButton("确定");
        ok.addActionListener(e -> {
            confirmed = true;
            dispose();
        });
        JButton cancel = new JButton("取消");
        cancel.addActionListener(e -> {
            confirmed = false;
            dispose();
        });
        buttons.add(selectAll);
        buttons.add(selectNone);
        buttons.add(cancel);
        buttons.add(ok);
        south.add(buttons, BorderLayout.CENTER);
        add(south, BorderLayout.SOUTH);

        getRootPane().setDefaultButton(ok);
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "cancel");
        getRootPane().getActionMap().put("cancel", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                confirmed = false;
                dispose();
            }
        });
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                confirmed = false;
                dispose();
            }
        });

        pack();
        setLocationRelativeTo(getOwner());
    }

    private void setAll(boolean value) {
        for (int i = 0; i < enabled.length; i++) {
            enabled[i] = value;
        }
        model.fireTableDataChanged();
    }

    public boolean isConfirmed() {
        return confirmed;
    }

    public Map<String, Boolean> selection() {
        Map<String, Boolean> result = new LinkedHashMap<String, Boolean>();
        for (int i = 0; i < mods.size(); i++) {
            result.put(mods.get(i).metaPath, Boolean.valueOf(enabled[i]));
        }
        return result;
    }

    private final class ModTableModel extends AbstractTableModel {
        @Override
        public int getRowCount() {
            return mods.size();
        }

        @Override
        public int getColumnCount() {
            return 3;
        }

        @Override
        public String getColumnName(int column) {
            switch (column) {
                case 0:
                    return "启用";
                case 1:
                    return "可选模组";
                default:
                    return "说明";
            }
        }

        @Override
        public Class<?> getColumnClass(int columnIndex) {
            return columnIndex == 0 ? Boolean.class : String.class;
        }

        @Override
        public boolean isCellEditable(int rowIndex, int columnIndex) {
            return columnIndex == 0;
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            OptionalMod mod = mods.get(rowIndex);
            switch (columnIndex) {
                case 0:
                    return Boolean.valueOf(enabled[rowIndex]);
                case 1:
                    return mod.name;
                default:
                    return mod.description;
            }
        }

        @Override
        public void setValueAt(Object value, int rowIndex, int columnIndex) {
            if (columnIndex == 0) {
                enabled[rowIndex] = Boolean.TRUE.equals(value);
                fireTableCellUpdated(rowIndex, columnIndex);
            }
        }
    }

    private static final class TooltipCellRenderer extends javax.swing.table.DefaultTableCellRenderer {
        @Override
        public java.awt.Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                                boolean hasFocus, int row, int column) {
            java.awt.Component component = super.getTableCellRendererComponent(table, value, isSelected,
                    hasFocus, row, column);
            String text = value == null ? "" : value.toString();
            setToolTipText(text.isEmpty() ? null : text);
            return component;
        }
    }
}
