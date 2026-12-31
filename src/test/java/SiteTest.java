import fr.hideoutguide.*;
import java.nio.file.*;
import java.util.*;

/** Chantiers des captures d'écran, sous plusieurs découpages de texte possibles. */
public class SiteTest {
    static final Set<String> ITEMS = new HashSet<>();
    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        System.out.println("ok  " + what);
    }
    static Site read(String... s) { return Site.read(List.of(s), n -> ITEMS.contains(GuideData.normalize(n))); }
    static Progress fresh(Path dir) throws Exception {
        Progress p = new Progress(dir.resolve("progression.json"));
        p.parseNames(Files.readString(Path.of("src/main/resources/noms.txt")));
        p.parseModules(Files.readString(Path.of("src/main/resources/modules.txt")));
        p.parse(Files.readString(Path.of("src/main/resources/guide.txt")));
        p.load();
        Path d = dir.resolve("depots.json");
        if (Files.exists(d)) p.loadGiven(Files.readString(d));
        return p;
    }
    static int now(Progress p, String i) { return Progress.sum(p.needs(i), true); }

    public static void main(String[] a) throws Exception {
        for (String s : "Batterie de voiture,Jerrican d'essence,Câble Emmêlé,Fusible,Tuyau en caoutchouc,Huile machine,Sucre,Bocal en verre,Tôle,Vis rares".split(",")) ITEMS.add(GuideData.normalize(s));
        // 1. nom puis quantité, avec icônes et boutons
        Site g = read("\uE001 ", "Générateur – Niveau 2", "Construction: 8h", "\n", "\uE002", "Batterie de voiture", "\n", "0/1 ", "Trouvé en raid", "✗", "2", "Jerrican d'essence", "0/2 ", "(tu en as 1)", "+1",
                "4", "Câble Emmêlé", "3/4", "Fusible", "1/1", "✔", "Tuyau en caoutchouc", "0/1", "Huile machine", "1/1", "100", "/100 ", "kopecks", "Bonus", "Tout donner", "Commencer la construction");
        check(g != null && g.level() == 2 && g.time().equals("8h") && g.kopeks() == 100 && g.items().size() == 6, "Générateur 2 lu : niveau, durée, kopecks, 6 items");
        check(g.items().get(0).raid() && !g.items().get(1).raid() && g.items().get(2).given() == 3, "« trouvé en raid » et dépôts lus");
        // 2. deux colonnes : les noms sur une ligne, les quantités sur la suivante
        Site k = read("Cuisine", " — ", "Niveau ", "2", "   Construction: 8h\n", "Sucre   Bocal en verre\n", "0/2   0/1\n", "Tuyau en caoutchouc   Tôle\n", "0/1   0/1\n", "100/100 kopecks   1/1 Générateur\n", "0", "/", "1", " Collecteur d'eau\n", "Tout donner");
        check(k != null && k.items().size() == 4 && k.items().get(0).count() == 2 && k.items().get(3).name().equals("Tôle"), "Cuisine 2 lue sur deux colonnes");
        check(k.requires().get("Générateur")[0] == 1 && k.requires().get("Collecteur d'eau")[0] == 0, "prérequis lus");
        // 3. refus plutôt que données fausses
        check(read("Cuisine – Niveau 2", "Item jamais vu", "0/3", "Sucre", "0/2") == null, "item inconnu : rien n'est importé");
        check(read("Quêtes", "Antifongiques", "1/1") == null, "un autre menu n'est pas pris pour un chantier");

        List<String> jobs = List.of("\uE001", "Salle radio – Niveau 1", "/3", "Pas de courant", "Travaux", "1/3", "Bavardages", "4h", "Fusible", "2h", "Câble Emmêlé", "3h");
        check(Site.read(jobs, n -> true) == null && Site.built(jobs).equals(new Site.Built("Salle radio", 1)), "menu « Niveau 1/3 » : niveau lu, rien d'autre importé");
        check(Site.built(List.of("Générateur – Niveau 2", "Fusible", "0/2")) == null, "un chantier n'est pas pris pour un module construit");
        Path dir = Files.createTempDirectory("site");
        Progress p = fresh(dir);
        check(p.built("Salle radio", 1) && p.level("Radio Room") == 1 && !p.built("Salle radio", 1), "niveau de la Salle radio enregistré");
        check(p.learn(g) && !p.learn(g), "import, puis rien à changer la 2e fois");
        check(p.level("Generator") == 1 && now(p, "Fusible") == 0 && now(p, "Jerrican d'essence") == 2, "Générateur au niveau 1, dépôts déduits");
        p.learn(k);
        check(p.level("Kitchen") == 1 && p.level("Water Collector") == 0 && now(p, "Sucre") == 0, "Cuisine au niveau 1, bloquée par le Collecteur");
        Site after = read("Générateur – Niveau 2", "Batterie de voiture", "1/1", "Trouvé en raid", "Jerrican d'essence", "1/2", "Câble Emmêlé", "4/4", "Fusible", "1/1", "Tuyau en caoutchouc", "0/1", "Huile machine", "1/1", "100/100 kopecks");
        check(p.learn(after) && now(p, "Batterie de voiture") == 0 && now(p, "Jerrican d'essence") == 1, "nouveau dépôt : besoins mis à jour");
        Site next = read("Générateur – Niveau 3", "Construction: 1j", "Vis rares", "0/6", "1 500/2 000 kopecks");
        p.learn(next);
        check(p.level("Generator") == 2 && now(p, "Vis rares") == 6 && now(p, "Jerrican d'essence") == 0, "niveau inconnu appris tout seul");
        p.learn(read("Éclairage – Niveau 1", "Construction: 2h", "Fusible", "0/2"));
        check(p.shownModule("Lighting").equals("Éclairage") && p.level("Lighting") == 0, "nom français du serveur retenu");
        Progress q = fresh(dir);
        check(q.shownModule("Lighting").equals("Éclairage"), "nom français relu depuis le disque");
        check(q.level("Generator") == 2 && now(q, "Vis rares") == 6 && q.level("Kitchen") == 1, "tout est retrouvé après redémarrage");
    }
}
