package dev.veeda.tools;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Create GUI icons as native-dialog text glyphs (textures/font/dialog_icon_*.png and font/dialog_icon_*.json). */
public final class GenerateDialogIcons {
    static final List<String> NAMES = List.of(
            "confirm",
            "config_save",
            "config_discard",
            "dont_replace",
            "replace_solid",
            "replace_any",
            "replace_empty",
            "skip_missing",
            "skip_block_entities",
            "send_and_receive",
            "send_only",
            "add",
            "trash",
            "refresh",
            "config_reset",
            "config_back",
            "config_prev",
            "config_next",
            "play",
            "pause",
            "stop",
            "mtd_close");

    public static void main(String[] args) throws Exception {
        ToolInputs in = ToolInputs.of(args);
        var client = in.createClient();
        Map<String, int[]> positions = AllIconsPositions.read(client, "[A-Z][A-Z0-9_]*");
        Pix atlas = Pix.read(client.resolve("resources/assets/create/textures/gui/icons.png"));
        for (String name : NAMES) {
            int[] p = positions.get("I_" + name.toUpperCase());
            Pix image = atlas.crop(p[0], p[1], p[0] + 16, p[1] + 16);
            if (image.isEmpty()) throw new IllegalStateException("Empty original icon: " + name);
            image.save(in.assets.resolve("textures/font/dialog_icon_" + name + ".png"));
            Map<String, Object> provider = new LinkedHashMap<>();
            provider.put("type", "bitmap");
            provider.put("file", "create:font/dialog_icon_" + name + ".png");
            provider.put("height", 16L);
            provider.put("ascent", 12L);
            provider.put("chars", List.of(""));
            ToolInputs.write(
                    in.assets.resolve("font/dialog_icon_" + name + ".json"),
                    PyJson.compact(Map.of("providers", List.of(provider))));
        }
        System.out.println("Generated " + NAMES.size() + " source GUI icon fonts for native dialogs.");
    }
}
