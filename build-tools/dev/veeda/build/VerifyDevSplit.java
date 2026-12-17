package dev.veeda.build;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.zip.ZipFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * Verifies the release/development split of the adapter build.
 *
 * <p>Release: contains no development class, entrypoint, resource or development-only string constant, and no release
 * class references a development class. Development: every class and member it references inside the adapter or Create
 * resolves against the release adapter (or the pinned original), so the release jar runs without it and the tools jar
 * runs only beside that adapter. Arguments: {@code <release.jar> <devtools.jar> <original-create.jar>}.
 */
public final class VerifyDevSplit {
    /** Packages resolved by the runtime rather than by these jars. */
    private static final List<String> EXTERNAL = List.of(
            "java/", "javax/", "jdk/", "sun/", "net/minecraft/", "com/mojang/", "net/fabricmc/", "eu/pb4/", "it/unimi/",
            "com/google/", "org/slf4j/", "org/apache/", "org/joml/", "org/spongepowered/", "io/netty/", "com/llamalad7/");

    /** What the check needs from one class file: its constant pool's class/string/member references and members. */
    record Info(String name, String superName, Set<String> members, Set<String> classes, Set<String> strings, Set<List<String>> refs) {}

    static Info read(byte[] data) {
        ClassReader reader = new ClassReader(data);
        ClassNode node = new ClassNode();
        reader.accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        Set<String> members = new HashSet<>();
        for (FieldNode f : node.fields) members.add(f.name + " " + f.desc);
        for (MethodNode m : node.methods) members.add(m.name + " " + m.desc);
        Set<String> classes = new HashSet<>(), strings = new HashSet<>();
        Set<List<String>> refs = new HashSet<>();
        // Walk the constant pool like the class-file reader it replaces: CONSTANT_Class, String and Field/Method refs.
        char[] buffer = new char[reader.getMaxStringLength()];
        for (int i = 1; i < reader.getItemCount(); i++) {
            int offset = reader.getItem(i);
            if (offset == 0) continue;
            int tag = reader.readByte(offset - 1);
            switch (tag) {
                case 7 -> classes.add(reader.readUTF8(offset, buffer));
                case 8 -> strings.add(reader.readUTF8(offset, buffer));
                case 9, 10, 11 -> {
                    String owner = reader.readClass(offset, buffer);
                    int nameAndType = reader.getItem(reader.readUnsignedShort(offset + 2));
                    refs.add(List.of(
                            owner, reader.readUTF8(nameAndType, buffer), reader.readUTF8(nameAndType + 2, buffer)));
                }
                default -> {}
            }
        }
        return new Info(node.name, node.superName, members, classes, strings, refs);
    }

    static Map<String, Info> classes(String jar) throws Exception {
        Map<String, Info> out = new HashMap<>();
        try (ZipFile zip = new ZipFile(jar)) {
            for (var entry : zip.stream().toList())
                if (entry.getName().endsWith(".class")) {
                    Info info = read(zip.getInputStream(entry).readAllBytes());
                    out.put(info.name(), info);
                }
        }
        return out;
    }

