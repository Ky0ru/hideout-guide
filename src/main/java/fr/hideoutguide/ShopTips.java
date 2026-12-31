package fr.hideoutguide;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractStringWidget;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Dans le panneau d'un marchand : compare ses prix à ceux des autres marchands, et propose la wishlist. */
public final class ShopTips {
    record Piece(Style style, String text) {}

    /** Item choisi chez un marchand ; chaque zone vaut {droite, haut, bas}, null si le prix n'est pas affiché. */
    record Panel(String name, String shop, float[] title, float[] buy, float[] sell, int buyAt, int sellAt) {}

    private static AbstractStringWidget widget;
    private static Component message;
    private static int x, y;
    private static Panel panel;
    private static long seen;

    private ShopTips() {}

    /** Item affiché dans le panneau à l'écran, null s'il n'y en a pas. */
    static String selected() {
        return panel != null && System.currentTimeMillis() - seen < 200 ? panel.name : null;
    }

    private static final java.util.Map<String, String> CLEAN = new java.util.HashMap<>();

    private static String clean(String s) {
        // Le menu est relu à chaque image.
        if (CLEAN.size() > 4000) CLEAN.clear();
        return CLEAN.computeIfAbsent(s, k -> GuideData.clean(k.replaceAll("[\\p{Co}\\p{Cn}\\p{Cs}]", "")).strip());
    }

    private static int amount(String s) {
        return Integer.parseInt(s.replaceAll("\\D", ""));
    }

    private static Panel read(AbstractStringWidget w) {
        List<Piece> l = new ArrayList<>();
        w.getMessage().visit((style, s) -> {
            if (!clean(s).isEmpty()) l.add(new Piece(style, clean(s)));
            return Optional.empty();
        }, Style.EMPTY);
        String shop = l.stream().map(Piece::text).filter(s -> GuideData.normalize(s).length() >= 4).findFirst().orElse("");
        int buy = -1, sell = -1;
        for (int i = 0; i + 1 < l.size(); i++) {
            if (!l.get(i + 1).text.matches("[\\d\\s\\u00a0\\u202f]+kope[ck]+s?")) continue;
            if (buy < 0 && l.get(i).text.matches("(Achat|Buy) ?:")) buy = i + 1;
            if (sell < 0 && l.get(i).text.matches("(Vendre|Sell) ?:")) sell = i + 1;
        }
        int first = buy < 0 ? sell : sell < 0 ? buy : Math.min(buy, sell), title = first - 2;
        if (first < 0) return null;
        while (title >= 0 && !ItemIcons.known(l.get(title).text)) title--;
        if (title < 0) return null;
        MenuTags.Finder finder = MenuTags.glyphs(w);
        float[] name = finder.zone(l.get(title).style);
        // « x4 » suit le nom, dans une autre couleur.
        if (l.get(title + 1).text.matches("[x×]\\d+")) {
            float[] count = finder.zone(l.get(title + 1).style);
            if (name != null && count != null) name[0] = Math.max(name[0], count[0]);
        }
        return new Panel(l.get(title).text, shop, name, buy < 0 ? null : finder.zone(l.get(buy).style), sell < 0 ? null : finder.zone(l.get(sell).style), buy < 0 ? 0 : amount(l.get(buy).text), sell < 0 ? 0 : amount(l.get(sell).text));
    }

    static void draw(GuiGraphicsExtractor g, AbstractStringWidget w, int mouseX, int mouseY) {
        if (w != widget || w.getMessage() != message || w.getX() != x || w.getY() != y) {
            widget = w;
            message = w.getMessage();
            x = w.getX();
            y = w.getY();
            panel = read(w);
        }
        if (panel == null) return;
        seen = System.currentTimeMillis();
        Font font = Minecraft.getInstance().font;
        int right = w.getX() + w.getWidth() - 14;
        String id = ItemIcons.id(panel.name);
        if (HideoutGuide.prices()) {
            tip(g, font, panel.buy, HideoutGuide.base().advice(id, panel.shop, true, panel.buyAt), right, id, mouseX, mouseY);
            tip(g, font, panel.sell, HideoutGuide.base().advice(id, panel.shop, false, panel.sellAt), right, id, mouseX, mouseY);
        }
        if (panel.title == null) return;
        Verdict v = HideoutGuide.verdict(panel.name);
        boolean mine = HideoutGuide.needs(panel.name).isEmpty();
        String key = mine ? "[" + HideoutGuide.markKey() + "] " : "■ ";
        put(g, font, panel.title, right, v == null ? Ui.MUTED : v.color, v == null ? new String[]{key + "Wishlist", key} : new String[]{key + v.label(), v.label(), v.label().replaceFirst(",.*", ""), key});
    }

    private static void tip(GuiGraphicsExtractor g, Font font, float[] at, List<String> say, int right, String id, int mouseX, int mouseY) {
        if (at == null || say.isEmpty()) return;
        int[] box = put(g, font, at, right, say.size() > 1 ? Verdict.PLUS_TARD.color : say.getFirst().matches("Meilleur prix|Best price") ? Ui.GREEN : Ui.MUTED, say.toArray(String[]::new));
        if (box == null || mouseX < box[0] || mouseX >= box[2] || mouseY < box[1] || mouseY >= box[3]) return;
        g.setComponentTooltipForNextFrame(font, HideoutGuide.base().trade(id).stream().map(s -> (Component) Component.literal(s)).toList(), mouseX, mouseY);
    }

    /** Écrit le premier texte qui tient à droite de la zone. Renvoie sa place, null si aucun ne tient. */
    private static int[] put(GuiGraphicsExtractor g, Font font, float[] at, int right, int color, String... texts) {
        int left = Math.round(at[0]) + 6, top = Math.round(at[1]);
        for (String s : texts) {
            int w = font.width(s);
            if (left + w > right) continue;
            g.text(font, s, left, top, color);
            return new int[]{left, top - 1, left + w, top + 9};
        }
        return null;
    }
}
