package fr.hideoutguide;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Découvertes communes : récupérées au lancement, envoyées après un raid.
 * Partent : départ, sorties, créatures, contenu des coffres et des mobs, fiches et prix des marchands.
 * Ne partent jamais : pseudo, corps de joueurs, stuff, trajet, valeur des raids, quêtes, wishlist, waypoints.
 */
public final class Online {
    /** Adresse du serveur commun (serveur/worker.js) ; vide, rien n'est envoyé ni demandé. */
    static final String URL = System.getProperty("hideoutguide.serveur", "https://hideout-guide.ky0ru.workers.dev/decouvertes");
    private static final Logger LOG = LoggerFactory.getLogger("hideoutguide");
    private static final Gson GSON = new Gson();
    private static final int MAX = 32 << 20, BATCH = 15;

    public static final class Loot {
        public int x, y, z;
        public String titre = "", modele = "", type = "", mob = "";
        public Map<String, Integer> contenu = new TreeMap<>();
    }

    public static final class Mob {
        public String mob = "";
        public int x, z;
    }

    public static final class Raid {
        public String id = "", carte = "raid";
        public int[] depart;
        public Map<String, int[]> sorties = new TreeMap<>();
        public List<Mob> creatures = new ArrayList<>();
        public List<Loot> fouilles = new ArrayList<>();

        boolean valid() {
            return id != null && sorties != null && creatures != null && fouilles != null && (depart == null || depart.length == 2)
                    && sorties.values().stream().allMatch(p -> p != null && p.length == 2) && creatures.stream().allMatch(c -> c != null && c.mob != null)
                    && fouilles.stream().allMatch(f -> f != null && f.titre != null && f.modele != null && f.type != null && f.mob != null && f.contenu != null && !f.contenu.containsValue(null));
        }
    }

    public static final class Data {
        public List<Raid> raids = new ArrayList<>();
        public Map<String, ItemBase.Item> items = new TreeMap<>();
    }

    private static final class Saved {
        String joueur = UUID.randomUUID().toString();
        boolean actif = true, prevenu;
        Set<String> envoyes = new LinkedHashSet<>();
        /** Empreinte de chaque fiche déjà envoyée. */
        Map<String, Integer> fiches = new TreeMap<>();
    }

    private static final class Sent {
        final int v = 1;
        String joueur, langue;
        List<Raid> raids = new ArrayList<>();
        Map<String, ItemBase.Item> items = new LinkedHashMap<>();
    }

    private static Saved saved = new Saved();
    private static Path file, cache;
    private static Data data = new Data();
    private static volatile boolean ready, busy;
    private static volatile Sent done;
    private static long sendAt;

    private Online() {}

    static void init(Path dir) throws IOException {
        file = dir.resolve("partage.json");
        cache = dir.resolve("en-ligne");
        if (Files.exists(file)) {
            try {
                Saved s = GSON.fromJson(Files.readString(file), Saved.class);
                if (s != null && s.joueur != null && s.envoyes != null && s.fiches != null) saved = s;
            } catch (JsonParseException e) {
                LOG.warn("partage.json illisible, refait : {}", e.getMessage());
            }
        } else save();
        load();
    }

    static boolean on() {
        return !URL.isEmpty();
    }

    static String label() {
        return !on() ? Lang.t("pas encore en ligne", "not online yet") : saved.actif ? Lang.t("activé, sans pseudo", "on, no username") : Lang.t("coupé", "off");
    }

    static void toggle() {
        saved.actif = !saved.actif;
        save();
        if (saved.actif) sendAt = System.currentTimeMillis();
    }

