package fr.hideoutguide;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Terrain déjà vu et waypoints, carte par carte.
 * Le serveur ne dit pas sur quelle carte on se trouve : on la reconnaît en comparant le terrain à celui déjà enregistré.
 */
public final class Atlas {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final int MATCH_CHUNKS = 6;
    private static final int NEW_CHUNKS = 20;
    private static final double SAME = 0.85;
    /** Couleur d'une colonne sans aucun bloc. */
    public static final int VOID = 0xFF101210;
    /** Le hub, le lobby et la planque sont des îlots de moins de 110 chunks dans le vide ; une carte de raid est bien plus grande. */
    private static final int RAID_CHUNKS = 160;

    public static final class Area {
        public final int id;
        /** Ancien nom donné par le serveur, gardé pour relire les fichiers. */
        public final String key;
        public String name;
        final Map<Long, int[]> chunks = new HashMap<>();
        /** Couleurs du pack du serveur, pour l'affichage. Les précédentes servent à reconnaître la carte, quel que soit le pack. */
        final Map<Long, int[]> skins = new HashMap<>();
        volatile boolean dirty;

        Area(int id, String key, String name) {
            this.id = id;
            this.key = key;
            this.name = name;
        }
    }

    /** y absent : hauteur inconnue. carte 0 : visible sur toutes les cartes. */
    public static final class Point {
        public String nom = "Loot";
        public int x;
        public Integer y;
        public int z;
        public int carte;
        /** Sortie de raid : précision de la position en blocs. Absent pour un waypoint du joueur. */
        public Integer marge;
        /** Vrai pour un endroit où le joueur est apparu en début de raid. */
        public Boolean depart;
        /** Vrai pour un départ ou une sortie reçus de la base commune : remplacés à chaque mise à jour. */
        public Boolean enligne;

        public boolean spawn() {
            return Boolean.TRUE.equals(depart);
        }

        public boolean exit() {
            return marge != null;
        }
    }

    static final List<String> CORNERS = List.of("haut gauche", "haut droite", "bas gauche", "bas droite");

    /** Côté de la minimap en pixels d'interface, et son nom. */
    private static final int[] SIZES = {96, 128, 160, 192};
    private static final List<String> SIZE_NAMES = List.of("normale", "grande", "très grande", "énorme"), SIZE_ENGLISH = List.of("normal", "large", "very large", "huge");

    private static final class Saved {
        String taille = SIZE_NAMES.getFirst();
        String minicarte = "entière";
        /** Coin de l'écran : « haut gauche », « haut droite », « bas gauche » ou « bas droite ». */
        String coin = CORNERS.getFirst();
        boolean waypoints = true;
        List<Point> points = new ArrayList<>();
    }

    private final Path dir;
    private final Path pointsFile;
    private final List<Area> areas = new ArrayList<>();
    private Map<Long, int[]> session = new HashMap<>();
    private Map<Long, int[]> sessionSkins = new HashMap<>();
    /** Couleur de Minecraft -> couleur du pack (sommes r, g, b, nombre), pour les zones vues sans le pack. */
    private final Map<Integer, long[]> palette = new HashMap<>();
    private final Map<Integer, Integer> tints = new HashMap<>();
    private final Map<Long, int[]> translated = new HashMap<>();
    private Saved saved = new Saved();
    private Area current;
    private boolean fresh;
    private int ground;

    public Atlas(Path config) {
        dir = config.resolve("cartes");
        pointsFile = config.resolve("waypoints.json");
    }

    public static long key(int cx, int cz) {
        return ((long) cx << 32) | (cz & 0xFFFFFFFFL);
    }

