package icu.tatyrealms.tatykefei.packwisp.ui;

import icu.tatyrealms.tatykefei.packwisp.update.OptionalMod;
import icu.tatyrealms.tatykefei.packwisp.update.UpdateSummary;
import icu.tatyrealms.tatykefei.packwisp.util.CancelledException;
import icu.tatyrealms.tatykefei.packwisp.util.IoUtil;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.WindowConstants;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.lang.reflect.InvocationTargetException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Swing 图形界面
 */
public final class GuiUi implements UserInterface {
    private final JFrame frame;
    private final JLabel packLabel;
    private final JLabel phaseLabel;
    private final JProgressBar progressBar;
    private final JLabel statsLabel;
    private final JButton cancelButton;
    private final JTextArea logArea;
    private String packName;
    private volatile boolean shown;
    private volatile boolean cancelled;
    private volatile boolean finished;
    private volatile boolean failurePrompted;

    public GuiUi() {
        installLookAndFeel();
        frame = new JFrame("Packwisp");
        frame.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        frame.setMinimumSize(new Dimension(620, 360));

        JPanel root = new JPanel(new BorderLayout(10, 10));
        root.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        JPanel header = new JPanel(new GridBagLayout());
        GridBagConstraints constraints = new GridBagConstraints();
        constraints.gridx = 0;
        constraints.gridy = 0;
        constraints.weightx = 1.0;
        constraints.fill = GridBagConstraints.HORIZONTAL;
        constraints.anchor = GridBagConstraints.WEST;

        packLabel = new JLabel("Packwisp");
        packLabel.setFont(packLabel.getFont().deriveFont(Font.BOLD, 16f));
        header.add(packLabel, constraints);

        constraints.gridy = 1;
        constraints.insets = new Insets(4, 0, 0, 0);
        phaseLabel = new JLabel("准备中");
        header.add(phaseLabel, constraints);
        root.add(header, BorderLayout.NORTH);

        JPanel center = new JPanel(new BorderLayout(0, 8));
        progressBar = new JProgressBar(0, 100);
        progressBar.setStringPainted(true);
        progressBar.setString("准备中");
        center.add(progressBar, BorderLayout.NORTH);

        logArea = new JTextArea();
        logArea.setEditable(false);
        logArea.setLineWrap(true);
        logArea.setWrapStyleWord(true);
        logArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        logArea.setBackground(new Color(250, 250, 250));
        JScrollPane scrollPane = new JScrollPane(logArea);
        scrollPane.setPreferredSize(new Dimension(580, 200));
        center.add(scrollPane, BorderLayout.CENTER);
        root.add(center, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout());
        statsLabel = new JLabel(" ");
        statsLabel.setFont(statsLabel.getFont().deriveFont(statsLabel.getFont().getSize2D() - 1f));
        footer.add(statsLabel, BorderLayout.WEST);
        cancelButton = new JButton("取消");
        cancelButton.addActionListener(e -> {
            if (finished) {
                frame.dispose();
            } else {
                cancelled = true;
                cancelButton.setEnabled(false);
                cancelButton.setText("正在取消...");
                phaseLabel.setText("正在取消更新");
            }
        });
        footer.add(cancelButton, BorderLayout.EAST);
        root.add(footer, BorderLayout.SOUTH);

        frame.setContentPane(root);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                if (finished) {
                    frame.dispose();
                } else {
                    cancelled = true;
                    cancelButton.setEnabled(false);
                    cancelButton.setText("正在取消...");
                    phaseLabel.setText("正在取消更新");
                }
            }
        });
    }

    private static void installLookAndFeel() {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
            // 使用默认外观
        }
    }

    @Override
    public void start() {
        show();
    }

    @Override
    public void show() {
        if (!shown) {
            runOnEdt(() -> {
                frame.pack();
                frame.setLocationRelativeTo(null);
                frame.setVisible(true);
            });
            shown = true;
            setPackName(packName);
        }
    }

    @Override
    public void setPackName(final String packName) {
        this.packName = packName;
        if (packName == null || packName.trim().isEmpty()) {
            return;
        }
        runLater(() -> {
            packLabel.setText(packName);
            frame.setTitle("Packwisp - " + packName);
        });
    }

    @Override
    public void phase(final String message, final boolean indeterminate) {
        runLater(() -> {
            phaseLabel.setText(message);
            progressBar.setIndeterminate(indeterminate);
            if (!indeterminate) {
                progressBar.setMaximum(100);
                progressBar.setValue(0);
                progressBar.setString(message);
            } else {
                progressBar.setString(message);
            }
        });
    }

    @Override
    public void progress(final long done, final long total, final String detail) {
        runLater(() -> {
            if (total > 0) {
                int maximum = (int) Math.min(Integer.MAX_VALUE, total);
                progressBar.setIndeterminate(false);
                progressBar.setMaximum(maximum);
                progressBar.setValue((int) Math.min(maximum, Math.max(0L, done)));
            } else {
                progressBar.setIndeterminate(true);
            }
            if (detail != null && !detail.isEmpty()) {
                progressBar.setString(detail);
            }
        });
    }

    @Override
    public void stats(final String text) {
        runLater(() -> statsLabel.setText(text == null || text.isEmpty() ? " " : text));
    }

    @Override
    public void log(final String message) {
        if (message == null || message.isEmpty()) {
            return;
        }
        runLater(() -> {
            logArea.append(message + "\n");
            logArea.setCaretPosition(logArea.getDocument().getLength());
        });
    }

    @Override
    public boolean supportsOptionalSelection() {
        return true;
    }

    @Override
    public Map<String, Boolean> chooseOptionalMods(final List<OptionalMod> mods, final Map<String, Boolean> previous)
            throws CancelledException {
        if (mods == null || mods.isEmpty()) {
            return new LinkedHashMap<String, Boolean>();
        }
        final OptionalModsDialog[] holder = new OptionalModsDialog[1];
        try {
            SwingUtilities.invokeAndWait(() -> {
                OptionalModsDialog dialog = new OptionalModsDialog(frame, mods, previous);
                holder[0] = dialog;
                dialog.setVisible(true);
            });
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new CancelledException();
        } catch (InvocationTargetException e) {
            throw new IllegalStateException("无法打开可选模组窗口", e.getCause());
        }
        OptionalModsDialog dialog = holder[0];
        if (dialog == null || !dialog.isConfirmed()) {
            throw new CancelledException();
        }
        return dialog.selection();
    }

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    @Override
    public void success(final UpdateSummary summary) {
        if (!shown) {
            return;
        }
        runLater(() -> {
            finished = true;
            phaseLabel.setText(summary.dryRun ? "试运行完成" : (summary.hasChanges() ? "更新完成" : "已是最新"));
            progressBar.setIndeterminate(false);
            progressBar.setMaximum(100);
            progressBar.setValue(100);
            progressBar.setString(summary.dryRun ? "没有修改任何文件" : "完成");
            appendSummary(summary);
            cancelButton.setText("关闭");
            cancelButton.setEnabled(true);
        });
        sleepQuietly(1500);
        runLater(() -> frame.dispose());
    }

    @Override
    public void cancelled() {
        runLater(() -> {
            finished = true;
            phaseLabel.setText("更新已取消");
            progressBar.setIndeterminate(false);
            progressBar.setString("已取消");
            appendSummary(null);
            cancelButton.setText("关闭");
            cancelButton.setEnabled(true);
        });
        sleepQuietly(900);
        runLater(() -> frame.dispose());
    }

    @Override
    public void fail(final UpdateSummary summary) {
        runLater(() -> {
            finished = true;
            phaseLabel.setText("更新失败");
            progressBar.setIndeterminate(false);
            progressBar.setString("失败");
            appendSummary(summary);
            cancelButton.setText("关闭");
            cancelButton.setEnabled(true);
        });
        if (!failurePrompted) {
            StringBuilder text = new StringBuilder();
            if (summary != null) {
                for (String error : summary.errors) {
                    text.append("- ").append(error).append('\n');
                }
            }
            showMessageLater("更新失败\n日志文件位于 .packwisp/packwisp.log",
                    text.toString(), JOptionPane.WARNING_MESSAGE);
        }
        runLater(() -> frame.dispose());
    }

    @Override
    public boolean supportsFailureAction() {
        return true;
    }

    @Override
    public FailureAction onDownloadFailure(final UpdateSummary summary) throws CancelledException {
        final FailureAction[] holder = new FailureAction[1];
        try {
            // 对话框需要在 EDT 上创建, 用 invokeAndWait 等待用户选择
            SwingUtilities.invokeAndWait(() -> {
                StringBuilder detail = new StringBuilder();
                int limit = Math.min(summary.errors.size(), 10);
                for (int i = 0; i < limit; i++) {
                    detail.append("- ").append(summary.errors.get(i)).append('\n');
                }
                if (summary.errors.size() > limit) {
                    detail.append("... 共 ").append(summary.errors.size()).append(" 个错误\n");
                }
                JTextArea area = new JTextArea(detail.toString(), 10, 56);
                area.setEditable(false);
                area.setLineWrap(true);
                area.setWrapStyleWord(true);
                area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
                Object[] options = summary.rollbackAvailable
                        ? new Object[]{"重试", "回滚到更新前", "退出"} : new Object[]{"重试", "退出"};
                int choice = JOptionPane.showOptionDialog(frame,
                        new Object[]{"更新失败。请选择下一步操作:", new JScrollPane(area)},
                        "更新失败", JOptionPane.YES_NO_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE,
                        null, options, options[0]);
                if (choice == 0) {
                    holder[0] = FailureAction.RETRY;
                } else if (choice == 1 && summary.rollbackAvailable) {
                    holder[0] = FailureAction.ROLLBACK;
                } else {
                    holder[0] = FailureAction.ABORT;
                }
            });
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new CancelledException();
        } catch (InvocationTargetException e) {
            holder[0] = FailureAction.ABORT;
        }
        failurePrompted = true;
        return holder[0] == null ? FailureAction.ABORT : holder[0];
    }

    @Override
    public void rolledBack(final UpdateSummary summary) {
        runLater(() -> {
            finished = true;
            phaseLabel.setText("已回滚到更新前的状态");
            progressBar.setIndeterminate(false);
            progressBar.setMaximum(100);
            progressBar.setValue(100);
            progressBar.setString(summary.rolledBackFiles > 0
                    ? "已恢复 " + summary.rolledBackFiles + " 个文件" : "已回滚");
            logArea.append("\n已回滚到更新前的状态\n");
            if (summary.rolledBackFiles > 0) {
                logArea.append("恢复了 " + summary.rolledBackFiles + " 个旧文件");
                if (summary.rolledBackRemoved > 0) {
                    logArea.append(", 清理了 " + summary.rolledBackRemoved + " 个新增文件");
                }
                logArea.append("\n");
            }
            logArea.setCaretPosition(logArea.getDocument().getLength());
            cancelButton.setText("关闭");
            cancelButton.setEnabled(true);
        });
        sleepQuietly(1200);
        runLater(() -> frame.dispose());
    }

    @Override
    public void error(final String message, final Throwable error) {
        runLater(() -> {
            finished = true;
            phaseLabel.setText("更新失败");
            progressBar.setIndeterminate(false);
            progressBar.setString("失败");
            appendSummary(null);
            cancelButton.setText("关闭");
            cancelButton.setEnabled(true);
        });
        StringBuilder detail = new StringBuilder();
        if (error != null) {
            Throwable current = error;
            int depth = 0;
            while (current != null && depth < 5) {
                if (depth > 0) {
                    detail.append("\n由以下错误引起:\n");
                }
                detail.append(current.toString()).append('\n');
                current = current.getCause();
                depth++;
            }
        }
        showMessageLater(message, detail.toString(), JOptionPane.ERROR_MESSAGE);
        runLater(() -> frame.dispose());
    }

    private void appendSummary(UpdateSummary summary) {
        if (summary == null) {
            return;
        }
        if (summary.dryRun) {
            logArea.append("\n试运行: 计划下载 " + summary.plannedDownloads
                    + " 个文件, 计划删除 " + summary.plannedDeletes + " 个文件\n");
            return;
        }
        logArea.append("\n下载 " + summary.downloadedFiles + " 个文件 ("
                + IoUtil.humanBytes(summary.downloadedBytes) + "), 删除 " + summary.deletedFiles
                + " 个文件, 未变化 " + summary.unchangedFiles + " 个文件, 保留 "
                + summary.preservedFiles + " 个文件\n");
        if (summary.optionalEnabled > 0 || summary.optionalDisabled > 0) {
            logArea.append("可选模组: 启用 " + summary.optionalEnabled
                    + " 个, 禁用 " + summary.optionalDisabled + " 个\n");
        }
        long seconds = summary.durationMillis / 1000L;
        logArea.append("耗时 " + seconds + " 秒\n");
        logArea.setCaretPosition(logArea.getDocument().getLength());
    }

    private void showMessageLater(final String message, final String detail, final int type) {
        try {
            SwingUtilities.invokeAndWait(() -> {
                JTextArea area = new JTextArea(detail, 10, 56);
                area.setEditable(false);
                area.setLineWrap(true);
                area.setWrapStyleWord(true);
                area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
                Object content;
                if (detail == null || detail.isEmpty()) {
                    content = message;
                } else {
                    content = new Object[]{message, new JScrollPane(area)};
                }
                JOptionPane.showMessageDialog(frame, content,
                        type == JOptionPane.ERROR_MESSAGE ? "Packwisp 错误" : "Packwisp",
                        type);
            });
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (InvocationTargetException e) {
            // 无法显示窗口时至少打印到 stderr
            System.err.println(message);
            if (detail != null && !detail.isEmpty()) {
                System.err.println(detail);
            }
        }
    }

    private static void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void runOnEdt(Runnable runnable) {
        if (SwingUtilities.isEventDispatchThread()) {
            runnable.run();
            return;
        }
        try {
            SwingUtilities.invokeAndWait(runnable);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (InvocationTargetException e) {
            throw new IllegalStateException("界面操作失败", e.getCause());
        }
    }

    private void runLater(Runnable runnable) {
        if (!shown) {
            return;
        }
        if (SwingUtilities.isEventDispatchThread()) {
            runnable.run();
        } else {
            SwingUtilities.invokeLater(runnable);
        }
    }
}
