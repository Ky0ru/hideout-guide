package fr.hideoutguide;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.util.List;

/** Grande carte : glisser pour se déplacer, molette pour zoomer, clic droit pour poser ou modifier un waypoint. */
public final class MapScreen extends MapView {
    private static final List<String> MODES = List.of("proche", "large", "entière", "masquée");
    private static final MapTexture ANY = new MapTexture("");
    private int[] bounds;
    private int age;
    /** Item cherché : seuls les lieux où il a été trouvé sont montrés ; null pour la carte normale. */
    private final String item;
    private final net.minecraft.client.gui.screens.Screen back;

    public MapScreen() {
        this(null, null);
    }

    MapScreen(String item, net.minecraft.client.gui.screens.Screen back) {
        super(Component.literal(Lang.t("Carte", "Map")), "grande_carte");
        this.item = item;
        this.back = back;
        if (!GuideMap.active()) GuideMap.atlas.preview();
        bounds = GuideMap.atlas.bounds();
        ANY.update(GuideMap.atlas, 1, 1, 0, 0, 1);
    }

    @Override
    MapTexture.Tiles tiles() {
        return ANY.source();
    }

    @Override
    int[] bounds() {
        return bounds;
    }

    @Override
    protected void init() {
        super.init();
        Atlas.Area area = GuideMap.atlas.current();
        if (area != null) {
            EditBox name = addRenderableWidget(Ui.box(font, SIDE, 4, 140, "carte"));
            name.setValue(area.name);
            name.setResponder(GuideMap.atlas::rename);
        }
        int y = height - 28;
        addRenderableWidget(Ui.button(Component.literal(Lang.t("Mini-carte : ", "Minimap: ") + mode()), w -> change(() ->
                GuideMap.atlas.minimap(MODES.get((MODES.indexOf(GuideMap.atlas.minimap()) + 1) % MODES.size())))).bounds(SIDE, y, 120, 20).build());
        addRenderableWidget(Ui.button(Component.literal(Lang.t("Waypoints : ", "Waypoints: ") + (GuideMap.atlas.showPoints() ? Lang.t("oui", "yes") : Lang.t("non", "no"))), w -> change(() ->
                GuideMap.atlas.showPoints(!GuideMap.atlas.showPoints()))).bounds(SIDE + 124, y, 100, 20).build());
        if (width >= 500) addRenderableWidget(Ui.button(Component.literal(Lang.t("Fouilles : ", "Searched: ") + (HideoutGuide.data().looted() ? Lang.t("oui", "yes") : Lang.t("non", "no"))), w -> {
            HideoutGuide.data().toggleLooted();
            HideoutGuide.save();
            rebuildWidgets();
        }).bounds(SIDE + 228, y, 100, 20).build());
        if (width >= 640) addRenderableWidget(Ui.button(Component.literal(Lang.t("Fermés : ", "Locked: ") + (HideoutGuide.data().locks() ? Lang.t("oui", "yes") : Lang.t("non", "no"))), w -> {
            HideoutGuide.data().toggleLocks();
            HideoutGuide.save();
            rebuildWidgets();
        }).bounds(SIDE + 332, y, 100, 20).build());
        Button here = addRenderableWidget(Ui.button(Component.literal(Lang.t("Ma position", "My position")), w -> look(minecraft.player.getX(), minecraft.player.getZ(), 0.25)).bounds(width - SIDE - 80, y, 80, 20).build());
        here.active = GuideMap.active();
        if (width >= 420) addRenderableWidget(Ui.button(Component.literal("Stats"), w -> minecraft.gui.setScreen(new StatsScreen(this))).bounds(width - SIDE - 144, y, 60, 20).build());
    }

    private static String mode() {
        String m = GuideMap.atlas.minimap();
        return Lang.french ? m : List.of("close", "wide", "full", "hidden").get(Math.max(0, MODES.indexOf(m)));
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractBackground(g, mouseX, mouseY, delta);
        if (GuideMap.atlas.current() != null) Ui.field(g, SIDE, 4, 140);
    }

    private interface Change {
        void run() throws IOException;
    }

    private void change(Change c) {
        PointScreen.attempt(c::run);
        rebuildWidgets();
    }

    private Atlas.Point at(double mx, double my) {
        for (Atlas.Point p : GuideMap.atlas.visible()) {
            if (Math.hypot(map.screenX(p.x + 0.5) - mx, map.screenY(p.z + 0.5) - my) < 6) return p;
        }
        return null;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean twice) {
        if (super.mouseClicked(e, twice)) return true;
        if (e.button() != Ui.RIGHT || !inside(e.x(), e.y())) return false;
        Atlas.Point p = at(e.x(), e.y());
        minecraft.gui.setScreen(p != null ? new PointScreen(this, p) : new PointScreen(this,
                (int) Math.floor(map.blockX(e.x())), null, (int) Math.floor(map.blockZ(e.y()))));
        return true;
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(back);
    }

    @Override
    public void tick() {
        if (++age % 20 == 0) bounds = GuideMap.atlas.bounds();
    }

