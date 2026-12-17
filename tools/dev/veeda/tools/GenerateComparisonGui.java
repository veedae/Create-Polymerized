package dev.veeda.tools;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Create GUI art re-laid around vanilla slots: toolbox, list filter and linked controller panels, their slot patches
 * and buttons, value-box hover models, track preview models and the RPM board frame.
 */
public final class GenerateComparisonGui {
    private final Path assets;

    private GenerateComparisonGui(Path assets) {
        this.assets = assets;
    }

    public static void main(String[] args) throws Exception {
        ToolInputs in = ToolInputs.of(args);
        Path client = in.createClient();
        Path gui = client.resolve("resources/assets/create/textures/gui");
        new GenerateComparisonGui(in.assets).run(client, gui);
        System.out.println("Generated Toolbox, Filter, Linked Controller and RPM board art.");
    }

    private void run(Path client, Path gui) throws Exception {
        Pix player = Pix.read(gui.resolve("player_inventory.png"));
        Pix toolbox = Pix.read(gui.resolve("toolbox.png"));
        Pix filters = Pix.read(gui.resolve("filters.png"));
        Pix curiosities = Pix.read(gui.resolve("curiosities_2.png"));
        Pix icons = Pix.read(gui.resolve("icons.png"));
        Pix value = Pix.read(gui.resolve("value_settings.png"));
        Map<String, int[]> positions = AllIconsPositions.read(client, "(?:I_|VALUE_BOX_)\\w+");

        for (int pixels : new int[] {4, 6}) {
            int[] p = positions.get("VALUE_BOX_HOVER_" + pixels + "PX");
            double x = p[0], y = p[1];
            save(
                    "models/block/polymer/control_hover_" + pixels + ".json",
                    map(
                            "ambientocclusion", false,
                            "textures", map("icon", "create:gui/icons"),
                            "elements",
                                    List.of(map(
                                            "from",
                                            List.of(0L, 0L, 0L),
                                            "to",
                                            List.of(16L, 16L, 0L),
                                            "shade",
                                            false,
                                            "faces",
                                            map(
                                                    "north",
                                                            map(
                                                                    "texture",
                                                                    "#icon",
                                                                    "uv",
                                                                    List.of(
                                                                            x / 16,
                                                                            (y + 16) / 16,
                                                                            (x + 16) / 16,
                                                                            y / 16)),
                                                    "south",
                                                            map(
                                                                    "texture",
                                                                    "#icon",
                                                                    "uv",
                                                                    List.of(
                                                                            (x + 16) / 16,
                                                                            (y + 16) / 16,
                                                                            x / 16,
                                                                            y / 16)))))));
        }
        String[][] labels = {
            {"confirm", "I_CONFIRM"},
            {"trash", "I_TRASH"},
            {"toolbox", "I_TOOLBOX"},
            {"whitelist", "I_WHITELIST"},
            {"blacklist", "I_BLACKLIST"},
            {"respect_nbt", "I_RESPECT_NBT"},
            {"ignore_nbt", "I_IGNORE_NBT"}
        };
        for (String[] label : labels) {
            int[] p = positions.get(label[1]);
            item(label[0], icons.crop(p[0], p[1], p[0] + 16, p[1] + 16), 1L);
        }

        toolboxRing(toolbox, player);
        Pix.filled(16, 16, Pix.rgba(255, 255, 255, 255))
                .save(assets.resolve("textures/item/ui/track_preview_white.png"));
        for (Object[] track : new Object[][] {{"track_preview_line", false}, {"track_hint", true}}) {
            String name = (String) track[0];
            boolean flat = (Boolean) track[1];
            Map<String, Object> faces = new LinkedHashMap<>();
            for (String side : flat ? List.of("up", "down") : List.of("up", "down", "north", "south", "west", "east"))
                faces.put(side, map("texture", "#color", "tintindex", 0L));
            save(
                    "models/item/ui/" + name + ".json",
                    map(
                            "ambientocclusion", false,
                            "textures",
                                    map(
                                            "color",
                                            flat
                                                    ? "create:special/thin_checkerboard"
                                                    : "create:item/ui/track_preview_white"),
                            "elements",
                                    List.of(map(
                                            "from",
                                            List.of(0L, 0L, 0L),
                                            "to",
                                            List.of(16L, flat ? 0L : 16L, 16L),
                                            "shade",
                                            false,
                                            "faces",
                                            faces))));
            save(
                    "items/ui/" + name + ".json",
                    map(
                            "model",
                            map(
                                    "type",
                                    "minecraft:model",
                                    "model",
                                    "create:item/ui/" + name,
                                    "tints",
                                    List.of(map("type", "minecraft:custom_model_data", "index", 0L, "default", (long)
                                            0xFFFFFF)))));
        }
        filterLayout(filters, player, icons, positions, Pix.read(gui.resolve("widgets.png")));
        List<Integer> groups = new ArrayList<>();
        for (int r : new int[] {0, 1}) for (int c : new int[] {0, 1, 3, 4, 6, 7}) groups.add(r * 9 + c);
        panel("linked_controller", curiosities.crop(0, 0, 179, 109), player, 3, groups);

        // Brass frame and dark panel drawn behind the native RPM sliders.
        Pix board = new Pix(256, 84);
        board.fillRect(0, 14, 255, 75, value.get(80, 9));
        for (int y : new int[] {14, 73}) board.paste(value.crop(0, y == 14 ? 24 : 27, 256, y == 14 ? 27 : 30), 0, y);
        for (int y = 17; y < 73; y += 4) {
            board.paste(value.crop(65, 14, 68, 18), 0, y);
            board.paste(value.crop(71, 14, 74, 18), 253, y);
        }
        int[][][] corners = {
            {{0, 14}, {65, 9, 69, 13}},
            {{252, 14}, {70, 9, 74, 13}},
            {{0, 72}, {65, 19, 69, 23}},
            {{252, 72}, {70, 19, 74, 23}}
        };
        for (int[][] c : corners) board.paste(value.crop(c[1][0], c[1][1], c[1][2], c[1][3]), c[0][0], c[0][1]);
        font("value_board", board, -128, -129L, 8);
    }

