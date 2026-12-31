package fr.hideoutguide;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** Carte sur toute la fenêtre : glisser pour se déplacer, molette pour zoomer vers la souris. */
abstract class MapView extends Screen {
    static final int TOP = 28, BOTTOM = 36, SIDE = 12;
    private static final int BAR = 0xC0101110;
    final MapTexture map;
    double x, z, scale;
    private double wanted, anchorX, anchorZ, mouseX, mouseY;
    private long last;
    private boolean panning;
    private final List<int[]> labels = new ArrayList<>();

    MapView(Component title, String name) {
        super(title);
        map = new MapTexture(name);
    }

    abstract MapTexture.Tiles tiles();

    /** Bords du terrain en blocs : minX, minZ, maxX, maxZ ; null si inconnus. */
    abstract int[] bounds();

    abstract void marks(GuiGraphicsExtractor g, int mouseX, int mouseY);

    /** Échelle où tout le terrain est visible entre les deux barres. */
    double fit() {
        int[] b = bounds();
        return b == null ? 1 : Math.clamp(Math.max((b[2] - b[0]) / (double) Math.max(1, width - 40), (b[3] - b[1]) / (double) Math.max(1, height - TOP - BOTTOM - 40)), 0.1, 16);
    }

    void look(double atX, double atZ, double at) {
        x = atX;
        z = atZ;
        scale = wanted = at;
    }

    void whole() {
        int[] b = bounds();
        if (b != null) look((b[0] + b[2]) / 2.0, (b[1] + b[3]) / 2.0 + (BOTTOM - TOP) / 2.0 * fit(), fit());
        else look(minecraft.player.getX(), minecraft.player.getZ(), 0.5);
    }

    @Override
    protected void init() {
        if (scale == 0) whole();
    }

    private void place() {
        long now = System.nanoTime();
        double dt = Math.min(0.1, (now - last) / 1e9);
        last = now;
        if (Math.abs(Math.log(wanted / scale)) > 0.001) {
            double next = scale * Math.pow(wanted / scale, 1 - Math.exp(-dt * 16));
            // Le point sous la souris reste sous la souris.
            x = anchorX + (x - anchorX) * next / scale;
            z = anchorZ + (z - anchorZ) * next / scale;
            scale = next;
        }
        int[] b = bounds();
        if (b != null) {
            x = Math.clamp(x, b[0], b[2]);
            z = Math.clamp(z, b[1], b[3]);
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float delta) {
        place();
        map.update(tiles(), width, height, x, z, scale);
        map.draw(g, 0, 0);
        labels.clear();
        marks(g, mx, my);
        g.fill(0, 0, width, TOP, BAR);
        g.fill(0, height - BOTTOM, width, height, BAR);
    }

    boolean inside(double mx, double my) {
        return my >= TOP && my < height - BOTTOM && mx >= 0 && mx < width;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean twice) {
        if (super.mouseClicked(e, twice)) return true;
        setFocused(null);
        panning = e.button() == Ui.LEFT && inside(e.x(), e.y());
        return panning;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent e) {
        panning = false;
        return super.mouseReleased(e);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
        if (!panning) return super.mouseDragged(e, dx, dy);
        x -= dx * scale;
        z -= dy * scale;
        anchorX -= dx * scale;
        anchorZ -= dy * scale;
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (!inside(mx, my) || sy == 0) return super.mouseScrolled(mx, my, sx, sy);
        anchorX = map.blockX(mx);
        anchorZ = map.blockZ(my);
        wanted = Math.clamp(wanted * Math.pow(1.35, -sy), 0.05, Math.max(1, fit() * 1.5));
        return true;
    }

    /** Nom d'un repère : dessous, sinon dessus ; caché s'il en recouvre un autre, sauf sous la souris. */
    void reserve(int px, int py) {
        labels.add(new int[]{px - 5, py - 5, px + 5, py + 5});
    }

    void label(GuiGraphicsExtractor g, String text, String detail, int detailColor, int px, int py, boolean hovered) {
        Font f = font;
        boolean two = !detail.isEmpty();
        int half = Math.max(f.width(text), two ? f.width(detail) : 0) / 2 + 2, h = two ? 21 : 11;
        for (int y : new int[]{py + 6, py - 7 - h}) {
            int[] r = {px - half, y, px + half, y + h};
            boolean free = labels.stream().noneMatch(o -> r[0] < o[2] && r[2] > o[0] && r[1] < o[3] && r[3] > o[1]);
            if (!free && !hovered) continue;
            labels.add(r);
            if (hovered) g.fill(r[0], r[1] - 1, r[2], r[3], 0xE0101110);
            g.centeredText(f, text, px, y, 0xFFFFFFFF);
            if (two) g.centeredText(f, detail, px, y + 10, detailColor);
            return;
        }
    }

    @Override
    public void removed() {
        map.close();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
