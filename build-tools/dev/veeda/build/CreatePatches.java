package dev.veeda.build;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Create member-patch sources stored as diffs against the pinned Create Fly source.
 *
 * <p>{@code patches/create/<path>.patch} (tracked) holds each change to an original Create class.
 * {@code patches/java/<path>} (gitignored) is the patched copy that javac reads, and the one you edit.
 *
 * <pre>
 *   gradlew syncCreatePatches   rebuild the patched copies from the diffs (compileJava runs this);
 *                               refuses to overwrite unrecorded edits
 *   gradlew makeCreatePatches   record edits: rewrite the diffs from the patched copies
 *   gradlew fetchCreateBaseline  check the cached original source against extraction.json
 *   (digest)                    print the source tree digest for extraction.json
 * </pre>
 *
 * To patch a new Create class, copy the original from the source cache into the patched tree, edit it, run make, and
 * add the path to {@code compile_templates} in extraction.json. Arguments: {@code <project root> sync|make|verify|digest}.
 */
public final class CreatePatches {
    private static final Pattern HUNK = Pattern.compile("^@@ -(\\d+)(?:,(\\d+))? \\+(\\d+)(?:,(\\d+))? @@");

    private final Path source, patches, tree, stamp;
    private final JsonObject extraction;

    private CreatePatches(Path root) throws Exception {
        extraction = JsonParser.parseString(Files.readString(root.resolve("build-config/extraction.json")))
                .getAsJsonObject();
        source = root.resolve(".gradle/create-fly-source")
                .resolve(extraction.get("source_reference").getAsString());
        patches = root.resolve("patches/create");
        tree = root.resolve("patches/java");
        stamp = root.resolve("build/create-patches/applied.json");
    }

    public static void main(String[] args) throws Exception {
        CreatePatches tool = new CreatePatches(Path.of(args[0]));
        switch (args.length > 1 ? args[1] : "sync") {
            case "sync" -> tool.sync();
            case "make" -> tool.make();
            case "verify" -> tool.checkSource();
            case "digest" -> System.out.println(tool.sourceDigest());
            case "roundtrip" -> tool.roundtrip();
            default -> throw new IllegalArgumentException("Use sync, make, verify or digest");
        }
    }

