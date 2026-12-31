package fr.hideoutguide;

import fr.hideoutguide.mixin.BossAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Sorties de raid. Le serveur n'en donne pas la liste : on retient celles qu'il montre lui-même
 * avec son repère temporaire (« Sortie à 330 m »), pour les raids suivants.
 */
public final class Exits {
    private static final Logger LOG = LoggerFactory.getLogger("hideoutguide");
    private static final Pattern SHOWN = Pattern.compile("\\[Alisa\\] (?:Sortie à|Exit|Extraction|Extract)\\D*(\\d+) ?m\\b.*", Pattern.DOTALL);
    private static final Pattern LABEL = Pattern.compile(".*?(?<!\\d)(\\d+) ?m(?![\\p{L}\\d]).*", Pattern.DOTALL);
    private static final Pattern BAR = Pattern.compile("(?i).*(?:extraction|extracting).*\\d+ ?s\\b.*", Pattern.DOTALL);
    private static final int SECONDS = 46;
    /** Deux repères plus proches que ça désignent la même sortie. */
    private static final int SAME = 25;

    private static final Pattern RADIO = Pattern.compile("(?i)(?:Marquer une (sortie[^·]*?)|Mark (?:an? )?([^·]*?exit[^·]*?)) *· *(\\d+) ?m\\b");

    /** Sortie proposée par la radio : son genre (gratuite, sans sac…) et sa distance. */
    public record Offer(String kind, int distance) {}

    private static List<Offer> offers = List.of();

    /** Les sorties changent à chaque raid : la radio donne la liste de celles du joueur. */
    public static List<Offer> radio(String text) {
        List<Offer> l = new java.util.ArrayList<>();
        Matcher m = RADIO.matcher(text);
        while (m.find()) {
            String kind = (m.group(1) == null ? m.group(2) : m.group(1)).strip();
            if (!kind.isEmpty()) l.add(new Offer(Character.toUpperCase(kind.charAt(0)) + kind.substring(1), Integer.parseInt(m.group(3))));
        }
        return l;
    }


    /** Distance écrite sur un repère, même sous un prix (« 100 kopecks », puis « 345m ») ; -1 s'il n'y en a pas. */
    public static int distance(String label) {
        Matcher m = LABEL.matcher(label);
        return m.matches() ? Integer.parseInt(m.group(1)) : -1;
    }

    /** Sorties du dernier raid, par genre : « x,z ». */
    static Map<String, String> found() {
        Map<String, String> out = kinds();
        return out.isEmpty() ? last : out;
    }

    private static Map<String, String> kinds() {
        Map<String, String> out = new java.util.TreeMap<>();
        // Seulement celles que le serveur a montrées : une sortie devinée fausserait les statistiques.
        mine.forEach((p, k) -> { if (!k.isEmpty() && sure.contains(p)) out.put(k, p.x + "," + p.z); });
        return out;
    }

    private static Map<String, String> last = Map.of();

    /** Radio ouverte : une sortie déjà connue à la bonne distance est ouverte pour ce raid. */
    static void menu(Minecraft mc, String text) {
        List<Offer> l = radio(text);
        if (l.isEmpty() || !GuideMap.active()) return;
        offers = l;
        for (Offer o : l) {
            List<Atlas.Point> near = GuideMap.atlas.visible().stream().filter(p -> p.exit() && Math.abs(Math.hypot(p.x + 0.5 - mc.player.getX(), p.z + 0.5 - mc.player.getZ()) - o.distance) <= 6).toList();
            // Une sortie devinée d'après sa distance peut être fausse : elle doit rester à la bonne distance quand le joueur bouge.
            mine.entrySet().removeIf(e -> e.getValue().equals(o.kind) && !sure.contains(e.getKey()) && !near.contains(e.getKey()));
            if (near.size() == 1 && !sure.contains(near.getFirst())) mine.put(near.getFirst(), o.kind);
        }
        LOG.info("Radio : {}", l);
    }

