package dev.veeda.tools;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Stock Keeper screen assets for vanilla clients: Create's stock_keeper.png re-laid onto the vanilla 9x6 container
 * (18 px slots instead of Create's 20 px item pitch), per-slot background patches, lock and page icons, the stock count
 * overlay models, and the gzipped vanilla item definitions the server needs.
 */
public final class GenerateStockKeeperGui {
    public static void main(String[] args) throws Exception {
        ToolInputs in = ToolInputs.of(args);
        Path textures = in.assets.resolve("textures"), items = textures.resolve("item/ui");
        Path fonts = textures.resolve("font"), definitions = in.assets.resolve("items/ui");
        Path models = in.assets.resolve("models/item/ui");
        Pix source = Pix.read(in.createClient().resolve("resources/assets/create/textures/gui/stock_keeper.png"));

        new Pix(16, 16).save(items.resolve("stock_hitbox.png"));

        // Confine the native back hover to the same 18 px cell as the covering patch.
        try (ZipFile vanilla = new ZipFile(in.minecraftClient.toFile())) {
            Pix back = Pix.read(ToolInputs.entry(
                    vanilla, "assets/minecraft/textures/gui/sprites/container/slot_highlight_back.png"));
            Pix bounded = new Pix(back.width, back.height);
            bounded.paste(back.crop(3, 3, 21, 21), 3, 3);
            bounded.save(items.resolve("stock_slot_highlight_back.png"));
            Map<String, Object> vanillaItems = new LinkedHashMap<>();
            for (Enumeration<? extends ZipEntry> e = vanilla.entries(); e.hasMoreElements(); ) {
                String name = e.nextElement().getName();
                if (!name.startsWith("assets/minecraft/items/") || !name.endsWith(".json")) continue;
                String id = name.substring("assets/minecraft/items/".length(), name.length() - ".json".length());
                vanillaItems.put("minecraft:" + id, ToolInputs.json(vanilla, name));
            }
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (GZIPOutputStream gzip = new GZIPOutputStream(bytes)) {
                gzip.write(PyJson.compact(vanillaItems).getBytes(StandardCharsets.UTF_8));
            }
            Path data = in.root.resolve("main/resources/polymer/vanilla_item_definitions.json.gz");
            Files.createDirectories(data.getParent());
            Files.write(data, bytes.toByteArray());
        }

        // Stock rows y=36..108, order row y=139, address row y=175 on GENERIC_9x6. Only the central 180 px item region
        // is compressed to 162 px (20 px pitch to 18 px); both side rails stay.
        Pix logical = new Pix(256, 211);
        logical.paste(source.crop(0, 0, 256, 36), 0, 0);
        Pix body = source.crop(0, 48, 256, 68);
        for (int y = 36; y < 131; y += 20) logical.paste(body.crop(0, 0, 256, Math.min(20, 131 - y)), 0, y);
        logical.paste(source.crop(0, 80, 256, 160), 0, 131);
        Pix panel = new Pix(238, 211);
        panel.paste(logical.crop(0, 0, 39, 211), 0, 0);
        panel.paste(logical.crop(39, 0, 219, 211).resizeNearest(162, 211), 39, 0);
        panel.paste(logical.crop(219, 0, 256, 211), 201, 0);
        // GENERIC_9x6 is 222 px tall: extend the bottom plinth so the vanilla window doesn't show below it.
        Pix extended = new Pix(238, 222);
        extended.paste(panel, 0, 0);
        Pix fill = panel.crop(0, 208, 238, 209);
        for (int y = 211; y < 221; y++) extended.paste(fill, 0, y);
        extended.paste(panel.crop(0, 210, 238, 211), 0, 221);
        panel = extended;
        panel.save(fonts.resolve("stock_keeper_sgui.png"));

        // The client draws "Inventory" after the title glyph but before slot items, so a shifted item in slot 0
        // redraws the background over that word.
        Pix cover = new Pix(64, 64);
        cover.paste(panel.crop(39, 124, 103, 138), 0, 50);
        cover.save(items.resolve("stock_inventory_label_cover.png"));
        ToolInputs.write(
                models.resolve("stock_inventory_label_cover.json"),
                PyJson.compact(map(
                        "parent", "minecraft:item/generated",
                        "textures", map("layer0", "create:item/ui/stock_inventory_label_cover"),
                        "display",
                                map(
                                        "gui",
                                        map(
                                                "rotation",
                                                List.of(0L, 0L, 0L),
                                                "translation",
                                                List.of(24L, -80L, 0L),
                                                "scale",
                                                List.of(4L, 4L, 1L))))));
        ToolInputs.write(
                models.resolve("stock_patch_parent.json"),
                PyJson.compact(map(
                        "parent",
                        "minecraft:item/generated",
                        "display",
                        map(
                                "gui",
                                map(
                                        "rotation",
                                        List.of(0L, 0L, 0L),
                                        "translation",
                                        List.of(0L, 0L, 0L),
                                        "scale",
                                        List.of(1.125, 1.125, 1L))))));

        // Exact 18x18 background patches over the hover highlight for every container cell.
        for (int slot = 0; slot < 90; slot++) {
            int[] xy = slotPosition(slot);
            int panelX = xy[0] + 31; // the panel glyph starts 31 px left of the vanilla menu
            String name = "stock_patch_" + slot;
            panel.crop(panelX - 1, xy[1] - 1, panelX + 17, xy[1] + 17).save(items.resolve(name + ".png"));
            ToolInputs.write(
                    models.resolve(name + ".json"),
                    PyJson.compact(map(
                            "parent",
                            "create:item/ui/stock_patch_parent",
                            "textures",
                            map("layer0", "create:item/ui/" + name))));
            ToolInputs.write(
                    definitions.resolve(name + ".json"),
                    PyJson.compact(map(
                            "oversized_in_gui",
                            true,
                            "model",
                            map("type", "minecraft:model", "model", "create:item/ui/" + name))));
        }
        ToolInputs.write(
                definitions.resolve("stock_inventory_label_cover.json"),
                PyJson.compact(map(
                        "oversized_in_gui",
                        true,
                        "model",
                        map(
                                "type",
                                "minecraft:composite",
                                "models",
                                List.of(
                                        map("type", "minecraft:model", "model", "create:item/ui/stock_patch_0"),
                                        map(
                                                "type",
                                                "minecraft:model",
                                                "model",
                                                "create:item/ui/stock_inventory_label_cover"))))));

        // Create's lock sprites (15x16), padded to 16x16.
        Map<String, int[]> locks = new LinkedHashMap<>();
        locks.put("stock_lock_locked", new int[] {16, 176, 31, 192});
        locks.put("stock_lock_open", new int[] {32, 176, 47, 192});
        for (var lock : locks.entrySet()) {
            int[] b = lock.getValue();
            Pix sprite = new Pix(16, 16);
            sprite.paste(source.crop(b[0], b[1], b[2], b[3]), 0, 0);
            sprite.save(items.resolve(lock.getKey() + ".png"));
        }
        nav(items.resolve("stock_page_previous.png"), new int[][] {{11, 3}, {4, 8}, {11, 13}});
        nav(items.resolve("stock_page_next.png"), new int[][] {{5, 3}, {12, 8}, {5, 13}});

        countModels(models, definitions);
        Files.deleteIfExists(definitions.resolve("stock_entry.json"));
        System.out.println("Generated Stock Keeper panel and controls.");
    }

    static int[] slotPosition(int slot) {
        if (slot < 54) return new int[] {8 + (slot % 9) * 18, 18 + (slot / 9) * 18};
        if (slot < 81) return new int[] {8 + ((slot - 54) % 9) * 18, 139 + ((slot - 54) / 9) * 18};
        return new int[] {8 + (slot - 81) * 18, 197};
    }

    static void nav(Path path, int[][] points) throws Exception {
        Pix image = new Pix(16, 16);
        image.fillPolygon(points, Pix.rgba(0x71, 0x4A, 0x40, 255));
        int outline = Pix.rgba(0xF8, 0xF8, 0xEC, 255);
        for (int i = 0; i < points.length; i++) {
            int[] a = points[i], b = points[(i + 1) % points.length];
            image.line(a[0], a[1], b[0], b[1], outline);
        }
        image.save(path);
    }

    /** A number as Python keeps it: an int while every operand was an int. */
    record Num(double value, boolean isFloat) {
        Object json() {
            return isFloat ? (Object) value : (Object) (long) value;
        }

        Num plus(Num o) {
            return new Num(value + o.value, isFloat || o.isFloat);
        }

        Num times(Num o) {
            return new Num(value * o.value, isFloat || o.isFloat);
        }
    }

    static Num i(long v) {
        return new Num(v, false);
    }

    /**
     * Stock count overlay: Create's NUMBERS sprites placed per digit layout. Every stock entry copies these selectors,
     * so equal placements (x, scale, glyph) share one case and each placement gets a selector index such that one
     * layout's characters never share an index. PolymerMarketItems reads the index of a key back from these cases.
     */
    static void countModels(Path models, Path definitions) throws Exception {
        Map<String, String> patterns = new LinkedHashMap<>();
        for (String[] p : new String[][] {
            {"d1", "0"},
            {"d2", "00"},
            {"d3", "000"},
            {"decimal", "0.0k"},
            {"k2", "00k"},
            {"k3", "000k"},
            {"m1", "0m"},
            {"m2", "00m"},
            {"m3", "000m"},
            {"plus", "+"}
        }) patterns.put(p[0], p[1]);
        Map<Character, int[]> glyphs = new HashMap<>();
        for (int d = 0; d < 10; d++) glyphs.put((char) ('0' + d), new int[] {d * 6, 5});
        glyphs.put('.', new int[] {60, 3});
        glyphs.put('k', new int[] {64, 5});
        glyphs.put('m', new int[] {70, 7});
        glyphs.put('+', new int[] {84, 9});

        record Place(Num x, Num scale) {
            String key() {
                return x.value + "," + scale.value;
            }
        }
        record Entry(List<String> keys, Map<String, Object> model) {}
        Map<String, Place> places = new LinkedHashMap<>();
        Map<String, TreeMap<String, Entry>> placements = new LinkedHashMap<>();
        List<List<String>> layouts = new ArrayList<>();
        for (var layout : patterns.entrySet()) {
            String pattern = layout.getValue();
            long width = 0;
            for (char c : pattern.toCharArray()) width += glyphs.get(c)[1];
            width = width - pattern.length() + 1;
            Num scale = 16.0 / width < 1 ? new Num(16.0 / width, true) : i(1);
            Num x = i(16).plus(new Num(-(width * scale.value), scale.isFloat));
            List<String> used = new ArrayList<>();
            for (int index = 0; index < pattern.length(); index++) {
                char c = pattern.charAt(index);
                Place place = new Place(x, scale);
                places.putIfAbsent(place.key(), place);
                Place stored = places.get(place.key());
                used.add(place.key());
                List<Character> choices = new ArrayList<>();
                if (c == '0') for (char d = '0'; d <= '9'; d++) choices.add(d);
                else choices.add(c);
                for (char choice : choices) {
                    int offset = glyphs.get(choice)[0], glyphWidth = glyphs.get(choice)[1];
                    String code = choice == '.' ? "dot" : choice == '+' ? "plus" : String.valueOf(choice);
                    String key = layout.getKey() + "_" + index + "_" + code;
                    Num right = x.plus(i(glyphWidth).times(scale));
                    Map<String, Object> model = map(
                            "textures", map("count", "create:gui/stock_keeper"),
                            "ambientocclusion", false,
                            "display",
                                    map(
                                            "gui",
                                            map(
                                                    "rotation",
                                                    List.of(0L, 0L, 0L),
                                                    "translation",
                                                    List.of(0L, 0L, 0L),
                                                    "scale",
                                                    List.of(1L, 1L, 1L))),
                            "elements",
                                    List.of(map(
                                            "from", List.of(x.json(), 0L, 20L),
                                            "to",
                                                    List.of(
                                                            right.json(),
                                                            i(8).times(scale).json(),
                                                            20L),
                                            "shade", false,
                                            "faces",
                                                    map(
                                                            "south",
                                                            map(
                                                                    "texture",
                                                                    "#count",
                                                                    "uv",
                                                                    List.of(
                                                                            (48 + offset) / 16.0,
                                                                            176 / 16.0,
                                                                            (48 + offset + glyphWidth) / 16.0,
                                                                            184 / 16.0))))));
                    placements
                            .computeIfAbsent(stored.key(), k -> new TreeMap<>())
                            .computeIfAbsent(code, k -> new Entry(new ArrayList<>(), model))
                            .keys()
                            .add(key);
                }
                x = x.plus(i(glyphs.get(c)[1] - 1).times(scale));
            }
            layouts.add(used);
        }
        Map<String, Set<String>> conflicts = new LinkedHashMap<>();
        for (String p : placements.keySet()) conflicts.put(p, new HashSet<>());
        for (List<String> used : layouts)
            for (String p : used)
                for (String q : used) if (!q.equals(p)) conflicts.get(p).add(q);
        Comparator<String> byPlace = Comparator.comparingDouble(
                        (String k) -> places.get(k).x().value)
                .thenComparingDouble(k -> places.get(k).scale().value);
        List<String> order = new ArrayList<>(placements.keySet());
        order.sort(
                Comparator.comparingInt((String k) -> -conflicts.get(k).size()).thenComparing(byPlace));
        Map<String, Integer> colour = new HashMap<>();
        for (String p : order)
            for (int c = 0; c < 4; c++) {
                final int candidate = c;
                if (conflicts.get(p).stream()
                        .noneMatch(q -> Integer.valueOf(candidate).equals(colour.get(q)))) {
                    colour.put(p, c);
                    break;
                }
            }
        Path dir = models.resolve("stock_count");
        Files.createDirectories(dir);
        try (var old = Files.list(dir)) {
            for (Path p : old.filter(p -> p.toString().endsWith(".json")).toList()) Files.delete(p);
        }
        List<List<Object>> cases = new ArrayList<>();
        for (int c = 0; c < 4; c++) cases.add(new ArrayList<>());
        List<String> sortedPlaces = new ArrayList<>(placements.keySet());
        sortedPlaces.sort(byPlace);
        for (String place : sortedPlaces)
            for (var entry : placements.get(place).entrySet()) {
                List<String> keys = entry.getValue().keys();
                String name = "stock_count/" + keys.get(0);
                ToolInputs.write(
                        models.resolve(name + ".json"),
                        PyJson.compact(entry.getValue().model()));
                cases.get(colour.get(place))
                        .add(map(
                                "when",
                                keys.size() > 1 ? (Object) new ArrayList<Object>(keys) : (Object) keys.get(0),
                                "model",
                                map("type", "minecraft:model", "model", "create:item/ui/" + name)));
            }
        List<Object> selects = new ArrayList<>();
        for (int c = 0; c < 4; c++)
            selects.add(map(
                    "type",
                    "minecraft:select",
                    "property",
                    "minecraft:custom_model_data",
                    "index",
                    (long) c,
                    "cases",
                    cases.get(c),
                    "fallback",
                    map("type", "minecraft:empty")));
        ToolInputs.write(
                definitions.resolve("stock_count.json"),
                PyJson.compact(
                        map("oversized_in_gui", true, "model", map("type", "minecraft:composite", "models", selects))));
    }

    static Map<String, Object> map(Object... kv) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (int k = 0; k < kv.length; k += 2) out.put((String) kv[k], kv[k + 1]);
        return Collections.unmodifiableMap(out);
    }
}
