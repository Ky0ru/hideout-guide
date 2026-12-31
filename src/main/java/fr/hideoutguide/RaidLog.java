package fr.hideoutguide;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Pendant le raid : quête épinglée et alertes de ramassage. À la sortie : bilan et ce qu'on peut rendre. */
public final class RaidLog {
    /** Une chose à rendre : à qui ou où, et si tout y est. */
    record Ready(String title, String text, boolean complete) {}

    private static Map<String, Integer> start;
    private static final Map<String, Integer> seen = new HashMap<>();
    private static long startValue, startedAt, reportAt;
    private static int ticks, lastMap;
    private static long lastValue;
    /** Dernier inventaire vu pendant le raid, même menu ouvert. */
    private static Map<String, Integer> carried = Map.of();
    private static Map<String, Integer> safeAtStart, safeSeen;
    /** Raid perdu dont il reste à retirer ce que le joueur a gardé, et quand le faire. */
    private static Quests.Raid dead;
    private static long keptAt;

    private RaidLog() {}

    static void tick(Minecraft mc) {
        if (mc.player == null) return;
        if (reportAt > 0 && System.currentTimeMillis() > reportAt && mc.gui.screen() == null) {
            reportAt = 0;
            report();
        }
        if (!GuideMap.active()) {
            if (start != null) lost();
            // L'inventaire du lobby arrive un peu après le changement de monde.
            else if (dead != null && System.currentTimeMillis() > keptAt) kept(counts(mc));
            return;
        }
        // Les items arrivent un peu après le changement de monde : le point de départ est relevé pendant 3 secondes.
        if (start == null || System.currentTimeMillis() - startedAt < 3000) {
            if (start == null) {
                startedAt = System.currentTimeMillis();
                Run.begin(startedAt);
            }
            start = counts(mc);
            startValue = lastValue = Bag.value();
            carried = start;
            safeAtStart = HideoutGuide.quests().safe();
            dead = unchecked = null;
            safeSeen = safeAtStart;
            seen.clear();
            seen.putAll(start);
        }
        Run.tick(mc);
        if (GuideMap.atlas.current() != null) lastMap = GuideMap.atlas.current().id;
        if (++ticks % 10 != 0) return;
        Map<String, Integer> now = counts(mc);
        // Le serveur vide l'inventaire à la mort, avant de changer de monde : ce vide n'est pas ce que le joueur portait.
        if (!now.isEmpty() && !mc.player.isDeadOrDying() && !mc.player.isSpectator()) {
            carried = new HashMap<>(now);
            ItemStack held = mc.player.containerMenu.getCarried();
            if (!held.isEmpty()) carried.merge(GuideData.clean(held.getHoverName().getString()), held.getCount(), Integer::sum);
            lastValue = Bag.value();
        }
        // Un menu ouvert déplace les items : on attend qu'il soit fermé.
        if (mc.gui.screen() != null) return;
        Map<String, Integer> before = new HashMap<>(seen);
        seen.clear();
        seen.putAll(now);
        // Un item sorti du conteneur sécurisé n'est pas une trouvaille.
        Map<String, Integer> safe = HideoutGuide.quests().safe(), back = safe == null || safeSeen == null ? Map.of() : minus(safeSeen, safe);
        safeSeen = safe;
        Map<String, Integer> gained = new HashMap<>();
        now.forEach((name, n) -> {
            int more = n - before.getOrDefault(name, 0) - back.getOrDefault(name, 0);
            if (more <= 0) return;
            gained.put(name, more);
            picked(name, n);
        });
        Run.looted(mc, gained, Containers.justClosed());
    }

    /** Les quêtes sont servies d'abord, puis la planque ; rien si le joueur en a déjà assez. */
    private static void picked(String name, int n) {
        List<Progress.Need> needs = new ArrayList<>(HideoutGuide.progress().needs(name).stream().filter(Progress.Need::now).toList());
        needs.sort((a, b) -> Boolean.compare(b.quest(), a.quest()));
        int filled = 0;
        for (Progress.Need need : needs) {
            int have = n - filled;
            filled += need.count();
            if (n > filled) continue;
            int missing = need.count() - have;
            HideoutGuide.toast(name + " : " + have + " / " + need.count(),
                    (missing > 0 ? Lang.t("Encore ", "Still ") + missing + Lang.t(" pour : ", " more for: ") : Lang.t("Tu as tout pour : ", "You have all for: ")) + need.label());
            return;
        }
    }

