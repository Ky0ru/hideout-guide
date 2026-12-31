package fr.hideoutguide;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Éditeur de l'affichage : chaque élément se glisse à la souris, avec un aimant sur les bords, le milieu et les autres éléments. */
public final class HudScreen extends Screen {
    private static final int SNAP = 5, GAP = 2;
    private static final Map<String, String[]> NAMES = Map.of(
            Hud.MAP, new String[]{"Minimap", "Minimap"}, Hud.BAG, new String[]{"Valeur du sac", "Bag value"}, Hud.QUEST, new String[]{"Items de quête", "Quest items"},
            Hud.RADIO, new String[]{"Radio", "Radio"}, Hud.ALERTS, new String[]{"Alertes de santé", "Health alerts"}, Hud.NOTICES, new String[]{"Notifications", "Notifications"},
            Hud.SHELTER, new String[]{"Plan du bunker", "Bunker map"});

    private final Screen parent;
    private String held;
    /** Élément cliqué, et le coin de ses boutons de taille : ils ne bougent pas pendant qu'on règle. */
    private String chosen;
    private int toolX, toolY;
    private static final int TOOL = 16, LABEL = 40;
    private double grabX, grabY;
    /** Repères de l'aimant pendant le déplacement ; -1 : aucun. */
    private int guideX = -1, guideY = -1;

    public HudScreen(Screen parent) {
        super(Component.literal(Lang.t("Placer l'affichage", "Place the HUD")));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int x = width / 2 - 168, y = height / 2 + 12;
        GuideData data = HideoutGuide.data();
        addRenderableWidget(Ui.button(Component.literal(Lang.t("Style : ", "Style: ") + (data.soft() ? Lang.t("discret", "subtle") : Lang.t("cadres", "framed"))), b -> {
            data.nextStyle();
            HideoutGuide.save();
            rebuildWidgets();
        }).bounds(x, y, 108, 20).build());
        addRenderableWidget(Ui.button(Component.literal(Lang.t("Tout remettre", "Reset all")), b -> {
            data.hud().clear();
            data.sizes().clear();
            chosen = null;
            HideoutGuide.save();
        }).bounds(x + 114, y, 108, 20).build());
        addRenderableWidget(Ui.button(Component.literal(Lang.t("Terminé", "Done")), b -> onClose()).bounds(x + 228, y, 108, 20).build());
    }

    private String at(double mx, double my) {
        String out = null;
        for (var e : Hud.boxes.entrySet()) {
            int[] b = e.getValue();
            // Le plus petit l'emporte : il peut être posé sur la minimap.
            if (mx >= b[0] && mx < b[0] + b[2] && my >= b[1] && my < b[1] + b[3] && (out == null || b[2] * b[3] < Hud.boxes.get(out)[2] * Hud.boxes.get(out)[3])) out = e.getKey();
        }
        return out;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean twice) {
        int way = e.button() == Ui.LEFT ? tool(e.x(), e.y()) : 0;
        if (way != 0) {
            resize(chosen, way);
            return true;
        }
        if (super.mouseClicked(e, twice)) return true;
        String id = at(e.x(), e.y());
        choose(id);
        if (id == null) return false;
        if (e.button() == Ui.RIGHT) {
            HideoutGuide.data().hud().remove(id);
            HideoutGuide.data().sizes().remove(id);
            chosen = null;
            HideoutGuide.save();
            return true;
        }
        if (e.button() != Ui.LEFT) return false;
        held = id;
        grabX = e.x() - Hud.boxes.get(id)[0];
        grabY = e.y() - Hud.boxes.get(id)[1];
        return true;
    }

    private void choose(String id) {
        chosen = id;
        int[] b = id == null ? null : Hud.boxes.get(id);
        if (b == null) {
            chosen = null;
            return;
        }
        int w = TOOL * 2 + LABEL;
        toolX = Math.clamp(b[0] + (b[2] - w) / 2, 2, Math.max(2, width - w - 2));
        toolY = b[1] + b[3] + 4;
        if (toolY + TOOL > height - 2) toolY = Math.max(2, b[1] - TOOL - 4);
    }

    /** Bouton de taille sous la souris : -1, 1, ou 0 pour aucun. */
    private int tool(double mx, double my) {
        if (chosen == null || held != null || my < toolY || my >= toolY + TOOL || mx < toolX) return 0;
        return mx < toolX + TOOL ? -1 : mx >= toolX + TOOL + LABEL && mx < toolX + TOOL * 2 + LABEL ? 1 : 0;
    }

