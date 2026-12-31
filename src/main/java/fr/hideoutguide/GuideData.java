package fr.hideoutguide;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Contenu de config/hideoutguide/items.json. Ne dépend pas de Minecraft. */
public final class GuideData {
    public static final class Entry {
        public String nom;
        public Verdict verdict;
        public String note;
    }

    /** Quand montrer, au survol, les quêtes et améliorations qui demandent l'item. */
    public enum Detail {
        MAJ("avec Maj", "with Shift"),
        TOUJOURS("toujours", "always"),
        JAMAIS("jamais", "never");

        private final String fr, en;

        Detail(String fr, String en) {
            this.fr = fr;
            this.en = en;
        }

        public String label() {
            return Lang.t(fr, en);
        }
    }

    private static final class Root {
        Map<String, String> touches = new HashMap<>();
        boolean panneau = true;
        boolean prix = true;
        boolean sac = true;
        boolean hitbox;
        /** Lieux déjà fouillés sur la grande carte. */
        boolean fouilles = true;
        /** Portes et coffres fermés sur la grande carte. */
        boolean portes = true;
        /** Affichage en jeu sans cadres. */
        boolean discret = false;
        Map<String, int[]> affichage = new HashMap<>();
        Map<String, Integer> tailles = new HashMap<>();
        /** Direction des bruits : 0 non, 1 sur la carte, 2 autour du viseur. */
        int bruits;
        Detail detail = Detail.MAJ;
        List<Entry> items = new ArrayList<>();
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    /** Les noms sont relus à chaque image affichée : on évite de les recalculer. */
    private static final Map<String, String> CACHE = new ConcurrentHashMap<>();

    private final Path file;
    private Root root = new Root();
    private final Map<String, Entry> index = new HashMap<>();

    public GuideData(Path file) {
        this.file = file;
    }

    /** En cas d'erreur, les données déjà chargées restent en place. */
    public void load() throws IOException {
        Root read;
        try {
            read = GSON.fromJson(Files.readString(file), Root.class);
        } catch (JsonParseException e) {
            throw new IOException("items.json invalide : " + e.getMessage(), e);
        }
        if (read == null) throw new IOException("items.json est vide");
        if (read.items == null) read.items = new ArrayList<>();
        if (read.touches == null) read.touches = new HashMap<>();
        if (read.detail == null) read.detail = Detail.MAJ;
        root = read;
        index.clear();
        for (Entry e : root.items) if (e != null && e.nom != null) index.put(normalize(e.nom), e);
    }

    public void save() throws IOException {
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(tmp, GSON.toJson(root));
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
    }

    public Entry find(String name) {
        String key = normalize(name);
        return key.isEmpty() ? null : index.get(key);
    }

    /** Passe au verdict suivant et renvoie celui-ci, ou null si l'item n'est plus classé. */
    public Verdict cycle(String name) {
        String key = normalize(name);
        if (key.isEmpty()) return null;
        Entry e = index.get(key);
        if (e == null) {
            e = new Entry();
            e.nom = clean(name);
            root.items.add(e);
            index.put(key, e);
        }
        e.verdict = Verdict.next(e.verdict);
        boolean noInfo = e.note == null || e.note.isBlank();
        if (e.verdict == null && noInfo) {
            root.items.remove(e);
            index.remove(key);
        }
        return e.verdict;
    }

    /** Items marqués par le joueur pour les récupérer ou les garder. */
    public List<Entry> wanted() {
        return root.items.stream().filter(e -> e != null && e.nom != null && e.verdict != null && e.verdict != Verdict.VENDRE).toList();
    }

    public void unmark(String name) {
        Entry e = find(name);
        if (e == null) return;
        e.verdict = null;
        if (e.note == null || e.note.isBlank()) {
            root.items.remove(e);
            index.remove(normalize(name));
        }
    }

    public String key(String action, String fallback) {
        return root.touches.getOrDefault(action, fallback);
    }

    public boolean looted() {
        return root.fouilles;
    }

    public void toggleLooted() {
        root.fouilles = !root.fouilles;
    }

    public boolean locks() {
        return root.portes;
    }

    public void toggleLocks() {
        root.portes = !root.portes;
    }

    public boolean prices() {
        return root.prix;
    }

    public void togglePrices() {
        root.prix = !root.prix;
    }

    /** Valeur du sac en raid. */
    public boolean bag() {
        return root.sac;
    }

    public boolean hitboxes() {
        return root.hitbox;
    }

    public void toggleHitboxes() {
        root.hitbox = !root.hitbox;
    }

    public boolean sounds() {
        return root.bruits > 0;
    }

    public boolean soft() {
        return root.discret;
    }

    public void nextStyle() {
        root.discret = !root.discret;
    }

    /** Éléments placés par le joueur ; voir Hud.save pour les quatre nombres. */
    public Map<String, int[]> hud() {
        if (root.affichage == null) root.affichage = new HashMap<>();
        root.affichage.values().removeIf(v -> v == null || v.length != 4);
        return root.affichage;
    }

    /** Tailles réglées par le joueur : pixels pour les cartes, pourcentage pour les textes. */
    public Map<String, Integer> sizes() {
        if (root.tailles == null) root.tailles = new HashMap<>();
        root.tailles.values().removeIf(java.util.Objects::isNull);
        return root.tailles;
    }

    public int soundMode() {
        return root.bruits;
    }

    public void nextSounds() {
        root.bruits = (root.bruits + 1) % 3;
    }

    public void toggleBag() {
        root.sac = !root.sac;
    }

    public Detail detail() {
        return root.detail;
    }

    public void nextDetail() {
        root.detail = Detail.values()[(root.detail.ordinal() + 1) % Detail.values().length];
    }

    public boolean panel() {
        return root.panneau;
    }

    public void togglePanel() {
        root.panneau = !root.panneau;
    }

    public int size() {
        return index.size();
    }

    /** Retire les codes couleur et les icônes de police des packs de ressources. */
    public static String clean(String s) {
        // Les menus redemandent les mêmes noms à chaque image.
        if (CLEAN.size() > 4000) CLEAN.clear();
        return CLEAN.computeIfAbsent(s, GuideData::strip);
    }

    private static final Map<String, String> CLEAN = new java.util.concurrent.ConcurrentHashMap<>();

    private static String strip(String s) {
        // Une icône écrite dans un texte se lit « [hideout:item/…@items] ».
        return s.replaceAll("\\[[a-z0-9_.-]+:[^\\[\\]@]*@[^\\[\\]]*]", "").replaceAll("§.", "").replaceAll("[\\p{Co}\\p{Cn}\\p{Cc}\\p{Cf}]", "")
                .replaceAll("\\s+", " ").strip();
    }

    /** Clé de recherche : sans casse, accents, ni ponctuation. */
    public static String normalize(String s) {
        if (CACHE.size() > 4000) CACHE.clear();
        return CACHE.computeIfAbsent(s, GuideData::compute);
    }

    private static String compute(String s) {
        return Normalizer.normalize(clean(s), Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").strip();
    }
}