    /** Le serveur pose son repère 8192 blocs au-dessus du joueur : seule la direction à plat compte alors. */
    public static Vec3 unlift(Vec3 eye, Vec3 at) {
        return Math.abs(at.y - eye.y) > 1000 ? new Vec3(at.x, eye.y, at.z) : at;
    }

    /** Sorties du raid en cours et leur genre, qui change à chaque raid. */
    private static final Map<Atlas.Point, String> mine = new HashMap<>();
    /** Celles que le serveur a montrées lui-même. */
    private static final Set<Atlas.Point> sure = new HashSet<>();
    /** Genre de la sortie suivie, et le point que montre le repère du serveur. */
    private static String kind = "";
    private static Atlas.Point current;
    private static long until;
    private static int asked;
    private static Vec3 found;
    private static int margin;
    private static boolean logged;

    private Exits() {}

    /** Vrai si ce message annonce le repère de sortie. */
    static boolean read(String line) {
        Matcher m = SHOWN.matcher(line);
        if (!m.matches()) return false;
        until = System.currentTimeMillis() + SECONDS * 1000L;
        asked = Integer.parseInt(m.group(1));
        found = null;
        current = null;
        logged = false;
        kind = offers.stream().filter(o -> Math.abs(o.distance - asked) <= 3).min(java.util.Comparator.comparingInt(o -> Math.abs(o.distance - asked))).map(Offer::kind).orElse("");
        return true;
    }

    static void reset() {
        last = kinds();
        mine.clear();
        sure.clear();
        offers = List.of();
        until = 0;
        found = null;
        current = null;
        kind = "";
    }

    static boolean mine(Atlas.Point p) {
        return mine.containsKey(p);
    }

    /** Nom à l'écran : le genre n'est affiché que pour le raid en cours. */
    static String name(Atlas.Point p) {
        String k = p.exit() ? mine.getOrDefault(p, "") : "";
        return k.isEmpty() ? p.nom : k;
    }

    /** Le serveur montre déjà cette sortie à l'écran : inutile d'afficher la nôtre par-dessus. */
    static boolean shown(Atlas.Point p) {
        return p == current && System.currentTimeMillis() < until;
    }

