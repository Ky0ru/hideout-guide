package fr.hideoutguide;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Où les créatures ont été croisées, raid après raid, et les zones où elles reviennent. */
public final class Stats {
    /** Une créature croisée pendant un raid, désigné par l'heure de sa fin. */
    public record Sight(String mob, int x, int z, long raid) {}

    /** Endroit où des créatures ont été croisées : son centre, combien par espèce et sur combien de raids. */
    public record Zone(int x, int z, int radius, Map<String, Integer> mobs, int raids) {
        /** Un seul raid ne prouve rien : la zone compte quand on y retrouve des créatures. */
        public boolean sure() {
            return raids > 1;
        }

        int count() {
            return mobs.values().stream().mapToInt(n -> n).sum();
        }
    }

    /** Coups, mort et corps d'une même créature tombent à quelques blocs les uns des autres. */
    private static final int SAME = 12, ZONE = 45;
    private static List<Sight> bundled;

    private Stats() {}

    /** « 211 436 rat_sewer 1798658461671 » */
    public static Sight parse(String line) {
        String[] p = line.strip().split(" +");
        return new Sight(p[2], Integer.parseInt(p[0]), Integer.parseInt(p[1]), Long.parseLong(p[3]));
    }

    /** Une créature touchée, tuée puis fouillée ne compte qu'une fois. */
    public static List<Sight> once(List<Sight> all) {
        List<Sight> out = new ArrayList<>();
        for (Sight s : all) if (out.stream().noneMatch(o -> o.raid == s.raid && o.mob.equals(s.mob) && Math.hypot(o.x - s.x, o.z - s.z) <= SAME)) out.add(s);
        return out;
    }

    /** Créatures croisées par le joueur sur cette carte, et celles livrées avec le mod. */
    static List<Sight> sights(int map) {
        if (bundled == null) {
            try (var in = Stats.class.getResourceAsStream("/cartes/creatures.txt")) {
                bundled = new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().filter(l -> !l.isBlank() && !l.startsWith("#")).map(Stats::parse).toList();
            } catch (IOException e) {
                bundled = List.of();
            }
        }
        List<Sight> out = new ArrayList<>(map == Details.bundled ? bundled : List.of());
        if (map == Details.bundled) out.addAll(Online.sights());
        for (Quests.Raid r : HideoutGuide.quests().raids()) {
            if (r.carte != map || out.stream().anyMatch(s -> s.raid == r.fin)) continue;
            List<Sight> mine = new ArrayList<>();
            for (Run.Moment m : r.moments) if (m.mob != null && !m.mob.isEmpty()) mine.add(new Sight(m.mob, m.x, m.z, r.fin));
            out.addAll(once(mine));
        }
        return out;
    }

    /** Regroupe les créatures proches, les endroits les plus fournis d'abord. */
    public static List<Zone> zones(List<Sight> all) {
        List<Sight> left = new ArrayList<>(all);
        List<Zone> out = new ArrayList<>();
        while (!left.isEmpty()) {
            List<Sight> best = List.of();
            for (Sight c : left) {
                List<Sight> near = left.stream().filter(s -> Math.hypot(s.x - c.x, s.z - c.z) <= ZONE).toList();
                if (near.size() > best.size()) best = near;
            }
            int x = (int) Math.round(best.stream().mapToInt(Sight::x).average().orElse(0)), z = (int) Math.round(best.stream().mapToInt(Sight::z).average().orElse(0));
            int radius = 8 + (int) best.stream().mapToDouble(s -> Math.hypot(s.x - x, s.z - z)).max().orElse(0);
            Map<String, Integer> mobs = new TreeMap<>();
            best.forEach(s -> mobs.merge(s.mob, 1, Integer::sum));
            out.add(new Zone(x, z, radius, mobs, (int) best.stream().mapToLong(Sight::raid).distinct().count()));
            left.removeAll(best);
        }
        return out;
    }
}
