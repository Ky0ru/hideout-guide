package fr.hideoutguide;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Tout ce qui a été relevé : départs, sorties, créatures et loot. La carte de gauche montre la ligne survolée. */
public final class StatsScreen extends Screen {
    private static final int TOP = 92, SIDE = 12, ROW = 27, ZONE = 0xFFC77DFF;
    private static final List<String> TABS = List.of("departs", "sorties", "mobs", "loot");

    /** Une ligne de la liste, et ce qu'elle montre sur la carte. */
    private record Row(String title, String detail, ItemStack icon, Atlas.Point point, String mob) {}

    private final Screen parent;
    private final MapTexture map = new MapTexture("stats");
    private final List<Containers.Kind> kinds = Containers.kinds();
    private final List<Atlas.Point> spawns, exits;
    private final List<Stats.Sight> sights;
    private final List<Stats.Zone> zones;
    private String tab = TABS.getFirst();
    private List<Row> rows = List.of();
    private final Pan pan = new Pan();
    private boolean placed;
    private int scroll;

    public StatsScreen(Screen parent) {
        super(Component.literal(Lang.t("Stats et points de spawn", "Stats and spawn points")));
        this.parent = parent;
        if (!GuideMap.active()) GuideMap.atlas.preview();
        var area = GuideMap.atlas.current();
        List<Atlas.Point> points = area == null ? List.of() : GuideMap.atlas.visible();
        spawns = points.stream().filter(Atlas.Point::spawn).toList();
        exits = points.stream().filter(p -> p.exit() && !p.spawn()).toList();
        sights = area == null ? List.of() : Stats.sights(area.id);
        zones = Stats.zones(sights);
    }

    private int mapW() {
        return (width - 3 * SIDE) * 45 / 100;
    }

    private int h() {
        return height - TOP - 38;
    }

    private int listX() {
        return 2 * SIDE + mapW();
    }

    private int fit() {
        return Math.max(1, h() / ROW);
    }

    private int size() {
        return tab.equals("loot") ? kinds.size() : rows.size();
    }

    private static String title(String tab) {
        return switch (tab) {
            case "departs" -> Lang.t("Départs", "Spawns");
            case "sorties" -> Lang.t("Sorties", "Exits");
            case "mobs" -> "Mobs";
            default -> "Loot";
        };
    }

    public void open(String name) {
        tab = name;
        scroll = 0;
        rebuildWidgets();
    }

    @Override
    protected void init() {
        rows = build();
        int w = (width - SIDE - listX() + 4) / TABS.size();
        for (int i = 0; i < TABS.size(); i++) {
            String t = TABS.get(i);
            Ui.Themed b = addRenderableWidget(Ui.button(Component.literal(title(t)), x -> open(t)).bounds(listX() + i * w, 68, w - 4, 18).build());
            b.selected = t.equals(tab);
        }
        addRenderableWidget(Ui.button(Component.literal(Lang.t("Retour", "Back")), b -> onClose()).bounds(width - SIDE - 80, height - 30, 80, 20).build());
        if (placed) return;
        placed = true;
        int[] b = GuideMap.atlas.bounds();
        if (b == null) b = new int[]{0, 0, 16, 16};
        pan.look((b[0] + b[2]) / 2.0, (b[1] + b[3]) / 2.0, Math.max((b[2] - b[0]) / (double) mapW(), (b[3] - b[1]) / (double) h()));
    }

    private static String raids(int n) {
        return n + (n > 1 ? " raids" : " raid");
    }