    static String text(Path path) throws Exception {
        return Files.readString(path, StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    static String sha(String content) throws Exception {
        return HexFormat.of()
                .formatHex(MessageDigest.getInstance("SHA-256").digest(content.getBytes(StandardCharsets.UTF_8)));
    }

    /** Order-independent digest of the cached original source tree (pinned in extraction.json). */
    String sourceDigest() throws Exception {
        return sourceDigest(source);
    }

    static String sourceDigest(Path source) throws Exception {
        List<String> rows = new ArrayList<>();
        try (var files = Files.walk(source)) {
            for (Path p : files.filter(Files::isRegularFile).toList())
                rows.add(source.relativize(p).toString().replace('\\', '/') + "\0" + sha(text(p)) + "\n");
        }
        rows.sort(null);
        return sha(String.join("", rows));
    }

    String original(String rel) throws Exception {
        Path path = source.resolve(rel);
        if (!Files.isRegularFile(path))
            throw fail(rel + ": not in the original Create source at "
                    + extraction.get("source_reference").getAsString());
        return text(path);
    }

    static IllegalStateException fail(String message) {
        return new IllegalStateException(message);
    }

    /** Apply a unified diff exactly: every context and removed line must match at its stated position. */
    static String apply(String rel, String before, String patch) {
        List<String> old = List.of(before.split("\n", -1)), out = new ArrayList<>();
        String[] lines = patch.replace("\r\n", "\n").split("\n", -1);
        int at = 0, i = 0;
        while (i < lines.length) {
            Matcher match = HUNK.matcher(lines[i]);
            i++;
            if (!match.find()) continue;
            int start = Integer.parseInt(match.group(1)) - ("0".equals(match.group(2)) ? 0 : 1);
            if (start < at) throw fail(rel + ": overlapping hunks");
            out.addAll(old.subList(at, start));
            at = start;
            while (i < lines.length && !lines[i].startsWith("@@")) {
                String line = lines[i];
                i++;
                if (i == lines.length && line.isEmpty()) break; // final newline of the patch file
                char kind = line.isEmpty() ? ' ' : line.charAt(0); // editors may strip a lone context space
                String body = line.isEmpty() ? "" : line.substring(1);
                if (kind == '+') {
                    out.add(body);
                    continue;
                }
                if ((kind != ' ' && kind != '-') || at >= old.size() || !old.get(at).equals(body))
                    throw fail(rel + ": hunk does not match the original near line " + (at + 1));
                if (kind == ' ') out.add(body);
                at++;
            }
        }
        out.addAll(old.subList(at, old.size()));
        return String.join("\n", out);
    }

    void checkSource() throws Exception {
        if (!Files.isDirectory(source))
            throw fail("Missing original Create source " + source + "; run gradlew fetchCreateBaseline");
        if (!sourceDigest().equals(extraction.get("source_tree_sha256").getAsString()))
            throw fail("Original Create source at " + source + " does not match source_tree_sha256 in extraction.json");
    }

    Map<String, Path> patchPaths() throws Exception {
        Map<String, Path> out = new TreeMap<>();
        if (!Files.isDirectory(patches)) return out;
        try (var files = Files.walk(patches)) {
            for (Path p : files.filter(f -> f.toString().endsWith(".patch")).toList()) {
                String rel = patches.relativize(p).toString().replace('\\', '/');
                out.put(rel.substring(0, rel.length() - ".patch".length()), p);
            }
        }
        return out;
    }

    Map<String, String> readStamp() throws Exception {
        Map<String, String> out = new TreeMap<>();
        if (Files.isRegularFile(stamp))
            for (var e : JsonParser.parseString(Files.readString(stamp)).getAsJsonObject().entrySet())
                out.put(e.getKey(), e.getValue().getAsString());
        return out;
    }

    void writeStamp(Map<String, String> values) throws Exception {
        Files.createDirectories(stamp.getParent());
        Files.writeString(stamp, new GsonBuilder().setPrettyPrinting().create().toJson(new TreeMap<>(values)) + "\n");
    }

    List<Path> treeFiles() throws Exception {
        if (!Files.isDirectory(tree)) return List.of();
        try (var files = Files.walk(tree)) {
            return files.filter(f -> f.toString().endsWith(".java")).sorted().toList();
        }
    }

    void sync() throws Exception {
        checkSource();
        Map<String, String> stamped = readStamp(), applied = new TreeMap<>();
        Map<String, Path> paths = patchPaths();
        List<String> unrecorded = new ArrayList<>();
        for (var entry : paths.entrySet()) {
            String rel = entry.getKey();
            String expected = apply(rel, original(rel), text(entry.getValue()));
            Path target = tree.resolve(rel);
            String current = Files.isRegularFile(target) ? text(target) : null;
            if (current != null && !current.equals(expected) && !sha(current).equals(stamped.get(rel))) {
                unrecorded.add(rel);
                continue;
            }
            if (!expected.equals(current)) {
                Files.createDirectories(target.getParent());
                Files.writeString(target, expected, StandardCharsets.UTF_8);
            }
            applied.put(rel, sha(expected));
        }
        for (Path target : treeFiles()) {
            String rel = tree.relativize(target).toString().replace('\\', '/');
            if (paths.containsKey(rel)) continue;
            if (sha(text(target)).equals(stamped.get(rel))) Files.delete(target); // its diff was removed
            else unrecorded.add(rel);
        }
        if (!unrecorded.isEmpty())
            throw fail("Patched Create sources differ from their diffs (edits not recorded):\n  "
                    + String.join("\n  ", unrecorded) + "\nRun: gradlew makeCreatePatches");
        writeStamp(applied);
        System.out.println(applied.size() + " Create member-patch sources in sync");
    }

    /** Self-check of the diff writer: for every tracked patch, a fresh diff applies back to the exact patched file. */
    void roundtrip() throws Exception {
        checkSource();
        int same = 0, checked = 0;
        for (var entry : patchPaths().entrySet()) {
            String rel = entry.getKey(), before = original(rel), stored = text(entry.getValue());
            String patched = apply(rel, before, stored);
            String fresh = UnifiedDiff.diff("a/" + rel, "b/" + rel, before, patched);
            if (!apply(rel, before, fresh).equals(patched)) throw fail(rel + ": Java diff does not reproduce the file");
            if (fresh.equals(stored)) same++;
            checked++;
        }
        System.out.println("PASS: " + checked + " diffs round-trip; " + same + " byte-identical to the stored diff");
    }

    void make() throws Exception {
        checkSource();
        Map<String, Path> paths = patchPaths();
        Map<String, String> written = new TreeMap<>();
        for (Path target : treeFiles()) {
            String rel = tree.relativize(target).toString().replace('\\', '/');
            String current = text(target), before = original(rel);
            Path out = patches.resolve(rel + ".patch");
            // Keep a diff that still reproduces the file, so re-running make never churns the tracked patches.
            boolean keep = false;
            if (Files.isRegularFile(out)) {
                try {
                    keep = apply(rel, before, text(out)).equals(current);
                } catch (IllegalStateException stale) {
                    keep = false;
                }
            }
            if (!keep) {
                Files.createDirectories(out.getParent());
                Files.writeString(out, UnifiedDiff.diff("a/" + rel, "b/" + rel, before, current), StandardCharsets.UTF_8);
                System.out.println("recorded " + rel);
            }
            written.put(rel, sha(current));
        }
        for (var entry : paths.entrySet())
            if (!written.containsKey(entry.getKey())) {
                Files.delete(entry.getValue());
                System.out.println("removed " + entry.getKey());
            }
        writeStamp(written);
    }
}
