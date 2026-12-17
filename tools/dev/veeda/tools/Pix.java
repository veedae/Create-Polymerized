package dev.veeda.tools;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;

/** RGBA image with the Pillow operations the generators use, matching Pillow's pixel results. */
public final class Pix {
    public final int width, height;
    /** Non-premultiplied ARGB. */
    public final int[] argb;

    public Pix(int width, int height) {
        this.width = width;
        this.height = height;
        this.argb = new int[width * height];
    }

    public static Pix filled(int width, int height, int argb) {
        Pix image = new Pix(width, height);
        java.util.Arrays.fill(image.argb, argb);
        return image;
    }

    public static Pix read(byte[] png) throws IOException {
        BufferedImage source = ImageIO.read(new ByteArrayInputStream(png));
        Pix image = new Pix(source.getWidth(), source.getHeight());
        source.getRGB(0, 0, image.width, image.height, image.argb, 0, image.width);
        return image;
    }

    public static Pix read(Path path) throws IOException {
        return read(Files.readAllBytes(path));
    }

    public void save(Path path) throws IOException {
        Files.createDirectories(path.getParent());
        BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        out.setRGB(0, 0, width, height, argb, 0, width);
        if (!ImageIO.write(out, "png", path.toFile())) throw new IOException("No PNG writer");
    }

    public int get(int x, int y) {
        return argb[y * width + x];
    }

    public void set(int x, int y, int value) {
        if (x >= 0 && y >= 0 && x < width && y < height) argb[y * width + x] = value;
    }

    /** Image.crop((x0, y0, x1, y1)); outside the image is transparent black. */
    public Pix crop(int x0, int y0, int x1, int y1) {
        Pix out = new Pix(x1 - x0, y1 - y0);
        for (int y = 0; y < out.height; y++)
            for (int x = 0; x < out.width; x++) {
                int sx = x0 + x, sy = y0 + y;
                if (sx >= 0 && sy >= 0 && sx < width && sy < height) out.argb[y * out.width + x] = get(sx, sy);
            }
        return out;
    }

    public Pix copy() {
        return crop(0, 0, width, height);
    }

    /** Image.paste(image, (x, y)) without a mask: replaces pixels. */
    public void paste(Pix image, int x, int y) {
        for (int j = 0; j < image.height; j++) for (int i = 0; i < image.width; i++) set(x + i, y + j, image.get(i, j));
    }

    /** Image.alpha_composite(image, (x, y)), Pillow's integer formula. */
    public void alphaComposite(Pix image, int ox, int oy) {
        for (int j = 0; j < image.height; j++)
            for (int i = 0; i < image.width; i++) {
                int x = ox + i, y = oy + j;
                if (x < 0 || y < 0 || x >= width || y >= height) continue;
                set(x, y, composite(get(x, y), image.get(i, j)));
            }
    }

    private static int composite(int dst, int src) {
        int sa = src >>> 24;
        if (sa == 0) return dst;
        int da = dst >>> 24;
        long blend = (long) da * (255 - sa);
        long outa255 = (long) sa * 255 + blend;
        long coef1 = (long) sa * 255 * 255 * (1 << 7) / outa255;
        long coef2 = 255L * (1 << 7) - coef1;
        int r = channel(src >> 16 & 255, dst >> 16 & 255, coef1, coef2);
        int g = channel(src >> 8 & 255, dst >> 8 & 255, coef1, coef2);
        int b = channel(src & 255, dst & 255, coef1, coef2);
        int a = (int) div255(outa255 + 0x80);
        return a << 24 | r << 16 | g << 8 | b;
    }

    private static int channel(int s, int d, long coef1, long coef2) {
        long tmp = s * coef1 + d * coef2;
        return (int) (div255(tmp + (0x80L << 7)) >> 7);
    }

    private static long div255(long a) {
        return ((a >> 8) + a) >> 8;
    }

