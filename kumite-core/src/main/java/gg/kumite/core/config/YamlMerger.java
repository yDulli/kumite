package gg.kumite.core.config;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Adds keys that exist in a bundled default YAML file but are missing from the user's copy.
 *
 * <p>The merge works on the text, not on a parsed tree: the user's lines are never rewritten, reordered or
 * re-quoted. Missing keys are copied from the default file together with their leading comments and inserted
 * next to their previous sibling, re-indented to match the user's indentation. This keeps every value, comment and
 * formatting choice of the user intact.
 *
 * <p>Only block mappings are merged recursively. Scalars, lists, flow collections ({@code {a: 1}}) and block
 * scalars ({@code |}) are treated as atomic values: if the user has the key, the user's value wins entirely.
 * Paths listed as <em>opaque</em> are user-owned collections (e.g. knockback profiles): they are added when missing
 * as a whole, but entries the user removed are never re-added.
 */
public final class YamlMerger {

    private YamlMerger() {
    }

    /**
     * Merges missing keys of {@code defaultYaml} into {@code userYaml}.
     *
     * @param userYaml    the user's current file content
     * @param defaultYaml the bundled default content
     * @param opaquePaths dotted paths whose children are never merged individually
     * @return the merged text and the dotted paths that were added
     * @throws IllegalArgumentException if the default YAML is not a block mapping (a bug in the bundled file)
     */
    public static MergeResult merge(String userYaml, String defaultYaml, Set<String> opaquePaths) {
        YamlOutline defaults = YamlOutline.parse(defaultYaml);
        if (defaults.roots() == null) {
            throw new IllegalArgumentException("Default YAML is not a block mapping");
        }
        YamlOutline user = YamlOutline.parse(userYaml);
        if (!user.hasContent()) {
            // Empty or comment-only file: the user gets the complete default, in their line ending style.
            List<String> added = defaults.roots().stream().map(YamlOutline.Node::path).toList();
            String text = String.join(user.eol(), defaults.lines()) + user.eol();
            return new MergeResult(text, added, List.of());
        }
        if (user.roots() == null) {
            return new MergeResult(userYaml, List.of(),
                    List.of("File is not a plain YAML mapping; new options could not be added automatically"));
        }

        Merge merge = new Merge(user, defaults, opaquePaths);
        merge.mapping(user.roots(), null, defaults.roots(), null);
        if (merge.insertions.isEmpty()) {
            return new MergeResult(userYaml, List.of(), List.of());
        }
        return new MergeResult(merge.render(), List.copyOf(merge.added), List.of());
    }

    /**
     * Result of a merge.
     *
     * @param yaml        merged text (identical to the input if nothing was added)
     * @param addedPaths  dotted paths of added keys, in file order
     * @param warnings    problems that prevented a merge
     */
    public record MergeResult(String yaml, List<String> addedPaths, List<String> warnings) {

        /** Returns whether keys were added and the file should be written back. */
        public boolean changed() {
            return !addedPaths.isEmpty();
        }
    }

    private record Insertion(int beforeLine, int order, List<String> lines) {
    }

    private static final class Merge {

        private final YamlOutline user;
        private final YamlOutline defaults;
        private final Set<String> opaquePaths;
        private final List<Insertion> insertions = new ArrayList<>();
        private final List<String> added = new ArrayList<>();

        Merge(YamlOutline user, YamlOutline defaults, Set<String> opaquePaths) {
            this.user = user;
            this.defaults = defaults;
            this.opaquePaths = opaquePaths;
        }

        void mapping(List<YamlOutline.Node> userNodes, YamlOutline.Node userParent,
                     List<YamlOutline.Node> defaultNodes, YamlOutline.Node defaultParent) {
            for (int index = 0; index < defaultNodes.size(); index++) {
                YamlOutline.Node wanted = defaultNodes.get(index);
                YamlOutline.Node existing = find(userNodes, wanted.key());
                if (existing != null) {
                    if (wanted.children() != null && existing.children() != null
                            && !opaquePaths.contains(wanted.path())) {
                        mapping(existing.children(), existing, wanted.children(), wanted);
                    }
                    continue;
                }
                int before = insertionPoint(userNodes, userParent, defaultNodes, index);
                int targetIndent = userNodes.isEmpty()
                        ? (userParent == null ? 0 : userParent.indent() + wanted.indent() - defaultParent.indent())
                        : userNodes.getFirst().indent();
                insertions.add(new Insertion(before, insertions.size(), copy(wanted, targetIndent - wanted.indent())));
                added.add(wanted.path());
            }
        }

        private int insertionPoint(List<YamlOutline.Node> userNodes, YamlOutline.Node userParent,
                                   List<YamlOutline.Node> defaultNodes, int index) {
            for (int i = index - 1; i >= 0; i--) {
                YamlOutline.Node previous = find(userNodes, defaultNodes.get(i).key());
                if (previous != null) {
                    return previous.lastLine() + 1;
                }
            }
            for (int i = index + 1; i < defaultNodes.size(); i++) {
                YamlOutline.Node next = find(userNodes, defaultNodes.get(i).key());
                if (next != null) {
                    return next.triviaStart();
                }
            }
            return userParent != null ? userParent.lastLine() + 1 : user.lines().size();
        }

        private List<String> copy(YamlOutline.Node node, int indentDelta) {
            List<String> lines = new ArrayList<>();
            for (int i = node.triviaStart(); i <= node.lastLine(); i++) {
                lines.add(shift(defaults.lines().get(i), indentDelta));
            }
            return lines;
        }

        String render() {
            insertions.sort(Comparator.comparingInt(Insertion::beforeLine).thenComparingInt(Insertion::order));
            List<String> source = user.lines();
            List<String> out = new ArrayList<>(source.size() + insertions.size() * 4);
            int next = 0;
            for (int line = 0; line <= source.size(); line++) {
                while (next < insertions.size() && insertions.get(next).beforeLine() == line) {
                    out.addAll(insertions.get(next++).lines());
                }
                if (line < source.size()) {
                    out.add(source.get(line));
                }
            }
            String text = String.join(user.eol(), out);
            boolean appendedAtEnd = insertions.getLast().beforeLine() == source.size();
            return user.endsWithNewline() || appendedAtEnd ? text + user.eol() : text;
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
}
