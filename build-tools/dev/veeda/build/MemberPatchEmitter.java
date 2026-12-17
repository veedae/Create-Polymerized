package dev.veeda.build;

import com.google.gson.GsonBuilder;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;

/** Compiles source-maintained method changes into deltas, never a replacement Create JAR. */
public final class MemberPatchEmitter {
    private static final String HOOK_PACKAGE = "dev/veeda/createpoly/mixin/";

    public static void main(String[] args) throws Exception {
        Path classes = Path.of(args[1]), output = Path.of(args[2]);
        Files.createDirectories(output);
        // Remove stale generated files only inside this task's verified output directory.
        try (var files = Files.walk(output)) {
            for (Path file : files.sorted(Comparator.reverseOrder()).toList())
                if (!file.equals(output)) Files.delete(file);
        }
        List<Map<String, Object>> patches = new ArrayList<>();
        int methodCount = 0;
        try (ZipFile original = new ZipFile(args[0]); var files = Files.walk(classes)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".class")).sorted().toList()) {
                String path = classes.relativize(file).toString().replace('\\', '/');
                var entry = original.getEntry(path);
                if (entry == null) continue; // Genuinely adapter-owned classes remain ordinary classes.
                if (path.contains("/mixin/")) throw new IllegalStateException("Do not compile original mixins: " + path);
                ClassNode old = read(original.getInputStream(entry).readAllBytes());
                ClassNode updated = read(Files.readAllBytes(file));
                if (!old.superName.equals(updated.superName))
                    throw new IllegalStateException("Superclass changes require a reviewed native hook: " + path);
                ClassNode delta = new ClassNode();
                delta.version = updated.version; delta.access = updated.access;
                delta.name = updated.name; delta.superName = updated.superName;
                delta.interfaces.addAll(updated.interfaces);
                delta.nestMembers = updated.nestMembers;
                delta.innerClasses = updated.innerClasses;
                for (FieldNode field : updated.fields) {
                    FieldNode previous = old.fields.stream().filter(f -> f.name.equals(field.name) && f.desc.equals(field.desc)).findFirst().orElse(null);
                    if (previous == null || previous.access != field.access || !Objects.equals(previous.value, field.value))
                        delta.fields.add(field);
                }
                List<String> methods = new ArrayList<>();
                for (MethodNode method : updated.methods) {
                    MethodNode previous = old.methods.stream().filter(m -> m.name.equals(method.name) && m.desc.equals(method.desc)).findFirst().orElse(null);
                    if (previous == null || !Arrays.equals(canonical(updated.name, method), canonical(updated.name, previous))) {
                        delta.methods.add(method);
                        methods.add(method.name + method.desc);
                    }
                }
                if (delta.methods.isEmpty() && delta.fields.isEmpty() && updated.interfaces.equals(old.interfaces)) continue;
                String hook = "MemberHook" + patches.size();
                String resource = "polymerpatch/members/" + updated.name + ".bin";
                write(output.resolve(resource), bytes(delta));
                write(output.resolve(HOOK_PACKAGE + hook + ".class"), hook(hook, updated.name, updated.access));
                Map<String, Object> patch = new LinkedHashMap<>();
                patch.put("target", updated.name.replace('/', '.'));
                patch.put("hook", hook);
                patch.put("resource", resource);
                patch.put("methods", methods);
                patch.put("fields", delta.fields.stream().map(f -> f.name + ":" + f.desc).toList());
                patches.add(patch);
                methodCount += methods.size();
            }
        }
        String json = new GsonBuilder().setPrettyPrinting().create().toJson(patches) + "\n";
        write(output.resolve("polymerpatch/member-patches.json"), json.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        System.out.println("Adapter member patches: " + patches.size() + " classes, " + methodCount + " methods; no original classes packaged");
    }

    private static ClassNode read(byte[] data) {
        ClassNode node = new ClassNode();
        new ClassReader(data).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return node;
    }

    private static byte[] canonical(String owner, MethodNode method) {
        ClassWriter writer = new ClassWriter(0);
        writer.visit(Opcodes.V25, Opcodes.ACC_PUBLIC, owner, null, "java/lang/Object", null);
        method.accept(writer);
        writer.visitEnd();
        return writer.toByteArray();
    }

    private static byte[] bytes(ClassNode node) {
        // Runtime Mixin recomputes frames after merging these members into the real class.
        ClassWriter writer = new ClassWriter(0); node.accept(writer); return writer.toByteArray();
    }

    private static byte[] hook(String name, String target, int access) {
        ClassWriter writer = new ClassWriter(0);
        int flags = Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT | (access & Opcodes.ACC_INTERFACE);
        writer.visit(Opcodes.V25, flags, HOOK_PACKAGE + name, null, "java/lang/Object", null);
        AnnotationVisitor mixin = writer.visitAnnotation("Lorg/spongepowered/asm/mixin/Mixin;", false);
        AnnotationVisitor targets = mixin.visitArray("targets"); targets.visit(null, target.replace('/', '.')); targets.visitEnd();
        mixin.visit("remap", false); mixin.visit("priority", 900); mixin.visitEnd();
        writer.visitEnd(); return writer.toByteArray();
    }

    private static void write(Path path, byte[] data) throws Exception {
        Files.createDirectories(path.getParent()); Files.write(path, data);
    }
}
