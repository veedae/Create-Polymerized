package dev.veeda.tools;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipFile;

/**
 * One reserved native wall family (polished tuff) and its placed/moving meshes
 * (data/create/polymer/wall_collision_models.json). Each wall state's multipart parts are baked with their
 * blockstate quarter turns into one mesh.
 */
public final class GenerateWallCollision {
    static final String HOST = "polished_tuff_wall";
    static final Map<String, int[]> DIRECTIONS = new LinkedHashMap<>();

    static {
        DIRECTIONS.put("down", new int[] {0, -1, 0});
        DIRECTIONS.put("up", new int[] {0, 1, 0});
        DIRECTIONS.put("north", new int[] {0, 0, -1});
        DIRECTIONS.put("south", new int[] {0, 0, 1});
        DIRECTIONS.put("west", new int[] {-1, 0, 0});
        DIRECTIONS.put("east", new int[] {1, 0, 0});
    }

    @SuppressWarnings("unchecked")
    public static void main(String[] args) throws Exception {
        ToolInputs in = ToolInputs.of(args);
        try (ZipFile vanilla = new ZipFile(in.minecraftClient.toFile())) {
            Map<String, Object> blockstate =
                    (Map<String, Object>) ToolInputs.json(vanilla, "assets/minecraft/blockstates/" + HOST + ".json");
            Map<String, Object> meshes = new LinkedHashMap<>(), items = new LinkedHashMap<>();
            String[] heights = {"none", "low", "tall"};
            for (String up : new String[] {"false", "true"})
                for (String north : heights)
                    for (String east : heights)
                        for (String south : heights)
                            for (String west : heights) {
                                Map<String, String> props = new TreeMap<>(
                                        Map.of("up", up, "north", north, "east", east, "south", south, "west", west));
                                String key = join(props);
                                String model = "create:block/polymer/native_wall/"
                                        + HexFormat.of()
                                                .formatHex(MessageDigest.getInstance("SHA-256")
                                                        .digest(key.getBytes(StandardCharsets.UTF_8)))
                                                .substring(0, 16);
                                Map<String, Object> textures = new LinkedHashMap<>();
                                List<Object> elements = new ArrayList<>();
                                for (Object raw : (List<Object>) blockstate.get("multipart")) {
                                    Map<String, Object> part = (Map<String, Object>) raw;
                                    boolean matches = true;
                                    for (var when : ((Map<String, Object>) part.get("when")).entrySet())
                                        if (!when.getValue().equals(props.get(when.getKey()))) matches = false;
                                    if (!matches) continue;
                                    Map<String, Object> variant = (Map<String, Object>) part.get("apply");
                                    Map<String, Object> baked = directMesh(
                                            resolve(vanilla, (String) variant.get("model")),
                                            intOf(variant.get("x")),
                                            intOf(variant.get("y")));
                                    textures.putAll((Map<String, Object>) baked.get("textures"));
                                    elements.addAll((List<Object>) baked.get("elements"));
                                }
                                textures.put("particle", "minecraft:block/polished_tuff");
                                Map<String, Object> merged = new LinkedHashMap<>();
                                merged.put("textures", textures);
                                merged.put("elements", elements);
                                meshes.put(model, merged);
                                for (String wet : new String[] {"false", "true"}) {
                                    Map<String, String> state = new TreeMap<>(props);
                                    state.put("waterlogged", wet);
                                    items.put(join(state), model);
                                }
                            }
            if (items.size() != 324 || meshes.size() != 162) throw new IllegalStateException("wall state count");
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("host", "minecraft:" + HOST);
            out.put("blockstate", blockstate);
            out.put("items", items);
            out.put("meshes", meshes);
            ToolInputs.write(
                    in.root.resolve("main/resources/data/create/polymer/wall_collision_models.json"),
                    PyJson.compact(out) + "\n");
            System.out.println("Generated " + items.size() + " native wall states and " + meshes.size() + " meshes");
        }
    }

    private static String join(Map<String, String> sorted) {
        StringBuilder key = new StringBuilder();
        for (var e : sorted.entrySet()) {
            if (key.length() > 0) key.append(',');
            key.append(e.getKey()).append('=').append(e.getValue());
        }
        return key.toString();
    }

