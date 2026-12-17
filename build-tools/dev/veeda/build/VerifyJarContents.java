package dev.veeda.build;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipFile;

/**
 * Shipped jars carry no scripts or executables: no Python sources or bytecode, no native executables or libraries, no
 * shell/batch/PowerShell scripts, and nothing from the local tools/ folder. Arguments: one or more jar paths.
 */
public final class VerifyJarContents {
    private static final List<String> FORBIDDEN = List.of(
            ".py", ".pyc", ".pyo", ".pyd", ".exe", ".dll", ".so", ".dylib", ".bat", ".cmd", ".ps1", ".sh", ".msi", ".com");

    public static void main(String[] args) throws Exception {
        List<String> bad = new ArrayList<>();
        int entries = 0;
        for (String jar : args)
            try (ZipFile zip = new ZipFile(jar)) {
                for (var entry : zip.stream().toList()) {
                    entries++;
                    String name = entry.getName(), lower = name.toLowerCase(Locale.ROOT);
                    if (lower.startsWith("tools/") || lower.contains("/__pycache__/"))
                        bad.add(jar + "!" + name);
                    else
                        for (String suffix : FORBIDDEN)
                            if (lower.endsWith(suffix)) {
                                bad.add(jar + "!" + name);
                                break;
                            }
                }
            }
        if (!bad.isEmpty()) throw new IllegalStateException("FAIL: scripts/executables in shipped jars: " + bad);
        System.out.println("PASS: " + args.length + " jars, " + entries + " entries, no scripts or executables");
    }
}
