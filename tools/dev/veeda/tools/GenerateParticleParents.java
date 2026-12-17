package dev.veeda.tools;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import java.util.zip.ZipFile;

/** Texture metadata of the vanilla parent models that Create and adapter models use (polymer/particle_model_parents.json). */
public final class GenerateParticleParents {
    public static void main(String[] args) throws Exception {
        ToolInputs in = ToolInputs.of(args);
        Path createAssets = in.createClient().resolve("resources/assets/create");
        Set<String> parents = new TreeSet<>();
        List<Path> models = new ArrayList<>();
        for (Path dir : List.of(createAssets.resolve("models"), in.assets.resolve("models")))
            try (Stream<Path> walk = Files.walk(dir)) {
                walk.filter(p -> p.toString().endsWith(".json")).forEach(models::add);
            }
        for (Path model : models) {
            Object parent = map(read(model)).get("parent");
            vanilla(parents, parent instanceof String s ? s : "");
        }
        // Some source variants delegate directly to vanilla models (e.g. the lectern).
        try (Stream<Path> list = Files.list(createAssets.resolve("blockstates"))) {
            for (Path blockstate :
                    list.filter(p -> p.toString().endsWith(".json")).toList())
                blockstateModels(parents, read(blockstate));
        }
        Map<String, Object> metadata = new LinkedHashMap<>();
        try (ZipFile vanilla = new ZipFile(in.minecraftClient.toFile())) {
            Deque<String> queue = new ArrayDeque<>(parents);
            while (!queue.isEmpty()) {
                String name = queue.pop();
                if (metadata.containsKey(name)) continue;
                String path = "assets/minecraft/models/" + name.split(":", 2)[1] + ".json";
                if (vanilla.getEntry(path) == null) {
                    metadata.put(name, new LinkedHashMap<>());
                    continue;
                }
                Map<String, Object> data = map(ToolInputs.json(vanilla, path));
                Map<String, Object> kept = new LinkedHashMap<>();
                for (String key : List.of("parent", "textures"))
                    if (data.containsKey(key)) kept.put(key, data.get(key));
                metadata.put(name, kept);
                if (data.get("parent") instanceof String p) queue.push(p.contains(":") ? p : "minecraft:" + p);
            }
        }
        ToolInputs.write(in.assets.resolve("polymer/particle_model_parents.json"), PyJson.compact(metadata, true));
        System.out.println("Extracted texture metadata for " + metadata.size() + " vanilla parent models.");
    }

    private static void vanilla(Set<String> parents, String value) {
        if (!value.isEmpty() && (value.startsWith("minecraft:") || !value.contains(":")))
            parents.add(value.contains(":") ? value : "minecraft:" + value);
    }

    private static void blockstateModels(Set<String> parents, Object node) {
        if (node instanceof Map<?, ?> m) {
            if (m.get("model") instanceof String s) vanilla(parents, s);
            for (Object value : m.values()) blockstateModels(parents, value);
        } else if (node instanceof List<?> l) for (Object value : l) blockstateModels(parents, value);
    }

    private static Object read(Path path) throws Exception {
        return PyJson.parse(Files.readString(path, StandardCharsets.UTF_8));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object value) {
        return (Map<String, Object>) value;
    }
}