    private static int intOf(Object value) {
        return value == null ? 0 : ((Number) value).intValue();
    }

    /** The model with its parents merged: parent keys first, the child's values win, textures merged. */
    @SuppressWarnings("unchecked")
    static Map<String, Object> resolve(ZipFile vanilla, String name) throws Exception {
        String[] id = name.split(":");
        Map<String, Object> data =
                (Map<String, Object>) ToolInputs.json(vanilla, "assets/" + id[0] + "/models/" + id[1] + ".json");
        Map<String, Object> base =
                data.containsKey("parent") ? resolve(vanilla, (String) data.get("parent")) : new LinkedHashMap<>();
        Map<String, Object> merged = new LinkedHashMap<>(base);
        merged.putAll(data);
        Map<String, Object> textures = new LinkedHashMap<>();
        if (base.get("textures") instanceof Map<?, ?> t) textures.putAll((Map<String, Object>) t);
        if (data.get("textures") instanceof Map<?, ?> t) textures.putAll((Map<String, Object>) t);
        merged.put("textures", textures);
        return merged;
    }

    /** Bakes blockstate quarter turns into the elements without cropping them. */
    @SuppressWarnings("unchecked")
    static Map<String, Object> directMesh(Map<String, Object> data, int x, int y) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("textures", deepCopy(data.get("textures")));
        if (data.containsKey("ambientocclusion")) out.put("ambientocclusion", data.get("ambientocclusion"));
        List<Object> elements = new ArrayList<>();
        for (Object raw : (List<Object>) data.get("elements")) {
            Map<String, Object> element = (Map<String, Object>) raw;
            if (element.get("rotation") instanceof Map<?, ?> r
                    && r.get("angle") instanceof Number a
                    && a.doubleValue() != 0) throw new IllegalStateException("rotated element");
            List<Object> low = (List<Object>) element.get("from"), high = (List<Object>) element.get("to");
            List<List<Object>> points = new ArrayList<>();
            for (Object a : List.of(low.get(0), high.get(0)))
                for (Object b : List.of(low.get(1), high.get(1)))
                    for (Object c : List.of(low.get(2), high.get(2))) points.add(rotate(List.of(a, b, c), x, y, true));
            List<Object> lo = new ArrayList<>(), hi = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                final int axis = i;
                lo.add(points.stream()
                        .map(p -> p.get(axis))
                        .min(Comparator.comparingDouble(GenerateWallCollision::d))
                        .get());
                hi.add(points.stream()
                        .map(p -> p.get(axis))
                        .max(Comparator.comparingDouble(GenerateWallCollision::d))
                        .get());
            }
            Map<String, Object> baked = new LinkedHashMap<>();
            baked.put("from", lo);
            baked.put("to", hi);
            Map<String, Object> faces = new LinkedHashMap<>();
            baked.put("faces", faces);
            for (String field : List.of("shade", "light_emission"))
                if (element.containsKey(field)) baked.put(field, element.get(field));
            for (var face : ((Map<String, Object>) element.get("faces")).entrySet()) {
                Map<String, Object> original = (Map<String, Object>) face.getValue();
                if (original.containsKey("tintindex")) throw new IllegalStateException("tinted face");
                List<Object> normal = rotate(boxed(DIRECTIONS.get(face.getKey())), x, y, false);
                String target = null;
                for (var dir : DIRECTIONS.entrySet()) if (equal(boxed(dir.getValue()), normal)) target = dir.getKey();
                faces.put(target, croppedFace(target, face.getKey(), original, lo, hi, x, y, low, high));
            }
            elements.add(baked);
        }
        out.put("elements", elements);
        return out;
    }

    private static double d(Object n) {
        return ((Number) n).doubleValue();
    }

    private static boolean isFloat(Object n) {
        return n instanceof Double;
    }

    /** a - b, a + b, -a with Python int/float typing. */
    private static Object sub(Object a, Object b) {
        return isFloat(a) || isFloat(b)
                ? (Object) (d(a) - d(b))
                : (Object) (((Number) a).longValue() - ((Number) b).longValue());
    }

    private static Object addN(Object a, Object b) {
        return isFloat(a) || isFloat(b)
                ? (Object) (d(a) + d(b))
                : (Object) (((Number) a).longValue() + ((Number) b).longValue());
    }

    private static Object neg(Object a) {
        return isFloat(a) ? (Object) (-d(a)) : (Object) (-((Number) a).longValue());
    }

    private static List<Object> boxed(int[] v) {
        return List.of((long) v[0], (long) v[1], (long) v[2]);
    }

    private static boolean equal(List<Object> a, List<Object> b) {
        for (int i = 0; i < 3; i++) if (d(a.get(i)) != d(b.get(i))) return false;
        return true;
    }

    static List<Object> rotate(List<Object> p, int x, int y, boolean center) {
        Object a = center ? sub(p.get(0), 8L) : p.get(0);
        Object b = center ? sub(p.get(1), 8L) : p.get(1);
        Object c = center ? sub(p.get(2), 8L) : p.get(2);
        for (int i = 0; i < Math.floorMod(x, 360) / 90; i++) {
            Object t = b;
            b = c;
            c = neg(t);
        }
        for (int i = 0; i < Math.floorMod(y, 360) / 90; i++) {
            Object t = a;
            a = neg(c);
            c = t;
        }
        return center ? List.of(addN(a, 8L), addN(b, 8L), addN(c, 8L)) : List.of(a, b, c);
    }

    private static double[] nativeUv(String face, List<Object> p) {
        double x = d(p.get(0)), y = d(p.get(1)), z = d(p.get(2));
        return switch (face) {
            case "down" -> new double[] {x, 16 - z};
            case "up" -> new double[] {x, z};
            case "north" -> new double[] {16 - x, 16 - y};
            case "south" -> new double[] {x, 16 - y};
            case "west" -> new double[] {z, 16 - y};
            default -> new double[] {16 - z, 16 - y};
        };
    }

    private static List<List<Object>> corners(String face, List<Object> lo, List<Object> hi) {
        int[] dir = DIRECTIONS.get(face);
        int axis = dir[0] != 0 ? 0 : dir[1] != 0 ? 1 : 2;
        Object side = dir[axis] > 0 ? hi.get(axis) : lo.get(axis);
        List<List<Object>> result = new ArrayList<>();
        for (Object a : List.of(lo.get((axis + 1) % 3), hi.get((axis + 1) % 3)))
            for (Object b : List.of(lo.get((axis + 2) % 3), hi.get((axis + 2) % 3))) {
                List<Object> p = new ArrayList<>(lo);
                p.set(axis, side);
                p.set((axis + 1) % 3, a);
                p.set((axis + 2) % 3, b);
                result.add(p);
            }
        result.sort((p, q) -> {
            double[] u = nativeUv(face, p), v = nativeUv(face, q);
            int first = Double.compare(u[0], v[0]);
            return first != 0 ? first : Double.compare(u[1], v[1]);
        });
        return result;
    }

    @SuppressWarnings("unchecked")
    private static double[] sourceUv(
            String face, Map<String, Object> data, List<Object> point, List<Object> low, List<Object> high) {
        double[] uv = nativeUv(face, point);
        double ulo = Double.MAX_VALUE, uhi = -Double.MAX_VALUE, vlo = Double.MAX_VALUE, vhi = -Double.MAX_VALUE;
        for (List<Object> p : corners(face, low, high)) {
            double[] b = nativeUv(face, p);
            ulo = Math.min(ulo, b[0]);
            uhi = Math.max(uhi, b[0]);
            vlo = Math.min(vlo, b[1]);
            vhi = Math.max(vhi, b[1]);
        }
        double u = (uv[0] - ulo) * 16 / (uhi - ulo), v = (uv[1] - vlo) * 16 / (vhi - vlo);
        for (int i = 0; i < intOf(data.get("rotation")) / 90; i++) {
            double t = u;
            u = v;
            v = 16 - t;
        }
        double u0 = ulo, v0 = vlo, u1 = uhi, v1 = vhi;
        if (data.get("uv") instanceof List<?> given) {
            u0 = d(given.get(0));
            v0 = d(given.get(1));
            u1 = d(given.get(2));
            v1 = d(given.get(3));
        }
        return new double[] {u0 + (u1 - u0) * u / 16, v0 + (v1 - v0) * v / 16};
    }

    private static Map<String, Object> croppedFace(
            String face,
            String sourceFace,
            Map<String, Object> data,
            List<Object> lo,
            List<Object> hi,
            int x,
            int y,
            List<Object> sourceLow,
            List<Object> sourceHigh) {
        List<List<Object>> points = corners(face, lo, hi);
        List<double[]> wanted = new ArrayList<>();
        for (List<Object> p : points)
            wanted.add(sourceUv(sourceFace, data, rotate(rotate(p, 0, -y, true), -x, 0, true), sourceLow, sourceHigh));
        double umin = Double.MAX_VALUE, umax = -Double.MAX_VALUE, vmin = Double.MAX_VALUE, vmax = -Double.MAX_VALUE;
        for (double[] w : wanted) {
            umin = Math.min(umin, w[0]);
            umax = Math.max(umax, w[0]);
            vmin = Math.min(vmin, w[1]);
            vmax = Math.max(vmax, w[1]);
        }
        for (int rotation : new int[] {0, 90, 180, 270})
            for (boolean flipU : new boolean[] {false, true})
                for (boolean flipV : new boolean[] {false, true}) {
                    double[] uv = {umin, vmin, umax, vmax};
                    if (flipU) {
                        double t = uv[0];
                        uv[0] = uv[2];
                        uv[2] = t;
                    }
                    if (flipV) {
                        double t = uv[1];
                        uv[1] = uv[3];
                        uv[3] = t;
                    }
                    List<double[]> defaults = new ArrayList<>();
                    for (List<Object> p : points) defaults.add(nativeUv(face, p));
                    double ulo = Double.MAX_VALUE,
                            uhi = -Double.MAX_VALUE,
                            vlo = Double.MAX_VALUE,
                            vhi = -Double.MAX_VALUE;
                    for (double[] p : defaults) {
                        ulo = Math.min(ulo, p[0]);
                        uhi = Math.max(uhi, p[0]);
                        vlo = Math.min(vlo, p[1]);
                        vhi = Math.max(vhi, p[1]);
                    }
                    boolean ok = true;
                    for (int i = 0; i < defaults.size() && ok; i++) {
                        double u = (defaults.get(i)[0] - ulo) / (uhi - ulo),
                                v = (defaults.get(i)[1] - vlo) / (vhi - vlo);
                        for (int k = 0; k < rotation / 90; k++) {
                            double t = u;
                            u = v;
                            v = 1 - t;
                        }
                        double au = uv[0] + (uv[2] - uv[0]) * u, av = uv[1] + (uv[3] - uv[1]) * v;
                        if (Math.abs(au - wanted.get(i)[0]) >= 1e-6 || Math.abs(av - wanted.get(i)[1]) >= 1e-6)
                            ok = false;
                    }
                    if (ok) {
                        Map<String, Object> out = new LinkedHashMap<>();
                        out.put("texture", data.get("texture"));
                        out.put("uv", List.of(uv[0], uv[1], uv[2], uv[3]));
                        if (rotation != 0) out.put("rotation", (long) rotation);
                        return out;
                    }
                }
        throw new IllegalStateException("Unable to encode native face UVs");
    }

    @SuppressWarnings("unchecked")
    private static Object deepCopy(Object value) {
        if (value instanceof Map<?, ?> m) {
            Map<String, Object> copy = new LinkedHashMap<>();
            for (var e : ((Map<String, Object>) m).entrySet()) copy.put(e.getKey(), deepCopy(e.getValue()));
            return copy;
        }
        if (value instanceof List<?> l) {
            List<Object> copy = new ArrayList<>();
            for (Object o : l) copy.add(deepCopy(o));
            return copy;
        }
        return value;
    }
}