    public static void main(String[] args) throws Exception {
        Map<String, Info> release = classes(args[0]), dev = classes(args[1]), original = classes(args[2]);
        Set<String> releaseNames, devNames;
        JsonObject releaseMeta, devMeta;
        try (ZipFile r = new ZipFile(args[0]);
                ZipFile d = new ZipFile(args[1])) {
            releaseNames = VerifyAdapterArtifact.names(r);
            devNames = VerifyAdapterArtifact.names(d);
            releaseMeta = VerifyAdapterArtifact.json(r, "fabric.mod.json").getAsJsonObject();
            devMeta = VerifyAdapterArtifact.json(d, "fabric.mod.json").getAsJsonObject();
        }
        check(!dev.isEmpty(), "Development jar has no classes");
        check(intersect(dev.keySet(), release.keySet()).isEmpty(), "Dev classes in release: " + intersect(dev.keySet(), release.keySet()));
        check(intersect(dev.keySet(), original.keySet()).isEmpty(), "Dev classes in Create: " + intersect(dev.keySet(), original.keySet()));
        for (String entrypoint : entrypoints(releaseMeta))
            check(release.containsKey(entrypoint.replace('.', '/')), "Release entrypoint missing: " + entrypoint);
        check(releaseMeta.get("id").getAsString().equals("createpoly")
                && devMeta.get("id").getAsString().equals("createpoly_dev"), "mod ids");
        Set<String> devResources = new TreeSet<>();
        for (String n : devNames)
            if (!n.endsWith(".class") && !n.endsWith("/") && !n.startsWith("META-INF/")
                    && !n.equals("fabric.mod.json") && !n.equals("LICENSE")) devResources.add(n);
        check(intersect(devResources, releaseNames).isEmpty(), "Dev resources in release: " + intersect(devResources, releaseNames));
        for (Info info : release.values()) {
            Set<String> leaked = intersect(info.classes(), dev.keySet());
            check(leaked.isEmpty(), "Release class references development code: " + info.name() + " " + leaked);
        }
        Set<String> releaseStrings = new HashSet<>();
        for (Info info : release.values()) releaseStrings.addAll(info.strings());
        // Sentences (chat/command text), not shared technical constants such as asset paths, JSON or component ids.
        Set<String> devStrings = new HashSet<>();
        for (Info info : dev.values())
            for (String s : info.strings())
                if (s.length() >= 12 && s.strip().contains(" ") && !s.stripLeading().startsWith("{")
                        && !s.stripLeading().startsWith("[")) devStrings.add(s);
        Set<String> leakedStrings = intersect(devStrings, releaseStrings);
        check(leakedStrings.isEmpty(), "Development-only text still ships in release: " + leakedStrings);

        Map<String, Info> known = new HashMap<>(original);
        known.putAll(release);
        known.putAll(dev);
        List<String> unresolved = new ArrayList<>();
        int checked = 0;
        for (Info info : dev.values()) {
            for (String owner : info.classes()) {
                String base = owner.replaceFirst("^\\[+", "");
                if (base.startsWith("L") && base.endsWith(";")) base = base.substring(1, base.length() - 1);
                if (base.startsWith("com/zurrtum/create/") && !known.containsKey(base))
                    unresolved.add(info.name() + " -> " + base);
            }
            for (List<String> ref : info.refs()) {
                String owner = ref.get(0);
                if (owner.startsWith("[")) continue;
                if (owner.startsWith("com/zurrtum/create/") || dev.containsKey(owner)) {
                    checked++;
                    if (!declares(known, owner, ref.get(1), ref.get(2)))
                        unresolved.add(info.name() + " -> " + owner + "." + ref.get(1) + ref.get(2));
                }
            }
        }
        check(unresolved.isEmpty(), "Unresolved development references: " + unresolved);
        for (String entrypoint : entrypoints(devMeta))
            check(dev.containsKey(entrypoint.replace('.', '/')), "Development entrypoint missing: " + entrypoint);
        check(devMeta.getAsJsonObject("depends").has("createpoly")
                && devMeta.getAsJsonObject("depends").get("createpoly").getAsString()
                        .equals(releaseMeta.get("version").getAsString()), "Dev tools must depend on the exact adapter version");
        check(devMeta.get("environment").getAsString().equals("server"), "Dev tools environment must be server");
        System.out.println("PASS: " + dev.size() + " development classes excluded from " + release.size()
                + " release classes; " + devStrings.size() + " development strings absent from release; " + checked
                + " adapter/Create member references resolve; tools depend on adapter "
                + releaseMeta.get("version").getAsString());
    }

    static boolean declares(Map<String, Info> known, String owner, String name, String descriptor) {
        Set<String> seen = new HashSet<>();
        while (owner != null && seen.add(owner)) {
            Info info = known.get(owner);
            if (info == null) {
                for (String prefix : EXTERNAL) if (owner.startsWith(prefix)) return true; // inherited from the runtime
                return false;
            }
            if (info.members().contains(name + " " + descriptor)) return true;
            owner = info.superName();
        }
        return false;
    }

    static List<String> entrypoints(JsonObject meta) {
        List<String> out = new ArrayList<>();
        for (var group : meta.getAsJsonObject("entrypoints").entrySet())
            for (JsonElement e : group.getValue().getAsJsonArray())
                out.add(e.isJsonPrimitive() ? e.getAsString() : e.getAsJsonObject().get("value").getAsString());
        return out;
    }

    static <T> Set<T> intersect(Set<T> a, Set<T> b) {
        Set<T> out = new TreeSet<>();
        for (T t : a) if (b.contains(t)) out.add(t);
        return out;
    }

    static void check(boolean condition, String message) {
        if (!condition) throw new IllegalStateException("FAIL: " + message);
    }

    @SuppressWarnings("unused")
    private static final int ASM = Opcodes.ASM9;
}
