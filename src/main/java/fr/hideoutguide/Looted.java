package fr.hideoutguide;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Lieux que le joueur a fouillés lui-même, en petits logos à bord noir sur les grandes cartes. Jamais sur la minimap. */
final class Looted {
    /** Côté du carré noir ; le logo en occupe l'intérieur. */
    static final int BOX = 15;

    record Spot(int x, int z, String name, String model, List<Map<String, Integer>> found, boolean spotted) {}

    private record Group(int x, int y, List<Spot> spots) {}

    private static List<Spot> spots = List.of();
    private static int area = Integer.MIN_VALUE;
    private static long read;

    private Looted() {}

    private static List<Spot> spots() {
        var now = GuideMap.atlas.current();
        int id = now == null ? Integer.MIN_VALUE : now.id;
        if (id != area || System.currentTimeMillis() - read > 2000) {
            area = id;
            read = System.currentTimeMillis();
            spots = now == null ? List.of() : Containers.mine(id);
        }
        return spots;
    }

    /** kind : un seul type de lieu ; item : seulement là où il a été trouvé ; null pour tout. Renvoie vrai si la souris est sur un logo. */
    static boolean draw(GuiGraphicsExtractor g, Font font, MapTexture map, int left, int top, int w, int h, String kind, String item, int mouseX, int mouseY) {
        // Les lieux trop proches à cette échelle partagent un logo, avec leur nombre.
        List<Group> groups = new ArrayList<>();
        for (Spot s : spots()) {
            if (kind != null && !s.name.equals(kind) || item != null && s.found.stream().noneMatch(f -> f.containsKey(item))) continue;
            int x = left + (int) map.screenX(s.x + 0.5), y = top + (int) map.screenY(s.z + 0.5);
            if (x < left - BOX || y < top - BOX || x > left + w + BOX || y > top + h + BOX) continue;
            Group near = groups.stream().filter(o -> Math.abs(o.x - x) < BOX && Math.abs(o.y - y) < BOX).findFirst().orElse(null);
            if (near == null) groups.add(near = new Group(x, y, new ArrayList<>()));
            near.spots.add(s);
        }
        Group over = null;
        for (Group o : groups) {
            icon(g, o.spots.getFirst().model, BOX, o.x - BOX / 2, o.y - BOX / 2);
            // Un lieu seulement repere est grise : on sait qu'il est la, pas ce qu'il contient.
            if (o.spots.stream().allMatch(s -> s.spotted)) g.fill(o.x - BOX / 2, o.y - BOX / 2, o.x + BOX / 2 + 1, o.y + BOX / 2 + 1, 0xA0101014);
            if (o.spots.size() > 1) g.text(font, "" + o.spots.size(), o.x + BOX / 2 + 2 - font.width("" + o.spots.size()), o.y + 1, Ui.TEXT);
            if (Math.abs(mouseX - o.x) <= BOX / 2 && Math.abs(mouseY - o.y) <= BOX / 2) over = o;
        }
        if (over == null) return false;
        g.outline(over.x - BOX / 2 - 1, over.y - BOX / 2 - 1, BOX + 2, BOX + 2, Ui.TITLE);
        g.setComponentTooltipForNextFrame(font, tip(over.spots), mouseX, mouseY);
        return true;
    }

    /** Logo d'un lieu de fouille ; un coffre quand le serveur n'a pas de décor connu. */
    static void icon(GuiGraphicsExtractor g, String model, int box, int x, int y) {
        g.fill(x, y, x + box, y + box, 0xFF000000);
        ItemStack icon = new ItemStack(Items.CHEST);
        if (model.startsWith("hideout:")) icon.set(DataComponents.ITEM_MODEL, Identifier.parse(model));
        g.pose().pushMatrix();
        g.pose().translate(x + 1, y + 1);
        g.pose().scale((box - 2) / 16f, (box - 2) / 16f);
        g.item(icon, 0, 0);
        g.pose().popMatrix();
    }

    private static List<Component> tip(List<Spot> l) {
        List<Component> out = new ArrayList<>();
        if (l.size() > 1) {
            Map<String, Integer> names = new LinkedHashMap<>();
            for (Spot s : l) names.merge(s.name, 1, Integer::sum);
            out.add(Component.literal(l.size() + Lang.t(" lieux fouillés ici", " searched spots here")).withStyle(ChatFormatting.GOLD));
            names.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(8).forEach(e -> out.add(Component.literal(e.getKey() + (e.getValue() > 1 ? " ×" + e.getValue() : ""))));
            out.add(Component.literal(Lang.t("Zoome pour les séparer", "Zoom in to split them")).withStyle(ChatFormatting.GRAY));
            return out;
        }
        Spot s = l.getFirst();
        if (s.spotted) {
            out.add(Component.literal(Lang.t("Conteneur fouillable", "Searchable container")).withStyle(ChatFormatting.GOLD));
            out.add(Component.literal(Lang.t("Repere, pas encore fouille", "Spotted, not searched yet")).withStyle(ChatFormatting.GRAY));
            return out;
        }
        int n = s.found.size();
        out.add(Component.literal(s.name).withStyle(ChatFormatting.GOLD));
        out.add(Component.literal(Lang.t("Fouillé " + n + " fois", "Searched " + n + (n > 1 ? " times" : " time"))).withStyle(ChatFormatting.GRAY));
        Map<String, Integer> all = new TreeMap<>();
        for (var f : s.found) f.forEach((k, v) -> all.merge(k, v, Integer::sum));
        if (all.isEmpty()) out.add(Component.literal(Lang.t("Toujours vide", "Always empty")));
        all.entrySet().stream().limit(10).forEach(e -> out.add(Component.literal(e.getKey() + (e.getValue() > 1 ? " ×" + e.getValue() : ""))));
        if (all.size() > 10) out.add(Component.literal("+" + (all.size() - 10)).withStyle(ChatFormatting.GRAY));
        return out;
    }
}