    public void load() throws IOException {
        if (Files.exists(pointsFile)) {
            try {
                Saved s = GSON.fromJson(Files.readString(pointsFile), Saved.class);
                if (s != null && s.points != null) saved = s;
                // Les premières versions gardaient le genre de la sortie, qui change à chaque raid.
                for (Point p : saved.points) if (p.exit() && p.nom != null && p.nom.matches("Sortie (gratuite|sans sac|payante).*")) p.nom = "Sortie";
            } catch (JsonParseException e) {
                throw new IOException("waypoints.json invalide : " + e.getMessage(), e);
            }
        }
        Disk.flush();
        if (!Files.isDirectory(dir)) return;
        try (var files = Files.newDirectoryStream(dir, "carte-*.map")) {
            for (Path f : files) {
                try (var in = Files.newInputStream(f)) {
                    Area a = read(in);
                    areas.add(a);
                    a.skins.forEach((k, c) -> learn(a.chunks.get(k), c));
                }
            }
        }
        areas.sort((a, b) -> a.id - b.id);
    }

    private static Area read(InputStream file) throws IOException {
        var in = new DataInputStream(new GZIPInputStream(file));
        Area a = new Area(in.readInt(), in.readUTF(), in.readUTF());
        int n = in.readInt();
        for (int i = 0; i < n; i++) {
            long k = in.readLong();
            int[] c = new int[256];
            for (int j = 0; j < 256; j++) c[j] = in.readInt();
            a.chunks.put(k, c);
        }
        try {
            for (int left = in.readInt(); left > 0; left--) {
                long k = in.readLong();
                int[] c = new int[256];
                for (int j = 0; j < 256; j++) c[j] = in.readInt();
                a.skins.put(k, c);
            }
        } catch (EOFException e) {
            // Fichier d'une version sans les couleurs du pack.
        }
        return a;
    }

    /** Carte livrée avec le mod : complète celle du joueur sans écraser ce qu'il a vu. */
    public Area addBundled(InputStream file) throws IOException {
        Area bundled = read(file);
        Area mine = null;
        for (Area a : areas) if (raid(a) && similarity(bundled.chunks, a) >= SAME) mine = a;
        if (mine == null) {
            mine = new Area(nextId(), "", bundled.name);
            areas.add(mine);
        }
        bundled.chunks.forEach(mine.chunks::putIfAbsent);
        bundled.skins.forEach(mine.skins::putIfAbsent);
        bundled.skins.forEach((k, c) -> learn(bundled.chunks.get(k), c));
        return mine;
    }

    /** Les 7 départs les plus proches (une partie compte 8 joueurs), sans celui du joueur : d'autres joueurs ont pu y apparaître. */
    public static List<Point> near(List<Point> points, int x, int z) {
        java.util.function.ToDoubleFunction<Point> far = p -> Math.hypot(p.x - x, p.z - z);
        return points.stream().filter(p -> p.spawn() && far.applyAsDouble(p) > 15 && far.applyAsDouble(p) <= 400)
                .sorted(java.util.Comparator.comparingDouble(far)).limit(7).toList();
    }

    /** Retient un point de départ ; renvoie false s'il est déjà connu. */
    public boolean addSpawn(int x, int y, int z) throws IOException {
        if (current == null) return false;
        for (Point p : visible()) if (p.spawn() && Math.hypot(p.x - x, p.z - z) <= 12) return false;
        Point p = new Point();
        p.nom = Lang.t("Départ", "Spawn");
        p.x = x;
        p.y = y;
        p.z = z;
        p.carte = current.id;
        p.depart = true;
        add(p);
        return true;
    }

    /** Départ livré avec le mod, sauf si le joueur le connaît déjà. */
    public void addSpawn(Area area, int x, int z) {
        for (Point p : saved.points) if (p.spawn() && p.carte == area.id && Math.hypot(p.x - x, p.z - z) <= 12) return;
        Point p = new Point();
        p.nom = Lang.t("Départ", "Spawn");
        p.x = x;
        p.z = z;
        p.carte = area.id;
        p.depart = true;
        saved.points.add(p);
    }

