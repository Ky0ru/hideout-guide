package fr.hideoutguide;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.dialog.Dialog;
import net.minecraft.server.dialog.body.ItemBody;
import net.minecraft.server.dialog.body.PlainMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Fiche complète d'un item, sous le petit menu que le serveur ouvre avec F. */
public final class ItemSheet {
    private static final Logger LOG = LoggerFactory.getLogger("hideoutguide");
    private static final int WIDTH = 340, SHORT = 250, LINE = 11, MOB = 18, FOOT = 26;

    /** Une ligne ; mob : créature à dessiner devant ; right : texte aligné à droite. */
    private record Line(String text, String right, int color, String mob, boolean title) {
        int height() {
            return mob != null ? MOB : title ? LINE + 3 : LINE;
        }
    }

    private static Screen host;
    private static String name;
    private static List<Line> found = List.of(), trade = List.of(), use = List.of();
    private static List<Line> brief = List.of();
    /** Tout afficher, au lieu du résumé. Reste choisi jusqu'à la fermeture du jeu. */
    private static boolean full;
    private static int places;
    /** Boutons dessinés : gauche, haut, droite, bas. */
    private static int[] mapButton, moreButton;
    private static int top, hostW, hostH;

    private ItemSheet() {}

    /** Item dont la fiche est à l'écran, null sinon. */
    static String shown() {
        return host != null && Minecraft.getInstance().gui.screen() == host ? name : null;
    }

    static void close() {
        mapButton = moreButton = null;
        host = null;
        name = null;
    }

    /** Vrai si ces infobulles sont celles d'une fiche : elles finissent par l'identifiant de l'item, quelle que soit la langue. */
    public static boolean sheet(String hovers, List<String> ids) {
        return ids.stream().anyMatch(id -> hovers.lines().map(String::strip).anyMatch(id::equals));
    }

    private static String hovers(Dialog dialog) {
        StringBuilder out = new StringBuilder();
        for (var body : dialog.common().body()) {
            Component c = body instanceof PlainMessage p ? p.contents() : body instanceof ItemBody i && i.description().isPresent() ? i.description().get().contents() : null;
            if (c == null) continue;
            c.visit((style, s) -> {
                if (style.getHoverEvent() instanceof HoverEvent.ShowText t) out.append(t.value().getString()).append('\n');
                return Optional.empty();
            }, Style.EMPTY);
        }
        if (dialog instanceof net.minecraft.server.dialog.MultiActionDialog multi) for (var b : multi.actions()) b.button().tooltip().ifPresent(t -> out.append(t.getString()).append('\n'));
        return out.toString().replaceAll("[\\p{Co}\\p{Cn}]", "");
    }

    /** Item montré par l'icône de la fiche ; null s'il n'y en a pas exactement un. */
    private static String pictured(Dialog dialog) {
        java.util.Set<String> out = new java.util.HashSet<>();
        for (var body : dialog.common().body()) if (body instanceof PlainMessage p) p.contents().visit((style, s) -> {
            if (style.getHoverEvent() instanceof HoverEvent.ShowItem show) {
                var custom = show.item().components().get(net.minecraft.core.component.DataComponentMap.EMPTY, net.minecraft.core.component.DataComponents.CUSTOM_DATA);
                String id = custom == null ? "" : custom.copyTag().getStringOr("qitems:id", "");
                if (!id.isEmpty()) out.add(id);
            }
            return Optional.empty();
        }, Style.EMPTY);
        return out.size() == 1 ? out.iterator().next() : null;
    }

    static void opened(Screen screen, Dialog dialog) {
        close();
        List<String> texts = DialogCapture.texts(dialog).stream().map(GuideData::clean).filter(s -> GuideData.normalize(s).length() >= 2).toList();
        if (texts.isEmpty() || texts.size() > 8 || !ItemIcons.known(texts.getFirst())) return;
        List<String> ids = ItemIcons.ids(texts.getFirst());
        String hovers = hovers(dialog), icon = pictured(dialog);
        // Selon le menu, l'identifiant est écrit dans une infobulle ou porté par l'icône.
        if (!sheet(hovers, ids) && (icon == null || !ids.contains(icon))) {
            LOG.info("Menu proche d'une fiche d'item, non reconnu : {} {} « {} »", texts, ids, hovers.replace('\n', '|'));
            return;
        }
        host = screen;
        name = texts.getFirst();
        hostW = 0;
        String id = icon != null && ids.contains(icon) ? icon : ids.stream().filter(i -> sheet(hovers, List.of(i))).findFirst().orElse(ids.getFirst());
        places = Containers.places(name);
        brief = brief(id);
        found = found(id);
        trade = trade(id);
        use = use(name);
    }

    private static Line title(String s) {
        return new Line(s, null, Ui.TITLE, null, true);
    }

    private static Line line(String s, String right, int color) {
        return new Line(s, right, color, null, false);
    }

