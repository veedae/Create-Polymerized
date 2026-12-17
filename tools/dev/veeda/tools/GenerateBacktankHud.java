package dev.veeda.tools;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipFile;

/**
 * The two backtank HUD icons and their fonts, rendered from the pinned Create jar's item models. Action-bar text can
 * only draw bitmap glyphs, so the real model elements are rasterised with the vanilla block GUI transform (rotation
 * 30/225/0, scale 0.625) at 4x item resolution, with a constant shade per face direction.
 */
public final class GenerateBacktankHud {
    static final int SIZE = 64;
    static final Map<String, Double> SHADE =
            Map.of("up", 1.0, "down", .5, "north", .8, "south", .8, "east", .6, "west", .6);

    public static void main(String[] args) throws Exception {
        ToolInputs in = ToolInputs.of(args);
        try (ZipFile jar = new ZipFile(in.createJar().toFile())) {
            for (String metal : List.of("copper", "netherite"))
                render(jar, metal).save(in.assets.resolve("textures/font/backtank_hud_" + metal + ".png"));
        }
        // Icon top below the action-bar line top: guiHeight-53 (burnable tank) or guiHeight-44, line top guiHeight-72.
        ToolInputs.write(in.assets.resolve("font/backtank_hud.json"), PyJson.indented(font(19)) + "\n");
        ToolInputs.write(in.assets.resolve("font/backtank_hud_low.json"), PyJson.indented(font(28)) + "\n");
    }

    static double[][] rotX(double a) {
        double c = Math.cos(a), s = Math.sin(a);
        return new double[][] {{1, 0, 0}, {0, c, -s}, {0, s, c}};
    }

    static double[][] rotY(double a) {
        double c = Math.cos(a), s = Math.sin(a);
        return new double[][] {{c, 0, s}, {0, 1, 0}, {-s, 0, c}};
    }

    static double[][] rotZ(double a) {
        double c = Math.cos(a), s = Math.sin(a);
        return new double[][] {{c, -s, 0}, {s, c, 0}, {0, 0, 1}};
    }

    static double[][] mul(double[][] a, double[][] b) {
        double[][] out = new double[3][3];
        for (int i = 0; i < 3; i++)
            for (int j = 0; j < 3; j++) out[i][j] = a[i][0] * b[0][j] + a[i][1] * b[1][j] + a[i][2] * b[2][j];
        return out;
    }

    /** Row vector p times m transposed. */
    static double[] apply(double[] p, double[][] m) {
        return new double[] {
            p[0] * m[0][0] + p[1] * m[0][1] + p[2] * m[0][2],
            p[0] * m[1][0] + p[1] * m[1][1] + p[2] * m[1][2],
            p[0] * m[2][0] + p[1] * m[2][1] + p[2] * m[2][2]
        };
    }

    static double[][] corners(double[] f, double[] t, String side) {
        double x0 = f[0], y0 = f[1], z0 = f[2], x1 = t[0], y1 = t[1], z1 = t[2];
        return switch (side) {
            case "north" -> new double[][] {{x1, y1, z0}, {x0, y1, z0}, {x0, y0, z0}, {x1, y0, z0}};
            case "south" -> new double[][] {{x0, y1, z1}, {x1, y1, z1}, {x1, y0, z1}, {x0, y0, z1}};
            case "east" -> new double[][] {{x1, y1, z1}, {x1, y1, z0}, {x1, y0, z0}, {x1, y0, z1}};
            case "west" -> new double[][] {{x0, y1, z0}, {x0, y1, z1}, {x0, y0, z1}, {x0, y0, z0}};
            case "up" -> new double[][] {{x0, y1, z0}, {x1, y1, z0}, {x1, y1, z1}, {x0, y1, z1}};
            default -> new double[][] {{x0, y0, z1}, {x1, y0, z1}, {x1, y0, z0}, {x0, y0, z0}};
        };
    }