    /** Sortie livrée avec le mod, sauf si le joueur la connaît déjà. */
    public void addExit(Area area, int x, int z) {
        for (Point p : saved.points) if (p.exit() && p.carte == area.id && Math.hypot(p.x - x, p.z - z) <= 25) return;
        Point p = new Point();
        p.nom = Lang.t("Sortie", "Exit");
        p.x = x;
        p.z = z;
        p.carte = area.id;
        p.marge = 5;
        saved.points.add(p);
    }

    /** Sorties et départs trouvés par les autres joueurs. */
    void online(int map, List<int[]> exits, List<int[]> spawns) {
        saved.points.removeIf(p -> Boolean.TRUE.equals(p.enligne));
        for (Area a : areas) {
            if (a.id != map) continue;
            int before = saved.points.size();
            for (int[] e : exits) addExit(a, e[0], e[1]);
            for (int[] s : spawns) addSpawn(a, s[0], s[1]);
            for (Point p : saved.points.subList(before, saved.points.size())) p.enligne = true;
        }
    }

    /** Hors raid, montre la carte de raid la plus explorée, pour préparer sa sortie. */
    public void preview() {
        for (Area a : areas) if (raid(a) && (current == null || a.chunks.size() > current.chunks.size())) current = a;
        translated.clear();
    }

    /** Affiche une carte précise, hors raid seulement. */
    public void show(int id) {
        if (inRaid()) return;
        for (Area a : areas) if (a.id == id) current = a;
        translated.clear();
    }

    private static boolean raid(Area a) {
        return a.chunks.values().stream().filter(Atlas::solid).count() >= RAID_CHUNKS;
    }

    private static boolean solid(int[] c) {
        for (int i : c) if (i != VOID) return true;
        return false;
    }

    /** Vrai dès que le terrain vu dans ce monde est trop grand pour être le lobby ou la planque. */
    public boolean inRaid() {
        return ground >= RAID_CHUNKS;
    }

    public int ground() {
        return ground;
    }

    private int nextId() {
        int id = 1;
        for (Area a : areas) id = Math.max(id, a.id + 1);
        for (Point p : saved.points) id = Math.max(id, p.carte + 1);
        return id;
    }

    /** Nouveau monde : on saura au terrain si c'est un raid, et sur quelle carte. */
    public void begin() {
        session = new HashMap<>();
        sessionSkins = new HashMap<>();
        translated.clear();
        fresh = false;
        current = null;
        ground = 0;
    }

    public boolean scanned(int cx, int cz) {
        return session.containsKey(key(cx, cz));
    }

    public void put(int cx, int cz, int[] colors) {
        if (session.put(key(cx, cz), colors) == null && solid(colors)) ground++;
        if (current != null) {
            current.chunks.put(key(cx, cz), colors);
            current.dirty = true;
        }
    }

    /** Couleurs du pack pour ce chunk ; 0 = inconnue. */
    public void skin(int cx, int cz, int[] colors) {
        long k = key(cx, cz);
        sessionSkins.put(k, colors);
        int[] base = session.get(k);
        learn(base, colors);
        if (base != null) for (int i = 0; i < 256; i++) if (colors[i] == 0) colors[i] = base[i];
        if (current != null) {
            current.skins.put(k, colors);
            current.dirty = true;
        }
    }

    private void learn(int[] base, int[] skin) {
        if (base == null) return;
        int known = palette.size();
        for (int i = 0; i < 256; i++) {
            if (base[i] == VOID || skin[i] == 0) continue;
            long[] sum = palette.computeIfAbsent(base[i], k -> new long[4]);
            sum[0] += skin[i] >> 16 & 255;
            sum[1] += skin[i] >> 8 & 255;
            sum[2] += skin[i] & 255;
            sum[3]++;
        }
        if (palette.size() != known) translated.clear();
    }

    /** Teinte livrée avec le mod, en attendant d'avoir vu la vraie. */
    public void tint(int base, int color) {
        tints.put(base, color);
    }

