package fr.hideoutguide;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Modules, stats et quêtes connus, avancement du joueur, et besoins qui en découlent. */
public final class Progress {
    public record Cost(String item, int count, String detail) {}

    public record Level(int number, String time, int kopeks, Map<String, Integer> requires, List<Cost> items, boolean known) {}

    public static final class Track {
        public final String name;
        public final String type;
        public final List<Level> levels = new ArrayList<>();

        Track(String name, String type) {
            this.name = name;
            this.type = type;
        }

        public boolean isQuest() {
            return type.equals("quête");
        }

        public int max() {
            return levels.getLast().number();
        }
    }

    /** Un item demandé par un niveau pas encore construit. now = constructible dès maintenant. */
    public record Need(String label, int count, String detail, boolean now, boolean quest) {
        public boolean raid() {
            return detail != null && detail.contains("trouvé en raid");
        }
    }

    /** Total demandé d'un côté (quêtes ou planque), selon que l'item doive ou non venir d'un raid. */
    public record Share(boolean quest, boolean raid, int count) {}

    /** Quêtes d'abord ; ce qui n'est faisable que plus tard ne compte que s'il n'y a rien d'autre. */
    public static List<Share> shares(List<Need> needs) {
        boolean now = needs.stream().anyMatch(Need::now);
        List<Share> out = new ArrayList<>();
        for (boolean quest : new boolean[]{true, false}) for (boolean raid : new boolean[]{true, false}) {
            int n = needs.stream().filter(x -> x.quest() == quest && x.raid() == raid && x.now() == now).mapToInt(Need::count).sum();
            if (n > 0) out.add(new Share(quest, raid, n));
        }
        return out;
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    /** Niveau appris en jeu, enregistré dans chantiers.json. */
    private static final class Learned {
        /** Nom français affiché par le serveur. */
        String nom;
        String duree;
        int kopeks;
        Map<String, Integer> requis = new LinkedHashMap<>();
        List<Cost> items = new ArrayList<>();
    }

    public final Map<String, Track> tracks = new LinkedHashMap<>();
    private final Path file;
    private Map<String, Integer> done = new TreeMap<>();
    private Map<String, List<Need>> needs = new HashMap<>();
    /** Items déjà donnés à un chantier : « Generator 2 » -> { « Fuse » -> 1 }. */
    private Map<String, Map<String, Integer>> given = new HashMap<>();
    private final Map<String, String> shown = new HashMap<>();
    private final Map<String, String> english = new HashMap<>();
    private final Map<String, String> aliases = new HashMap<>();

    public Progress(Path file) {
        this.file = file;
    }

    private final Map<String, String> moduleNames = new HashMap<>();
    private final Map<String, String> moduleShown = new HashMap<>();
    private Map<String, Map<Integer, Learned>> learned = new TreeMap<>();
    /** Relevés livrés avec le mod ; ceux du joueur passent devant. */
    private Map<String, Map<Integer, Learned>> bundled = Map.of();

    /** Coûts relevés en jeu par la communauté. À appeler après parse(). */
    public void bundle(String json) throws IOException {
        try {
            Map<String, Map<Integer, Learned>> m = GSON.fromJson(json, new TypeToken<TreeMap<String, TreeMap<Integer, Learned>>>() {}.getType());
            if (m != null) bundled = m;
        } catch (JsonParseException e) {
            throw new IOException("chantiers.json du mod invalide : " + e.getMessage(), e);
        }
        overlay();
        rebuild();
    }

    public void parseModules(String text) {
        for (String line : text.split("\\R")) {
            int eq = line.indexOf('=');
            if (eq < 0 || line.strip().startsWith("#")) continue;
            String name = line.substring(0, eq).strip();
            String[] names = line.substring(eq + 1).split(";");
            moduleShown.put(name, names[0].strip());
            moduleNames.put(GuideData.normalize(name), name);
            for (String n : names) moduleNames.put(GuideData.normalize(n), name);
        }
    }

    public String shownModule(String track) {
        return Lang.french ? moduleShown.getOrDefault(track, track) : track;
    }

    /** Nom interne d'un module affiché par le serveur ; null s'il est inconnu. */
    String key(String shown) {
        String m = module(shown);
        return tracks.containsKey(m) ? m : null;
    }

    private String module(String shown) {
        return moduleNames.getOrDefault(GuideData.normalize(shown), shown);
    }

    /**
     * Enregistre un chantier lu en jeu : coût, dépôts et niveau actuel du module.
     * Renvoie true si quelque chose a changé.
     */
    public boolean learn(Site site) throws IOException {
        String before = GSON.toJson(List.of(learned, given, done));
        String name = module(site.module());
        Learned l = new Learned();
        l.duree = site.time();
        if (Lang.french) l.nom = site.module();
        else if (learned.containsKey(name) && learned.get(name).get(site.level()) != null) l.nom = learned.get(name).get(site.level()).nom;
        l.kopeks = site.kopeks();
        Map<String, Integer> gave = new TreeMap<>();
        for (Site.Item i : site.items()) {
            String key = GuideData.normalize(i.name());
            String item = aliases.getOrDefault(key, i.name());
            l.items.add(new Cost(item, i.count(), i.raid() ? " (trouvé en raid)" : ""));
            if (i.given() > 0) gave.put(GuideData.normalize(item), i.given());
        }
        site.requires().forEach((n, a) -> l.requis.put(module(n), a[1]));
        learned.computeIfAbsent(name, k -> new TreeMap<>()).put(site.level(), l);
        given.put(name + " " + site.level(), gave);
        overlay();
        done.put(name, site.level() - 1);
        // Les prérequis affichés renseignent aussi sur le niveau des autres modules.
        site.requires().forEach((n, a) -> {
            String other = module(n);
            if (!tracks.containsKey(other)) return;
            done.put(other, a[0] < a[1] ? a[0] : Math.max(level(other), a[1]));
        });
        rebuild();
        if (before.equals(GSON.toJson(List.of(learned, given, done)))) return false;
        write(file, done);
        write(file.resolveSibling("depots.json"), given);
        write(file.resolveSibling("chantiers.json"), learned);
        return true;
    }

    /** Niveau d'un module déjà construit. Renvoie true s'il a changé ; un module inconnu est ignoré. */
    public boolean built(String shown, int level) throws IOException {
        String name = module(shown);
        if (!tracks.containsKey(name) || level(name) == level) return false;
        done.put(name, level);
        rebuild();
        write(file, done);
        return true;
    }

    /** Les niveaux appris en jeu complètent ou remplacent ceux de guide.txt. */
    private void overlay() {
        overlay(bundled);
        overlay(learned);
    }

    private void overlay(Map<String, Map<Integer, Learned>> from) {
        from.forEach((name, levels) -> levels.forEach((number, l) -> {
            Track t = tracks.computeIfAbsent(name, k -> new Track(k, "planque"));
            if (l.nom != null) moduleShown.put(name, l.nom);
            while (t.levels.size() < number) {
                t.levels.add(new Level(t.levels.size() + 1, "?", 0, Map.of(), List.of(), false));
            }
            // Un relevé ancien peut porter le nom français d'un item ajouté depuis à noms.txt.
            List<Cost> items = l.items.stream().map(c -> new Cost(aliases.getOrDefault(GuideData.normalize(c.item()), c.item()), c.count(), c.detail())).toList();
            t.levels.set(number - 1, new Level(number, l.duree, l.kopeks, l.requis, items, true));
        }));
    }

    private static void write(Path file, Object value) throws IOException {
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(tmp, GSON.toJson(value));
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
    }

    /** Lit noms.txt : le même item porte un nom différent selon la langue du jeu. */
    public void parseNames(String text) {
        for (String line : text.split("\\R")) {
            int eq = line.indexOf('=');
            if (eq < 0 || line.strip().startsWith("#")) continue;
            String key = GuideData.normalize(line.substring(0, eq));
            String[] names = line.substring(eq + 1).split(";");
            shown.put(key, names[0].strip());
            english.put(key, line.substring(0, eq).strip());
            for (String n : names) aliases.put(GuideData.normalize(n), key);
        }
    }

    /** Nom français d'un item du guide, ou son nom d'origine. */
    public String shown(String item) {
        String key = GuideData.normalize(item);
        return (Lang.french ? shown : english).getOrDefault(key, item);
    }

    /** Lit guide.txt. Une ligne mal écrite est signalée avec son numéro. */
    public void parse(String text) throws IOException {
        Map<String, Track> read = new LinkedHashMap<>();
        int n = 0;
        for (String line : text.split("\\R")) {
            n++;
            if (line.isBlank() || line.strip().startsWith("#")) continue;
            try {
                String[] p = line.split("\\|", -1);
                if (p.length != 7) throw new IllegalArgumentException("7 colonnes attendues");
                for (int i = 0; i < p.length; i++) p[i] = p[i].strip();
                Track t = read.computeIfAbsent(p[0], k -> new Track(k, p[1]));
                int number = Integer.parseInt(p[2]);
                if (number != t.levels.size() + 1) throw new IllegalArgumentException("niveaux à écrire dans l'ordre, depuis 1");
                Map<String, Integer> req = new LinkedHashMap<>();
                for (String r : p[5].split(",")) {
                    if (r.isBlank()) continue;
                    int cut = r.strip().lastIndexOf(' ');
                    req.put(r.strip().substring(0, cut), Integer.parseInt(r.strip().substring(cut + 1)));
                }
                boolean known = !p[6].equals("?");
                List<Cost> items = new ArrayList<>();
                if (known) for (String c : p[6].split(";")) {
                    if (c.isBlank()) continue;
                    String[] q = c.strip().split(" ", 2);
                    int par = q[1].indexOf(" (");
                    items.add(new Cost(par < 0 ? q[1] : q[1].substring(0, par), Integer.parseInt(q[0]),
                            par < 0 ? "" : q[1].substring(par)));
                }
                t.levels.add(new Level(number, p[3], Integer.parseInt(p[4]), req, items, known));
            } catch (RuntimeException e) {
                throw new IOException("guide.txt, ligne " + n + " : " + e.getMessage(), e);
            }
        }
        for (Track t : read.values()) for (Level l : t.levels) for (String r : l.requires().keySet()) {
            if (!read.containsKey(r)) throw new IOException("guide.txt : " + t.name + " demande « " + r + " », inconnu");
        }
        tracks.clear();
        tracks.putAll(read);
        rebuild();
    }

    public void load() throws IOException {
        Path sites = file.resolveSibling("chantiers.json");
        if (Files.exists(sites)) {
            try {
                Map<String, Map<Integer, Learned>> m = GSON.fromJson(Files.readString(sites), new TypeToken<TreeMap<String, TreeMap<Integer, Learned>>>() {}.getType());
                if (m != null) learned = m;
            } catch (JsonParseException e) {
                throw new IOException("chantiers.json invalide : " + e.getMessage(), e);
            }
            overlay();
        }
        if (Files.exists(file)) {
            try {
                Map<String, Integer> m = GSON.fromJson(Files.readString(file), new TypeToken<TreeMap<String, Integer>>() {}.getType());
                if (m != null) done = m;
            } catch (JsonParseException e) {
                throw new IOException("progression.json invalide : " + e.getMessage(), e);
            }
        }
        rebuild();
    }

    public void loadGiven(String json) throws IOException {
        try {
            Map<String, Map<String, Integer>> m = GSON.fromJson(json, new TypeToken<HashMap<String, Map<String, Integer>>>() {}.getType());
            given = new TreeMap<>();
            if (m != null) m.forEach((site, items) -> {
                Map<String, Integer> byKey = new TreeMap<>();
                items.forEach((item, n) -> byKey.put(aliases.getOrDefault(GuideData.normalize(item), GuideData.normalize(item)), n));
                given.put(site, byKey);
            });
        } catch (JsonParseException e) {
            throw new IOException("depots.json invalide : " + e.getMessage(), e);
        }
        rebuild();
    }

    /** Quantité qu'il reste à donner pour ce niveau. */
    public int left(Track t, Level l, Cost c) {
        Map<String, Integer> g = given.get(t.name + " " + l.number());
        Integer n = g == null ? null : g.get(GuideData.normalize(c.item()));
        return Math.max(0, c.count() - (n == null ? 0 : n));
    }

    private List<Quests.Quest> quests = List.of();

    /** Quêtes en cours, dont les items s'ajoutent aux besoins. */
    public void quests(List<Quests.Quest> active) {
        quests = active;
        rebuild();
    }

    /** Recalcule les libellés après un changement de langue. */
    public void relabel() {
        rebuild();
    }

    public int level(String track) {
        Track t = tracks.get(track);
        Integer v = done.get(track);
        return t == null || v == null ? 0 : Math.clamp(v, 0, t.max());
    }

    public void setLevel(String track, int level) throws IOException {
        done.put(track, Math.clamp(level, 0, tracks.get(track).max()));
        rebuild();
        write(file, done);
    }

    /** Prochain niveau, ou null si tous les niveaux connus sont faits. */
    public Level next(Track t) {
        int l = level(t.name);
        return l >= t.max() ? null : t.levels.get(l);
    }

    public List<String> missing(Level l) {
        List<String> out = new ArrayList<>();
        l.requires().forEach((name, lv) -> {
            if (level(name) < lv) out.add(shownModule(name) + Lang.t(" niv. ", " lvl ") + lv);
        });
        return out;
    }

    /** Besoins restants pour un item : d'abord ceux de maintenant. */
    public List<Need> needs(String item) {
        String key = GuideData.normalize(item);
        return needs.getOrDefault(aliases.getOrDefault(key, key), List.of());
    }

    /** Nombre d'améliorations connues, faites ou non, qui demandent cet item. */
    public int levels(String item) {
        String key = GuideData.normalize(item), id = aliases.getOrDefault(key, key);
        int n = 0;
        for (Track t : tracks.values()) if (!t.isQuest()) for (Level l : t.levels) if (l.items().stream().anyMatch(c -> GuideData.normalize(c.item()).equals(id))) n++;
        return n;
    }

    public static int sum(List<Need> list, boolean now) {
        return list.stream().filter(x -> x.now() == now).mapToInt(Need::count).sum();
    }

    private void rebuild() {
        Map<String, List<Need>> m = new HashMap<>();
        for (Track t : tracks.values()) {
            Level next = next(t);
            for (Level l : t.levels) {
                if (l.number() <= level(t.name)) continue;
                boolean now = l == next && missing(l).isEmpty();
                for (Cost c : l.items()) {
                    int left = left(t, l, c);
                    if (left == 0) continue;
                    m.computeIfAbsent(GuideData.normalize(c.item()), k -> new ArrayList<>())
                            .add(new Need(t.isQuest() ? t.name : shownModule(t.name) + Lang.t(" niv. ", " lvl ") + l.number(), left, c.detail(), now, t.isQuest()));
                }
            }
        }
        for (Quests.Quest q : quests) for (Quests.Item i : q.items) {
            String key = GuideData.normalize(i.nom);
            m.computeIfAbsent(aliases.getOrDefault(key, key), k -> new ArrayList<>()).add(new Need(q.title(), i.nombre, i.raid ? " (trouvé en raid)" : "", true, true));
        }
        for (List<Need> l : m.values()) l.sort((a, b) -> Boolean.compare(b.now(), a.now()));
        needs = m;
    }
}