    static void triangle(
            double[][][] pixels, double[][] depth, double[][] p, double[][] uvs, Pix texture, double shade) {
        double ax = p[0][0], ay = p[0][1], az = p[0][2], bx = p[1][0], by = p[1][1], bz = p[1][2];
        double cx = p[2][0], cy = p[2][1], cz = p[2][2];
        double area = (bx - ax) * (cy - ay) - (by - ay) * (cx - ax);
        if (Math.abs(area) < 1e-9) return;
        int x0 = Math.max(0, (int) Math.min(ax, Math.min(bx, cx)));
        int x1 = Math.min(SIZE, (int) Math.max(ax, Math.max(bx, cx)) + 2);
        int y0 = Math.max(0, (int) Math.min(ay, Math.min(by, cy)));
        int y1 = Math.min(SIZE, (int) Math.max(ay, Math.max(by, cy)) + 2);
        int h = texture.height, w = texture.width;
        for (int py = y0; py < y1; py++)
            for (int px = x0; px < x1; px++) {
                double gx = px + .5, gy = py + .5;
                double w0 = ((bx - gx) * (cy - gy) - (by - gy) * (cx - gx)) / area;
                double w1 = ((cx - gx) * (ay - gy) - (cy - gy) * (ax - gx)) / area;
                double w2 = 1 - w0 - w1;
                if (!(w0 >= -1e-6 && w1 >= -1e-6 && w2 >= -1e-6)) continue;
                double z = w0 * az + w1 * bz + w2 * cz;
                int tx = clip((long) ((w0 * uvs[0][0] + w1 * uvs[1][0] + w2 * uvs[2][0]) / 16 * w), w - 1);
                int ty = clip((long) ((w0 * uvs[0][1] + w1 * uvs[1][1] + w2 * uvs[2][1]) / 16 * h), h - 1);
                int colour = texture.get(tx, ty);
                if ((colour >>> 24) == 0) continue;
                if (z > depth[py][px]) {
                    depth[py][px] = z;
                    pixels[py][px] = new double[] {
                        (colour >> 16 & 255) * shade, (colour >> 8 & 255) * shade, (colour & 255) * shade, 255
                    };
                }
            }
    }

    static int clip(long v, int max) {
        return (int) Math.max(0, Math.min(max, v));
    }

