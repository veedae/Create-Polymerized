package dev.veeda.build;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.zip.ZipFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

/**
 * Static startup-order inventory for the release adapter jar.
 *
 * <p>Walks the jar's bytecode from the two real startup roots, in linear instruction order: the Create tail hook
 * (PolymerPatchCreate.register), then each metadata main entrypoint's onInitialize. It lists every call site of a
 * registration or model allocation API together with the method handle it passes.
 *
 * <p>What it proves: the registration call sites and their relative order are unchanged between two jars, after the
 * declared owner moves (owner map). What it does not prove: runtime branches, loop counts and allocation results.
 * Linear order is not execution order inside a branch. Each method body is listed once, at first reach, so a repeated
 * helper call does not repeat its call sites (do not wrap event registration in shared helpers). Pair it with a
 * runtime comparison of startup log counts and the generated pack.
 *
 * <pre>
 *   VerifyBootstrapOrder JAR --out order.json
 *   VerifyBootstrapOrder JAR --baseline order.json [--owner-map map.json]
 * </pre>
 *
 * The owner map is {"old/internal/Owner": "new/internal/Owner"}, or per method {"old/Owner.member":
 * "new/Owner.member"}. Method keys win over class keys. A key "old/Owner.method => lambda@old/Owner" moves one
 * registration's lambda by its call site. Lambda names carry compiler numbering, so they compare as
 * "lambda@&lt;owner&gt;".
 */
public final class VerifyBootstrapOrder {
    static final List<String> ADAPTER_PREFIXES =
            List.of("com/zurrtum/create/infrastructure/polymer/", "dev/veeda/createpoly/");
    static final String[] TAIL_ROOT = {"dev/veeda/createpoly/PolymerPatchCreate", "register", "()V"};

    /** owner.method call sites that register or allocate startup state. */
    static final Set<String> SINKS = Set.of(
            "net/fabricmc/fabric/api/event/Event.register",
            "net/fabricmc/fabric/api/event/Event.addPhaseOrdering",
            "eu/pb4/polymer/resourcepack/api/PolymerResourcePackUtils.addModAssets",
            "eu/pb4/polymer/resourcepack/api/PolymerResourcePackUtils.markAsRequired",
            "eu/pb4/polymer/core/api/block/PolymerBlock.registerOverlay",
            "eu/pb4/polymer/core/api/item/PolymerItem.registerOverlay",
            "eu/pb4/polymer/core/api/entity/PolymerEntityUtils.registerOverlay",
            "eu/pb4/polymer/core/api/block/PolymerBlockUtils.registerBlockEntity",
            "eu/pb4/polymer/virtualentity/api/BlockWithElementHolder.registerOverlay",
            "eu/pb4/polymer/blocks/api/PolymerBlockResourceUtils.requestBlock",
            "eu/pb4/polymer/blocks/api/PolymerBlockResourceUtils.requestEmpty",
            "eu/pb4/polymer/blocks/api/BlockResourceCreator.requestBlock",
            "eu/pb4/polymer/blocks/api/BlockResourceCreator.requestEmpty",
            // Helpers that wrap Event.register: every caller's own position matters.
            "com/zurrtum/create/infrastructure/polymer/AdapterInteractions.useBlock",
            "com/zurrtum/create/infrastructure/polymer/AdapterInteractions.useItem",
            "com/zurrtum/create/infrastructure/polymer/AdapterInteractions.attackBlock",
            "com/zurrtum/create/infrastructure/polymer/AdapterInteractions.useEntity",
            "com/zurrtum/create/infrastructure/polymer/AdapterInteractions.attackEntity");

    static boolean adapter(String owner) {
        for (String prefix : ADAPTER_PREFIXES) if (owner.startsWith(prefix)) return true;
        return false;
    }

    record Event(String sink, String descriptor, String handle, String site) {}

    private final Map<String, Map<String, MethodNode>> classes = new HashMap<>();
    private final List<Event> events = new ArrayList<>();
    private final Set<String> seen = new HashSet<>(), initialized = new HashSet<>();

    void load(ZipFile jar) throws Exception {
        for (var entry : jar.stream().toList()) {
            String name = entry.getName();
            if (!name.endsWith(".class") || !adapter(name)) continue;
            ClassNode node = new ClassNode();
            new ClassReader(jar.getInputStream(entry).readAllBytes()).accept(node, ClassReader.SKIP_FRAMES);
            Map<String, MethodNode> methods = new HashMap<>();
            for (MethodNode m : node.methods) methods.put(m.name + m.desc, m);
            classes.put(node.name, methods);
        }
    }

    void initialize(String owner) {
        if (!initialized.add(owner)) return;
        if (classes.containsKey(owner)) expand(owner, "<clinit>", "()V");
    }