    /** L'essentiel : à quoi il sert, le meilleur prix, la meilleure source. */
    private static List<Line> brief(String id) {
        List<Line> out = new ArrayList<>(), use = use(name);
        if (!use.isEmpty()) {
            List<Line> l = use.subList(1, use.size());
            out.addAll(l.stream().limit(3).toList());
            if (l.size() > 3) out.add(line("+" + (l.size() - 3) + Lang.t(" autres usages", " more uses"), null, Ui.MUTED));
        }
        for (String s : Recipes.made(ItemIcons.ids(name)).stream().limit(1).toList()) out.add(line(Lang.t("Se fabrique avec : ", "Made from: ") + s, null, 0xFF9BD3FC));
        for (boolean buy : new boolean[]{false, true}) {
            HideoutGuide.base().prices(id, buy).stream().filter(p -> !p.locked()).findFirst().ifPresent(p ->
                    out.add(line((buy ? Lang.t("Acheter : ", "Buy: ") : Lang.t("Vendre : ", "Sell: ")) + p.trader(), ItemBase.format(p.price()) + " kop.", Ui.TEXT)));
        }
        HideoutGuide.base().dropped(id).stream().findFirst().ifPresent(d -> out.add(new Line(d.creature(), d.chance() > 0 ? ItemBase.percent(d.chance()) : "?", Ui.TEXT, Mobs.named(d.creature()), false)));
        Containers.rates(name).stream().findFirst().ifPresent(e -> {
            int opened = e.getKey().opened();
            out.add(line(e.getKey().name(), opened >= 5 ? e.getValue().percent() + " %" : e.getValue().hits() + Lang.t(" fois sur ", " of ") + opened, Ui.TEXT));
        });
        if (out.isEmpty()) out.add(line(Lang.t("Aucun usage, prix ni lieu connu", "No known use, price or place"), null, Ui.MUTED));
        return out;
    }

    private static List<Line> found(String id) {
        List<Line> out = new ArrayList<>();
        List<QoreApi.Drop> drops = HideoutGuide.base().dropped(id);
        if (!drops.isEmpty()) out.add(title(Lang.t("Lâché par", "Dropped by")));
        for (QoreApi.Drop d : drops.stream().limit(6).toList()) {
            String mob = Mobs.named(d.creature());
            out.add(new Line(d.creature(), d.chance() > 0 ? ItemBase.percent(d.chance()) : "?", Ui.TEXT, mob, false));
        }
        var chests = Containers.rates(name);
        if (!chests.isEmpty()) out.add(title(Lang.t("Dans les conteneurs", "In containers")));
        for (var e : chests.stream().limit(6).toList()) {
            int opened = e.getKey().opened();
            // Sur une poignée de fouilles, un pourcentage tromperait.
            out.add(line(e.getKey().name(), opened >= 5 ? e.getValue().percent() + " %" : e.getValue().hits() + Lang.t(" fois sur ", " of ") + opened, Ui.TEXT));
        }
        if (out.isEmpty()) {
            out.add(title(Lang.t("Où le trouver", "Where to find it")));
            out.add(line(Lang.t("Aucun mob ni conteneur connu", "No known mob or container"), null, Ui.MUTED));
        }
        List<String> made = Recipes.made(ItemIcons.ids(name));
        if (!made.isEmpty()) out.add(title(Lang.t("Se fabrique avec", "Made from")));
        for (String s : made.stream().limit(3).toList()) out.add(line(s, null, Ui.TEXT));
        return out;
    }

    private static List<Line> trade(String id) {
        List<Line> out = new ArrayList<>();
        for (boolean buy : new boolean[]{true, false}) {
            out.add(title(buy ? Lang.t("Acheter", "Buy") : Lang.t("Vendre", "Sell")));
            List<ItemBase.Price> l = HideoutGuide.base().prices(id, buy);
            boolean best = true;
            for (ItemBase.Price p : l) {
                out.add(line(p.trader() + (p.locked() ? Lang.t(" (à débloquer)", " (locked)") : ""), ItemBase.format(p.price()) + " kop.", p.locked() ? Ui.MUTED : best && l.size() > 1 ? Ui.GREEN : Ui.TEXT));
                if (!p.locked()) best = false;
            }
            List<String> swaps = buy ? HideoutGuide.base().barters(id) : List.of();
            for (String s : swaps) out.add(line(s, null, Verdict.ECHANGE.color));
            if (l.isEmpty() && swaps.isEmpty()) out.add(line(Lang.t("Aucun marchand connu", "No known trader"), null, Ui.MUTED));
        }
        return out;
    }

    private static List<Line> use(String name) {
        List<Line> out = new ArrayList<>();
        for (Progress.Need n : HideoutGuide.needs(name).stream().limit(5).toList()) {
            out.add(line(n.label() + (n.now() ? "" : Lang.t(" (plus tard)", " (later)")) + (n.raid() ? Lang.t(" · trouvé en raid", " · found in raid") : ""), "×" + n.count(), n.now() ? Ui.TEXT : Ui.MUTED));
        }
        List<String> swaps = HideoutGuide.base().swaps(name);
        for (String s : swaps.stream().limit(4).toList()) out.add(line(Lang.t("Troc : ", "Trade: ") + s, null, Verdict.ECHANGE.color));
        for (String s : Recipes.uses(ItemIcons.ids(name)).stream().limit(4).toList()) out.add(line("Craft : " + s, null, 0xFF9BD3FC));
        if (!out.isEmpty()) out.addFirst(title(Lang.t("Sert à", "Used for")));
        return out;
    }

