package fr.hideoutguide;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/** Terrain connu, découpé en carreaux gardés par la carte graphique : la déplacer ou la zoomer ne redessine rien. */
final class MapTexture {
    static final int UNKNOWN = 0xFF0B0C0A;
    /** Par niveau de détail : chunks par carreau, puis pixels par bloc. */
    private static final int[] CHUNKS = {8, 1, 1}, DETAIL = {1, 8, 16};
    private static final long BUDGET = 7_000_000;
    private static final int KEPT = 600;

    interface Tiles {
        int[] tile(int cx, int cz);

        /** Blocs du dessus, pour dessiner leur texture de près ; null si inconnus. */
        default Block[] blocks(int cx, int cz) {
            return null;
        }
    }

    private static final class Piece {
        DynamicTexture texture;
        Identifier id;
        int[][] seen;
        long used, checked;
    }

    private static final class Arrow extends DynamicTexture {
        Arrow(NativeImage image) {
            super(() -> "hideoutguide", image);
            sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        }
    }

    private static final Identifier ARROW = Identifier.fromNamespaceAndPath("hideoutguide", "joueur");
    private static boolean arrow;

    private final String name;
    @SuppressWarnings("unchecked")
    private final Map<Long, Piece>[] pieces = new Map[]{new HashMap<Long, Piece>(), new HashMap<Long, Piece>(), new HashMap<Long, Piece>()};
    private Tiles tiles;
    private int width, height;
    private long frame, stop;
    /** scale : blocs par pixel d'interface. */
    double x, z, scale = 1;
    /** Style discret : le terrain inconnu ne se dessine pas. */
    private boolean clear;

    MapTexture(String name) {
        this.name = name;
    }

    void update(Atlas atlas, int w, int h, double cx, double cz, double blocks) {
        if (!(tiles instanceof Known k && k.atlas == atlas)) tiles = new Known(atlas);
        update(tiles, w, h, cx, cz, blocks);
    }

    Tiles source() {
        return tiles;
    }

    private record Known(Atlas atlas) implements Tiles {
        @Override
        public int[] tile(int x, int z) {
            int[] inside = Inside.tile(x, z);
            return inside != null ? inside : atlas.tile(x, z);
        }

        @Override
        public Block[] blocks(int x, int z) {
            Block[] inside = Inside.blocks(x, z);
            return inside != null ? inside : Details.get(x, z);
        }
    }

    void update(Tiles from, int w, int h, double cx, double cz, double blocks) {
        tiles = from;
        width = w;
        height = h;
        x = cx;
        z = cz;
        scale = blocks;
    }

    void clear(boolean on) {
        if (clear == on) return;
        clear = on;
        close();
    }

    void draw(GuiGraphicsExtractor g, int left, int top) {
        if (tiles == null) return;
        frame++;
        stop = System.nanoTime() + BUDGET;
        g.enableScissor(left, top, left + width, top + height);
        if (!clear) g.fill(left, top, left + width, top + height, UNKNOWN);
        int ox = (int) Math.floor(x), oz = (int) Math.floor(z);
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(left + width / 2f, top + height / 2f);
        pose.scale((float) (1 / scale), (float) (1 / scale));
        pose.translate((float) (ox - x), (float) (oz - z));
        layer(g, 0, ox, oz);
        double pixels = Minecraft.getInstance().getWindow().getGuiScale() / scale;
        if (pixels >= 5) layer(g, pixels >= 12 ? 2 : 1, ox, oz);
        pose.popMatrix();
        g.disableScissor();
        for (Map<Long, Piece> m : pieces) {
            if (m.size() > KEPT) m.values().removeIf(p -> {
                if (frame - p.used < 120) return false;
                Minecraft.getInstance().getTextureManager().release(p.id);
                return true;
            });
        }
    }

    private void layer(GuiGraphicsExtractor g, int level, int ox, int oz) {
        int side = CHUNKS[level] * 16;
        int x0 = Math.floorDiv((int) Math.floor(x - width / 2.0 * scale), side), x1 = Math.floorDiv((int) Math.ceil(x + width / 2.0 * scale), side);
        int z0 = Math.floorDiv((int) Math.floor(z - height / 2.0 * scale), side), z1 = Math.floorDiv((int) Math.ceil(z + height / 2.0 * scale), side);
        // Le centre de l'écran d'abord : c'est là qu'on regarde.
        java.util.List<int[]> order = new java.util.ArrayList<>();
        for (int tx = x0; tx <= x1; tx++) for (int tz = z0; tz <= z1; tz++) order.add(new int[]{tx, tz, Math.abs(2 * tx - x0 - x1) + Math.abs(2 * tz - z0 - z1)});
        if (level > 0) order.sort(java.util.Comparator.comparingInt(o -> o[2]));
        for (int[] o : order) {
            int tx = o[0], tz = o[1];
            Piece p = piece(level, tx, tz);
            if (p == null || p.texture == null) continue;
            int size = side * DETAIL[level];
            g.blit(RenderPipelines.GUI_TEXTURED, p.id, tx * side - ox, tz * side - oz, 0f, 0f, side, side, size, size, size, size);
        }
    }