    void expand(String owner, String name, String descriptor) {
        String key = owner + "." + name + descriptor;
        if (seen.contains(key)) return;
        Map<String, MethodNode> methods = classes.get(owner);
        MethodNode method = methods == null ? null : methods.get(name + descriptor);
        if (method == null) return;
        seen.add(key);
        List<String[]> pending = new ArrayList<>();
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof TypeInsnNode type && insn.getOpcode() == Opcodes.NEW) {
                initialize(type.desc);
                if (adapter(type.desc)) pending = List.<String[]>of(new String[] {type.desc, "<new>"});
                continue;
            }
            if (insn instanceof InvokeDynamicInsnNode indy) {
                List<String[]> handles = new ArrayList<>();
                for (Object arg : indy.bsmArgs)
                    if (arg instanceof Handle handle) handles.add(new String[] {handle.getOwner(), handle.getName()});
                if (!handles.isEmpty()) pending = handles;
                continue;
            }
            if (!(insn instanceof MethodInsnNode call)) continue;
            String sink = call.owner + "." + call.name;
            if (SINKS.contains(sink)) {
                events.add(new Event(sink, call.desc, label(pending), owner + "." + name));
                pending = new ArrayList<>();
            } else if (adapter(call.owner)) {
                initialize(call.owner);
                expand(call.owner, call.name, call.desc);
            } else if (!call.name.equals("<init>")) pending = new ArrayList<>();
        }
    }

    static String label(List<String[]> handles) {
        if (handles.isEmpty()) return null;
        String[] last = handles.get(handles.size() - 1);
        if (last[1].equals("<new>")) return "new@" + last[0];
        return last[1].startsWith("lambda$") ? "lambda@" + last[0] : last[0] + "." + last[1];
    }

    static String renamed(String value, Map<String, String> ownerMap) {
        if (value == null) return null;
        if (ownerMap.containsKey(value)) return ownerMap.get(value);
        int at = value.indexOf('@');
        String prefix = at >= 0 ? value.substring(0, at + 1) : "";
        String body = value.substring(prefix.length());
        String owner = body.contains(".") ? body.substring(0, body.lastIndexOf('.')) : body;
        if (!prefix.isEmpty()) owner = body;
        if (ownerMap.containsKey(owner)) body = ownerMap.get(owner) + body.substring(owner.length());
        return prefix + body;
    }

    static List<List<String>> comparable(List<Event> events, Map<String, String> ownerMap) {
        List<List<String>> out = new ArrayList<>();
        for (Event e : events) {
            String handle = ownerMap.getOrDefault(e.site() + " => " + e.handle(), renamed(e.handle(), ownerMap));
            out.add(java.util.Arrays.asList(e.sink(), e.descriptor(), handle));
        }
        return out;
    }

    public static void main(String[] args) throws Exception {
        Path jar = Path.of(args[0]);
        Path out = null, baseline = null, ownerMapPath = null;
        for (int i = 1; i < args.length; i++)
            switch (args[i]) {
                case "--out" -> out = Path.of(args[++i]);
                case "--baseline" -> baseline = Path.of(args[++i]);
                case "--owner-map" -> ownerMapPath = Path.of(args[++i]);
                default -> throw new IllegalArgumentException("Unknown argument " + args[i]);
            }
        VerifyBootstrapOrder walker = new VerifyBootstrapOrder();
        JsonArray entrypoints;
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            walker.load(zip);
            entrypoints = VerifyAdapterArtifact.json(zip, "fabric.mod.json")
                    .getAsJsonObject()
                    .getAsJsonObject("entrypoints")
                    .getAsJsonArray("main");
        }
        walker.initialize(TAIL_ROOT[0]);
        walker.expand(TAIL_ROOT[0], TAIL_ROOT[1], TAIL_ROOT[2]);
        for (JsonElement entry : entrypoints) {
            String value = entry.isJsonPrimitive()
                    ? entry.getAsString()
                    : entry.getAsJsonObject().get("value").getAsString();
            String owner = value.replace('.', '/');
            walker.initialize(owner);
            walker.expand(owner, "onInitialize", "()V");
        }
        System.out.println(walker.classes.size() + " classes parsed, " + walker.seen.size() + " methods walked, "
                + walker.events.size() + " call sites");
        if (out != null) {
            JsonObject result = new JsonObject();
            result.add("entrypoints", entrypoints);
            result.addProperty("event_count", walker.events.size());
            JsonArray list = new JsonArray();
            for (Event e : walker.events) {
                JsonObject o = new JsonObject();
                o.addProperty("sink", e.sink());
                o.addProperty("descriptor", e.descriptor());
                o.addProperty("handle", e.handle());
                o.addProperty("site", e.site());
                list.add(o);
            }
            result.add("events", list);
            result.addProperty("walked_methods", new TreeSet<>(walker.seen).size());
            Files.writeString(out, new GsonBuilder().setPrettyPrinting().serializeNulls().create().toJson(result) + "\n");
        }
        if (baseline == null) return;
        JsonObject base = JsonParser.parseString(Files.readString(baseline)).getAsJsonObject();
        Map<String, String> ownerMap = new HashMap<>();
        if (ownerMapPath != null)
            for (var e : JsonParser.parseString(Files.readString(ownerMapPath)).getAsJsonObject().entrySet())
                ownerMap.put(e.getKey(), e.getValue().getAsString());
        List<Event> old = new ArrayList<>();
        for (JsonElement raw : base.getAsJsonArray("events")) {
            JsonObject o = raw.getAsJsonObject();
            old.add(new Event(
                    o.get("sink").getAsString(),
                    o.get("descriptor").getAsString(),
                    o.get("handle").isJsonNull() ? null : o.get("handle").getAsString(),
                    o.get("site").getAsString()));
        }
        List<List<String>> a = comparable(old, ownerMap), b = comparable(walker.events, Map.of());
        if (a.equals(b)) {
            System.out.println("PASS: " + b.size() + " registration call sites in the same order");
            return;
        }
        int first = 0;
        while (first < Math.min(a.size(), b.size()) && a.get(first).equals(b.get(first))) first++;
        throw new IllegalStateException("FAIL: baseline " + a.size() + " call sites, current " + b.size()
                + "; first difference at " + first + "\n baseline: " + (first < a.size() ? a.get(first) : null)
                + "\n current:  " + (first < b.size() ? b.get(first) : null)
                + "\nIf the change is deliberate, recheck the composed pack, then refresh with: gradlew"
                + " writeBootstrapOrder");
    }
}
