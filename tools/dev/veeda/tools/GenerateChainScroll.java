package dev.veeda.tools;

import java.util.List;
import java.util.Map;
import java.util.zip.ZipFile;

/** Static texture-phase bank for Create's RPM-controlled chain UV scroll (16 phases x 16 lengths). */
public final class GenerateChainScroll {
    @SuppressWarnings("unchecked")
    public static void main(String[] args) throws Exception {
        ToolInputs in = ToolInputs.of(args);
        Pix image;
        String modelText;
        try (ZipFile vanilla = new ZipFile(in.minecraftClient.toFile())) {
            image = Pix.read(ToolInputs.entry(vanilla, "assets/minecraft/textures/block/iron_chain.png"));
            modelText = new String(ToolInputs.entry(vanilla, "assets/minecraft/models/block/template_chain.json"));
        }
        if (image.width != 16 || image.height != 16) throw new IllegalStateException("iron_chain is not 16x16");
        for (int phase = 0; phase < 16; phase++) {
            String texture = "block/polymer/chain_scroll/" + phase;
            Pix rolled = image.rollUp(phase);
            rolled.save(in.assets.resolve("textures/" + texture + ".png"));
            for (int row = 0; row < 16; row++)
                for (int x = 0; x < 16; x++)
                    if (rolled.get(x, row) != image.get(x, (row + phase) % 16)) throw new IllegalStateException("roll");
            for (int length = 1; length <= 16; length++) {
                Map<String, Object> definition = (Map<String, Object>) PyJson.parse(modelText);
                definition.put(
                        "textures", ordered("all", "create:" + texture, "particle", "minecraft:block/iron_chain"));
                List<Object> elements = (List<Object>) definition.get("elements");
                for (int index = 0; index < elements.size(); index++) {
                    Map<String, Object> element = (Map<String, Object>) elements.get(index);
                    ((List<Object>) element.get("to")).set(1, (long) length);
                    // Create's renderPart uses U0..3 on the Z plane and U3..6 on the X plane, the opposite of
                    // template_chain.
                    long shift = index == 0 ? 3 : -3;
                    for (Object raw : ((Map<String, Object>) element.get("faces")).values()) {
                        List<Object> uv = (List<Object>) ((Map<String, Object>) raw).get("uv");
                        uv.set(3, (long) length);
                        uv.set(0, add(uv.get(0), shift));
                        uv.set(2, add(uv.get(2), shift));
                    }
                }
                ToolInputs.write(
                        in.assets.resolve("models/block/polymer/chain_scroll/" + phase + "/" + length + ".json"),
                        PyJson.indented(definition) + "\n");
            }
        }
        System.out.println("256 chain phase/length models, 16 scroll textures");
    }

    private static Object add(Object value, long shift) {
        return value instanceof Double d ? (Object) (d + shift) : (Object) (((Number) value).longValue() + shift);
    }

    private static Map<String, Object> ordered(String k1, Object v1, String k2, Object v2) {
        Map<String, Object> map = new java.util.LinkedHashMap<>();
        map.put(k1, v1);
        map.put(k2, v2);
        return map;
    }
}
