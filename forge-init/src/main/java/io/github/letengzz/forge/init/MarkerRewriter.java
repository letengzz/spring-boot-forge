package io.github.letengzz.forge.init;

/**
 * Text surgery on marker sections, ported from the nuxt-shuttle engine.
 *
 * The engine only replaces content BETWEEN a matching marker pair; everything
 * outside the pair (the hand-written region) must survive byte-for-byte.
 */
public final class MarkerRewriter {

    private MarkerRewriter() {
    }

    public static String xmlBegin(String key) {
        return "<!-- >>> TEMPLATE:" + key + " -->";
    }

    public static String xmlEnd(String key) {
        return "<!-- <<< TEMPLATE:" + key + " -->";
    }

    public static String yamlBegin(String key) {
        return "# >>> TEMPLATE:" + key;
    }

    public static String yamlEnd(String key) {
        return "# <<< TEMPLATE:" + key;
    }

    private static String detectEol(String text) {
        return text.contains("\r\n") ? "\r\n" : "\n";
    }

    /**
     * Replace the body of a marker section. The replacement inherits the
     * indentation of the begin marker's line and the file's own line ending;
     * mixing CRLF and LF inside one file is never acceptable.
     */
    public static String rewrite(String text, String begin, String end, String body) {
        int b = text.indexOf(begin);
        int e = text.indexOf(end, b == -1 ? 0 : b);
        if (b == -1 || e == -1) {
            throw new IllegalStateException("缺少 marker 区间：begin=" + (b == -1 ? "缺失" : "有")
                    + " end=" + (e == -1 ? "缺失" : "有"));
        }
        if (text.indexOf(begin, b + begin.length()) != -1) {
            throw new IllegalStateException("同名 marker 出现多次，无法确定替换范围：" + begin);
        }
        if (e < b) {
            throw new IllegalStateException("marker 顺序颠倒：" + begin);
        }

        int lineStart = text.lastIndexOf('\n', b) + 1;
        String indent = text.substring(lineStart, b);
        int endLineEnd = text.indexOf('\n', e + end.length());
        String head = text.substring(0, lineStart);
        String tail = endLineEnd == -1 ? "" : text.substring(endLineEnd + 1);
        String eol = detectEol(text);

        String[] lines = body.split("\n", -1);
        StringBuilder block = new StringBuilder();
        block.append(indent).append(begin).append(eol);
        if (!body.isEmpty()) {
            for (String line : lines) {
                block.append(line.isEmpty() ? "" : indent + line).append(eol);
            }
        }
        block.append(indent).append(end);
        return head + block + eol + tail;
    }

    /** Read back a section body with indentation removed and line endings normalized to LF. */
    public static String read(String text, String begin, String end) {
        int b = text.indexOf(begin);
        int e = text.indexOf(end, b == -1 ? 0 : b);
        if (b == -1 || e == -1 || e < b) {
            return null;
        }
        int bodyStart = text.indexOf('\n', b);
        if (bodyStart == -1) {
            return null;
        }
        int bodyEnd = text.lastIndexOf('\n', e);
        if (bodyEnd <= bodyStart) {
            return "";
        }
        String indent = text.substring(text.lastIndexOf('\n', b) + 1, b);
        String[] lines = text.substring(bodyStart + 1, bodyEnd).split("\n", -1);
        StringBuilder out = new StringBuilder();
        for (String line : lines) {
            String normalized = line.endsWith("\r") ? line.substring(0, line.length() - 1) : line;
            if (!indent.isEmpty() && normalized.startsWith(indent)) {
                normalized = normalized.substring(indent.length());
            }
            if (out.length() > 0) {
                out.append('\n');
            }
            out.append(normalized);
        }
        return out.toString();
    }
}