    private static void save() {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(saved));
        } catch (IOException e) {
            LOG.error("partage.json impossible à écrire", e);
        }
    }

    /** Même calcul que outils/exporte.pl : un raid livré avec le mod ne compte pas une seconde fois. */
    public static String id(long end) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(("raid:" + end).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(h, 0, 16);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Set<String> shipped() {
        try (InputStream in = Online.class.getResourceAsStream("/cartes/livres.txt")) {
            return in == null ? Set.of() : new java.util.HashSet<>(new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().filter(l -> !l.isBlank() && !l.startsWith("#")).toList());
        } catch (IOException e) {
            return Set.of();
        }
    }

    // ---- Récupérer

    /** null si le fichier n'a pas la forme attendue. */
    public static Data read(String json) {
        try {
            Data d = GSON.fromJson(json, Data.class);
            if (d == null || d.raids == null || d.items == null || !d.raids.stream().allMatch(r -> r != null && r.valid())) return null;
            for (ItemBase.Item i : d.items.values()) if (i == null || i.marchands == null || i.stats == null || i.marchands.containsValue(null)) return null;
            return d;
        } catch (JsonParseException e) {
            return null;
        }
    }

    private static Path cached() {
        return cache.resolve("decouvertes-" + (Lang.french ? "fr" : "en") + ".json");
    }

    /** Dernière base reçue, sans les raids du joueur ni ceux livrés avec le mod. */
    static void load() {
        Data d = null;
        try {
            if (on() && Files.exists(cached())) d = read(Files.readString(cached()));
        } catch (IOException e) {
            LOG.warn("Découvertes illisibles : {}", e.toString());
        }
        data = d == null ? new Data() : d;
        Set<String> skip = new java.util.HashSet<>(shipped());
        for (Quests.Raid r : HideoutGuide.quests() == null ? List.<Quests.Raid>of() : HideoutGuide.quests().raids()) skip.add(id(r.fin));
        data.raids.removeIf(r -> skip.contains(r.id));
        if (GuideMap.atlas == null || Details.bundled < 0) return;
        List<int[]> exits = new ArrayList<>(), spawns = new ArrayList<>();
        for (Raid r : data.raids) {
            exits.addAll(r.sorties.values());
            if (r.depart != null) spawns.add(r.depart);
        }
        GuideMap.atlas.online(Details.bundled, exits, spawns);
        Containers.online(boxes(data.raids, Details.bundled));
    }

    /** Une fois par lancement. Bloquant. */
    static void download() throws IOException, InterruptedException {
        if (!on()) return;
        Path to = cached();
        HttpRequest q = HttpRequest.newBuilder(URI.create(URL + "?langue=" + (Lang.french ? "fr" : "en"))).timeout(Duration.ofSeconds(20)).header("User-Agent", "hideout-guide").GET().build();
        try (HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()) {
            HttpResponse<InputStream> r = http.send(q, HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream in = r.body()) {
                if (r.statusCode() != 200) throw new IOException("réponse " + r.statusCode());
                byte[] bytes = in.readNBytes(MAX + 1);
                String text = new String(bytes, StandardCharsets.UTF_8);
                if (bytes.length > MAX || read(text) == null) throw new IOException("base invalide");
                Files.createDirectories(cache);
                Path tmp = cache.resolve("decouvertes.tmp");
                Files.writeString(tmp, text);
                Files.move(tmp, to, StandardCopyOption.REPLACE_EXISTING);
            }
        }
        LOG.info("Découvertes communes à jour");
    }

    static List<Links.Link> links() {
        List<Links.Link> out = new ArrayList<>();
        for (Raid r : data.raids) if (r.depart != null) r.sorties.forEach((kind, p) -> out.add(new Links.Link(r.depart[0], r.depart[1], kind, p[0], p[1], 0)));
        return out;
    }

    static List<Stats.Sight> sights() {
        List<Stats.Sight> out = new ArrayList<>();
        for (Raid r : data.raids) {
            // Numéro de raid négatif : jamais celui d'un raid du joueur.
            long n = -1 - (r.id.hashCode() & 0xffffffffL);
            for (Mob c : r.creatures) out.add(new Stats.Sight(c.mob, c.x, c.z, n));
        }
        return out;
    }

    /** Fouilles réunies par endroit. */
    public static List<Containers.Box> boxes(List<Raid> raids, int map) {
        Map<String, Containers.Box> out = new LinkedHashMap<>();
        for (Raid r : raids) for (Loot f : r.fouilles) {
            Containers.Box b = out.computeIfAbsent(f.x + " " + f.y + " " + f.z + " " + f.modele + " " + f.mob, k -> {
                Containers.Box n = new Containers.Box();
                n.carte = map;
                n.x = f.x;
                n.y = f.y;
                n.z = f.z;
                n.titre = f.titre;
                n.modele = f.mob.isEmpty() ? f.modele : "corps";
                n.type = f.mob.isEmpty() ? f.type : "corps";
                n.corps = !f.mob.isEmpty();
                n.nom = f.mob.isEmpty() ? "" : Mobs.title(f.mob);
                n.raids = 0;
                return n;
            });
            b.raids++;
            b.contenus.add(new TreeMap<>(f.contenu));
        }
        return new ArrayList<>(out.values());
    }

    /** Fiches communes complétées par celles des autres joueurs. */
    static Map<String, ItemBase.Item> items(Map<String, ItemBase.Item> common) {
        return items(common, data.items);
    }

    public static Map<String, ItemBase.Item> items(Map<String, ItemBase.Item> common, Map<String, ItemBase.Item> online) {
        Map<String, ItemBase.Item> out = new TreeMap<>(common);
        online.forEach((id, i) -> {
            ItemBase.Item old = common.get(id), n = new ItemBase.Item();
            n.nom = i.nom != null || old == null ? i.nom : old.nom;
            n.type = i.type != null || old == null ? i.type : old.type;
            n.valeur = i.valeur != null || old == null ? i.valeur : old.valeur;
            n.effets = i.effets != null || old == null ? i.effets : old.effets;
            if (old != null) {
                n.stats.putAll(old.stats);
                n.marchands.putAll(old.marchands);
            }
            n.stats.putAll(i.stats);
            n.marchands.putAll(i.marchands);
            out.put(id, n);
        });
        return out;
    }

    // ---- Envoyer

    /** Ce qui part d'un raid. Un corps n'est pris que s'il porte l'identifiant d'une créature du serveur. */
    public static Raid pack(Quests.Raid r) {
        Raid out = new Raid();
        out.id = id(r.fin);
        if (!r.path().isEmpty()) out.depart = new int[]{r.path().getFirst()[0], r.path().getFirst()[1]};
        if (r.sorties != null) r.sorties.forEach((kind, at) -> {
            String[] c = at.split(",");
            out.sorties.put(kind, new int[]{Integer.parseInt(c[0]), Integer.parseInt(c[1])});
        });
        List<Stats.Sight> seen = new ArrayList<>();
        for (Run.Moment m : r.moments) {
            boolean mob = m.mob != null && m.mob.matches("[a-z_0-9]+");
            if (mob) seen.add(new Stats.Sight(m.mob, m.x, m.z, r.fin));
            if (m.contenu == null || m.contenu.containsValue(null) || !mob && !m.type.equals(Run.CHEST)) continue;
            Loot f = new Loot();
            f.x = m.x;
            f.y = m.y;
            f.z = m.z;
            if (mob) f.mob = m.mob;
            else {
                f.modele = m.modele == null ? "" : m.modele;
                f.titre = m.texte;
            }
            f.contenu.putAll(m.contenu);
            f.contenu.values().removeIf(n -> n < 1);
            out.fouilles.add(f);
        }
        for (Stats.Sight s : Stats.once(seen)) {
            Mob c = new Mob();
            c.mob = s.mob();
            c.x = s.x();
            c.z = s.z();
            out.creatures.add(c);
        }
        return out;
    }

    /** Un raid vient d'être noté : l'envoi part quand son bilan est complet. */
    static void raid() {
        sendAt = System.currentTimeMillis() + 8000;
    }

    /** Vrai quand une base fraîche vient d'arriver. */
    static boolean arrived() {
        boolean r = ready;
        ready = false;
        return r;
    }

    static void downloaded() {
        ready = true;
        sendAt = System.currentTimeMillis() + 5000;
    }

    static void tick() {
        Sent ok = done;
        if (ok != null) {
            done = null;
            ok.raids.forEach(r -> saved.envoyes.add(r.id));
            ok.items.forEach((id, i) -> saved.fiches.put(id, GSON.toJson(i).hashCode()));
            save();
            LOG.info("Découvertes envoyées : {} raids, {} fiches", ok.raids.size(), ok.items.size());
            // La suite, s'il en reste.
            sendAt = System.currentTimeMillis() + 3000;
        }
        if (!on() || !saved.actif || busy || sendAt == 0 || System.currentTimeMillis() < sendAt) return;
        if (!saved.prevenu) {
            // Le joueur est prévenu une minute avant le tout premier envoi, le temps de couper le partage s'il préfère.
            saved.prevenu = true;
            save();
            HideoutGuide.toast(Lang.t("Découvertes partagées", "Discoveries shared"), Lang.t("Sans pseudo. À couper dans les réglages", "No username. Turn off in settings"));
            sendAt = System.currentTimeMillis() + 60_000;
            return;
        }
        sendAt = 0;
        Sent s = new Sent();
        s.joueur = saved.joueur;
        s.langue = Lang.french ? "fr" : "en";
        Set<String> skip = new java.util.HashSet<>(shipped());
        skip.addAll(saved.envoyes);
        for (Quests.Raid r : HideoutGuide.quests().raids()) {
            if (r.carte != Details.bundled || s.raids.size() >= BATCH || skip.contains(id(r.fin))) continue;
            s.raids.add(pack(r));
        }
        HideoutGuide.base().mine().forEach((id, i) -> {
            if (s.items.size() < 150 && !Integer.valueOf(GSON.toJson(i).hashCode()).equals(saved.fiches.get(id))) s.items.put(id, i);
        });
        if (s.raids.isEmpty() && s.items.isEmpty()) return;
        String body = GSON.toJson(s);
        busy = true;
        Thread.ofPlatform().daemon().name("hideoutguide-envoi").start(() -> {
            try (HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()) {
                HttpRequest q = HttpRequest.newBuilder(URI.create(URL)).timeout(Duration.ofSeconds(20)).header("User-Agent", "hideout-guide").header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body)).build();
                HttpResponse<String> r = http.send(q, HttpResponse.BodyHandlers.ofString());
                // Un refus n'est pas réessayé avant le prochain raid ou lancement.
                if (r.statusCode() == 200) done = s;
                else LOG.warn("Découvertes refusées : {} {}", r.statusCode(), r.body().length() > 200 ? "" : r.body());
            } catch (IOException e) {
                LOG.warn("Serveur commun injoignable : {}", e.toString());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                busy = false;
            }
        });
    }
}
