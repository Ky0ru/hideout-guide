package fr.hideoutguide;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.LinkedHashMap;
import java.util.Map;

/** Place et style des éléments affichés en jeu. Sans réglage, ils s'empilent sous la minimap. */
public final class Hud {
    static final String MAP = "carte", BAG = "sac", QUEST = "quete", RADIO = "radio", ALERTS = "alertes", NOTICES = "notifications", SHELTER = "abri";
    /** Écart gardé avec les bords de l'écran. */
    static final int EDGE = 5;
    /** Vrai pendant que l'éditeur dessine : les éléments absents montrent un exemple. */
    static boolean editing;
    /** Dernière place de chaque élément : {x, y, largeur, hauteur}. */
    static final Map<String, int[]> boxes = new LinkedHashMap<>();

    /** Grossissement des lignes en cours de dessin dans le cadre de la minimap ; 0 : celui de la minimap. */
    static float inside;

    private Hud() {}

    static boolean map(String id) {
        return id.equals(MAP) || id.equals(SHELTER);
    }

    static int gui() {
        return Math.max(1, (int) Minecraft.getInstance().getWindow().getGuiScale());
    }

    /** Le texte ne reste net que si chacun de ses points couvre un nombre entier de pixels. */
    public static float crisp(double size, int gui) {
        return (float) Math.clamp(Math.round(size * gui), Math.ceilDiv(gui, 2), 3 * gui) / gui;
    }

    /** Grossissement du texte d'un élément. */
    static float font(String id) {
        Integer v = HideoutGuide.data().sizes().get(id);
        return v != null ? crisp(v / 100.0, gui()) : id.equals(NOTICES) ? 1 : GuideMap.zoom();
    }

    /** Agrandissement d'un élément entier par rapport à son dessin habituel. */
    static float ratio(String id) {
        return font(id) / (id.equals(NOTICES) ? 1 : GuideMap.zoom());
    }

    static int scaled(String id, int length) {
        return Math.round(length * ratio(id));
    }

    static void resize(String id, int way) {
        int now, next;
        if (map(id)) {
            now = GuideMap.size();
            next = Math.clamp(now + 8L * way, GuideMap.SMALLEST, GuideMap.largest());
        } else {
            int gui = gui();
            next = Math.round(crisp(font(id) + (double) way / gui, gui) * 100);
        }
        HideoutGuide.data().sizes().put(id, next);
    }

    static String sizeName(String id) {
        return map(id) ? "" + GuideMap.size() : Math.round(font(id) * 100) + " %";
    }

    /** Place un élément et l'agrandit d'un bloc ; à refermer avec end. */
    static int[] begin(GuiGraphicsExtractor g, String id, int w, int h, int x, int y) {
        float r = ratio(id);
        int[] at = place(g, id, Math.round(w * r), Math.round(h * r), x, y);
        g.pose().pushMatrix();
        g.pose().translate(at[0], at[1]);
        g.pose().scale(r, r);
        g.pose().translate(-at[0], -at[1]);
        return at;
    }

    static void end(GuiGraphicsExtractor g) {
        g.pose().popMatrix();
    }

    static boolean soft() {
        return HideoutGuide.data().soft();
    }

    static boolean placed(String id) {
        return HideoutGuide.data().hud().containsKey(id);
    }

    static void panel(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        // Style discret : aucun fond, seulement le texte et son ombre.
        if (!soft()) Ui.panel(g, x, y, w, h);
    }

    /** Couleur des lignes secondaires : plus claire sans fond, pour rester lisible sur le décor. */
    static int quiet() {
        return soft() ? 0xFFE4E4DC : Ui.MUTED;
    }

    /** Coin haut gauche d'un élément : celui choisi par le joueur, sinon la place par défaut. */
    static int[] place(GuiGraphicsExtractor g, String id, int w, int h, int x, int y) {
        int[] saved = HideoutGuide.data().hud().get(id);
        int[] at = saved == null ? new int[]{x, y} : at(saved, w, h, g.guiWidth(), g.guiHeight());
        boxes.put(id, new int[]{at[0], at[1], w, h});
        return at;
    }

    /**
     * Une place se garde par rapport au bord ou au milieu le plus proche : elle reste bonne si la fenêtre ou l'échelle change.
     * {côté horizontal, côté vertical, écart x, écart y} ; côté : 0 début, 1 milieu, 2 fin.
     */
    public static int[] save(int x, int y, int w, int h, int width, int height) {
        int sx = side(x, w, width), sy = side(y, h, height);
        return new int[]{sx, sy, x - origin(sx, w, width), y - origin(sy, h, height)};
    }

    public static int[] at(int[] saved, int w, int h, int width, int height) {
        return new int[]{
                Math.clamp(origin(saved[0], w, width) + saved[2], 0, Math.max(0, width - w)),
                Math.clamp(origin(saved[1], h, height) + saved[3], 0, Math.max(0, height - h))};
    }

    private static int side(int at, int size, int room) {
        int middle = at + size / 2;
        return middle < room / 3 ? 0 : middle > room * 2 / 3 ? 2 : 1;
    }

    private static int origin(int side, int size, int room) {
        return side == 0 ? 0 : side == 1 ? (room - size) / 2 : room - size;
    }
}
