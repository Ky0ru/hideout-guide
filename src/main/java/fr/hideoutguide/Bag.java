package fr.hideoutguide;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Valeur de ce que le joueur porte, et ce qu'il vaut mieux jeter quand il est plein. */
public final class Bag {
    private static final Pattern WEIGHT = Pattern.compile("(?:Poids|Weight)[^\\d]*(\\d+(?:[.,]\\d+)?)[^\\dkg]*(kg|g)\\b.*");

    /** price : prix d'un exemplaire ; kg : poids d'un exemplaire, 0 si inconnu. */
    public record Line(String name, int count, int price, double kg, boolean loot) {}

    /** price : valeur de toute la pile à jeter ; full : c'est la place qui manque, pas le poids. */
    public record Total(long value, String drop, long perKg, long price, boolean full) {}

    private static Total total = new Total(0, null, 0, 0, false);
    private static long at;
    private static String junk;

    private Bag() {}

    /** À jeter parmi le butin que rien ne demande : le moins rentable par case si le sac est plein, au kilo sinon. */
    public static Total total(List<Line> lines, boolean full) {
        long value = 0, worst = Long.MAX_VALUE, kilo = 0, price = 0;
        String drop = null;
        for (Line l : lines) {
            value += (long) l.price * l.count;
            // Un prix nul veut dire inconnu ou invendable (un sac porté) : pas un conseil à donner.
            if (!l.loot || l.price <= 0 || !full && l.kg <= 0) continue;
            long stack = (long) l.price * l.count, perKg = l.kg <= 0 ? 0 : Math.round(l.price / l.kg);
            if ((full ? stack : perKg) < worst) {
                worst = full ? stack : perKg;
                drop = l.name + (l.count > 1 ? " ×" + l.count : "");
                price = stack;
                kilo = perKg;
            }
        }
        return new Total(value, drop, kilo, price, full);
    }

    static double weight(ItemStack stack) {
        var lore = stack.getComponents().get(DataComponents.LORE);
        if (lore == null) return 0;
        for (var line : lore.lines()) {
            double kg = weight(line.getString());
            if (kg > 0) return kg;
        }
        return 0;
    }

    public static double weight(String line) {
        Matcher m = WEIGHT.matcher(line.replaceAll("§.", ""));
        return m.matches() ? Double.parseDouble(m.group(1).replace(',', '.')) / (m.group(2).equals("g") ? 1000 : 1) : 0;
    }

    /** Valeur exacte à cet instant. */
    static long value() {
        at = 0;
        return current().value;
    }

