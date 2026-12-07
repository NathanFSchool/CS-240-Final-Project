package mars.venus.live;

import java.awt.*;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import javax.swing.*;

import mars.Globals;
import mars.Settings;
import mars.mips.hardware.MemoryConfigurations;
import mars.mips.hardware.Memory;
import mars.mips.hardware.RegisterFile;
import mars.venus.*;
import mars.venus.editors.MARSTextEditingArea;
import mars.venus.editors.generic.GenericTextArea;
import mars.venus.editors.jeditsyntax.*;

public class EditorIntegration {
    static MARSTextEditingArea editor;
    static JEditBasedTextArea syntax;
    static LiveDiagnostics footer;
    static JList<?> rows;
    static JLabel status;
    static JPanel host;
    static EditPane owner;
    static String good, bad;
    static File file;
    static int addr;
    static boolean plain;

    static <T> T ui(Callable<T> action) throws Exception {
        FutureTask<T> task = new FutureTask<>(action);
        SwingUtilities.invokeAndWait(task);
        return task.get();
    }

    static <T extends Component> T find(Container parent, Class<T> type, String prefix) {
        for (Component child : parent.getComponents()) {
            if (type.isInstance(child) && (prefix == null || ((JLabel) child).getText().startsWith(prefix))) {
                return type.cast(child);
            }
            if (child instanceof Container) {
                T match = find((Container) child, type, prefix);
                if (match != null) return match;
            }
        }
        return null;
    }

    static void check(boolean ok, String why) { if (!ok) throw new AssertionError(why); }
    static void layout(Container c) {
        c.doLayout();
        for (Component child : c.getComponents()) if (child instanceof Container) layout((Container)child);
    }

    static void expect(String ending) throws Exception {
        long end = System.nanoTime() + 10_000_000_000L;
        while (System.nanoTime() < end) {
            if (ui(() -> status.getText().endsWith(ending))) return;
            Thread.sleep(30);
        }
        throw new AssertionError("Expected " + ending + ", saw " + ui(() -> status.getText() + " / " + status.getToolTipText()));
    }