    private List<Row> build() {
        List<Row> out = new ArrayList<>();
        switch (tab) {
            case "departs" -> {
                for (Atlas.Point p : spawns) {
                    int n = (int) Links.from(p.x, p.z).stream().map(s -> s.x() + "," + s.z()).distinct().count();
                    out.add(new Row(p.x + " / " + p.z, n == 0 ? Lang.t("sorties pas encore connues", "exits not known yet") : n + (n > 1 ? Lang.t(" sorties connues", " known exits") : Lang.t(" sortie connue", " known exit")), ItemStack.EMPTY, p, null));
                }
            }
            case "sorties" -> {
                for (Atlas.Point p : exits) {
                    Map<String, Integer> by = new TreeMap<>();
                    for (Links.Seen s : Links.at(p.x, p.z)) by.merge(s.kind(), s.raids(), Integer::sum);
                    String d = String.join(", ", by.entrySet().stream().map(e -> e.getKey() + " : " + raids(e.getValue())).toList());
                    out.add(new Row(p.x + " / " + p.z, d.isEmpty() ? Lang.t("genre pas encore connu", "kind not known yet") : d, ItemStack.EMPTY, p, null));
                }
            }
            case "mobs" -> {
                Map<String, List<Stats.Sight>> by = new TreeMap<>();
                for (Stats.Sight s : sights) by.computeIfAbsent(s.mob(), k -> new ArrayList<>()).add(s);
                by.entrySet().stream().sorted((a, b) -> b.getValue().size() - a.getValue().size()).forEach(e -> {
                    int n = e.getValue().size(), r = (int) e.getValue().stream().mapToLong(Stats.Sight::raid).distinct().count();
                    Containers.Kind k = Containers.bodies(Mobs.title(e.getKey()));
                    String searched = k == null ? "" : " · " + k.opened() + (k.opened() > 1 ? Lang.t(" corps fouillés, vides ", " bodies searched, empty ") : Lang.t(" corps fouillé, vide ", " body searched, empty ")) + k.empty() + "/" + k.opened();
                    out.add(new Row(Mobs.title(e.getKey()), Lang.t("croisé ", "met ") + n + Lang.t(" fois · ", n > 1 ? " times · " : " time · ") + raids(r) + searched, Mobs.icon(e.getKey()), null, e.getKey()));
                });
            }
            default -> { }
        }
        return out;
    }

    private boolean over(double mx, double my) {
        return mx >= SIDE && mx < SIDE + mapW() && my >= TOP && my < TOP + h();
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent e, boolean twice) {
        return super.mouseClicked(e, twice) || pan.press(e.button(), over(e.x(), e.y()));
    }