    private static Total current() {
        long now = System.currentTimeMillis();
        if (now - at < 500) return total;
        at = now;
        List<Line> lines = new ArrayList<>();
        junk = null;
        Inventory inv = Minecraft.getInstance().player.getInventory();
        boolean full = true;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            // Les cases verrouillées contiennent un faux item : elles ne sont pas libres.
            if (i >= 9 && i < 36 && s.isEmpty()) full = false;
            if (s.isEmpty()) continue;
            Integer price = HideoutGuide.price(s);
            Verdict v = HideoutGuide.verdict(s);
            if (price == null && v == Verdict.INUTILE) price = 0;
            if (price == null) continue;
            // La barre d'action et l'équipement ne sont pas du butin à jeter.
            boolean loot = i >= 9 && i < 36 && (v == null || !v.wanted());
            if (v == Verdict.INUTILE && junk == null) junk = GuideData.clean(s.getHoverName().getString()) + (s.getCount() > 1 ? " ×" + s.getCount() : "");
            lines.add(new Line(GuideData.clean(s.getHoverName().getString()), s.getCount(), price, weight(s), loot));
        }
        total = total(lines, full);
        // Un item inutile part toujours avant ce qui se vend.
        return junk == null ? total : (total = new Total(total.value, junk, 0, 0, full));
    }

    /** Une ligne pour l'écran de jeu. */
    static String hud() {
        return Lang.t("Sac : ", "Bag: ") + ItemBase.format(current().value) + " kop.";
    }

    /** Argent et charge écrits par le serveur dans la page TAB ; -1 pour ce qui n'y est pas. */
    public record Status(long money, double kg, double max) {}

    private static final Pattern LOAD = Pattern.compile("(\\d+(?:[.,]\\d+)?) ?/ ?(\\d+(?:[.,]\\d+)?) ?kg");

    /** L'argent est le nombre collé au nom du joueur ; les autres nombres de la page sont des jauges. */
    public static Status status(List<String> parts, String player) {
        long money = -1;
        double kg = -1, max = -1;
        String before = "";
        for (String p : parts) {
            String s = p.replaceAll("[\\p{Co}\\p{Cn}\\p{Cs}]", "").replaceAll("[\\s\\u00a0\\u202f]+", " ").strip();
            if (s.isEmpty()) continue;
            if (money < 0 && s.equals(player) && before.matches("\\d[\\d ]{0,14}")) money = Long.parseLong(before.replace(" ", ""));
            Matcher m = LOAD.matcher(s);
            if (m.matches()) {
                kg = Double.parseDouble(m.group(1).replace(',', '.'));
                max = Double.parseDouble(m.group(2).replace(',', '.'));
            }
            before = s;
        }
        return new Status(money, kg, max);
    }

    private static long lastMoney = -1;

    static List<String> page() {
        Minecraft mc = Minecraft.getInstance();
        var header = ((fr.hideoutguide.mixin.TabAccessor) mc.gui.hud.getTabList()).hideoutguide$header();
        List<String> parts = new ArrayList<>();
        if (header != null) header.visit(s -> {
            parts.add(s);
            return java.util.Optional.empty();
        });
        return parts;
    }

    static String kilos(double kg) {
        return (Math.round(kg * 10) / 10.0 + "").replaceAll("\\.0$", "");
    }

    /** Un morceau du panneau : sa hauteur et son dessin. */
    record Block(int height, Drawing drawing) {}

    interface Drawing {
        void at(int x, int y, int w);
    }

    /** Panneau collé à gauche de l'inventaire : argent, charge, jauges et effets ; valeur du sac en raid. */
    public static void draw(GuiGraphicsExtractor g, Font font, int left, int top, int inventory, int width, int height) {
        List<String> page = page();
        Status s = status(page, Minecraft.getInstance().getUser().getName());
        // En raid, la page ne donne plus l'argent : le dernier montant vu reste affiché.
        if (s.money >= 0) lastMoney = s.money;
        long money = lastMoney;
        Vitals body = Vitals.parse(page);
        if (!body.stats().isEmpty()) Vitals.learn(body.stats());
        // Le livre de recettes pousse l'inventaire et prend la place à gauche.
        int outer = Math.min(150, left - 8), w = outer - 16;
        if (outer < 90 || Math.abs(left - (width - inventory) / 2) > 2) return;

        List<Block> blocks = new ArrayList<>();
        if (money >= 0) blocks.add(new Block(28, (x, y, in) -> {
            String value = ItemBase.format(money) + " kop.";
            float scale = Math.min(1.5f, in / (float) font.width(value));
            g.text(font, Lang.t("Argent", "Money"), x, y, Ui.MUTED);
            g.pose().pushMatrix();
            g.pose().translate(x, y + 11);
            g.pose().scale(scale, scale);
            g.text(font, value, 0, 0, Ui.TITLE);
            g.pose().popMatrix();
        }));
        boolean own = Minecraft.getInstance().gui.screen() instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen;
        List<Block> state = own ? body.blocks(g, font, w) : List.of();
        if (!state.isEmpty()) blocks.add(new Block(13, (x, y, in) -> Ui.header(g, font, Lang.t("État", "Condition"), "", x, y, in)));
        blocks.addAll(state);
        if (s.max > 0) blocks.add(new Block(18, (x, y, in) -> {
            double part = s.kg / s.max;
            int tone = part >= 1 ? Ui.RED : part >= 0.8 ? Verdict.PLUS_TARD.color : 0xFF95C789;
            String load = kilos(s.kg) + " / " + kilos(s.max) + " kg";
            Ui.stripe(g, 0, x, y + 3, in, 12);
            int at = Icons.draw(g, "Charge", x + 2, y + 5) ? 14 : 4;
            g.text(font, load, x + in - 3 - font.width(load), y + 5, part >= 0.8 ? tone : Ui.TEXT);
            Ui.bar(g, x + at, y + 6, Math.max(10, in - at - 9 - font.width(load)), part, tone);
        }));
        Total t = GuideMap.active() && HideoutGuide.bagVisible() ? current() : null;
        if (t != null && t.value > 0) {
            blocks.add(new Block(17, (x, y, in) -> Ui.header(g, font, Lang.t("Sur toi", "Carried"), ItemBase.format(t.value) + " kop.", x, y + 2, in)));
            if (t.drop != null) blocks.add(new Block(33, (x, y, in) -> {
                g.text(font, Lang.t("À jeter d'abord", "Drop first"), x, y, Ui.MUTED);
                g.text(font, RaidLog.cut(font, t.drop, in), x, y + 10, Ui.TEXT);
                g.text(font, t.price == 0 ? Lang.t("item inutile", "useless item") : RaidLog.cut(font, ItemBase.format(t.price) + " kop." + (t.perKg > 0 ? " (" + ItemBase.format(t.perKg) + "/kg)" : ""), in), x, y + 20, Ui.MUTED);
            }));
        }
        // Sur un petit écran, ce qui ne rentre pas en hauteur n'est pas dessiné.
        int h = 13;
        List<Block> shown = new ArrayList<>();
        for (Block b : blocks) {
            if (h + b.height > height - 8) continue;
            shown.add(b);
            h += b.height;
        }
        if (shown.isEmpty()) return;
        int x = left - 4 - outer, y = Math.max(4, Math.min(top, height - 4 - h));
        Ui.panel(g, x, y, outer, h);
        int at = y + 8;
        for (Block b : shown) {
            b.drawing.at(x + 8, at, w);
            at += b.height;
        }
    }
}
