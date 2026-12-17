package dev.veeda.build;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.zip.ZipFile;

/**
 * Rejects fork packaging and validates every member delta/hook and the original dependency.
 * Arguments: {@code <adapter.jar> <original-create.jar> <project root>}.
 */
public final class VerifyAdapterArtifact {
    /** Exact, so a broken emitter can't drop patches quietly. Change it only when a commit converts or adds one. */
    private static final int MEMBER_DELTAS = 28;

    public static void main(String[] args) throws Exception {
        JsonObject extraction = JsonParser.parseString(
                        Files.readString(Path.of(args[2], "build-config/extraction.json")))
                .getAsJsonObject();
        try (ZipFile adapter = new ZipFile(args[0]);
                ZipFile original = new ZipFile(args[1])) {
            Set<String> own = names(adapter), base = names(original);
            List<String> overlap = new ArrayList<>();
            for (String n : own) if (n.endsWith(".class") && base.contains(n)) overlap.add(n);
            check(overlap.isEmpty(), "Duplicated Create classes: " + overlap);
            JsonObject meta = json(adapter, "fabric.mod.json").getAsJsonObject();
            check(meta.get("id").getAsString().equals("createpoly"), "mod id");
            check(meta.get("environment").getAsString().equals("server"), "environment must be server");
            check(meta.getAsJsonObject("depends").has("create")
                            && meta.getAsJsonObject("depends").get("create").getAsString().startsWith("="),
                    "Create dependency must pin one exact version");
            check(!meta.getAsJsonObject("entrypoints").has("client"), "client entrypoint");
            for (String n : own)
                check(!n.endsWith(".class")
                                || !(n.startsWith("net/minecraft/") || n.startsWith("com/zurrtum/create/client/")),
                        "Client or Minecraft class packaged: " + n);
            JsonArray patches = json(adapter, "polymerpatch/member-patches.json").getAsJsonArray();
            check(patches.size() == MEMBER_DELTAS,
                    "Expected " + MEMBER_DELTAS + " member deltas, found " + patches.size());
            for (JsonElement raw : patches) {
                JsonObject patch = raw.getAsJsonObject();
                String target = patch.get("target").getAsString().replace('.', '/') + ".class";
                String resource = patch.get("resource").getAsString();
                check(base.contains(target), "Patch target missing from original: " + target);
                check(own.contains(resource) && resource.endsWith(".bin"), "Patch resource missing: " + resource);
                check(own.contains("dev/veeda/createpoly/mixin/" + patch.get("hook").getAsString() + ".class"),
                        "Patch hook missing: " + patch.get("hook"));
                check(!patch.getAsJsonArray("methods").isEmpty() || !patch.getAsJsonArray("fields").isEmpty(),
                        "Empty patch: " + target);
            }
            // An adapter frame on this path makes the native packet fence drop real tracker packets for native players.
            byte[] needle = "onEntityPacketSent".getBytes(StandardCharsets.UTF_8);
            List<String> forwarding = new ArrayList<>();
            for (String n : own)
                if (n.endsWith(".class") && contains(adapter.getInputStream(adapter.getEntry(n)).readAllBytes(), needle))
                    forwarding.add(n);
            check(forwarding.isEmpty(), "Adapter classes forward entity packets: " + forwarding);
            for (JsonElement nested : meta.getAsJsonArray("jars")) {
                String file = nested.getAsJsonObject().get("file").getAsString();
                check(own.contains(file), "Nested jar missing: " + file);
                check(!file.substring(file.lastIndexOf('/') + 1).startsWith("create"), "Create jar nested: " + file);
            }
            String sha = HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(Path.of(args[1]))));
            check(sha.equals(extraction.get("original_sha256").getAsString()), "Original Create checksum mismatch");
            System.out.println("PASS: independent adapter; " + patches.size()
                    + " member deltas; zero duplicated Create classes; no client code; pinned original checksum");
        }
    }

    static Set<String> names(ZipFile zip) {
        Set<String> out = new TreeSet<>();
        zip.stream().forEach(e -> out.add(e.getName()));
        return out;
    }

    static JsonElement json(ZipFile zip, String name) throws Exception {
        var entry = zip.getEntry(name);
        check(entry != null, "Missing " + name);
        return JsonParser.parseString(new String(zip.getInputStream(entry).readAllBytes(), StandardCharsets.UTF_8));
    }

    static boolean contains(byte[] data, byte[] needle) {
        outer:
        for (int i = 0; i + needle.length <= data.length; i++) {
            for (int j = 0; j < needle.length; j++) if (data[i + j] != needle[j]) continue outer;
            return true;
        }
        return false;
    }

    static void check(boolean condition, String message) {
        if (!condition) throw new IllegalStateException("FAIL: " + message);
    }
}