    static boolean running() {
        return start != null;
    }

    /** Le raid s'arrête sans extraction : mort, temps écoulé ou départ. */
    private static void lost() {
        Quests.Raid r = new Quests.Raid();
        r.groupe = Allies.raid();
        r.fin = System.currentTimeMillis();
        r.minutes = (int) ((r.fin - startedAt) / 60_000);
        r.sorti = false;
        r.perdu = lastValue;
        r.valeur = -startValue;
        r.depart = new java.util.TreeMap<>(start);
        r.fini = new java.util.TreeMap<>(carried);
        start = null;
        if (r.fin - startedAt < 60_000) return;
        Run.end(Run.LOST, Lang.t("Raid terminé sans extraction", "Raid ended without extraction"));
        keep(r);
        dead = r;
        keptAt = r.fin + 3000;
    }

    /** Ce que le joueur a encore après sa mort n'est pas perdu. */
    private static void kept(Map<String, Integer> now) {
        Quests.Raid r = dead;
        dead = null;
        Map<String, Integer> lost = minus(r.fini, now);
        long saved = RunScreen.worth(minus(r.fini, lost));
        if (lost.equals(r.fini)) return;
        r.garde = minus(r.fini, lost);
        r.fini = lost;
        r.perdu = Math.max(0, r.perdu - saved);
        r.valeur += saved;
        HideoutGuide.saveQuests();
    }

    /** Items de a qui ne sont pas dans b. */
    public static Map<String, Integer> minus(Map<String, Integer> a, Map<String, Integer> b) {
        Map<String, Integer> out = new java.util.TreeMap<>();
        a.forEach((name, n) -> {
            int left = n - b.getOrDefault(name, 0);
            if (left > 0) out.put(name, left);
        });
        return out;
    }

    /** Dernier raid, tant que le conteneur sécurisé n'a pas été rouvert depuis. */
    private static Quests.Raid unchecked;

    /** Première ouverture après un raid : c'est exactement ce que le conteneur contenait à la fin. */
    static void secured(Map<String, Integer> items) {
        Quests.Raid r = unchecked;
        unchecked = null;
        if (r == null || items.equals(r.securise)) return;
        r.valeur -= sheltered(r);
        store(r, items);
        HideoutGuide.saveQuests();
    }

    /** Ce que valent les items mis à l'abri pendant le raid, moins ceux qui en ont été sortis. */
    private static long sheltered(Quests.Raid r) {
        return r.securise == null || safeAtStart == null ? 0 : RunScreen.worth(minus(r.securise, safeAtStart)) - RunScreen.worth(minus(safeAtStart, r.securise));
    }

    private static void store(Quests.Raid r, Map<String, Integer> items) {
        r.securise = items;
        // Un item mis à l'abri n'est plus sur le joueur, mais il l'a bien ramené.
        if (items != null && safeAtStart != null) r.mis = minus(items, safeAtStart);
        r.valeur += sheltered(r);
    }

    private static void keep(Quests.Raid r) {
        store(r, HideoutGuide.quests().safe());
        unchecked = r;
        Run.finish(r);
        r.carte = lastMap;
        reportAt = r.fin + 4000;
        HideoutGuide.quests().add(r);
        HideoutGuide.saveQuests();
        Online.raid();
    }

    /** Le joueur en a moins qu'au début du raid. */
    static boolean used(String name) {
        return start != null && start.getOrDefault(name, 0) > HideoutGuide.carried(name);
    }