    @Override
    void marks(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        // Un nom ne passe jamais sur le logo d'à côté.
        for (Atlas.Point p : GuideMap.atlas.visible()) reserve((int) map.screenX(p.x + 0.5), (int) map.screenY(p.z + 0.5));
        if (item == null && HideoutGuide.data().looted()) Looted.draw(g, font, map, 0, 0, width, height, null, null, at(mouseX, mouseY) == null && inside(mouseX, mouseY) ? mouseX : -99, mouseY);
        if (item == null && HideoutGuide.data().locks()) Locks.draw(g, font, map, width, height, at(mouseX, mouseY) == null && inside(mouseX, mouseY) ? mouseX : -99, mouseY);
        for (int pass = 0; pass < 2; pass++) for (Atlas.Point p : GuideMap.atlas.visible()) {
            int px = (int) map.screenX(p.x + 0.5), py = (int) map.screenY(p.z + 0.5);
            boolean hovered = Math.hypot(px - mouseX, py - mouseY) < 7;
            if (hovered != (pass == 1) || item != null && !p.exit()) continue;
            GuideMap.pin(g, px, py, p);
            if (hovered && (p.spawn() || p.exit())) links(g, p, mouseX, mouseY);
            // Les départs seront nombreux : leur nom ne s'affiche qu'au survol.
            if (!p.spawn() || hovered) label(g, Exits.name(p), "", 0, px, py, hovered);
        }
        Allies.big(minecraft, g, font, map);
        if (minecraft.player != null && GuideMap.active()) GuideMap.player(minecraft, g, map, 0, 0);
        // L'item cherché passe au-dessus de tout le reste.
        if (item != null) Looted.draw(g, font, map, 0, 0, width, height, null, item, inside(mouseX, mouseY) ? mouseX : -99, mouseY);
    }

    /** Sorties déjà obtenues depuis ce départ, ou genres déjà vus à cette sortie. */
    private void links(GuiGraphicsExtractor g, Atlas.Point p, int mouseX, int mouseY) {
        java.util.List<Links.Seen> seen = p.spawn() ? Links.from(p.x, p.z) : Links.at(p.x, p.z);
        java.util.List<Component> tip = new java.util.ArrayList<>();
        tip.add(Component.literal(p.spawn() ? Lang.t("Sorties depuis ce départ", "Exits from this spawn") : Exits.name(p)).withStyle(net.minecraft.ChatFormatting.GOLD));
        if (seen.isEmpty()) tip.add(Component.literal(Lang.t("Aucune relevée pour l'instant", "None logged yet")).withStyle(net.minecraft.ChatFormatting.GRAY));
        for (Links.Seen s : seen) {
            tip.add(Component.literal(s.kind() + (p.spawn() ? " : " + s.x() + " / " + s.z() : "") + " · " + s.raids() + (s.raids() > 1 ? " raids" : " raid")));
            if (!p.spawn()) continue;
            int x0 = (int) map.screenX(p.x + 0.5), y0 = (int) map.screenY(p.z + 0.5), x1 = (int) map.screenX(s.x() + 0.5), y1 = (int) map.screenY(s.z() + 0.5);
            int steps = Math.min(400, Math.max(1, (int) Math.hypot(x1 - x0, y1 - y0) / 5));
            for (int k = 1; k < steps; k++) {
                int x = x0 + (x1 - x0) * k / steps, y = y0 + (y1 - y0) * k / steps;
                g.fill(x, y, x + 2, y + 2, 0xFFF4B645);
            }
        }
        g.setComponentTooltipForNextFrame(font, tip, mouseX, mouseY);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        if (GuideMap.atlas.current() == null) g.text(font, GuideMap.active() ? Lang.t("Carte pas encore reconnue", "Map not recognised yet")
                : Lang.t("La carte se remplit pendant tes raids", "The map fills in during your raids"), SIDE, 10, Ui.MUTED);
        if (item != null) g.centeredText(font, RaidLog.cut(font, Lang.t("Où tu as trouvé : ", "Where you found: ") + item, width - 2 * SIDE - 300), width / 2, 10, Ui.TITLE);
        if (inside(mouseX, mouseY)) {
            String s = "x " + (int) Math.floor(map.blockX(mouseX)) + "   z " + (int) Math.floor(map.blockZ(mouseY));
            g.text(font, s, width - SIDE - font.width(s), 10, 0xFFFFFFFF);
        }
        g.fill(0, height - BOTTOM - 16, width, height - BOTTOM, 0xC0101110);
        g.text(font, Lang.t("Clic gauche enfoncé : déplacer · Molette : zoomer · Clic droit : poser ou modifier un waypoint", "Hold left click: move · Wheel: zoom · Right-click: add or edit a waypoint"), SIDE, height - BOTTOM - 12, Ui.MUTED);
        if (Containers.count() > 0) {
            String boxes = Lang.t("Coffres notés : ", "Containers logged: ") + Containers.count();
            g.text(font, boxes, width - SIDE - font.width(boxes), height - BOTTOM - 12, Ui.MUTED);
        }
    }

    @Override
    public void removed() {
        super.removed();
        GuideMap.save();
    }
}