    private static int height(List<Line> l) {
        return l.stream().mapToInt(Line::height).sum();
    }

    public static void show(Screen screen, GuiGraphicsExtractor g, int mouseX, int mouseY) {
        mapButton = moreButton = null;
        if (host == null || screen != host) return;
        if (hostW != screen.width || hostH != screen.height) {
            hostW = screen.width;
            hostH = screen.height;
            top = LastRaid.bottom(screen, screen.height) + 6;
        }
        Font font = Minecraft.getInstance().font;
        int w = Math.min(full ? WIDTH : SHORT, screen.width - 16), x = (screen.width - w) / 2, half = (w - 30) / 2;
        int columns = Math.max(height(found), height(trade)), h = 26 + (full ? columns + (use.isEmpty() ? 0 : height(use) + 6) : height(brief)) + FOOT;
        int room = screen.height - top - 6;
        if (room < 60) return;
        h = Math.min(h, room);
        Ui.panel(g, x, top, w, h);
        Verdict v = HideoutGuide.verdict(name);
        String key = "[" + HideoutGuide.markKey() + "] ";
        g.text(font, v == null ? Lang.t("Pas dans ta wishlist", "Not on your wishlist") : "■ " + v.label(), x + 10, top + 10, v == null ? Ui.MUTED : v.color);
        if (HideoutGuide.needs(name).isEmpty()) {
            String hint = key + (v == null ? Lang.t("Ajouter", "Add") : Lang.t("Changer", "Change"));
            g.text(font, hint, x + w - 10 - font.width(hint), top + 10, Ui.MUTED);
        }
        int foot = top + h - 21, cut = x + w / 2;
        if (places > 0) mapButton = button(g, font, Lang.t("Voir sur la carte", "Show on map") + " (" + places + ")", x + 8, foot, cut - 3, mouseX, mouseY);
        else g.text(font, RaidLog.cut(font, Lang.t("Jamais trouvé", "Never found"), w / 2 - 14), x + 10, foot + 4, Ui.MUTED);
        moreButton = button(g, font, full ? Lang.t("Résumé", "Summary") : Lang.t("Détails", "Details"), cut + 3, foot, x + w - 8, mouseX, mouseY);
        g.enableScissor(x + 4, top + 4, x + w - 4, foot - 3);
        if (!full) {
            column(g, font, brief, x + 10, top + 24, w - 20);
            g.disableScissor();
            return;
        }
        column(g, font, found, x + 10, top + 24, half);
        column(g, font, trade, x + 20 + half, top + 24, half);
        g.fill(x + 14 + half, top + 26, x + 15 + half, top + 24 + columns, 0xFF575A4A);
        if (!use.isEmpty()) column(g, font, use, x + 10, top + 30 + columns, w - 20);
        g.disableScissor();
    }

    private static int[] button(GuiGraphicsExtractor g, Font font, String text, int x, int y, int right, int mouseX, int mouseY) {
        int[] box = {x, y, right, y + 15};
        boolean over = in(box, mouseX, mouseY);
        g.fill(x, y, right, y + 15, over ? 0xFF4A4D3F : 0xFF36382E);
        g.outline(x, y, right - x, 15, over ? Ui.TITLE : 0xFF575A4A);
        g.centeredText(font, RaidLog.cut(font, text, right - x - 6), (x + right) / 2, y + 4, Ui.TEXT);
        return box;
    }

    private static boolean in(int[] b, double x, double y) {
        return b != null && x >= b[0] && x < b[2] && y >= b[1] && y < b[3];
    }

    public static boolean clicked(net.minecraft.client.input.MouseButtonEvent e) {
        if (e.button() != Ui.LEFT || shown() == null) return false;
        if (in(moreButton, e.x(), e.y())) {
            full = !full;
            return true;
        }
        if (!in(mapButton, e.x(), e.y())) return false;
        Minecraft.getInstance().gui.setScreen(new MapScreen(name, host));
        return true;
    }

    private static void column(GuiGraphicsExtractor g, Font font, List<Line> l, int x, int y, int w) {
        for (Line i : l) {
            int left = x, dy = i.mob != null ? 5 : i.title ? 2 : 0;
            if (i.mob != null) {
                g.fill(x, y, x + 16, y + 16, 0xFF565B4C);
                if (!i.mob.isEmpty()) Mobs.draw(g, i.mob, x + 1, y + 1, 14);
                left += 20;
            }
            int end = x + w;
            if (i.right != null) {
                end -= font.width(i.right);
                g.text(font, i.right, end, y + dy, i.color == Ui.TEXT ? Ui.TITLE : i.color);
                end -= 6;
            }
            g.text(font, RaidLog.cut(font, i.text, end - left), left, y + dy, i.color);
            y += i.height();
        }
    }
}