    @Override
    public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent e) {
        pan.release();
        return super.mouseReleased(e);
    }

    @Override
    public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent e, double dx, double dy) {
        return pan.drag(dx, dy) || super.mouseDragged(e, dx, dy);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (over(mx, my) && sy != 0) {
            pan.zoom(map, mx - SIDE, my - TOP, sy);
            return true;
        }
        scroll = Math.clamp(scroll - (int) Math.signum(sy), 0, Math.max(0, size() - fit()));
        return true;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractBackground(g, mouseX, mouseY, delta);
        Ui.panel(g, 3, 3, width - 6, height - 6);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        Ui.title(g, font, getTitle().getString(), SIDE, 13, width - 2 * SIDE);
        List<Quests.Raid> all = HideoutGuide.quests().raids();
        long out = all.stream().filter(r -> r.sorti).count();
        String[][] tiles = {{Lang.t("Tes raids", "Your raids"), "" + all.size()}, {Lang.t("Extraits", "Extracted"), all.isEmpty() ? "-" : Math.round(100f * out / all.size()) + "%"},
                {title("departs"), "" + spawns.size()}, {title("sorties"), "" + exits.size()}, {Lang.t("Mobs croisés", "Mobs met"), "" + sights.size()},
                {Lang.t("Fouilles", "Searches"), "" + kinds.stream().mapToInt(Containers.Kind::opened).sum()},
                {Lang.t("Reperes", "Spotted"), "" + Containers.spotted()}};
        int w = (width - 2 * SIDE + 4) / tiles.length;
        for (int i = 0; i < tiles.length; i++) {
            int x = SIDE + i * w;
            g.fill(x, 32, x + w - 4, 60, 0xFF090B08);
            g.fill(x + 1, 33, x + w - 5, 59, 0xFF2D3027);
            g.text(font, RaidLog.cut(font, tiles[i][0], w - 14), x + 5, 36, Ui.MUTED);
            g.text(font, tiles[i][1], x + 5, 48, Ui.TEXT);
        }
        Row hovered = null;
        if (mouseX >= listX() && mouseX < width - SIDE && mouseY >= TOP && mouseY < TOP + fit() * ROW) {
            int i = scroll + (mouseY - TOP) / ROW;
            if (i < rows.size()) hovered = rows.get(i);
        }
        g.text(font, RaidLog.cut(font, tab.equals("loot") ? Lang.t("Tes fouilles. Passe sur une ligne pour n'en voir qu'un type", "Your searches. Hover a row to see one kind") : Lang.t("Passe sur une ligne pour la voir sur la carte", "Hover a row to see it on the map"), listX() - SIDE - 6), SIDE, 74, Ui.MUTED);
        drawMap(g, hovered, mouseX, mouseY);
        int right = width - SIDE;
        if (size() == 0) g.text(font, Lang.t("Rien de relevé pour l'instant", "Nothing logged yet"), listX(), TOP + 4, Ui.MUTED);
        for (int i = scroll; i < Math.min(size(), scroll + fit()); i++) {
            int y = TOP + (i - scroll) * ROW;
            if (tab.equals("loot")) {
                loot(g, font, kinds.get(i), listX(), y, right - listX(), Math.min(130, (right - listX()) / 3), mouseX, mouseY);
                continue;
            }
            Row r = rows.get(i);
            g.fill(listX(), y, right, y + 24, r == hovered ? 0xFF36382E : 0xFF22241D);
            if (r.point != null) GuideMap.pin(g, listX() + 12, y + 12, r.point);
            else {
                g.fill(listX() + 1, y + 1, listX() + 23, y + 23, 0xFF565B4C);
                Mobs.draw(g, r.mob, listX() + 2, y + 2, 20);
            }
            g.text(font, RaidLog.cut(font, r.title, right - listX() - 32), listX() + 27, y + 3, Ui.TEXT);
            g.text(font, RaidLog.cut(font, r.detail, right - listX() - 32), listX() + 27, y + 14, Ui.MUTED);
        }
        String note = tab.equals("loot") ? Lang.t("Taux en % à partir de 5 fouilles", "Rates in % from 5 searches on")
                : tab.equals("mobs") ? Lang.t("Violet : mobs revus sur plusieurs raids. Clair : vus une seule fois.", "Purple: mobs seen in several raids. Faint: seen once.") : "";
        if (size() > fit()) note += (note.isEmpty() ? "" : " · ") + (scroll + 1) + "-" + Math.min(size(), scroll + fit()) + " / " + size() + Lang.t(" · molette", " · scroll");
        g.text(font, RaidLog.cut(font, note, width - 2 * SIDE - 90), SIDE, height - 24, Ui.MUTED);
    }

    private int px(int x) {
        return SIDE + (int) map.screenX(x + 0.5);
    }

    private int py(int z) {
        return TOP + (int) map.screenY(z + 0.5);
    }

    private void drawMap(GuiGraphicsExtractor g, Row hovered, int mouseX, int mouseY) {
        pan.apply(map, mapW(), h());
        map.draw(g, SIDE, TOP);
        g.outline(SIDE - 1, TOP - 1, mapW() + 2, h() + 2, 0xFF575A4A);
        g.enableScissor(SIDE, TOP, SIDE + mapW(), TOP + h());
        if (tab.equals("mobs")) {
            String mob = hovered == null ? null : hovered.mob;
            Stats.Zone over = null;
            for (Stats.Zone z : zones) {
                if (mob != null && !z.mobs().containsKey(mob)) continue;
                int r = Math.max(5, (int) (z.radius() / map.scale)), x = px(z.x()), y = py(z.z());
                disc(g, x, y, r, ZONE & 0xFFFFFF | (z.sure() ? 0x70 : 0x30) << 24);
                if (Math.hypot(mouseX - x, mouseY - y) <= r) over = z;
            }
            for (Stats.Sight s : sights) if (mob == null || s.mob().equals(mob)) GuideMap.dot(g, px(s.x()), py(s.z()), ZONE);
            if (over != null && mob == null) {
                List<Component> tip = new ArrayList<>();
                tip.add(Component.literal(over.sure() ? Lang.t("Zone de spawn", "Spawn zone") : Lang.t("Vu une seule fois", "Seen only once")).withStyle(net.minecraft.ChatFormatting.GOLD));
                over.mobs().entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).forEach(e -> tip.add(Component.literal(Mobs.title(e.getKey()) + (e.getValue() > 1 ? " ×" + e.getValue() : ""))));
                tip.add(Component.literal(raids(over.raids())).withStyle(net.minecraft.ChatFormatting.GRAY));
                g.setComponentTooltipForNextFrame(font, tip, mouseX, mouseY);
            }
        } else if (tab.equals("loot")) {
            int i = scroll + (mouseY - TOP) / ROW;
            boolean row = mouseX >= listX() && mouseX < width - SIDE && mouseY >= TOP && mouseY < TOP + fit() * ROW && i < kinds.size();
            Looted.draw(g, font, map, SIDE, TOP, mapW(), h(), row ? kinds.get(i).name() : null, null, over(mouseX, mouseY) ? mouseX : -99, mouseY);
        } else {
            if (!tab.equals("sorties")) for (Atlas.Point p : spawns) GuideMap.pin(g, px(p.x), py(p.z), p);
            if (!tab.equals("departs")) for (Atlas.Point p : exits) GuideMap.pin(g, px(p.x), py(p.z), p);
            if (hovered != null && hovered.point != null) {
                Atlas.Point p = hovered.point;
                if (p.spawn()) for (Links.Seen s : Links.from(p.x, p.z)) {
                    Exits.icon(g, px(s.x()), py(s.z()), true);
                    dotted(g, px(p.x), py(p.z), px(s.x()), py(s.z()));
                }
                g.outline(px(p.x) - 6, py(p.z) - 6, 13, 13, 0xFFFFFFFF);
            }
        }
        g.disableScissor();
    }

    private static void dotted(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1) {
        int steps = Math.max(1, (int) Math.hypot(x1 - x0, y1 - y0) / 5);
        for (int k = 1; k < steps; k++) {
            int x = x0 + (x1 - x0) * k / steps, y = y0 + (y1 - y0) * k / steps;
            g.fill(x, y, x + 2, y + 2, Ui.TITLE);
        }
    }

    private static void disc(GuiGraphicsExtractor g, int x, int y, int r, int color) {
        for (int dy = -r; dy <= r; dy++) {
            int half = (int) Math.sqrt(r * r - dy * dy);
            g.fill(x - half, y + dy, x + half + 1, y + dy + 1, color);
        }
    }

    /** Un type de coffre : son nom, le nombre de fouilles, puis ses items du plus au moins fréquent. */
    static void loot(GuiGraphicsExtractor g, Font font, Containers.Kind k, int x, int y, int w, int names, int mouseX, int mouseY) {
        g.fill(x, y, x + w, y + 24, 0xFF22241D);
        g.text(font, RaidLog.cut(font, k.name(), names - 8), x + 27, y + 3, Ui.TEXT);
        g.text(font, k.opened() + (k.opened() > 1 ? Lang.t(" fouilles", " searches") : Lang.t(" fouille", " search")), x + 27, y + 14, Ui.MUTED);
        Looted.icon(g, k.model(), 22, x + 1, y + 1);
        int ix = x + names + 22;
        // Les fouilles sans rien d'abord : elles comptent dans tous les taux de la ligne.
        String none = k.items().isEmpty() ? Lang.t("toujours vide", "always empty") : Lang.t("Vide ", "Empty ") + (k.opened() < 5 ? k.empty() + "/" + k.opened() : Math.round(100f * k.empty() / k.opened()) + "%");
        g.text(font, none, ix, y + 8, k.empty() > 0 ? 0xFFFF9A5C : Ui.MUTED);
        if (mouseX >= ix && mouseX < ix + font.width(none) && mouseY >= y && mouseY < y + 24)
            g.setComponentTooltipForNextFrame(font, List.of(Component.literal(Lang.t("Rien trouvé : ", "Nothing found: ") + k.empty() + Lang.t(" fois sur ", " times out of ") + k.opened())), mouseX, mouseY);
        ix += font.width(Lang.t("Vide 100%", "Empty 100%")) + 8;
        for (Containers.Rate r : k.items()) {
            // Sur trop peu de fouilles, un pourcentage tromperait : on écrit le nombre de fois.
            String p = k.opened() < 5 ? r.hits() + "/" + k.opened() : r.percent() + "%";
            int cell = 24 + font.width(p) + 8;
            if (ix + cell > x + w) break;
            Ui.item(g, font, ItemIcons.find(r.item()), 1, false, ix, y + 2);
            g.text(font, p, ix + 23, y + 8, k.opened() < 5 ? Ui.MUTED : Ui.TEXT);
            if (mouseX >= ix && mouseX < ix + cell - 6 && mouseY >= y && mouseY < y + 24) {
                g.setComponentTooltipForNextFrame(font, List.of(Component.literal(r.item()), Component.literal(r.hits() + Lang.t(" fois sur ", " times out of ") + k.opened())), mouseX, mouseY);
            }
            ix += cell;
        }
    }

    @Override
    public void removed() {
        map.close();
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