    private static Map<String, Integer> counts(Minecraft mc) {
        Map<String, Integer> out = new HashMap<>();
        var inv = mc.player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            // Le serveur remplit des cases avec des items sans nom : ce n'est pas du loot.
            String name = s.isEmpty() ? "" : GuideData.clean(s.getHoverName().getString());
            if (name.matches("Verrouillé|Locked")) continue;
            ItemIcons.saw(name, s);
            if (!name.replaceAll("[\\p{Co}\\p{Cn}\\p{Cs}\\s]", "").isEmpty()) out.merge(name, s.getCount(), Integer::sum);
        }
        return out;
    }

    /** « X s'est extrait » arrive juste avant le retour au lobby : l'inventaire est encore celui du raid. */
    static void extracted(Minecraft mc) {
        if (start == null || mc.player == null) return;
        Quests.Raid r = new Quests.Raid();
        r.groupe = Allies.raid();
        r.fin = System.currentTimeMillis();
        r.minutes = (int) ((r.fin - startedAt) / 60_000);
        r.valeur = Bag.value() - startValue;
        r.depart = new java.util.TreeMap<>(start);
        r.fini = new java.util.TreeMap<>(counts(mc));
        r.fini.forEach((name, n) -> {
            int more = n - start.getOrDefault(name, 0);
            if (more > 0 && !HideoutGuide.progress().needs(name).isEmpty()) r.utiles.put(name, more);
        });
        start = null;
        Run.end(Run.EXIT, Lang.t("Extraction", "Extraction"));
        keep(r);
    }

    private static void report() {
        Quests.Raid r = HideoutGuide.quests().raids().getFirst();
        long complete = ready().stream().filter(Ready::complete).count();
        if (!r.sorti) {
            HideoutGuide.toast(Lang.t("Raid perdu", "Raid lost"), Lang.t("Récap : touche H, onglet Raids", "Recap: press H, Raids tab"));
            return;
        }
        HideoutGuide.toast(Lang.t("Bilan du raid : ", "Raid report: ") + signed(r.valeur) + " kop.",
                complete > 0 ? Lang.t("Prêt à rendre : ", "Ready to hand in: ") + complete + Lang.t(" · touche H", " · press H") : Lang.t("Items utiles : ", "Useful items: ") + r.utiles.size() + Lang.t(" · touche H", " · press H"));
    }

    static String signed(long n) {
        return n < 0 ? "−" + ItemBase.format(-n) : "+" + ItemBase.format(n);
    }

    static boolean complete(Quests.Quest q) {
        return !q.items.isEmpty() && q.items.stream().allMatch(i -> HideoutGuide.owned(i.nom) >= i.nombre);
    }

    /** Ce que le joueur a sur lui et peut donner maintenant : quêtes, puis planque. */
    static List<Ready> ready() {
        List<Ready> out = new ArrayList<>();
        for (Quests.Quest q : HideoutGuide.quests().active()) {
            if (complete(q)) out.add(new Ready(q.title(), q.pour.isEmpty() ? q.but : Lang.t("à donner à ", "give to ") + q.pour, true));
        }
        Progress p = HideoutGuide.progress();
        List<Ready> some = new ArrayList<>();
        for (Progress.Track t : p.tracks.values()) {
            Progress.Level next = p.next(t);
            if (next == null || t.isQuest() || !p.missing(next).isEmpty()) continue;
            int kinds = 0, have = 0;
            boolean all = true;
            for (Progress.Cost c : next.items()) {
                int left = p.left(t, next, c), owned = HideoutGuide.owned(p.shown(c.item()));
                if (left == 0) continue;
                kinds++;
                if (owned > 0) have++;
                if (owned < left) all = false;
            }
            if (have == 0) continue;
            String title = p.shownModule(t.name) + Lang.t(" niv. ", " lvl ") + next.number();
            if (all) out.add(new Ready(title, Lang.t("tout est sur toi", "you carry everything"), true));
            else some.add(new Ready(title, have + " / " + kinds + Lang.t(" items à déposer", " items to hand in"), false));
        }
        out.addAll(some);
        return out;
    }

    /** Hauteur des compteurs de la quête épinglée. Son nom est déjà affiché par le serveur. */
    static int height() {
        Quests.Quest q = HideoutGuide.quests().pinned();
        return q == null ? 0 : GuideMap.line() * q.items.size();
    }

    static void hud(GuiGraphicsExtractor g, Font font, int x, int y) {
        Quests.Quest q = HideoutGuide.quests().pinned();
        if (q == null) return;
        for (Quests.Item i : q.items) {
            int have = HideoutGuide.owned(i.nom), color = have >= i.nombre ? Ui.GREEN : Ui.TEXT;
            String count = have + "/" + i.nombre;
            float zoom = GuideMap.zoom();
            GuideMap.text(g, font, cut(font, i.nom, (int) (GuideMap.size() / zoom) - 6 - font.width(count)), x, y, color);
            GuideMap.text(g, font, count, x + GuideMap.size() - Math.round(font.width(count) * zoom), y, color);
            y += GuideMap.line();
        }
    }

    static String cut(Font font, String s, int width) {
        return font.width(s) <= width ? s : font.plainSubstrByWidth(s, Math.max(0, width - font.width("…"))) + "…";
    }
}