    private void toolboxRing(Pix toolbox, Pix player) throws Exception {
        // ToolboxScreen at 1:1 over a 9x6 chest: canvas origin = window (-3, -16).
        int ox = -3, oy = -16;
        Pix image = new Pix(188, 121 + 108 - oy);
        image.paste(toolbox.crop(0, 0, 188, 171), 0, 0);
        image.fillRect(0, 121 - oy, 2, 171 - 1, 0);
        image.alphaComposite(player.crop(0, 0, 176, 108), -ox, 121 - oy);
        font("toolbox", image, -8 + ox, null, 13 - oy);
        item("toolbox_patch_0", new Pix(16, 16), 1L);
        save(
                "items/ui/gui_toolbox_patch_0.json",
                map(
                        "oversized_in_gui",
                        true,
                        "model",
                        map("type", "minecraft:model", "model", "create:item/ui/gui_toolbox_patch_0")));
    }

    @SuppressWarnings("unchecked")
    private void filterLayout(Pix filters, Pix player, Pix icons, Map<String, int[]> positions, Pix widgets)
            throws Exception {
        // FilterScreen at 1:1 over a 9x5 chest: canvas origin = window (-15, -7).
        int ox = -15, oy = -7;
        Pix image = new Pix(214, 103 + 108 - oy);
        Pix source = filters.crop(0, 0, 214, 99);
        // Reset and Confirm sit on chest slots 34 and 35; the baked divider and Confirm icon are cleared.
        int bar = source.get(120, 88);
        source.fillRect(175, 70, 176, 96, bar);
        source.fillRect(182, 75, 198, 92, bar);
        image.paste(source, 0, 0);
        image.fillRect(-ox, 99, 175 - ox, 103 - oy - 1, player.get(90, 8));
        image.alphaComposite(player.crop(0, 0, 176, 108), -ox, 103 - oy);
        font("filter", image, -8 + ox, null, 13 - oy);
        item("filter_patch_20", new Pix(16, 16), 1L);
        Object[][] buttons = {
            {"blacklist", 18, 75, 27, "I_BLACKLIST"}, {"whitelist", 36, 75, 28, "I_WHITELIST"},
            {"respect_nbt", 60, 75, 29, "I_RESPECT_NBT"}, {"ignore_nbt", 78, 75, 30, "I_IGNORE_NBT"},
            {"trash", 149, 99 - 24, 34, "I_TRASH"}, {"confirm", 167, 99 - 24, 35, "I_CONFIRM"}
        };
        for (Object[] b : buttons) {
            String name = (String) b[0];
            int x = (Integer) b[1] + ox, y = (Integer) b[2] + oy, slot = (Integer) b[3];
            int sx = 8 + slot % 9 * 18, sy = 18 + slot / 9 * 18;
            for (Object[] state : new Object[][] {{"", 0}, {"_on", 72}}) {
                int u = (Integer) state[1];
                Pix button = widgets.crop(u, 0, u + 18, 18);
                int[] icon = positions.get((String) b[4]);
                button.alphaComposite(icons.crop(icon[0], icon[1], icon[0] + 16, icon[1] + 16), 1, 1);
                String id = "filter_button_" + name + state[0];
                item(id, button, 18 / 16.0);
                Map<String, Object> model = (Map<String, Object>) PyJson.parse(
                        java.nio.file.Files.readString(assets.resolve("models/item/ui/gui_" + id + ".json")));
                Map<String, Object> guiDisplay =
                        (Map<String, Object>) ((Map<String, Object>) model.get("display")).get("gui");
                guiDisplay.put("translation", List.of((long) (x + 9 - (sx + 8)), (long) -(y + 9 - (sy + 8)), 0L));
                save("models/item/ui/gui_" + id + ".json", model);
                Map<String, Object> definition = (Map<String, Object>)
                        PyJson.parse(java.nio.file.Files.readString(assets.resolve("items/ui/gui_" + id + ".json")));
                definition.put("oversized_in_gui", true);
                save("items/ui/gui_" + id + ".json", definition);
            }
        }
    }

