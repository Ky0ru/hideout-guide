package fr.hideoutguide;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.player.Player;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * Membres du groupe sur les cartes, d'après ce que le serveur envoie déjà. « X est prêt ! » n'est écrit que pour le groupe,
 * avant chaque raid : personne d'autre n'est jamais montré, et la liste est vidée à la fin du raid.
 */
public final class Allies {
    private static final Pattern READY = Pattern.compile("(\\w{3,16}) (?:est prêt|is ready) ?!");
    private static final Pattern GONE = Pattern.compile("(\\w{3,16}) (?:a quitté|n'est plus prêt|a été (?:exclu|expulsé|retiré)|(?:has )?left|is no longer ready|was (?:kicked|removed)).*");
    private static final Pattern ALONE = Pattern.compile("(?:Tu as quitté|Tu as été (?:exclu|expulsé|retiré)|You (?:have )?left|You were (?:kicked|removed)).*|.*(?:groupe|party|group).*(?:dissous|disbanded).*");
    private static final int COLOR = 0xFF4FD8FF;
    private static final Set<String> names = new TreeSet<>();

    private Allies() {}

    /** Message du serveur, lu au hub comme en raid. self : le joueur lui-même n'est pas son allié. */
    public static void read(Set<String> group, String line, String self) {
        var in = READY.matcher(line);
        var out = GONE.matcher(line);
        if (ALONE.matcher(line).matches()) group.clear();
        else if (in.matches() && !in.group(1).equals(self)) group.add(in.group(1));
        else if (out.matches()) group.remove(out.group(1));
    }

    static void read(Minecraft mc, String line) {
        read(names, line, mc.getUser().getName());
    }

    private static List<String> raid = List.of();

    /** Au début d'un raid : qui y part avec le joueur, même s'il quitte le groupe ensuite. */
    static void raidStarted() {
        raid = List.copyOf(names);
    }

    static List<String> raid() {
        return raid;
    }

    /** « Solo » ou « Avec Untel » ; vide pour un ancien raid dont on ne sait rien. */
    public static String label(List<String> group) {
        return group == null ? "" : group.isEmpty() ? "Solo" : Lang.t("Avec ", "With ") + String.join(", ", group);
    }

    static int tone(List<String> group) {
        return group == null || group.isEmpty() ? Ui.MUTED : COLOR;
    }

    static void raidOver() {
        names.clear();
    }

    private static List<? extends Player> here(Minecraft mc) {
        if (names.isEmpty() || mc.level == null || !GuideMap.active()) return List.of();
        return mc.level.players().stream().filter(p -> p != mc.player && p.isAlive() && !p.isSpectator() && names.contains(p.getGameProfile().name())).toList();
    }

    /** Minimap : hors du cadre, l'allié reste collé au bord, dans sa direction. */
    static void mini(Minecraft mc, GuiGraphicsExtractor g, MapTexture map, int left, int top, int size) {
        float part = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        for (Player p : here(mc)) {
            var at = p.getPosition(part);
            GuideMap.dot(g, left + (int) Math.clamp(map.screenX(at.x), 3, size - 3), top + (int) Math.clamp(map.screenY(at.z), 3, size - 3), COLOR);
        }
    }

    /** Grande carte : le pseudo est écrit à côté. */
    static void big(Minecraft mc, GuiGraphicsExtractor g, Font font, MapTexture map) {
        for (Player p : here(mc)) {
            int x = (int) map.screenX(p.getX()), y = (int) map.screenY(p.getZ());
            String name = p.getGameProfile().name();
            g.fill(x + 5, y - 6, x + 9 + font.width(name), y + 5, 0xB0000000);
            g.text(font, name, x + 7, y - 4, COLOR);
            GuideMap.dot(g, x, y, COLOR);
        }
    }
}