    /** Un carreau n'est refait que si son terrain a changé, dans la limite du temps accordé à chaque image. */
    private Piece piece(int level, int tx, int tz) {
        long key = (long) tx << 32 | tz & 0xFFFFFFFFL, now = System.currentTimeMillis();
        Piece p = pieces[level].computeIfAbsent(key, k -> new Piece());
        p.used = frame;
        if (now - p.checked < 250 || level > 0 && System.nanoTime() > stop) return p;
        p.checked = now;
        int n = CHUNKS[level];
        int[][] found = new int[n * n][];
        boolean any = false, changed = p.seen == null;
        for (int i = 0; i < found.length; i++) {
            found[i] = tiles.tile(tx * n + i % n, tz * n + i / n);
            any |= found[i] != null;
            changed |= p.seen != null && p.seen[i] != found[i] && !Arrays.equals(p.seen[i], found[i]);
        }
        if (!changed) return p;
        p.seen = found;
        if (!any && p.texture == null) return p;
        int size = n * 16 * DETAIL[level];
        if (p.texture == null) {
            p.id = Identifier.fromNamespaceAndPath("hideoutguide", name + "/" + level + "/" + tx + "_" + tz);
            p.texture = new DynamicTexture("hideoutguide", size, size, false);
            Minecraft.getInstance().getTextureManager().register(p.id, p.texture);
        }
        NativeImage image = p.texture.getPixels();
        for (int i = 0; i < found.length; i++) paint(image, level, i % n * 16, i / n * 16, found[i], level == 0 ? null : tiles.blocks(tx, tz), clear ? 0 : UNKNOWN);
        p.texture.upload();
        return p;
    }

    private static void paint(NativeImage image, int level, int x0, int z0, int[] colors, Block[] tops, int unknown) {
        int d = DETAIL[level], step = 16 / d;
        for (int i = 0; i < 256; i++) {
            int color = colors == null || colors[i] == Atlas.VOID ? unknown : colors[i];
            Block top = tops == null || color == unknown ? null : tops[i];
            if (top == null) {
                image.fillRect((x0 + (i & 15)) * d, (z0 + (i >> 4)) * d, d, d, color);
                continue;
            }
            for (int v = 0; v < d; v++) for (int u = 0; u < d; u++) {
                int r = 0, gr = 0, b = 0, q = step * step;
                for (int k = 0; k < q; k++) {
                    int t = Skin.paint(color, top, u * step + k % step, v * step + k / step);
                    r += t >> 16 & 255;
                    gr += t >> 8 & 255;
                    b += t & 255;
                }
                image.setPixel((x0 + (i & 15)) * d + u, (z0 + (i >> 4)) * d + v, 0xFF000000 | r / q << 16 | gr / q << 8 | b / q);
            }
        }
    }

    /** Flèche du joueur, pointe dans le sens du regard. */
    static void arrow(GuiGraphicsExtractor g, double x, double y, float yaw, int size) {
        if (!arrow) {
            arrow = true;
            Minecraft.getInstance().getTextureManager().register(ARROW, new Arrow(shape(64)));
        }
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate((float) x, (float) y);
        pose.rotate((float) Math.toRadians(yaw + 180));
        g.blit(RenderPipelines.GUI_TEXTURED, ARROW, -size / 2, -size / 2, 0f, 0f, size / 2 * 2, size / 2 * 2, 64, 64, 64, 64);
        pose.popMatrix();
    }

    private static NativeImage shape(int n) {
        NativeImage image = new NativeImage(n, n, true);
        double[][] a = {{0, -0.80}, {0.62, 0.72}, {0, 0.40}, {-0.62, 0.72}};
        for (int py = 0; py < n; py++) for (int px = 0; px < n; px++) {
            double x = (px + 0.5) / n * 2 - 1, y = (py + 0.5) / n * 2 - 1, edge = 9;
            boolean in = false;
            for (int i = 0, j = 3; i < 4; j = i++) {
                double dx = a[j][0] - a[i][0], dy = a[j][1] - a[i][1];
                if (a[i][1] > y != a[j][1] > y && x < dx * (y - a[i][1]) / dy + a[i][0]) in = !in;
                double t = Math.clamp(((x - a[i][0]) * dx + (y - a[i][1]) * dy) / (dx * dx + dy * dy), 0, 1);
                edge = Math.min(edge, Math.hypot(x - a[i][0] - t * dx, y - a[i][1] - t * dy));
            }
            double out = in ? 0 : edge, white = Math.clamp((in ? edge : -edge) * n / 2 + 0.5, 0, 1), alpha = Math.clamp((0.17 - out) * n / 2 + 0.5, 0, 1);
            int c = (int) (255 * white);
            image.setPixel(px, py, (int) (255 * alpha) << 24 | c << 16 | c << 8 | c);
        }
        return image;
    }

    boolean small() {
        return width <= 200;
    }

    double screenX(double bx) {
        return width / 2.0 + (bx - x) / scale;
    }

    double screenY(double bz) {
        return height / 2.0 + (bz - z) / scale;
    }

    double blockX(double sx) {
        return x + (sx - width / 2.0) * scale;
    }

    double blockZ(double sy) {
        return z + (sy - height / 2.0) * scale;
    }

    void close() {
        for (Map<Long, Piece> m : pieces) {
            for (Piece p : m.values()) if (p.texture != null) Minecraft.getInstance().getTextureManager().release(p.id);
            m.clear();
        }
    }
}