    public static void main(String[] args) throws Exception {
        try {
            plain = args.length > 1;
            file = new File(args[0]).getCanonicalFile();
            good = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8).replace("\r\n", "\n");
            bad = good.replace("addi $t1, $t1, 1", "addi $t1, $banana, 1");
            check(!good.equals(bad), "missing sample instruction");
            Globals.initialize(false);
            Settings prefs = Globals.getSettings();
            prefs.setBooleanSettingNonPersistent(Settings.EXTENDED_ASSEMBLER_ENABLED, true);
            prefs.setBooleanSettingNonPersistent(Settings.BARE_MACHINE_ENABLED, false);
            prefs.setBooleanSettingNonPersistent(Settings.ASSEMBLE_ALL_ENABLED, false);
            prefs.setBooleanSettingNonPersistent(Settings.EXCEPTION_HANDLER_ENABLED, false);
            MemoryConfigurations.setCurrentConfiguration(MemoryConfigurations.getConfigurationByName("Default"));
            addr = Memory.dataBaseAddress;
            Globals.memory.setWord(addr, 98765432);
            RegisterFile.updateRegister(8, 1234567);
            ui(() -> {
                // These callbacks ordinarily update frame menus and a caret label.
                owner = new EditPane(null) {
                    public void updateUndoState() {}
                    public void updateRedoState() {}
                    public void displayCaretPosition(int position) {}
                };
                check(find(owner, LiveDiagnostics.class, null) != null, "missing EditPane integration");
                owner.setPathname(file.getPath());
                owner.setFileStatus(FileStatus.NOT_EDITED);
                if (plain) editor = new GenericTextArea(owner, new JLabel());
                else { syntax = new JEditBasedTextArea(owner, new JLabel()); editor = syntax; }
                footer = new LiveDiagnostics(owner, editor, new JPanel(new BorderLayout()));
                rows = find(footer, JList.class, null);
                status = find(footer, JLabel.class, "Live check");
                host = new JPanel(new BorderLayout());
                host.add(editor.getOuterComponent(), BorderLayout.CENTER);
                host.add(footer, BorderLayout.SOUTH);
                host.setSize(850, 600);
                host.addNotify();
                layout(host);
                editor.setText(good);
                check(footer.isShowing(), "footer did not become visible");
                return null;
            });
            expect("No issues");
            ui(() -> { editor.setText(bad); return null; });
            expect("1 error");
            ui(() -> {
                layout(host);
                check(rows.isShowing() && rows.getModel().getSize() == 1, "missing visible diagnostic");
                Diagnostic issue = (Diagnostic)rows.getModel().getElementAt(0);
                check(issue.line == 16 && issue.column == 15 && issue.message.contains("$banana"), issue.toString());
                Diagnostic.Span span = issue.locate(editor.getDocument());
                check(editor.getDocument().getText(span.start, span.end-span.start).equals("$banana"), "wrong text range");
                if (plain) {
                    check(((GenericTextArea)editor).getHighlighter().getHighlights().length > 0, "missing generic highlight");
                } else {
                    TextAreaPainter painter = syntax.getPainter();
                    syntax.setFirstLine(0);
                    int line = issue.line - 1;
                    int x1 = syntax.offsetToX(line, issue.column-1);
                    int x2 = syntax.offsetToX(line, issue.column-1 + "$banana".length());
                    int rowHeight = painter.getFontMetrics().getHeight();
                    int yTop = (line-syntax.getFirstLine())*rowHeight;
                    check(x2 > x1 && yTop < painter.getHeight(), "bad layout");
                    BufferedImage image = new BufferedImage(painter.getWidth(), painter.getHeight(), BufferedImage.TYPE_INT_RGB);
                    Graphics g = image.getGraphics(); g.setClip(0, 0, image.getWidth(), image.getHeight()); painter.paint(g); g.dispose();
                    int red = 0;
                    for (int y = yTop; y < yTop + rowHeight; y++)
                        for (int x = x1; x < x2; x++) if (image.getRGB(x,y) == EditorMarks.ERROR.getRGB()) red++;
                    check(red >= 5, "no red underline pixels");
                    MouseEvent hover = new MouseEvent(painter, MouseEvent.MOUSE_MOVED, 0, 0, (x1+x2)/2,
                            yTop + 2, 0, 0, 0, false, 0);
                    check(painter.getToolTipText(hover).contains("$banana"), "missing hover message");
                }
                Rectangle firstRow = rows.getCellBounds(0, 0);
                rows.dispatchEvent(new MouseEvent(rows, MouseEvent.MOUSE_CLICKED, 0, 0, firstRow.x + 2,
                        firstRow.y + 2, 0, 0, 1, false, MouseEvent.BUTTON1));
                check("$banana".equals(editor.getSelectedText()), "mouse did not select the operand");
                rows.setSelectedIndex(0);
                rows.getActionMap().get("goToIssue").actionPerformed(null);
                check("$banana".equals(editor.getSelectedText()), "navigation selected wrong text");
                editor.replaceSelection("$t1");
                check(rows.getModel().getSize() == 0, "stale diagnostic after correction");
                return null;
            });
            expect("No issues");
            ui(() -> {
                editor.setText(bad);
                return null;
            });
            expect("Checking MIPS\u2026"); // Cancel while a worker is in flight.
            ui(() -> { editor.setText(".text\n\tnop\n"); return null; });
            expect("No issues");
            Thread.sleep(200);
            ui(() -> {
                check(rows.getModel().getSize() == 0, "stale worker overwrote newer results");
                editor.setText(bad);
                host.setVisible(false);
                return null;
            });
            Thread.sleep(750);
            ui(() -> {
                check(rows.getModel().getSize() == 0, "invisible tab populated");
                host.setVisible(true);
                return null;
            });
            expect("1 error");
            ui(() -> { host.removeNotify(); return null; });
            check(Globals.memory.getWord(addr) == 98765432 && RegisterFile.getValue(8)==1234567, "simulator state changed");
            check(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8).replace("\r\n","\n").equals(good), "example on disk changed");
            System.out.println((plain ? "Generic" : "Syntax") + " editor passed: live edit, mark, navigation, correction, stale results, visibility, isolation.");
            System.exit(0);
        } catch (Throwable e) {
            e.printStackTrace();
            System.exit(1);
        }
    }
}
