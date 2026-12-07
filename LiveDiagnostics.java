package mars.venus.live;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Rectangle;
import java.awt.event.*;
import java.io.File;
import java.util.List;
import java.util.concurrent.ExecutionException;
import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import mars.venus.EditPane;
import mars.venus.editors.MARSTextEditingArea;

/** The diagnostics footer for one Edit tab. All UI and document access is on AWT's event thread. */
public final class LiveDiagnostics extends JPanel {
    private static final int PAUSE_MS = 550;
    private final EditPane pane;
    private final MARSTextEditingArea editor;
    private final EditorMarks marks;
    private final JLabel status = new JLabel("Live check");
    private final Color normal = status.getForeground();
    private final DefaultListModel<Diagnostic> rows = new DefaultListModel<>();
    private final JList<Diagnostic> issues = new JList<Diagnostic>(rows) {
        @Override public Dimension getPreferredScrollableViewportSize() {
            Dimension size = super.getPreferredScrollableViewportSize();
            return new Dimension(160, size.height);
        }

        @Override public String getToolTipText(MouseEvent e) {
            int index = locationToIndex(e.getPoint());
            Rectangle bounds = index < 0 ? null : getCellBounds(index, index);
            return bounds != null && bounds.contains(e.getPoint()) ? rows.get(index).toString() : null;
        }
    };
    private final JScrollPane scroll = new JScrollPane(issues);
    private final Timer pause = new Timer(PAUSE_MS, e -> startCheck());
    private CheckTask current;

    public LiveDiagnostics(EditPane pane, MARSTextEditingArea editor, JPanel infoBar) {
        super(new BorderLayout());
        this.pane = pane;
        this.editor = editor;
        this.marks = new EditorMarks(editor);
        status.setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 8));
        status.setToolTipText("Checks the editor text after a pause in typing.");
        infoBar.add(status, BorderLayout.EAST);
        add(infoBar, BorderLayout.NORTH);
        issues.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        issues.getAccessibleContext().setAccessibleName("Live assembly diagnostics");
        ToolTipManager.sharedInstance().registerComponent(issues);
        issues.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                int row = issues.locationToIndex(e.getPoint());
                if (SwingUtilities.isLeftMouseButton(e) && row >= 0 &&
                        issues.getCellBounds(row, row).contains(e.getPoint())) jumpTo(rows.get(row));
            }
        });
        issues.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "goToIssue");
        issues.getActionMap().put("goToIssue", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { jumpTo(issues.getSelectedValue()); }
        });
        scroll.setVisible(false);
        add(scroll, BorderLayout.CENTER);
        pause.setRepeats(false);
        editor.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { refresh(); }
            public void removeUpdate(DocumentEvent e) { refresh(); }
            public void changedUpdate(DocumentEvent e) { refresh(); }
        });
        addHierarchyListener(e -> {
            if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0) refresh();
        });
    }

    /** Invalidate old positions immediately. Only the visible editor can start a check. */
    public void refresh() {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(this::refresh);
            return;
        }
        pause.stop();
        if (current != null) {
            CheckTask stale = current;
            current = null;
            stale.stopCheck();
        }
        marks.clear();
        if (!rows.isEmpty()) {
            rows.clear();
            scroll.setVisible(false);
            revalidate();
        }
        status.setForeground(normal);
        status.setToolTipText("Checks the editor text after a pause in typing.");
        if (isShowing() && editor.getDocument().getLength() > 0) {
            status.setText("Live check pending");
            pause.restart();
        } else {
            status.setText("Live check");
        }
    }

    private void startCheck() {
        if (!isShowing()) return;
        String pathname = pane.getPathname();
        File file = new File(pathname == null ? "Untitled.asm" : pathname);
        status.setText("Checking MIPS\u2026");
        current = new CheckTask(LiveAssembler.command(file, !pane.isNew()), editor.getText()) {
            @Override protected void done() {
                // Every edit, tab switch or close clears 'current' before cancelling.
                if (current != this || isCancelled()) return;
                current = null;
                try {
                    showResults(get());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    showFailure(e);
                } catch (ExecutionException e) {
                    showFailure(e.getCause());
                }
            }
        };
        current.execute();
    }

    private void showFailure(Throwable cause) {
        status.setText("Live check unavailable");
        status.setForeground(EditorMarks.WARNING);
        status.setToolTipText("Live check could not finish. " + cause);
    }

    private void showResults(List<Diagnostic> result) {
        int errors = 0;
        int warnings = 0;
        for (Diagnostic issue : result) {
            rows.addElement(issue);
            if (issue.warning) warnings++; else errors++;
        }
        marks.set(result);
        if (result.isEmpty()) {
            status.setText("Live check \u00b7 No issues");
            return;
        }
        String summary = errors == 0 ? "" : count(errors, "error");
        if (warnings > 0) summary += (errors == 0 ? "" : ", ") + count(warnings, "warning");
        status.setText("Live check \u00b7 " + summary);
        status.setForeground(errors > 0 ? EditorMarks.ERROR : EditorMarks.WARNING);
        status.setToolTipText("Click a message for this file to select its location.");
        issues.setVisibleRowCount(Math.min(3, result.size()));
        scroll.setVisible(true);
        revalidate();
    }

    private static String count(int n, String kind) {
        return n + " " + kind + (n == 1 ? "" : "s");
    }

    private void jumpTo(Diagnostic issue) {
        if (issue == null) return;
        Diagnostic.Span span = issue.locate(editor.getDocument());
        if (span == null) return;
        editor.select(span.start, span.end);
        editor.requestFocusInWindow();
    }
}
