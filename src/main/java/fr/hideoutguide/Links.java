package fr.hideoutguide;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Sorties obtenues selon le point de départ, relevées raid après raid. */
public final class Links {
    /** Un raid : son départ, le genre de la sortie et où elle était. */
    public record Link(int sx, int sz, String kind, int x, int z, long fin) {}

    /** Même genre au même endroit, et le nombre de raids où c'était le cas. */
    public record Seen(String kind, int x, int z, int raids) {}

    private static final int SPAWN = 15, EXIT = 25;
    private static List<Link> bundled;

    private Links() {}

    /** « 112 500 | Sortie gratuite | 2 240 », puis la fin du raid si elle est connue. */
    public static Link parse(String line) {
        String[] p = line.split("\\|");
        String[] a = p[0].strip().split(" +"), b = p[2].strip().split(" +");
        return new Link(Integer.parseInt(a[0]), Integer.parseInt(a[1]), p[1].strip(), Integer.parseInt(b[0]), Integer.parseInt(b[1]), p.length > 3 ? Long.parseLong(p[3].strip()) : 0);
    }

    /** Départs livrés avec le mod. */
    static List<int[]> spawns() {
        all();
        List<int[]> out = new ArrayList<>();
        for (Link l : bundled) if (out.stream().noneMatch(s -> Math.hypot(s[0] - l.sx, s[1] - l.sz) <= SPAWN)) out.add(new int[]{l.sx, l.sz});
        // Départs dont on ne connaît pas encore les sorties.
        try (var in = Links.class.getResourceAsStream("/cartes/spawns.txt")) {
            new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().filter(l -> !l.isBlank() && !l.startsWith("#")).map(l -> l.strip().split(" +")).forEach(s -> {
                int x = Integer.parseInt(s[0]), z = Integer.parseInt(s[1]);
                if (out.stream().noneMatch(o -> Math.hypot(o[0] - x, o[1] - z) <= SPAWN)) out.add(new int[]{x, z});
            });
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        return out;
    }

    private static List<Link> all() {
        if (bundled == null) {
            try (var in = Links.class.getResourceAsStream("/cartes/departs.txt")) {
                bundled = new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().filter(l -> !l.isBlank() && !l.startsWith("#")).map(Links::parse).toList();
            } catch (java.io.IOException e) {
                bundled = List.of();
            }
        }
        List<Link> out = new ArrayList<>(bundled);
        out.addAll(Online.links());
        for (Quests.Raid r : HideoutGuide.quests().raids()) {
            if (r.sorties == null || r.path().isEmpty()) continue;
            int[] from = r.path().getFirst();
            // Ce raid a pu servir aux relevés livrés avec le mod.
            if (bundled.stream().anyMatch(l -> l.fin != 0 && l.fin == r.fin)) continue;
            r.sorties.forEach((kind, at) -> {
                String[] c = at.split(",");
                out.add(new Link(from[0], from[1], kind, Integer.parseInt(c[0]), Integer.parseInt(c[1]), r.fin));
            });
        }
        return out;
    }

    /** Sorties déjà obtenues depuis ce départ. */
    static List<Seen> from(int x, int z) {
        return from(all(), x, z);
    }

    public static List<Seen> from(List<Link> all, int x, int z) {
        return group(all.stream().filter(l -> Math.hypot(l.sx - x, l.sz - z) <= SPAWN).toList());
    }

    /** Genres déjà vus à cette sortie, tous départs confondus. */
    static List<Seen> at(int x, int z) {
        return group(all().stream().filter(l -> Math.hypot(l.x - x, l.z - z) <= EXIT).toList());
    }

    private static List<Seen> group(List<Link> links) {
        Map<String, Seen> out = new LinkedHashMap<>();
        for (Link l : links) {
            String key = null;
            for (var e : out.entrySet()) if (e.getValue().kind.equals(l.kind) && Math.hypot(e.getValue().x - l.x, e.getValue().z - l.z) <= EXIT) key = e.getKey();
            if (key == null) out.put(l.kind + l.x + "," + l.z, new Seen(l.kind, l.x, l.z, 1));
            else out.computeIfPresent(key, (k, s) -> new Seen(s.kind, s.x, s.z, s.raids + 1));
        }
        return out.values().stream().sorted((a, b) -> a.kind.equals(b.kind) ? b.raids - a.raids : a.kind.compareTo(b.kind)).toList();
    }
}