    @SuppressWarnings("unchecked")
    static Pix render(ZipFile jar, String metal) throws Exception {
        double[][] gui = mul(rotX(Math.toRadians(30)), rotY(Math.toRadians(225)));
        for (double[] row : gui) for (int i = 0; i < 3; i++) row[i] *= .625;
        Map<String, Object> model = (Map<String, Object>)
                ToolInputs.json(jar, "assets/create/models/block/" + metal + "_backtank/item.json");
        String frame = ((String) ((Map<String, Object>) model.get("textures")).get("0")).split(":")[1];
        Pix image = Pix.read(ToolInputs.entry(jar, "assets/create/textures/" + frame + ".png"));
        Pix texture = image.crop(0, 0, image.width, image.width);
        double[][][] pixels = new double[SIZE][SIZE][];
        double[][] depth = new double[SIZE][SIZE];
        for (double[] row : depth) java.util.Arrays.fill(row, -1e9);
        for (Object raw : (List<Object>) model.get("elements")) {
            Map<String, Object> element = (Map<String, Object>) raw;
            Map<String, Object> rotation = (Map<String, Object>) element.get("rotation");
            for (var entry : ((Map<String, Object>) element.get("faces")).entrySet()) {
                String side = entry.getKey();
                Map<String, Object> face = (Map<String, Object>) entry.getValue();
                double[][] quad = corners(vec(element.get("from")), vec(element.get("to")), side);
                if (rotation != null && rotation.get("angle") instanceof Number angle && angle.doubleValue() != 0) {
                    double[] origin = vec(rotation.get("origin"));
                    double radians = Math.toRadians(angle.doubleValue());
                    double[][] turn = switch ((String) rotation.get("axis")) {
                        case "x" -> rotX(radians);
                        case "y" -> rotY(radians);
                        default -> rotZ(radians);
                    };
                    for (int i = 0; i < 4; i++) {
                        double[] r = apply(
                                new double[] {quad[i][0] - origin[0], quad[i][1] - origin[1], quad[i][2] - origin[2]},
                                turn);
                        quad[i] = new double[] {r[0] + origin[0], r[1] + origin[1], r[2] + origin[2]};
                    }
                }
                double[][] screen = new double[4][];
                for (int i = 0; i < 4; i++) {
                    double[] v = apply(
                            new double[] {(quad[i][0] - 8) / 16, (quad[i][1] - 8) / 16, (quad[i][2] - 8) / 16}, gui);
                    screen[i] = new double[] {SIZE / 2.0 + v[0] * SIZE, SIZE / 2.0 - v[1] * SIZE, v[2]};
                }
                double[] u = vec4(face.get("uv"));
                List<double[]> uv = new ArrayList<>(List.of(
                        new double[] {u[0], u[1]}, new double[] {u[2], u[1]}, new double[] {u[2], u[3]}, new double[] {
                            u[0], u[3]
                        }));
                int turns = (face.get("rotation") instanceof Number r ? r.intValue() : 0) / 90;
                if (turns != 0) {
                    List<double[]> rotated = new ArrayList<>(uv.subList(4 - turns, 4));
                    rotated.addAll(uv.subList(0, 4 - turns));
                    uv = rotated;
                }
                for (int[] tri : new int[][] {{0, 1, 2}, {0, 2, 3}})
                    triangle(
                            pixels,
                            depth,
                            new double[][] {screen[tri[0]], screen[tri[1]], screen[tri[2]]},
                            new double[][] {uv.get(tri[0]), uv.get(tri[1]), uv.get(tri[2])},
                            texture,
                            SHADE.get(side));
            }
        }
        // A bitmap glyph's advance follows its last non-transparent column: pin it so the advance is always 17.
        if (pixels[0][SIZE - 1] == null) pixels[0][SIZE - 1] = new double[] {0, 0, 0, 1};
        Pix out = new Pix(SIZE, SIZE);
        for (int y = 0; y < SIZE; y++)
            for (int x = 0; x < SIZE; x++) {
                double[] p = pixels[y][x];
                if (p == null) continue;
                out.set(x, y, Pix.rgba(round(p[0]), round(p[1]), round(p[2]), round(p[3])));
            }
        return out;
    }

    static int round(double v) {
        return (int) Math.rint(v);
    }

    static double[] vec(Object raw) {
        List<?> list = (List<?>) raw;
        return new double[] {
            ((Number) list.get(0)).doubleValue(),
            ((Number) list.get(1)).doubleValue(),
            ((Number) list.get(2)).doubleValue()
        };
    }

    static double[] vec4(Object raw) {
        List<?> list = (List<?>) raw;
        double[] out = new double[4];
        for (int i = 0; i < 4; i++) out[i] = ((Number) list.get(i)).doubleValue();
        return out;
    }

    /** Icon and clock digits on one row pair; y is the icon top below the action-bar line top. */
    static Map<String, Object> font(int y) {
        List<Object> digits = new ArrayList<>();
        for (int i = 0; i < 16; i++) digits.add(i == 3 ? "0123456789:;<=>?" : "\0".repeat(16));
        return Map.of(
                "providers",
                List.of(
                        provider("create:font/backtank_hud_copper.png", 16, 7 - y, List.of("")),
                        provider("create:font/backtank_hud_netherite.png", 16, 7 - y, List.of("")),
                        provider("minecraft:font/ascii.png", 8, 7 - (y + 5), digits)));
    }

    static Map<String, Object> provider(String file, int height, int ascent, List<Object> chars) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("type", "bitmap");
        p.put("file", file);
        p.put("height", (long) height);
        p.put("ascent", (long) ascent);
        p.put("chars", chars);
        return p;
    }
}
