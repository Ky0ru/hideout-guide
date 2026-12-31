package fr.hideoutguide;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Liste, à côté du menu ouvert, les items visibles qu'il faut garder et pourquoi. */
public final class KeepPanel {
    private static final int GAP = 10;
    private static final int MIN_WIDTH = 80;
    private static final int MAX_WIDTH = 180;
    /** Hauteur du titre, et marge sous la dernière ligne. */
    private static final int HEAD = 24, FOOT = 5;
    private static final int LINE = 10;

    private record Row(ItemStack stack, Verdict verdict, List<FormattedCharSequence> name, List<FormattedCharSequence> text) {
        int height() {
            return Math.max(18, (name.size() + text.size()) * LINE) + 2;
        }
    }

    private static int left, top, right, bottom;
    private static net.minecraft.client.gui.screens.Screen owner;
    private static long drawn;

    private KeepPanel() {}

    /** Abscisse d'une infobulle pour que le panneau affiché à droite reste visible. */
    public static int avoid(int x, int y, int w, int h, int mouse) {
        if (owner == null || owner != Minecraft.getInstance().gui.screen() || System.currentTimeMillis() - drawn > 250) return x;
        return beside(x, y, w, h, mouse, left - 4, top - 4, right + 4, bottom + 4);
    }

    public static int beside(int x, int y, int w, int h, int mouse, int l, int t, int r, int b) {
        if (mouse >= l || x >= r || x + w <= l || y >= b || y + h <= t) return x;
        return Math.max(4, mouse - 12 - w);
    }

    public static void draw(GuiGraphicsExtractor g, Font font, List<Slot> slots, int menuLeft, int menuRight, int screenWidth, int screenHeight) {
        // Les effets de potion s'affichent à droite : dans ce cas le panneau passe à gauche.
        Minecraft mc = Minecraft.getInstance();
        boolean effects = mc.player != null && mc.gui.screen() != null && mc.gui.screen().showsActiveEffects()
                && !mc.player.getActiveEffects().isEmpty();
        int width = Math.min(MAX_WIDTH, (effects ? menuLeft : screenWidth - menuRight) - 2 * GAP);
        if (width < MIN_WIDTH) return;
        int x = effects ? menuLeft - GAP - width : menuRight + GAP;

        // Deux lignes de description si tout tient, une seule sinon.
        int limit = screenHeight - 2 * GAP - HEAD - FOOT - LINE;
        List<Row> rows = rows(font, slots, width - 36, 2);
        if (rows.isEmpty()) return;
        if (HEAD + rows.stream().mapToInt(Row::height).sum() > limit) rows = rows(font, slots, width - 36, 1);

        int height = HEAD, shown = 0;
        while (shown < rows.size() && height + rows.get(shown).height() <= limit) height += rows.get(shown++).height();
        int hidden = rows.size() - shown;
        if (hidden > 0) height += LINE + 2;

        height += FOOT;
        int y = Math.max(GAP, (screenHeight - height) / 2);
        Ui.panel(g, x, y, width, height);
        left = x;
        top = y;
        right = x + width;
        bottom = y + height;
        owner = mc.gui.screen();
        drawn = System.currentTimeMillis();
        g.text(font, Lang.t("Items à garder", "Items to keep"), x + 8, y + 7, Ui.TITLE);
        g.fill(x + 8, y + 18, x + width - 8, y + 19, 0xFF575A4A);
        y += HEAD;
        for (Row r : rows.subList(0, shown)) {
            g.fill(x + 4, y, x + 6, y + r.height() - 3, r.verdict.color);
            g.item(r.stack, x + 8, y);
            int ty = y;
            for (FormattedCharSequence s : r.name) {
                g.text(font, s, x + 28, ty, r.verdict.color);
                ty += LINE;
            }
            for (FormattedCharSequence s : r.text) {
                g.text(font, s, x + 28, ty, Ui.MUTED);
                ty += LINE;
            }
            y += r.height();
        }
        if (hidden > 0) g.text(font, Lang.t("et ", "and ") + hidden + Lang.t(" de plus", " more"), x + 8, y, Ui.MUTED);
    }

    private static List<Row> rows(Font font, List<Slot> slots, int width, int textLines) {
        List<Row> rows = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Slot slot : slots) {
            ItemStack stack = slot.getItem();
            Verdict v = HideoutGuide.verdict(slot);
            if (v == null || !v.wanted()) continue;
            String name = GuideData.clean(stack.getHoverName().getString());
            if (!seen.add(GuideData.normalize(name))) continue;
            rows.add(new Row(stack, v, lines(font, name, width, 1), lines(font, HideoutGuide.describe(stack), width, textLines)));
        }
        rows.sort(Comparator.comparing(Row::verdict));
        return rows;
    }

    /** Coupe le texte sur quelques lignes, avec « … » s'il dépasse. */
    private static List<FormattedCharSequence> lines(Font font, String text, int width, int max) {
        if (max == 1 && font.width(text) > width) {
            text = font.plainSubstrByWidth(text, width - font.width("…")).stripTrailing() + "…";
        }
        List<FormattedCharSequence> all = font.split(Component.literal(text), width);
        if (all.size() <= max) return all;
        List<FormattedCharSequence> out = new ArrayList<>(all.subList(0, max));
        out.set(max - 1, FormattedCharSequence.composite(all.get(max - 1), Component.literal("…").getVisualOrderText()));
        return out;
    }
}
