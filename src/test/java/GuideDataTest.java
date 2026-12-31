import fr.hideoutguide.*;
import java.io.IOException;
import java.nio.file.*;

public class GuideDataTest {
    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        System.out.println("ok  " + what);
    }
    static int now(Progress p, String i) { return Progress.sum(p.needs(i), true); }
    static int later(Progress p, String i) { return Progress.sum(p.needs(i), false); }

    public static void main(String[] a) throws Exception {
        Path dir = Files.createTempDirectory("guide"), f = dir.resolve("items.json");
        Files.writeString(f, "{\"items\":[{\"nom\":\"Vis à bois\",\"verdict\":\"VENDRE\"}]}");
        GuideData d = new GuideData(f);
        check(!d.soft(), "nouveau joueur : interface avec fond");
        d.load();
        check(d.find("§a\uE001 VIS  a bois").verdict == Verdict.VENDRE, "nom retrouvé malgré couleur, icône, casse, accent");
        check(d.find("Vis") == null && d.find("\uE001") == null, "ni correspondance partielle, ni nom vide");
        d.cycle("§6Montre"); d.save();
        GuideData r = new GuideData(f);
        r.load();
        check(r.find("montre").verdict == Verdict.SOUHAIT && r.wanted().size() == 1, "wishlist au premier appui, relue depuis le disque");
        check(r.detail() == GuideData.Detail.MAJ && r.panel(), "réglages par défaut");
        r.nextDetail(); r.save();
        GuideData s = new GuideData(f);
        s.load();
        check(s.detail() == GuideData.Detail.TOUJOURS, "réglage du détail relu depuis le disque");
        r.cycle("Montre"); r.cycle("Montre"); r.cycle("Montre"); r.cycle("Montre");
        check(r.find("Montre") == null, "retour à non classé");
        Files.writeString(f, "{cassé");
        boolean threw = false;
        try { r.load(); } catch (IOException e) { threw = true; }
        check(threw && r.size() == 1, "fichier cassé : anciennes données gardées");

        String guide = Files.readString(Path.of("src/main/resources/guide.txt"));
        Progress p = new Progress(dir.resolve("progression.json"));
        p.parseNames(Files.readString(Path.of("src/main/resources/noms.txt")));
        p.parse(guide); p.load();
        check(p.tracks.values().stream().filter(t -> !t.isQuest()).count() == 19, "19 modules");
        check(now(p, "§fPlanks") == 16 && later(p, "Planks") == 8, "Planks au départ : 16 maintenant, 8 plus tard");
        check(now(p, "Light Bulb") == 0 && later(p, "Light Bulb") == 5, "Light Bulb : plus tard tant que Generator manque");
        check(p.needs("Jerrycan").getFirst().detail().contains("plein"), "précision du jerrycan conservée");
        check(now(p, "§fPlanches") == 16 && now(p, "Écrous et boulons") == 18, "items reconnus en français");
        check(now(p, "Jerrican d'essence") == 1 && now(p, "Touchonka") == 4, "Jerrican et Touchonka reconnus");
        for (Progress.Track t : p.tracks.values()) for (Progress.Level l : t.levels) for (Progress.Cost c : l.items())
            if (!t.isQuest() && !java.util.Set.of("Bandage", "Radio", "Spirt").contains(c.item()) && p.shown(c.item()).equals(c.item()) && !c.item().equals("Jerrycan"))
                throw new AssertionError("sans nom français : " + c.item());
        Quests.Quest anti = new Quests.Quest(); anti.nom = "Antifongiques"; Quests.Item two = new Quests.Item(); two.nom = "Fluconazole"; two.nombre = 2; anti.items.add(two); p.quests(java.util.List.of(anti));
        check(now(p, "Fluconazole") == 2, "Fluconazole demandé par Antifongiques");
        p.quests(java.util.List.of());
        var bulb = java.util.List.of(new Progress.Need("Quête", 3, " (trouvé en raid)", true, true), new Progress.Need("Éclairage", 2, "", true, false), new Progress.Need("Serre", 4, "", false, false));
        check(Progress.shares(bulb).equals(java.util.List.of(new Progress.Share(true, true, 3), new Progress.Share(false, false, 2))), "ampoules : 3 de raid pour la quête, 2 quelconques pour la planque");
        check(p.needs("Fluconazole").isEmpty(), "quête finie : Fluconazole plus demandé");
        p.setLevel("Generator", 1);
        check(now(p, "Light Bulb") == 2 && later(p, "Light Bulb") == 3, "Generator fait : Lighting devient constructible");
        check(p.needs("Heavy Wrench").isEmpty(), "Generator fait : Heavy Wrench plus demandé");
        check(now(p, "Batterie de voiture") == 1 && now(p, "Câble Emmêlé") == 10, "Générateur 2 ajouté");
        p.loadGiven(Files.readString(Path.of("src/test/resources/depots-depart.json")));
        check(now(p, "Câble Emmêlé") == 7, "Câble Emmêlé : 3 déjà déposés sur 4");
        check(p.needs("Fusible").isEmpty() && p.needs("Huile machine").isEmpty(), "Fusible et Huile machine déposés : plus demandés");
        check(now(p, "Jerrican d'essence") == 2, "Générateur 2 : encore 2 jerricans");
        check(now(p, "Ciseaux médicaux") == 0 && later(p, "Ciseaux médicaux") == 1, "Poste médical 2 : plus tard tant que le niveau 1 manque");
        p.setLevel("Med Station", 1);
        check(now(p, "Ciseaux médicaux") == 1 && now(p, "Spirt") == 1 && now(p, "Savon") == 2, "Poste médical 1 fait : items du niveau 2 à garder");
        p.setLevel("Med Station", 0);
        p.setLevel("Kitchen", 1);
        check(p.missing(p.next(p.tracks.get("Kitchen"))).equals(java.util.List.of("Water Collector niv. 1")), "Cuisine 2 attend le Collecteur d'eau 1");
        check(now(p, "Sucre") == 0 && later(p, "Sucre") == 5, "Sucre : plus tard tant que le Collecteur manque");
        p.setLevel("Water Collector", 1);
        check(now(p, "Sucre") == 2 && later(p, "Sucre") == 3, "Collecteur fait : Sucre à garder pour Cuisine 2");
        p.setLevel("Water Collector", 0);
        p.setLevel("Stash", 1);
        check(now(p, "Planks") == 18 && later(p, "Planks") == 4, "Stash 1 fait : on passe aux besoins de Stash 2");
        p.setLevel("Lighting", 1);
        check(later(p, "Hammer") == 0 && now(p, "Hammer") == 1, "Hammer pour Workbench 1");
        p.setLevel("Workbench", 1);
        check(p.missing(p.next(p.tracks.get("Shooting Range"))).equals(java.util.List.of("Workbench niv. 2")), "Shooting Range attend Workbench 2");
        p.setLevel("Workbench", 9);
        check(p.level("Workbench") == 2 && now(p, "Light Bulb") == 1, "Workbench 2 débloque Shooting Range");
        Progress q = new Progress(dir.resolve("progression.json"));
        q.parse(guide); q.load();
        check(q.level("Workbench") == 2 && q.level("Stash") == 1, "progression relue depuis le disque");
        Path fresh = Files.createTempDirectory("nouveau");
        Progress nouveau = new Progress(fresh.resolve("progression.json"));
        nouveau.parseNames(Files.readString(Path.of("src/main/resources/noms.txt"))); nouveau.parse(guide);
        nouveau.bundle(Files.readString(Path.of("src/main/resources/donnees/chantiers.json"))); nouveau.load();
        check(nouveau.tracks.get("Workbench").levels.get(1).known() && nouveau.tracks.get("Training Corner").levels.size() == 2, "nouveau joueur : coûts relevés livrés avec le mod");
        check(nouveau.tracks.keySet().stream().allMatch(n -> nouveau.level(n) == 0) && now(nouveau, "Marteau") == 1, "nouveau joueur : aucune progression reprise");
        nouveau.setLevel("Workbench", 1); nouveau.setLevel("Generator", 1);
        check(now(nouveau, "Pince universelle") == 1 && now(nouveau, "Ciment") == 0 && later(nouveau, "Ciment") >= 1, "nouveau joueur : items du niveau suivant demandés");
        threw = false;
        try { q.parse("X | planque | 1 | 1h | 0 | Y 1 | 1 Z"); } catch (IOException e) { threw = true; }
        check(threw && q.tracks.size() == 19, "guide invalide refusé, ancien conservé");
    }
}
