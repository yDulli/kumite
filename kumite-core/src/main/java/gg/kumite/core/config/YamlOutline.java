package gg.kumite.core.config;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Line-based outline of the block mappings in a YAML document: which key starts on which line, where its value
 * ends and which comments lead up to it. It deliberately understands only as much YAML as needed to insert keys
 * safely; everything that is not a block mapping is an opaque value.
 */
final class YamlOutline {

    /**
     * A key in the outline.
     *
     * @param key         unquoted key
     * @param path        dotted path from the root
     * @param indent      column of the key
     * @param triviaStart first line of the blank/comment lines leading up to the key
     * @param keyLine     line of the key itself
     * @param lastLine    last line that belongs to the key's value (inclusive, never a trailing comment)
     * @param children    nested keys if the value is a block mapping, otherwise {@code null}
     */
    record Node(String key, String path, int indent, int triviaStart, int keyLine, int lastLine, List<Node> children) {
    }

    // A mapping key followed by ':' and whitespace or end of line. Group 2 = key, group 3 = rest of the line.
    private static final Pattern KEY = Pattern.compile(
            "^( *)(\"(?:[^\"\\\\]|\\\\.)*\"|'(?:[^']|'')*'|[^\\s#'\"\\[\\]{},&*!|>%@`?-][^#]*?|-[^\\s#][^#]*?)\\s*:(?:\\s+(.*))?$");

    private final List<String> lines;
    private final String eol;
    private final boolean endsWithNewline;
    private final boolean hasContent;
    private final List<Node> roots;

    private final int[] indents;
    private final boolean[] trivia;
    private final Matcher[] keys;

    private YamlOutline(String text) {
        String body = text.startsWith("﻿") ? text.substring(1) : text;
        this.eol = body.contains("\r\n") ? "\r\n" : "\n";
        List<String> split = new ArrayList<>(List.of(body.split("\r?\n", -1)));
        this.endsWithNewline = split.size() > 1 && split.getLast().isEmpty();
        if (endsWithNewline || (split.size() == 1 && split.getFirst().isEmpty())) {
            split.removeLast();
        }
        this.lines = List.copyOf(split);

        int size = lines.size();
        this.indents = new int[size];
        this.trivia = new boolean[size];
        this.keys = new Matcher[size];
        boolean content = false;
        for (int i = 0; i < size; i++) {
            String line = lines.get(i);
            int indent = 0;
            while (indent < line.length() && line.charAt(indent) == ' ') {
                indent++;
            }
            indents[i] = indent;
            String stripped = line.strip();
            trivia[i] = stripped.isEmpty() || stripped.startsWith("#") || stripped.equals("---") || stripped.equals("...");
            if (!trivia[i]) {
                content = true;
                Matcher matcher = KEY.matcher(line);
                keys[i] = matcher.matches() ? matcher : null;
            }
        }
        this.hasContent = content;
        this.roots = content ? parseMapping(0, size, -1, "") : List.of();
    }

    static YamlOutline parse(String text) {
        return new YamlOutline(text);
    }

    List<String> lines() {
        return lines;
    }

    String eol() {
        return eol;
    }

    boolean endsWithNewline() {
        return endsWithNewline;
    }

    boolean hasContent() {
        return hasContent;
    }

    /** Root keys, or {@code null} if the document is not a block mapping. */
    List<Node> roots() {
        return roots;
    }

    /**
     * Parses the block mapping in lines {@code [from, to)}.
     *
     * @param previousEnd last line before {@code from} that belongs to the parent (its key line), or -1 at the root
     * @return the keys, or {@code null} if the range is not a clean block mapping
     */
    private List<Node> parseMapping(int from, int to, int previousEnd, String parentPath) {
        List<Node> nodes = new ArrayList<>();
        int mapIndent = -1;
        int lastContent = previousEnd;
        int line = from;
        while (line < to) {
            if (trivia[line]) {
                line++;
                continue;
            }
            if (mapIndent < 0) {
                mapIndent = indents[line];
            }
            Matcher key = keys[line];
            if (indents[line] != mapIndent || key == null) {
                return null;
            }
            String value = key.group(3);
            boolean emptyValue = value == null || value.isBlank() || value.startsWith("#");
            boolean blockScalar = !emptyValue && (value.startsWith("|") || value.startsWith(">"));

            int last = line;
            for (int j = line + 1; j < to; j++) {
                if (lines.get(j).isBlank()) {
                    continue;
                }
                if (trivia[j] && (!blockScalar || indents[j] <= mapIndent)) {
                    continue;
                }
                if (indents[j] > mapIndent || (indents[j] == mapIndent && keys[j] == null)) {
                    // Deeper lines belong to the value; same-indent non-key lines are sequence items or the
                    // closing bracket of a multi-line flow collection.
                    last = j;
                    continue;
                }
                break;
            }

            String name = unquote(key.group(2));
            String path = parentPath.isEmpty() ? name : parentPath + "." + name;
            List<Node> children = null;
            if (emptyValue) {
                int firstChild = firstContent(line + 1, last + 1);
                if (firstChild >= 0 && indents[firstChild] > mapIndent && keys[firstChild] != null) {
                    children = parseMapping(line + 1, last + 1, line, path);
                }
            }
            int triviaStart = previousEnd < 0 && nodes.isEmpty() ? attachedCommentStart(line) : lastContent + 1;
            nodes.add(new Node(name, path, mapIndent, triviaStart, line, last, children));
            lastContent = last;
            line = last + 1;
        }
        return nodes;
    }

    private int firstContent(int from, int to) {
        for (int i = from; i < to; i++) {
            if (!trivia[i]) {
                return i;
            }
        }
        return -1;
    }

    /** For the first root key: only the comment block directly above it, so a file header is not copied. */
    private int attachedCommentStart(int keyLine) {
        int start = keyLine;
        while (start > 0 && trivia[start - 1] && !lines.get(start - 1).isBlank()) {
            start--;
        }
        return start;
    }

    private static String unquote(String key) {
        if (key.length() >= 2 && key.startsWith("\"") && key.endsWith("\"")) {
            return key.substring(1, key.length() - 1).replace("\\\"", "\"").replace("\\\\", "\\");
        }
        if (key.length() >= 2 && key.startsWith("'") && key.endsWith("'")) {
            return key.substring(1, key.length() - 1).replace("''", "'");
        }
        return key.strip();
    }
}
