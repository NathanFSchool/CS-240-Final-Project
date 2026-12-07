package mars.venus.live;

import java.awt.Color;
import java.awt.Graphics;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.swing.text.BadLocationException;
import javax.swing.text.DefaultHighlighter;
import javax.swing.text.Highlighter;
import javax.swing.text.JTextComponent;
import mars.venus.editors.MARSTextEditingArea;
import mars.venus.editors.jeditsyntax.JEditTextArea;
import mars.venus.editors.jeditsyntax.TextAreaPainter;

/** Paints diagnostics over existing syntax colors without adding document edits. */
final class EditorMarks implements TextAreaPainter.Highlight {
    static final Color ERROR = new Color(0xb4, 0x26, 0x32);
    static final Color WARNING = new Color(0x93, 0x59, 0x09);
    private static final Highlighter.HighlightPainter ERROR_FILL =
            new DefaultHighlighter.DefaultHighlightPainter(new Color(255, 211, 215));
    private static final Highlighter.HighlightPainter WARNING_FILL =
            new DefaultHighlighter.DefaultHighlightPainter(new Color(255, 231, 172));

    private final MARSTextEditingArea editor;
    private final JTextComponent plain;
    private final List<Object> plainTags = new ArrayList<>();
    private final Map<Integer, List<Mark>> lines = new HashMap<>();
    private JEditTextArea syntax;
    private TextAreaPainter.Highlight next;

    private static final class Mark {
        final Diagnostic issue;
        final int startColumn, endColumn;

        Mark(Diagnostic issue, Diagnostic.Span span, int lineOffset) {
            this.issue = issue;
            this.startColumn = span.start - lineOffset;
            this.endColumn = span.end - lineOffset;
        }
    }

    EditorMarks(MARSTextEditingArea editor) {
        this.editor = editor;
        plain = editor instanceof JTextComponent ? (JTextComponent) editor : null;
        if (editor instanceof JEditTextArea) ((JEditTextArea) editor).getPainter().addCustomHighlight(this);
    }

    void clear() {
        if (plain != null) {
            for (Object tag : plainTags) plain.getHighlighter().removeHighlight(tag);
            plainTags.clear();
        }
        if (!lines.isEmpty()) {
            lines.clear();
            syntax.getPainter().repaint();
        }
    }

    void set(List<Diagnostic> issues) {
        clear();
        for (Diagnostic issue : issues) {
            Diagnostic.Span span = issue.locate(editor.getDocument());
            if (span == null) continue;
            if (syntax != null) {
                int index = issue.line - 1;
                lines.computeIfAbsent(index, k -> new ArrayList<>())
                        .add(new Mark(issue, span, syntax.getLineStartOffset(index)));
            } else if (plain != null) {
                try {
                    plainTags.add(plain.getHighlighter().addHighlight(span.start, span.end,
                            issue.warning ? WARNING_FILL : ERROR_FILL));
                } catch (BadLocationException e) {
                    throw new IllegalStateException("Diagnostic outside the editor document", e);
                }
            }
        }
        if (syntax != null) syntax.getPainter().repaint();
    }

    @Override public void init(JEditTextArea area, TextAreaPainter.Highlight previous) {
        syntax = area;
        next = previous;
    }

    @Override public void paintHighlight(Graphics g, int line, int y) {
        if (next != null) next.paintHighlight(g, line, y);
        List<Mark> marks = lines.get(line);
        if (marks == null) return;
        Color previous = g.getColor();
        int baseline = y + syntax.getPainter().getFontMetrics().getHeight() + 1;
        Rectangle clip = g.getClipBounds();
        for (Mark mark : marks) {
            // Called from the painter after it has measured this line's syntax tokens.
            int left = syntax._offsetToX(line, mark.startColumn);
            int right = Math.max(left + 5, syntax._offsetToX(line, mark.endColumn));
            if (clip != null) {
                left = Math.max(left, clip.x - 2);
                right = Math.min(right, clip.x + clip.width);
            }
            g.setColor(mark.issue.warning ? WARNING : ERROR);
            for (int x = left; x < right; x += 4) {
                g.drawLine(x, baseline, Math.min(x + 2, right), baseline + 1);
                if (x + 2 < right) g.drawLine(x + 2, baseline + 1, Math.min(x + 4, right), baseline);
            }
        }
        g.setColor(previous);
    }

    @Override public String getToolTipText(MouseEvent e) {
        int line = syntax.yToLine(e.getY());
        int rowHeight = syntax.getPainter().getFontMetrics().getHeight();
        int top = (line - syntax.getFirstLine()) * rowHeight;
        List<Mark> marks = lines.get(line);
        if (marks != null && e.getY() >= top && e.getY() < top + rowHeight) {
            for (Mark mark : marks) {
                int left = syntax.offsetToX(line, mark.startColumn);
                int right = Math.max(left + 5, syntax.offsetToX(line, mark.endColumn));
                if (e.getX() >= left && e.getX() < right) return mark.issue.toString();
            }
        }
        if (next != null) return next.getToolTipText(e);
        return syntax.getTokenMarker() == null ? null : syntax.getSyntaxSensitiveToolTipText(e.getX(), e.getY());
    }
}