    private void panel(String name, Pix source, Pix player, int rows, List<Integer> groups) throws Exception {
        Pix image = new Pix(176, 121 + rows * 18);
        image.paste(
                source.crop(0, 0, source.width, Math.min(source.height, rows * 18 + 24))
                        .resizeNearest(176, rows * 18 + 24),
                0,
                0);
        // PLAYER_INVENTORY's first border is at y=17 and vanilla player slots start at rows*18+31.
        image.paste(player.crop(0, 0, 176, 108), 0, rows * 18 + 13);
        image.fillRect(7, 17, 168, rows * 18 + 16, source.get(10, 10));
        Pix tile = player.crop(7, 17, 25, 35);
        for (int slot : groups) image.paste(tile, 7 + slot % 9 * 18, 17 + slot / 9 * 18);
        font(name, image, -8, null, 13);
        for (int slot = 0; slot < rows * 9; slot++) {
            int sx = 8 + slot % 9 * 18, sy = 18 + slot / 9 * 18;
            item(name + "_patch_" + slot, image.crop(sx - 4, sy - 4, sx + 20, sy + 20), 1.5);
        }
    }

    private void font(String name, Pix image, long before, Long after, long ascent) throws Exception {
        image.save(assets.resolve("textures/font/" + name + "_gui.png"));
        Map<String, Object> advances = new LinkedHashMap<>();
        advances.put("", before);
        advances.put("", after != null ? after : -image.width - 1 - before);
        save(
                "font/" + name + "_gui.json",
                map(
                        "providers",
                        List.of(
                                map(
                                        "type",
                                        "bitmap",
                                        "file",
                                        "create:font/" + name + "_gui.png",
                                        "ascent",
                                        ascent,
                                        "height",
                                        (long) image.height,
                                        "chars",
                                        List.of("")),
                                map("type", "space", "advances", advances))));
    }

    private void item(String name, Pix image, Object scale) throws Exception {
        image.save(assets.resolve("textures/item/ui/gui_" + name + ".png"));
        save(
                "models/item/ui/gui_" + name + ".json",
                map(
                        "parent", "minecraft:item/generated",
                        "textures", map("layer0", "create:item/ui/gui_" + name),
                        "display",
                                map(
                                        "gui",
                                        map(
                                                "rotation",
                                                List.of(0L, 0L, 0L),
                                                "translation",
                                                List.of(0L, 0L, 0L),
                                                "scale",
                                                List.of(scale, scale, 1L)))));
        save(
                "items/ui/gui_" + name + ".json",
                map(
                        "oversized_in_gui",
                        ((Number) scale).doubleValue() > 1,
                        "model",
                        map("type", "minecraft:model", "model", "create:item/ui/gui_" + name)));
    }

    private void save(String path, Object value) throws Exception {
        ToolInputs.write(assets.resolve(path), PyJson.compact(value));
    }

    static Map<String, Object> map(Object... kv) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (int k = 0; k < kv.length; k += 2) out.put((String) kv[k], kv[k + 1]);
        return out;
    }
}
