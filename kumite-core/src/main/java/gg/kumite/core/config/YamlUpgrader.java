package gg.kumite.core.config;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Brings values the user never changed up to date: a key whose value in the user's file equals one of the values the
 * bundled default had in earlier versions (its <em>history</em>) gets the current default value. Values the user
 * edited are never touched – they match no earlier default.
 *
 * <p>Like {@link YamlMerger} this works on the text: only the lines of an upgraded key are replaced (re-indented to
 * the user's indentation); comments and everything else stay as they are. Leaf keys are compared one by one;
 * <em>opaque</em> sections (user-owned collections such as the hotbar states) are compared as a whole.
 */
public final class YamlUpgrader {

    private YamlUpgrader() {
    }

    /**
     * Result of an upgrade.
     *
     * @param yaml          the upgraded text (identical to the input if nothing changed)
     * @param upgradedPaths dotted paths whose value was replaced, in file order
     */
    public record Result(String yaml, List<String> upgradedPaths) {

        public boolean changed() {
            return !upgradedPaths.isEmpty();
        }
    }

    /**
     * The value of every leaf key and every opaque section of a document as comparable text, by dotted path. The text
     * covers the key line and its value lines, with the key's indentation and trailing spaces removed.
     */
    public static Map<String, String> values(String yaml, Set<String> opaquePaths) {
        YamlOutline outline = YamlOutline.parse(yaml);
        Map<String, String> values = new LinkedHashMap<>();
        if (outline.roots() != null) {
            collect(outline, outline.roots(), opaquePaths, values);
        }
        return values;
    }

    private static void collect(YamlOutline outline, List<YamlOutline.Node> nodes, Set<String> opaquePaths,
                                Map<String, String> values) {
        for (YamlOutline.Node node : nodes) {
            if (node.children() != null && !opaquePaths.contains(node.path())) {
                collect(outline, node.children(), opaquePaths, values);
            } else {
                values.put(node.path(), text(outline, node));
            }
        }
    }

    /**
     * Replaces every value of {@code userYaml} that is still an earlier default with the current default.
     *
     * @param history     by dotted path: the comparable texts (see {@link #values}) of earlier default values
     * @param opaquePaths sections compared as a whole
     */
    public static Result upgrade(String userYaml, String defaultYaml, Map<String, Set<String>> history,
                                 Set<String> opaquePaths) {
        YamlOutline user = YamlOutline.parse(userYaml);
        YamlOutline defaults = YamlOutline.parse(defaultYaml);
        if (user.roots() == null || defaults.roots() == null || history.isEmpty()) {
            return new Result(userYaml, List.of());
        }
        List<Replacement> replacements = new ArrayList<>();
        walk(user, user.roots(), defaults, defaults.roots(), history, opaquePaths, replacements);
        if (replacements.isEmpty()) {
            return new Result(userYaml, List.of());
        }
        replacements.sort(Comparator.comparingInt(Replacement::first));
        List<String> out = new ArrayList<>(user.lines());
        for (int i = replacements.size() - 1; i >= 0; i--) {
            Replacement replacement = replacements.get(i);
            List<String> tail = new ArrayList<>(out.subList(replacement.last() + 1, out.size()));
            out.subList(replacement.first(), out.size()).clear();
            out.addAll(replacement.lines());
            out.addAll(tail);
        }
        String text = String.join(user.eol(), out) + (user.endsWithNewline() ? user.eol() : "");
        return new Result(text, replacements.stream().map(Replacement::path).toList());
    }

    private record Replacement(int first, int last, List<String> lines, String path) {
    }

    private static void walk(YamlOutline user, List<YamlOutline.Node> userNodes, YamlOutline defaults,
                             List<YamlOutline.Node> defaultNodes, Map<String, Set<String>> history,
                             Set<String> opaquePaths, List<Replacement> replacements) {
        for (YamlOutline.Node wanted : defaultNodes) {
            YamlOutline.Node existing = find(userNodes, wanted.key());
            if (existing == null) {
                continue;
            }
            boolean opaque = opaquePaths.contains(wanted.path());
            if (wanted.children() != null && !opaque) {
                if (existing.children() != null) {
                    walk(user, existing.children(), defaults, wanted.children(), history, opaquePaths, replacements);
                }
                continue;
            }
            String current = text(defaults, wanted);
            String mine = text(user, existing);
            Set<String> earlier = history.get(wanted.path());
            if (mine.equals(current) || earlier == null || !earlier.contains(mine)) {
                continue;
            }
            int shift = existing.indent() - wanted.indent();
            List<String> lines = new ArrayList<>();
            for (int i = wanted.keyLine(); i <= wanted.lastLine(); i++) {
                lines.add(shift(defaults.lines().get(i), shift));
            }
            replacements.add(new Replacement(existing.keyLine(), existing.lastLine(), lines, wanted.path()));
        }
    }

    /** Key line and value lines, without the key's indentation and trailing spaces, joined with "\n". */
    private static String text(YamlOutline outline, YamlOutline.Node node) {
        StringBuilder text = new StringBuilder();
        for (int i = node.keyLine(); i <= node.lastLine(); i++) {
            String line = outline.lines().get(i).stripTrailing();
            int cut = 0;
            while (cut < node.indent() && cut < line.length() && line.charAt(cut) == ' ') {
                cut++;
            }
            if (i > node.keyLine()) {
                text.append('\n');
            }
            text.append(line.substring(cut));
        }
        return text.toString();
    }

    private static YamlOutline.Node find(List<YamlOutline.Node> nodes, String key) {
        for (YamlOutline.Node node : nodes) {
            if (node.key().equals(key)) {
                return node;
            }
        }
        return null;
    }

    private static String shift(String line, int delta) {
        if (delta == 0 || line.isBlank()) {
            return line;
        }
        if (delta > 0) {
            return " ".repeat(delta) + line;
        }
        int leading = 0;
        while (leading < line.length() && line.charAt(leading) == ' ') {
            leading++;
        }
        return line.substring(Math.min(-delta, leading));
    }
}