    private int translate(int base) {
        long[] sum = palette.get(base);
        if (sum != null) return 0xFF000000 | (int) (sum[0] / sum[3]) << 16 | (int) (sum[1] / sum[3]) << 8 | (int) (sum[2] / sum[3]);
        return tints.getOrDefault(base, base);
    }

    /** Couleurs à afficher : celles du pack si le chunk a été vu avec, sinon une traduction. */
    public int[] tile(int cx, int cz) {
        long k = key(cx, cz);
        int[] base = chunk(cx, cz);
        if (base == null) return null;
        int[] skin = (current == null ? sessionSkins : current.skins).get(k);
        if (skin != null) return skin;
        return translated.computeIfAbsent(k, x -> {
            int[] out = new int[256];
            for (int i = 0; i < 256; i++) out[i] = base[i] == VOID ? VOID : translate(base[i]);
            return out;
        });
    }

    /** Cherche la carte correspondante ; renvoie true si la carte courante vient de changer. */
    public boolean identify() {
        if (!inRaid() || current != null && !fresh) return false;
        Area best = null;
        double score = SAME;
        for (Area a : areas) {
            if (a == current || !raid(a)) continue;
            double s = similarity(session, a);
            if (s >= score) {
                best = a;
                score = s;
            }
        }
        if (best != null) {
            Area old = current;
            if (old != null) {
                for (Point p : saved.points) if (p.carte == old.id) p.carte = best.id;
                old.chunks.forEach(best.chunks::putIfAbsent);
                old.skins.forEach(best.skins::putIfAbsent);
                areas.remove(old);
            }
            best.chunks.putAll(session);
            best.skins.putAll(sessionSkins);
            translated.clear();
            best.dirty = true;
            current = best;
            fresh = false;
            return true;
        }
        if (current == null && session.values().stream().filter(Atlas::detailed).count() >= NEW_CHUNKS) {
            int id = nextId();
            current = new Area(id, "", "Carte " + id);
            current.chunks.putAll(session);
            current.skins.putAll(sessionSkins);
            current.dirty = true;
            areas.add(current);
            fresh = true;
            return true;
        }
        return false;
    }

    private static double similarity(Map<Long, int[]> seen, Area a) {
        int chunks = 0;
        long same = 0;
        for (var e : seen.entrySet()) {
            int[] other = a.chunks.get(e.getKey());
            if (other == null || !detailed(e.getValue())) continue;
            chunks++;
            for (int i = 0; i < 256; i++) if (other[i] == e.getValue()[i]) same++;
        }
        return chunks < MATCH_CHUNKS ? 0 : same / (256.0 * chunks);
    }

    /** Un chunk presque uni (vide, mer) ne permet pas de reconnaître une carte. */
    private static boolean detailed(int[] c) {
        int changes = 0;
        for (int i = 1; i < 256; i++) if (c[i] != c[i - 1]) changes++;
        return changes >= 16;
    }

    public Area current() {
        return current;
    }

    /** Couleur d'un bloc, 0 si jamais vu. */
    public int color(int x, int z) {
        int[] c = chunk(x >> 4, z >> 4);
        return c == null ? 0 : c[(z & 15) << 4 | (x & 15)];
    }

    public int[] chunk(int cx, int cz) {
        return (current == null ? session : current.chunks).get(key(cx, cz));
    }

    /** Centre de la vue le plus proche de at sans dépasser les bordures ; le milieu si toute la largeur est visible. */
    public static double center(double at, int from, int to, double span) {
        return span >= to - from ? (from + to) / 2.0 : Math.clamp(at, from + span / 2, to - span / 2);
    }

    /** Bordures du terrain connu en blocs, sans le vide autour : minX, minZ, maxX, maxZ ; null si rien n'est connu. */
    public int[] bounds() {
        int[] b = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (var e : (current == null ? session : current.chunks).entrySet()) {
            if (!solid(e.getValue())) continue;
            long k = e.getKey();
            int x = (int) (k >> 32) * 16, z = (int) k * 16;
            b[0] = Math.min(b[0], x);
            b[1] = Math.min(b[1], z);
            b[2] = Math.max(b[2], x + 16);
            b[3] = Math.max(b[3], z + 16);
        }
        return b[0] > b[2] ? null : b;
    }

