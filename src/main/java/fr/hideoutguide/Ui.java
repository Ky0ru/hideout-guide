package fr.hideoutguide;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** Style des menus du serveur : couleurs relevées sur l'écran de chantier. */
final class Ui {
    static final int TITLE = 0xFFF4B645, TEXT = 0xFFFFFFFF, MUTED = 0xFFB6B09C, GREEN = 0xFF00C06F, RED = 0xFFE03C2E;
    /** Numéros des boutons de souris du jeu : le clic gauche vaut 1 depuis la 26.3, et non plus 0. */
    static final int LEFT = com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT, RIGHT = com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT;
    private static final int LIGHT = 0xFFA6A48D;
    private static final int EDGE = 0xFF090B08, BORDER = 0xFF575A4A, PANEL = 0xFF1B1C18, SLOT = 0xFF2D3027;
    private static final int BUTTON = 0xFF36382E, HOVER = 0xFF4A4D3F, OFF = 0xFF171912, FIELD = 0xFF12140F;

    private Ui() {}

    /** Cadre du menu TAB : filet sombre, bordure, et équerres claires dans les coins. */
    static void panel(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        frame(g, x, y, w, h, PANEL);
        int arm = Math.min(6, Math.min(w, h) / 3);
        for (int top : new int[]{y + 1, y + h - 2}) {
            g.fill(x + 1, top, x + 1 + arm, top + 1, LIGHT);
            g.fill(x + w - 1 - arm, top, x + w - 1, top + 1, LIGHT);
        }
        for (int left : new int[]{x + 1, x + w - 2}) {
            g.fill(left, y + 1, left + 1, y + 1 + arm, LIGHT);
            g.fill(left, y + h - 1 - arm, left + 1, y + h - 1, LIGHT);
        }
    }

    static void slot(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        frame(g, x, y, w, h, SLOT);
    }

    private static void frame(GuiGraphicsExtractor g, int x, int y, int w, int h, int fill) {
        g.fill(x, y, x + w, y + h, EDGE);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, BORDER);
        g.fill(x + 2, y + 2, x + w - 2, y + h - 2, fill);
    }

    /** Titre orange souligné d'un filet, comme dans les menus du serveur. */
    static void title(GuiGraphicsExtractor g, Font font, String text, int x, int y, int w) {
        g.text(font, text, x, y, TITLE);
        g.fill(x, y + 11, x + w, y + 12, BORDER);
    }

    /** Bandeau de section du menu TAB : trait orange à gauche, valeur à droite. */
    static void header(GuiGraphicsExtractor g, Font font, String text, String value, int x, int y, int w) {
        g.fill(x, y, x + w, y + 12, 0xFF36382E);
        g.fill(x, y, x + 2, y + 12, TITLE);
        g.text(font, RaidLog.cut(font, text, w - 12 - font.width(value)), x + 6, y + 2, TEXT);
        g.text(font, value, x + w - 3 - font.width(value), y + 2, TITLE);
    }

    /** Fond d'une ligne sur deux. */
    static void stripe(GuiGraphicsExtractor g, int row, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, row % 2 == 0 ? 0x9136382E : 0x75272921);
    }

    /** Jauge pleine dans un cadre noir. */
    static void bar(GuiGraphicsExtractor g, int x, int y, int w, double part, int color) {
        g.fill(x, y, x + w, y + 6, EDGE);
        int full = (int) Math.round((w - 2) * Math.clamp(part, 0, 1));
        if (full > 0) g.fill(x + 1, y + 1, x + 1 + full, y + 5, color);
    }

    static Builder button(Component label, Button.OnPress action) {
        return new Builder(label, action);
    }

    record Builder(Component label, Button.OnPress action) {
        Themed bounds(int x, int y, int w, int h) {
            return new Themed(x, y, w, h, label, action);
        }
    }

    /** Petite croix dans le coin d'une case. */
    static void cross(GuiGraphicsExtractor g, int x, int y, int color) {
        g.fill(x, y, x + 7, y + 7, 0xFF101110);
        for (int i = 1; i < 6; i++) {
            g.fill(x + i, y + i, x + i + 1, y + i + 1, color);
            g.fill(x + 6 - i, y + i, x + 7 - i, y + i + 1, color);
        }
    }

    /** Case sombre avec son logo et sa quantité en bas à droite ; cadre vert si tu en as assez. */
    static void item(GuiGraphicsExtractor g, Font font, ItemStack icon, int count, boolean enough, int x, int y) {
        g.fill(x, y, x + 20, y + 20, enough ? GREEN : EDGE);
        g.fill(x + 1, y + 1, x + 19, y + 19, FIELD);
        if (icon.isEmpty()) g.centeredText(font, "?", x + 10, y + 6, MUTED);
        else g.item(icon, x + 2, y + 2);
        if (count > 1) g.text(font, "" + count, x + 20 - font.width("" + count), y + 11, TEXT);
    }

    /** La même case, agrandie : l'icône et le nombre suivent. */
    static void item(GuiGraphicsExtractor g, Font font, ItemStack icon, int count, int x, int y, int size) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(size / 20f, size / 20f);
        item(g, font, icon, 1, false, 0, 0);
        g.pose().popMatrix();
        if (count > 1) g.text(font, "" + count, x + size - 1 - font.width("" + count), y + size - 9, TEXT);
    }

    static final class Themed extends Button {
        /** Onglet ouvert : cadre orange, comme « Offres » chez les marchands. */
        boolean selected;

        Themed(int x, int y, int w, int h, Component label, OnPress action) {
            super(x, y, w, h, label, action, DEFAULT_NARRATION);
        }

        Themed build() {
            return this;
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
            int x = getX(), y = getY(), w = getWidth(), h = getHeight();
            boolean lit = active && isHoveredOrFocused();
            g.fill(x, y, x + w, y + h, EDGE);
            g.fill(x + 1, y + 1, x + w - 1, y + h - 1, active ? lit ? HOVER : BUTTON : OFF);
            if (selected) g.outline(x, y, w, h, TITLE);
            if (active) {
                g.fill(x + 1, y + 1, x + w - 1, y + 2, lit ? TITLE : BORDER);
                g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, OFF);
            }
            Font font = Minecraft.getInstance().font;
            g.centeredText(font, getMessage(), x + w / 2, y + (h - 8) / 2, active ? TEXT : MUTED);
        }
    }

    /** Champ de texte dans un cadre sombre ; le cadre est dessiné par field(). */
    static EditBox box(Font font, int x, int y, int w, String name) {
        EditBox b = new EditBox(font, x + 4, y + 4, w - 8, 10, Component.literal(name));
        b.setBordered(false);
        return b;
    }

    static void field(GuiGraphicsExtractor g, int x, int y, int w) {
        frame(g, x, y, w, 16, FIELD);
    }
}
