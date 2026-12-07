package mars.venus.live;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.Objects;
import javax.swing.text.BadLocationException;
import javax.swing.text.Document;
import javax.swing.text.Element;

/** One assembler message. MARS uses one-based line and column numbers. */
final class Diagnostic {
    final boolean local;
    final boolean warning;
    final String file;
    final int line;
    final int column;
    final String message;

    Diagnostic(boolean local, boolean warning, String file, int line, int column, String message) {
        this.local = local;
        this.warning = warning;
        this.file = file;
        this.line = line;
        this.column = column;
        this.message = message;
    }

    void write(DataOutput out) throws IOException {
        out.writeBoolean(local);
        out.writeBoolean(warning);
        out.writeInt(line);
        out.writeInt(column);
        out.writeUTF(forDisplay(file));
        out.writeUTF(forDisplay(message));
    }

    static Diagnostic read(DataInput in) throws IOException {
        boolean local = in.readBoolean();
        boolean warning = in.readBoolean();
        int line = in.readInt();
        int column = in.readInt();
        return new Diagnostic(local, warning, in.readUTF(), line, column, in.readUTF());
    }

    // Modified UTF-8 uses at most three bytes per UTF-16 code unit (writeUTF limit 65535).
    private static String forDisplay(String s) {
        return s.length() <= 16000 ? s : s.substring(0, 16000) + "\u2026";
    }

    // The MARS include scan and tokenization pass can report the same lexical error.
    @Override public boolean equals(Object other) {
        if (!(other instanceof Diagnostic)) return false;
        Diagnostic d = (Diagnostic) other;
        return local == d.local && warning == d.warning && line == d.line && column == d.column
                && file.equals(d.file) && message.equals(d.message);
    }

    @Override public int hashCode() {
        return Objects.hash(local, warning, file, line, column, message);
    }

    @Override public String toString() {
        StringBuilder text = new StringBuilder(warning ? "Warning" : "Error");
        if (!local && !file.isEmpty()) text.append(" in ").append(file);
        if (line > 0) text.append(" at line ").append(line);
        if (line > 0 && column > 0) text.append(", column ").append(column);
        return text.append("  \u2014  ").append(message.replace('\n', ' ').replace('\r', ' ')).toString();
    }

    static final class Span {
        final int start, end;

        Span(int start, int end) {
            this.start = start;
            this.end = end;
        }
    }

    /** Choose display bounds only. The assembler has already diagnosed the error. */
    Span locate(Document document) {
        Element root = document.getDefaultRootElement();
        if (!local || line < 1 || line > root.getElementCount()) return null;
        Element element = root.getElement(line - 1);
        int first = element.getStartOffset();
        int last = Math.min(document.getLength(), element.getEndOffset());
        String text;
        try {
            text = document.getText(first, last - first);
        } catch (BadLocationException e) {
            return null;
        }
        int length = text.length();
        while (length > 0 && (text.charAt(length - 1) == '\n' || text.charAt(length - 1) == '\r')) length--;
        int start, end;
        if (column < 1 || column > length) {
            start = 0;
            while (start < length && Character.isWhitespace(text.charAt(start))) start++;
            end = length;
        } else {
            start = column - 1;
            end = start + 1;
            char firstChar = text.charAt(start);
            if (firstChar == '"' || firstChar == '\'') {
                while (end < length) {
                    char c = text.charAt(end++);
                    if (c == firstChar) break;
                    if (c == '\\' && end < length) end++;
                }
            } else if (!delimiter(firstChar)) {
                while (end < length && !delimiter(text.charAt(end))) end++;
            }
        }
        return new Span(first + start, first + end);
    }

    private static boolean delimiter(char c) {
        return Character.isWhitespace(c) || ",():#".indexOf(c) >= 0;
    }
}
