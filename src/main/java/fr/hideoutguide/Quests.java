package fr.hideoutguide;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

/** Quêtes suivies d'après les annonces du serveur dans le chat, et bilans de raid. Enregistrés dans quetes.json. */
public final class Quests {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    // Les titres anglais sont supposés : seuls les messages français ont été observés.
    private static final Pattern NEW = Pattern.compile("(?i)NOUVELLE QUÊTE ?!?|NEW QUEST ?!?");
    private static final Pattern STEP = Pattern.compile("(?i)(?:PROGRESSION DE QUÊTE|QUEST PROGRESS(?:ION)?) *\\((\\d+)/(\\d+)\\)");
    private static final Pattern DONE = Pattern.compile("(?i)QUÊTE ACCOMPLIE ?!?|QUEST COMPLETED? ?!?");
    private static final Pattern ITEM = Pattern.compile("(\\d+) ([^\\d.,]+?)(?= et \\d| and \\d| pour | for | de raid| trouvé| found|[.,]|$)");
    private static final Pattern GIVER = Pattern.compile("(?:pour|for|[Dd]onne(?:r)? (?:au|à)|[Gg]ive(?: the)?) (?:the |la |le )?(\\p{Lu}[\\p{L}'-]+)");
    private static final Pattern PLACE = Pattern.compile("(?:Fouille|Explore|Visite|Search|Cherche dans|Check) (.+?)(?:\\.|$)");
    private static final int RAIDS = 500;

    public enum Event { NONE, NEW, STEP, DONE }

    public static final class Item {
        public String nom;
        public int nombre;
        public boolean raid;
    }

    public static final class Quest {
        /** Vide tant que le serveur n'a pas donné le nom. */
        public String nom = "";
        public String resume = "", but = "", pour = "";
        public List<String> lieux = new ArrayList<>();
        public List<Item> items = new ArrayList<>();
        public int etape = 1, etapes;
        public List<String> recompenses = new ArrayList<>();
        public long debut, fin;
        public boolean finie, epinglee;

        public String title() {
            return nom.isEmpty() ? Lang.t("Quête en cours", "Current quest") : nom;
        }
    }

    public static final class Raid {
        public long fin;
        public int minutes;
        public long valeur;
        /** Items rapportés qui servent à une quête ou à la planque. */
        public Map<String, Integer> utiles = new TreeMap<>();
        /** Faux si le joueur a quitté le raid sans message d'extraction. */
        public boolean sorti = true;
        /** Valeur portée au moment où le raid a été perdu. */
        public long perdu;
        /** Items portés au départ, puis à la sortie ou, en cas de mort, ceux qui ont été perdus. Null pour les anciens raids. */
        public Map<String, Integer> depart, fini;
        /** Conteneur sécurisé à la fin du raid, null s'il n'a jamais été ouvert ; ce qui y a été mis pendant le raid ; items restés sur le joueur après sa mort. */
        public Map<String, Integer> securise, mis, garde;
        public int carte;
        public List<Run.Moment> moments = new ArrayList<>();
        /** Position toutes les 5 secondes : « x,z;x,z ». */
        public String trajet = "";
        /** Sorties montrées par le serveur, par genre : « x,z ». Null pour les anciens raids. */
        public Map<String, String> sorties;
        /** Alliés de ce raid : vide en solo, null si on ne sait pas. Reste sur le PC du joueur. */
        public List<String> groupe;

        boolean extracted() {
            return sorti;
        }

        long count(String type) {
            return moments.stream().filter(m -> m.type.equals(type)).count();
        }

        double sum(String type) {
            return moments.stream().filter(m -> m.type.equals(type)).mapToDouble(m -> m.n).sum();
        }

        double distance() {
            double d = 0;
            int[] before = null;
            for (int[] p : path()) {
                if (before != null) d += Math.hypot(p[0] - before[0], p[1] - before[1]);
                before = p;
            }
            return d;
        }

        List<int[]> path() {
            List<int[]> out = new ArrayList<>();
            for (String p : trajet.split(";")) {
                String[] c = p.split(",");
                if (c.length == 2) out.add(new int[]{Integer.parseInt(c[0]), Integer.parseInt(c[1])});
            }
            return out;
        }
    }

    private static final class Saved {
        List<Quest> quetes = new ArrayList<>();
        List<Raid> raids = new ArrayList<>();
        /** Dernier contenu vu du conteneur sécurisé ; null s'il n'a jamais été ouvert. */
        Map<String, Integer> securise;
    }

    public Map<String, Integer> safe() {
        return saved.securise;
    }

    public void safe(Map<String, Integer> items) {
        saved.securise = items;
    }

    private final Path file;
    private Saved saved = new Saved();

    public Quests(Path file) {
        this.file = file;
    }

    public boolean load() throws IOException {
        if (Files.notExists(file)) return false;
        try {
            Saved s = GSON.fromJson(Files.readString(file), Saved.class);
            if (s != null && s.quetes != null && s.raids != null) saved = s;
            return true;
        } catch (JsonParseException e) {
            throw new IOException("quetes.json invalide : " + e.getMessage(), e);
        }
    }