    public List<Point> visible() {
        return saved.points.stream().filter(p -> p.carte == 0 || current != null && p.carte == current.id).toList();
    }

    public void add(Point p) throws IOException {
        saved.points.add(p);
        savePoints();
    }

    public void remove(Point p) throws IOException {
        saved.points.remove(p);
        savePoints();
    }

    public void rename(String name) {
        if (current == null || name.isBlank()) return;
        current.name = name.strip();
        current.dirty = true;
    }

    public String minimap() {
        return saved.minicarte;
    }

    public void minimap(String mode) throws IOException {
        saved.minicarte = mode;
        savePoints();
    }

    public String corner() {
        return CORNERS.contains(saved.coin) ? saved.coin : CORNERS.getFirst();
    }

    public void nextCorner() throws IOException {
        saved.coin = CORNERS.get((CORNERS.indexOf(corner()) + 1) % CORNERS.size());
        savePoints();
    }

    private int sizeAt() {
        return Math.max(0, SIZE_NAMES.indexOf(saved.taille));
    }

    public int size() {
        return SIZES[sizeAt()];
    }

    public String sizeName() {
        return Lang.french ? SIZE_NAMES.get(sizeAt()) : SIZE_ENGLISH.get(sizeAt());
    }

    public void nextSize() throws IOException {
        saved.taille = SIZE_NAMES.get((sizeAt() + 1) % SIZES.length);
        savePoints();
    }

    public boolean showPoints() {
        return saved.waypoints;
    }

    public void showPoints(boolean show) throws IOException {
        saved.waypoints = show;
        savePoints();
    }

    public void savePoints() throws IOException {
        Files.createDirectories(pointsFile.getParent());
        Path tmp = pointsFile.resolveSibling("waypoints.json.tmp");
        Files.writeString(tmp, GSON.toJson(saved));
        Files.move(tmp, pointsFile, StandardCopyOption.REPLACE_EXISTING);
    }

    /** Écrit les cartes modifiées. Une carte absorbée par une autre est supprimée. */
    public void save() throws IOException {
        savePoints();
        Files.createDirectories(dir);
        for (Area a : areas) {
            if (!a.dirty) continue;
            // Copie des listes seulement : un relevé n'est jamais modifié, il est remplacé.
            Map<Long, int[]> chunks = new HashMap<>(a.chunks), skins = new HashMap<>(a.skins);
            String name = a.name;
            a.dirty = false;
            Disk.later(() -> {
                try {
                    write(a, name, chunks, skins);
                } catch (IOException e) {
                    a.dirty = true;
                    throw e;
                }
            });
        }
        Set<String> kept = new HashSet<>();
        for (Area a : areas) kept.add("carte-" + a.id + ".map");
        Disk.later(() -> {
            try (var files = Files.newDirectoryStream(dir, "carte-*.map")) {
                for (Path f : files) if (!kept.contains(f.getFileName().toString())) Files.delete(f);
            }
        });
    }

    private void write(Area a, String name, Map<Long, int[]> chunks, Map<Long, int[]> skins) throws IOException {
            Path f = dir.resolve("carte-" + a.id + ".map");
            Path tmp = dir.resolve("carte-" + a.id + ".tmp");
            try (var out = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(tmp), 1 << 16))) {
                out.writeInt(a.id);
                out.writeUTF(a.key);
                out.writeUTF(name);
                out.writeInt(chunks.size());
                for (var e : chunks.entrySet()) {
                    out.writeLong(e.getKey());
                    for (int c : e.getValue()) out.writeInt(c);
                }
                out.writeInt(skins.size());
                for (var e : skins.entrySet()) {
                    out.writeLong(e.getKey());
                    for (int c : e.getValue()) out.writeInt(c);
                }
            }
            Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
    }
}
