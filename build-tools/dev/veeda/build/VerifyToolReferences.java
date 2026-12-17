package dev.veeda.build;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;

/**
 * Local-only: when a tools/ folder exists (it is not part of the repository), fail when a live tool names an adapter
 * class that no longer exists. A top-level tool is live unless tools/tool_status.json lists it as historical. Checked
 * names: fully qualified adapter classes, and simple names of adapter classes that git history shows were removed. A
 * listed tool that became clean fails too, so the list only shrinks honestly. Without tools/ the check passes.
 * Arguments: {@code <project root> <jar>...}.
 */
public final class VerifyToolReferences {
    private static final List<String> SUFFIXES = List.of(".py", ".java", ".ps1");
    private static final Pattern ADAPTER =
            Pattern.compile("com[./]zurrtum[./]create[./]infrastructure[./]polymer[./]([A-Z]\\w+)");
    private static final Pattern SIMPLE = Pattern.compile("\\b((?:Polymer|Native)[A-Z]\\w+)\\b");
    private static final Pattern DECLARED = Pattern.compile("\\b(?:class|interface|enum|record)\\s+(\\w+)");
    private static final Set<String> SKIP =
            Set.of("verify_tool_references.py", "test_verify_tool_references.py", "test_verify_bootstrap_order.py");

    public static void main(String[] args) throws Exception {
        Path root = Path.of(args[0]), tools = root.resolve("tools"), status = tools.resolve("tool_status.json");
        if (!Files.isDirectory(tools) || !Files.isRegularFile(status)) {
            System.out.println("SKIP: no local tools/ folder");
            return;
        }
        Set<String> known = new HashSet<>();
        for (int i = 1; i < args.length; i++)
            try (ZipFile zip = new ZipFile(args[i])) {
                zip.stream().map(e -> e.getName()).filter(n -> n.endsWith(".class")).forEach(n -> {
                    String simple = n.substring(n.lastIndexOf('/') + 1, n.length() - 6);
                    known.add(simple.split("\\$")[0]);
                });
            }
        List<Path> paths;
        try (var files = Files.list(tools)) {
            paths = files.filter(p -> SUFFIXES.stream().anyMatch(s -> p.toString().endsWith(s)))
                    .filter(p -> !SKIP.contains(p.getFileName().toString()))
                    .sorted()
                    .toList();
        }
        Set<String> defined = new HashSet<>();
        for (Path p : paths)
            if (p.toString().endsWith(".java")) {
                String name = p.getFileName().toString();
                defined.add(name.substring(0, name.length() - 5));
                Matcher m = DECLARED.matcher(Files.readString(p, StandardCharsets.UTF_8));
                while (m.find()) defined.add(m.group(1));
            }
        Set<String> removed = removedClasses(root);
        Map<String, List<String>> stale = new TreeMap<>();
        for (Path p : paths) {
            String text = new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
            Set<String> names = new TreeSet<>();
            Matcher a = ADAPTER.matcher(text);
            while (a.find()) names.add(a.group(1));
            Matcher s = SIMPLE.matcher(text);
            while (s.find()) if (removed.contains(s.group(1))) names.add(s.group(1));
            List<String> missing = new ArrayList<>();
            for (String n : names) if (!known.contains(n) && !defined.contains(n)) missing.add(n);
            if (!missing.isEmpty()) stale.put(p.getFileName().toString(), missing);
        }
        JsonObject historical = JsonParser.parseString(Files.readString(status)).getAsJsonObject().getAsJsonObject("historical");
        List<String> failures = new ArrayList<>();
        stale.forEach((name, missing) -> {
            if (!historical.has(name)) failures.add(name + " names missing classes: " + String.join(", ", missing));
        });
        for (var e : historical.entrySet())
            if (e.getValue().getAsString().startsWith("names removed classes") && !stale.containsKey(e.getKey()))
                failures.add(e.getKey() + " is clean now: remove it from tools/tool_status.json");
        if (!failures.isEmpty())
            throw new IllegalStateException("FAIL:\n  " + String.join("\n  ", failures)
                    + "\nRetarget the tool. Mark it historical in tools/tool_status.json only if it no longer has a job.");
        System.out.println("PASS: live tools name only existing classes; " + historical.size() + " tools marked historical");
    }

    /** Every adapter source file git has ever deleted or renamed away. */
    private static Set<String> removedClasses(Path root) throws Exception {
        Process git = new ProcessBuilder(
                        "git", "-C", root.toString(), "log", "--no-renames", "--diff-filter=D", "--name-only",
                        "--format=", "--", "main/java", "patches/java",
                        "dev/java")
                .redirectErrorStream(true)
                .start();
        String output = new String(git.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        if (git.waitFor() != 0) throw new IllegalStateException("git log failed: " + output);
        Set<String> out = new HashSet<>();
        for (String line : output.split("\\R"))
            if (line.endsWith(".java")) {
                String name = line.substring(line.lastIndexOf('/') + 1);
                out.add(name.substring(0, name.length() - 5));
            }
        return out;
    }
}