    /** Image.resize((w, h), NEAREST): Pillow's ImagingScaleAffine, which steps the source position by adding. */
    public Pix resizeNearest(int w, int h) {
        Pix out = new Pix(w, h);
        double sx = (double) width / w, sy = (double) height / h;
        int[] xin = new int[w];
        double xo = sx * 0.5;
        for (int x = 0; x < w; x++, xo += sx) xin[x] = Math.min(width - 1, (int) xo);
        double yo = sy * 0.5;
        for (int y = 0; y < h; y++, yo += sy) {
            int iy = Math.min(height - 1, (int) yo);
            for (int x = 0; x < w; x++) out.argb[y * w + x] = get(xin[x], iy);
        }
        return out;
    }

    /** ImageDraw.rectangle((x0, y0, x1, y1), fill): both corners inclusive. */
    public void fillRect(int x0, int y0, int x1, int y1, int argb) {
        for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) set(x, y, argb);
    }

    /** One segment of ImageDraw.line, width 1: Pillow's Bresenham, which leaves out the end point. */
    public void line(int x0, int y0, int x1, int y1, int argb) {
        int dx = x1 - x0, dy = y1 - y0, xs = 1, ys = 1;
        if (dx < 0) {
            dx = -dx;
            xs = -1;
        }
        if (dy < 0) {
            dy = -dy;
            ys = -1;
        }
        if (dx == 0) {
            for (int i = 0; i < dy; i++, y0 += ys) set(x0, y0, argb);
        } else if (dy == 0) {
            for (int i = 0; i < dx; i++, x0 += xs) set(x0, y0, argb);
        } else if (dx > dy) {
            int n = dx, e;
            dy += dy;
            e = dy - dx;
            dx += dx;
            for (int i = 0; i < n; i++) {
                set(x0, y0, argb);
                if (e >= 0) {
                    y0 += ys;
                    e -= dx;
                }
                e += dy;
                x0 += xs;
            }
        } else {
            int n = dy, e;
            dx += dx;
            e = dx - dy;
            dy += dy;
            for (int i = 0; i < n; i++) {
                set(x0, y0, argb);
                if (e >= 0) {
                    x0 += xs;
                    e -= dy;
                }
                e += dx;
                y0 += ys;
            }
        }
    }

    /** ImageDraw.polygon(points, fill): scanline fill of the integer polygon. */
    public void fillPolygon(int[][] points, int argb) {
        int n = points.length;
        int ymin = Integer.MAX_VALUE, ymax = Integer.MIN_VALUE;
        for (int[] p : points) {
            ymin = Math.min(ymin, p[1]);
            ymax = Math.max(ymax, p[1]);
        }
        for (int y = ymin; y <= ymax; y++) {
            List<Double> xs = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                int[] a = points[i], b = points[(i + 1) % n];
                if (a[1] == b[1]) {
                    if (a[1] == y) {
                        for (int x = Math.min(a[0], b[0]); x <= Math.max(a[0], b[0]); x++) set(x, y, argb);
                    }
                    continue;
                }
                int lo = Math.min(a[1], b[1]), hi = Math.max(a[1], b[1]);
                if (y < lo || y > hi) continue;
                if (y == hi && hi != ymax) continue;
                xs.add(a[0] + (double) (y - a[1]) * (b[0] - a[0]) / (b[1] - a[1]));
            }
            xs.sort(null);
            for (int i = 0; i + 1 < xs.size(); i += 2) {
                int from = (int) Math.ceil(xs.get(i)), to = (int) Math.floor(xs.get(i + 1));
                for (int x = from; x <= to; x++) set(x, y, argb);
            }
        }
    }

    /** Rows rolled upward by {@code shift} (numpy.roll(image, -shift, axis=0)). */
    public Pix rollUp(int shift) {
        Pix out = new Pix(width, height);
        for (int y = 0; y < height; y++)
            System.arraycopy(argb, ((y + shift) % height) * width, out.argb, y * width, width);
        return out;
    }

    public boolean isEmpty() {
        for (int value : argb) if (value != 0) return false;
        return true;
    }

    public static int rgba(int r, int g, int b, int a) {
        return a << 24 | r << 16 | g << 8 | b;
    }
}
