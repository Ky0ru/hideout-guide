package fr.hideoutguide;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Icônes d'état du menu TAB, lues dans le pack du serveur ; rien n'est dessiné s'il ne les fournit pas. */
final class Icons {
    /** Le pack du serveur vide le coeur du jeu : celui-ci suit ses autres logos (9 pixels, fond sombre aux coins coupés). */
    private static final String[] HEART = {
            " ####### ",
            "#########",
            "##ab#bb##",
            "#abbbbbc#",
            "#bbbbbbc#",
            "##bbbbc##",
            "###bbc###",
            "####c####",
            " ####### "};

    private static void heart(GuiGraphicsExtractor g, int x, int y) {
        for (int r = 0; r < 9; r++) for (int c = 0; c < 9; c++) {
            int tone = switch (HEART[r].charAt(c)) {
                case '#' -> 0xFF1A1A1A;
                case 'a' -> 0xFFFFB3A8;
                case 'b' -> 0xFFEF5A50;
                case 'c' -> 0xFFA8322E;
                default -> 0;
            };
            if (tone != 0) g.fill(x + c, y + r, x + c + 1, y + r + 1, tone);
        }
    }
    private static final String[][] NAMES = {
            {"sant.*|health", "coeur"}, {"stamina|endurance", "stamina"}, {"eau|water|.*soif.*|.*thirst.*|d.shydrat.*|dehydrat.*", "thirst"}, {"nourri.*|food|.*faim.*|hunger.*|.*starv.*", "hunger"},
            {"radiations?", "radiation"}, {".*irradi.*|.*radiation sick.*|mal des rayons", "rad_sick"}, {".*(gris|grey|gray).*", "grey"}, {"froid|cold|frisson.*|shiver.*|hypotherm.*|gel.*", "cold"},
            {"chaud|hot|heat|.*surchauff.*|overheat.*", "hot"}, {"(saignement|h.morragie).*(grave|important|abondant).*|h.morragie|heavy bleed.*", "bleeding_heavy"}, {"saign.*|bleed.*", "bleeding"},
            {"fractur.*|.*cass.e?|.*broken.*", "fracture"}, {"commotion.*|concuss.*", "concussion"}, {"douleur.*|pain.*", "pain"}, {"charge|load|weight|poids|surcharg.*|overload.*", "weight"},
            {"repos.*|rested", "rested"}, {"second souffle|second wind", "second_wind"}, {"th.|tea", "tea"}};
    private static final int[][] COLORS = {{0, 0xFFEF786E}, {1, 0xFFB3CD7A}, {2, 0xFF80CAFF}, {3, 0xFFFFBA63}, {4, 0xFFFFE681}, {6, 0xFFC6BEDB}, {7, 0xFF9BD3FC}, {8, 0xFFFF995E}};
    private static final Map<String, Integer> FOUND = new HashMap<>();
    private static final Map<Identifier, Boolean> THERE = new HashMap<>();

    private Icons() {}

    private static int find(String name) {
        return FOUND.computeIfAbsent(name, n -> {
            String s = n.toLowerCase(Locale.ROOT).strip();
            for (int i = 0; i < NAMES.length; i++) if (s.matches(NAMES[i][0])) return i;
            return -1;
        });
    }

    /** Couleur de la jauge dans le menu TAB. */
    static int color(String name) {
        int i = find(name);
        for (int[] c : COLORS) if (c[0] == i) return c[1];
        return Ui.GREEN;
    }

    /** Icône de 9 pixels ; faux si elle n'existe pas. */
    static boolean draw(GuiGraphicsExtractor g, String name, int x, int y) {
        int i = find(name);
        if (i < 0) return false;
        String file = NAMES[i][1];
        if (file.equals("coeur")) {
            heart(g, x, y);
            return true;
        }
        Identifier id = Identifier.fromNamespaceAndPath("hideout", "textures/" + (file.equals("stamina") ? "menu/status/" : "ui/hud/effects/") + file + ".png");
        if (!THERE.computeIfAbsent(id, k -> Minecraft.getInstance().getResourceManager().getResource(k).isPresent())) return false;
        g.blit(RenderPipelines.GUI_TEXTURED, id, x, y, 0f, 0f, 9, 9, 9, 9);
        return true;
    }

    /** Le pack a pu changer. */
    static void reset() {
        THERE.clear();
    }
}