    static void tick(Minecraft mc) {
        long now = System.currentTimeMillis();
        if (mc.player == null) return;
        leaving(mc);
        if (found != null && GuideMap.atlas.current() != null) remember();
        if (now > until) return;
        Vec3 eye = mc.player.getEyePosition();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof Display.TextDisplay t) || t.textRenderState() == null) continue;
            int distance = distance(t.textRenderState().text().getString());
            if (distance < 0) continue;
            // D'autres repères affichent aussi une distance : on ne suit que celui annoncé.
            double expected = found == null ? asked : found.distanceTo(eye);
            if (Math.abs(distance - expected) > 15) continue;
            Vec3 at = e.position();
            if (t.renderState() != null) {
                var shift = t.renderState().transformation().get(1f).translation();
                at = at.add(shift.x(), shift.y(), shift.z());
            }
            at = unlift(eye, at);
            place(locate(eye, at, distance), Math.abs(at.distanceTo(eye) - distance) <= 4 ? 3 : 3 + distance / 25);
        }
        if (found == null && !logged && now > until - (SECONDS - 4) * 1000L) {
            logged = true;
            diagnose(mc, eye);
        }
    }

    /** La barre « Extraction… 5 s » n'apparaît que dans une zone de sortie. Une fusée d'extraction, elle, sert n'importe où. */
    private static void leaving(Minecraft mc) {
        if (!(mc.gui.hud.getBossOverlay() instanceof BossAccessor bars)) return;
        for (var bar : bars.hideoutguide$events().values()) {
            String text = bar.getName().getString().replaceAll("[\\p{Co}\\p{Cn}\\p{Cs}]", "");
            if (!BAR.matcher(text).matches() || RaidLog.used("Fusée d'extraction") || RaidLog.used("Extraction Flare")) continue;
            Vec3 at = mc.player.position();
            if (found == null || found.distanceTo(at) > SAME) {
                // Autre sortie que la dernière demandée à la radio : son genre n'est pas celui-là.
                found = at;
                margin = 2;
                kind = "";
                until = 0;
            } else place(at, 2);
            return;
        }
    }

    /** Le serveur peut poser le repère près du joueur, dans la bonne direction : la distance écrite donne alors le vrai lieu. */
    static Vec3 locate(Vec3 eye, Vec3 marker, int distance) {
        Vec3 to = marker.subtract(eye);
        double length = to.length();
        return length < 0.5 || Math.abs(length - distance) <= 4 ? marker : eye.add(to.scale(distance / length));
    }

    private static void place(Vec3 at, int error) {
        if (found != null && error >= margin) return;
        found = at;
        margin = error;
    }

    private static void remember() {
        Atlas.Point best = null;
        double near = SAME;
        for (Atlas.Point p : GuideMap.atlas.visible()) {
            double d = Math.hypot(p.x + 0.5 - found.x, p.z + 0.5 - found.z);
            if (p.exit() && d <= near) {
                best = p;
                near = d;
            }
        }
        boolean added = best == null;
        if (added) {
            best = new Atlas.Point();
            best.nom = Lang.t("Sortie", "Exit");
            best.carte = GuideMap.atlas.current().id;
        }
        if (kind.isEmpty()) mine.putIfAbsent(best, "");
        else mine.put(best, kind);
        sure.add(best);
        current = best;
        if (!added && best.marge <= margin) return;
        best.x = (int) Math.floor(found.x);
        best.y = (int) Math.floor(found.y);
        best.z = (int) Math.floor(found.z);
        best.marge = margin;
        Atlas.Point p = best;
        PointScreen.attempt(() -> {
            if (added) GuideMap.atlas.add(p);
            else GuideMap.atlas.savePoints();
        });
        if (added) {
            LOG.info("Sortie retenue : {} {} {} (à {} blocs près)", p.x, p.y, p.z, margin);
            HideoutGuide.toast(Lang.t("Sortie ajoutée à ta carte", "Exit added to your map"), p.x + " / " + p.z);
        }
    }

    /** Repère introuvable : note ce que le serveur affiche, pour adapter la lecture. */
    private static void diagnose(Minecraft mc, Vec3 eye) {
        LOG.info("Repère de sortie non trouvé (annoncé à {} m)", asked);
        int n = 0;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof Display.TextDisplay t) || t.textRenderState() == null || n++ == 30) continue;
            String text = t.textRenderState().text().getString();
            LOG.info("  texte « {} » à {} blocs", text.length() > 60 ? text.substring(0, 60) : text, Math.round(e.position().distanceTo(eye)));
        }
        int[] tracked = {0};
        mc.player.connection.getWaypointManager().forEachWaypoint(mc.player, w -> tracked[0]++);
        LOG.info("  repères de la barre du jeu : {}", tracked[0]);
    }

    /** Flèche vers le haut sur un socle, comme le repère du serveur ; verte pour les sorties du raid en cours, rouge pour les autres. */
    static void icon(GuiGraphicsExtractor g, int x, int y, boolean mine) {
        icon(g, x, y, mine, 255);
    }

    static void icon(GuiGraphicsExtractor g, int x, int y, boolean mine, int alpha) {
        int color = (mine ? Ui.GREEN : Ui.RED) & 0xFFFFFF | alpha << 24;
        g.fill(x - 4, y - 5, x + 5, y + 5, alpha << 24);
        g.fill(x, y - 4, x + 1, y + 2, color);
        g.fill(x - 1, y - 3, x + 2, y - 2, color);
        g.fill(x - 2, y - 2, x + 3, y - 1, color);
        g.fill(x - 3, y + 3, x + 4, y + 4, color);
    }
}