    private static void resize(String id, int way) {
        Hud.resize(id, way);
        HideoutGuide.save();
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        String id = at(mx, my);
        if (id == null) id = chosen;
        if (id == null || sy == 0) return super.mouseScrolled(mx, my, sx, sy);
        if (!id.equals(chosen)) choose(id);
        resize(id, sy > 0 ? 1 : -1);
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
        if (held == null) return super.mouseDragged(e, dx, dy);
        int[] b = Hud.boxes.get(held);
        if (b == null) return true;
        int x = (int) Math.round(e.x() - grabX), y = (int) Math.round(e.y() - grabY);
        guideX = guideY = -1;
        if (!minecraft.hasControlDown()) {
            List<int[]> others = Hud.boxes.entrySet().stream().filter(o -> !o.getKey().equals(held)).map(Map.Entry::getValue).toList();
            int[] sx = snap(x, b[2], width, others, 0), sy = snap(y, b[3], height, others, 1);
            x = sx[0];
            guideX = sx[1];
            y = sy[0];
            guideY = sy[1];
        }
        x = Math.clamp(x, 0, Math.max(0, width - b[2]));
        y = Math.clamp(y, 0, Math.max(0, height - b[3]));
        HideoutGuide.data().hud().put(held, Hud.save(x, y, b[2], b[3], width, height));
        return true;
    }

    /** Place aimantée la plus proche sur un axe, et la position du trait à montrer. */
    public static int[] snap(int at, int size, int room, List<int[]> others, int axis) {
        List<int[]> stops = new ArrayList<>(List.of(new int[]{Hud.EDGE, Hud.EDGE}, new int[]{(room - size) / 2, room / 2}, new int[]{room - Hud.EDGE - size, room - Hud.EDGE}));
        for (int[] o : others) {
            int from = o[axis], to = o[axis] + o[axis + 2];
            stops.add(new int[]{from, from});
            stops.add(new int[]{to - size, to});
            stops.add(new int[]{to + GAP, to});
            stops.add(new int[]{from - GAP - size, from});
        }
        int[] best = {at, -1};
        int near = SNAP + 1;
        for (int[] s : stops) {
            if (Math.abs(s[0] - at) >= near) continue;
            near = Math.abs(s[0] - at);
            best = s;
        }
        return best;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent e) {
        if (held != null) {
            choose(held);
            held = null;
            guideX = guideY = -1;
            HideoutGuide.save();
        }
        return super.mouseReleased(e);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        // Pas de flou : il faut voir les panneaux du serveur pour ne pas les recouvrir.
        g.fill(0, 0, width, height, 0x30000000);
        Hud.boxes.clear();
        Hud.editing = true;
        try {
            if (Shelter.active()) Shelter.hud(g);
            else GuideMap.hud(g);
            Notice.sample(g, font);
        } finally {
            Hud.editing = false;
        }
        Ui.panel(g, width / 2 - 178, height / 2 - 28, 356, 70);
        String over = held != null ? held : at(mouseX, mouseY);
        for (var e : Hud.boxes.entrySet()) {
            int[] b = e.getValue();
            g.outline(b[0] - 1, b[1] - 1, b[2] + 2, b[3] + 2, e.getKey().equals(over) || e.getKey().equals(chosen) ? Ui.TITLE : 0x70FFFFFF);
        }
        if (guideX >= 0) g.fill(guideX, 0, guideX + 1, height, 0xA0F4B645);
        if (guideY >= 0) g.fill(0, guideY, width, guideY + 1, 0xA0F4B645);
        if (over != null && held == null && tool(mouseX, mouseY) == 0) g.setTooltipForNextFrame(font, Component.literal(name(over)), mouseX, mouseY);
    }

    private static String name(String id) {
        String[] n = NAMES.get(id);
        return Lang.t(n[0], n[1]);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        int y = height / 2 - 18;
        g.centeredText(font, Lang.t("Glisse un élément pour le placer, clique dessus pour sa taille", "Drag an element to place it, click it to resize it"), width / 2, y, Ui.TITLE);
        g.centeredText(font, Lang.t("Molette : taille · Clic droit : le remettre · Ctrl : sans aimant", "Wheel: size · Right click: reset it · Ctrl: no snapping"), width / 2, y + 12, Ui.TEXT);
        if (chosen == null || held != null) return;
        int over = tool(mouseX, mouseY);
        Ui.panel(g, toolX - 2, toolY - 2, TOOL * 2 + LABEL + 4, TOOL + 4);
        g.centeredText(font, "-", toolX + TOOL / 2, toolY + 4, over < 0 ? Ui.TITLE : Ui.TEXT);
        g.centeredText(font, Hud.sizeName(chosen), toolX + TOOL + LABEL / 2, toolY + 4, Ui.TEXT);
        g.centeredText(font, "+", toolX + TOOL * 3 / 2 + LABEL, toolY + 4, over > 0 ? Ui.TITLE : Ui.TEXT);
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