    public void save() throws IOException {
        Path tmp = file.resolveSibling("quetes.json.tmp");
        Files.writeString(tmp, GSON.toJson(saved));
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
    }

    /** En cours, de la plus récente à la plus ancienne ; l'épinglée d'abord. */
    public List<Quest> active() {
        List<Quest> l = new ArrayList<>(saved.quetes.stream().filter(q -> !q.finie).toList());
        l.sort((a, b) -> a.epinglee != b.epinglee ? Boolean.compare(b.epinglee, a.epinglee) : Long.compare(b.debut, a.debut));
        return l;
    }

    public List<Quest> finished() {
        List<Quest> l = new ArrayList<>(saved.quetes.stream().filter(q -> q.finie).toList());
        l.sort((a, b) -> Long.compare(b.fin, a.fin));
        return l;
    }

    public Quest pinned() {
        return saved.quetes.stream().filter(q -> !q.finie && q.epinglee).findFirst().orElse(null);
    }

    public void pin(Quest quest, boolean on) {
        for (Quest q : saved.quetes) q.epinglee = on && q == quest;
    }

    public List<Raid> raids() {
        return saved.raids;
    }

    public void add(Raid r) {
        saved.raids.addFirst(r);
        while (saved.raids.size() > RAIDS) saved.raids.removeLast();
    }

    /** Kopecks gagnés avec les quêtes terminées. */
    public long earned() {
        long sum = 0;
        for (Quest q : saved.quetes) for (String r : q.recompenses) {
            Matcher m = Pattern.compile("(\\d[\\d ]*) kope").matcher(r);
            if (q.finie && m.find()) sum += Long.parseLong(m.group(1).replace(" ", ""));
        }
        return sum;
    }

    /** Lieux cités par les quêtes en cours. */
    public List<String> places() {
        return active().stream().flatMap(q -> q.lieux.stream()).distinct().toList();
    }

    public void finish(Quest q, long when) {
        q.finie = true;
        q.fin = when;
        if (q.epinglee) {
            q.epinglee = false;
            List<Quest> rest = active();
            if (!rest.isEmpty()) rest.getFirst().epinglee = true;
        }
    }

    /** Lit un message du serveur. name : retrouve le nom exact d'un item dans « flacons de fluconazole », ou null. */
    public Event read(String message, long when, UnaryOperator<String> name) {
        List<String> lines = new ArrayList<>();
        for (String l : message.split("\\R")) {
            lines.add(l.replaceAll("§.|[\\p{Co}\\p{Cn}\\p{Cs}]", "").replaceAll("[\\s\\u00a0\\u202f]+", " ").strip());
        }
        while (!lines.isEmpty() && lines.getFirst().isEmpty()) lines.removeFirst();
        if (lines.isEmpty()) return Event.NONE;
        String head = lines.removeFirst();
        List<String> blocks = blocks(lines);
        Matcher step = STEP.matcher(head);
        if (NEW.matcher(head).matches() && !blocks.isEmpty()) {
            String title = title(blocks.getFirst());
            Quest q = named(title);
            if (q == null) {
                q = new Quest();
                q.nom = title;
                q.debut = when;
                saved.quetes.add(q);
                if (pinned() == null) q.epinglee = true;
            }
            if (blocks.size() > 2) q.resume = blocks.get(1);
            goal(q, blocks.size() > 1 ? blocks.getLast() : "", name);
            return Event.NEW;
        }
        if (step.matches()) {
            int at = Integer.parseInt(step.group(1)), of = Integer.parseInt(step.group(2));
            Quest q = advancing(at, of);
            if (q == null) {
                q = new Quest();
                q.debut = when;
                saved.quetes.add(q);
                if (pinned() == null) q.epinglee = true;
            }
            q.etape = at;
            q.etapes = of;
            goal(q, String.join(" ", blocks).replaceFirst("(?i)^(Nouvel objectif|New objective) ?: ?", ""), name);
            return Event.STEP;
        }
        if (DONE.matcher(head).matches() && !blocks.isEmpty()) {
            String title = title(blocks.getFirst());
            Quest q = named(title);
            if (q == null) q = named("");
            if (q == null) {
                q = new Quest();
                q.debut = when;
                saved.quetes.add(q);
            }
            q.nom = title;
            q.recompenses = lines.stream().filter(l -> l.startsWith("•")).map(l -> l.substring(1).strip().replaceFirst("^(Monnaie|Money|Currency) ", "")).toList();
            finish(q, when);
            return Event.DONE;
        }
        return Event.NONE;
    }

    /** Paragraphes du message, chacun remis sur une ligne. */
    private static List<String> blocks(List<String> lines) {
        List<String> out = new ArrayList<>();
        StringBuilder b = new StringBuilder();
        for (String l : lines) {
            if (!l.isEmpty()) b.append(b.isEmpty() ? "" : " ").append(l);
            else if (!b.isEmpty()) {
                out.add(b.toString());
                b.setLength(0);
            }
        }
        if (!b.isEmpty()) out.add(b.toString());
        return out;
    }

    private static String title(String s) {
        return s.replaceAll(" ?\\[[^\\]]*\\]", "").strip();
    }

    private Quest named(String title) {
        for (Quest q : saved.quetes) if (!q.finie && GuideData.normalize(q.nom).equals(GuideData.normalize(title))) return q;
        return null;
    }

    /** Le message d'étape ne nomme pas la quête : on prend celle qui en est à l'étape d'avant, sinon la plus récente. */
    private Quest advancing(int at, int of) {
        Quest best = null;
        for (Quest q : saved.quetes) {
            if (q.finie) continue;
            boolean fits = q.etape == at - 1 && (q.etapes == 0 || q.etapes == of);
            boolean bestFits = best != null && best.etape == at - 1 && (best.etapes == 0 || best.etapes == of);
            if (best == null || fits && !bestFits || fits == bestFits && q.debut >= best.debut) best = q;
        }
        return best;
    }

    private static void goal(Quest q, String goal, UnaryOperator<String> name) {
        if (goal.isEmpty()) return;
        q.but = goal;
        Matcher giver = GIVER.matcher(goal);
        if (giver.find()) q.pour = giver.group(1);
        Matcher place = PLACE.matcher(goal);
        if (place.find()) {
            q.lieux = new ArrayList<>();
            for (String p : place.group(1).split(" ou | or | et | and |, ")) {
                String s = p.strip().replaceFirst("(?i)^(les|le|la|l'|the) ?", "");
                if (!s.isEmpty()) q.lieux.add(Character.toUpperCase(s.charAt(0)) + s.substring(1));
            }
        }
        q.items = new ArrayList<>();
        Matcher m = ITEM.matcher(goal);
        while (m.find()) {
            String found = name.apply(m.group(2));
            if (found == null) continue;
            Item i = new Item();
            i.nom = found;
            i.nombre = Integer.parseInt(m.group(1));
            i.raid = goal.matches(".*(de raid|en raid|in raid).*");
            q.items.add(i);
        }
    }

    /** Nom d'item dont tous les mots sont dans la phrase, le plus précis d'abord. */
    public static String match(String phrase, Collection<String> names) {
        Set<String> words = words(phrase);
        // Le serveur parle de « conserves » pour l'item canned_meat.
        if (words.contains("conserve")) words.add("touchonka");
        String best = null;
        int size = 0;
        for (String n : names) {
            Set<String> w = words(n);
            if (!w.isEmpty() && words.containsAll(w) && (w.size() > size || w.size() == size && n.compareTo(best) < 0)) {
                best = n;
                size = w.size();
            }
        }
        return best;
    }

    private static Set<String> words(String s) {
        Set<String> out = new HashSet<>();
        for (String w : GuideData.normalize(s).split("[^\\p{L}\\d]+")) if (w.length() > 2) out.add(w.replaceFirst("[sx]$", ""));
        return out;
    }

    /** Reprend les quêtes annoncées avant l'installation du mod, d'après les logs du jeu. Rien ne quitte le PC. */
    public int importLogs(Path logs, UnaryOperator<String> name) throws IOException {
        List<Path> files = new ArrayList<>();
        try (var l = Files.newDirectoryStream(logs, p -> p.getFileName().toString().matches("\\d{4}-\\d\\d-\\d\\d-\\d+\\.log\\.gz|latest\\.log"))) {
            for (Path p : l) if (Files.size(p) < 30 << 20) files.add(p);
        }
        files.sort((a, b) -> order(a).compareTo(order(b)));
        int read = 0;
        Pattern line = Pattern.compile("^\\[(\\d\\d:\\d\\d:\\d\\d)\\].*?\\[CHAT\\] (.*)$");
        for (Path p : files) {
            String text;
            try (InputStream in = p.toString().endsWith(".gz") ? new GZIPInputStream(Files.newInputStream(p)) : Files.newInputStream(p)) {
                text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            } catch (IOException e) {
                continue;
            }
            String f = p.getFileName().toString();
            LocalDate day = f.equals("latest.log") ? LocalDate.ofInstant(Files.getLastModifiedTime(p).toInstant(), ZoneId.systemDefault()) : LocalDate.parse(f.substring(0, 10));
            for (String s : text.split("\\R")) {
                if (!s.contains("QUÊTE") && !s.contains("QUEST")) continue;
                Matcher m = line.matcher(s);
                if (!m.matches() || !m.group(2).startsWith("\\n")) continue;
                long when = day.atTime(LocalTime.parse(m.group(1))).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
                if (read(m.group(2).replace("\\n", "\n"), when, name) != Event.NONE) read++;
            }
        }
        return read;
    }

    private static String order(Path p) {
        Matcher m = Pattern.compile("(\\d{4}-\\d\\d-\\d\\d)-(\\d+).*").matcher(p.getFileName().toString());
        return m.matches() ? m.group(1) + String.format("%06d", Integer.parseInt(m.group(2))) : "9";
    }
}
