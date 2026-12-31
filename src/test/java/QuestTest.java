import fr.hideoutguide.Quests;
import java.nio.file.*;
import java.util.*;

public class QuestTest {
    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        System.out.println("ok  " + what);
    }
    public static void main(String[] args) throws Exception {
        List<String> names = List.of("Ampoule", "Fluconazole", "Touchonka", "Amphotéricine B", "Boîte de tubes électroniques", "Lampe à vide", "Pile");
        Path dir = Files.createTempDirectory("quetes"), logs = Files.createDirectory(dir.resolve("logs"));
        Files.copy(Path.of("src/test/resources/quetes.log"), logs.resolve("latest.log"));
        Quests q = new Quests(dir.resolve("quetes.json"));
        check(!q.load(), "première fois : rien d'enregistré");
        int n = q.importLogs(logs, s -> Quests.match(s, names));
        check(n == 6, "6 annonces du vrai serveur relues : " + n);
        check(q.finished().size() == 3 && q.active().size() == 1, "3 quêtes finies, 1 en cours");
        Quests.Quest a = q.active().getFirst();
        check(a.nom.equals("De la lumière au dépôt") && a.pour.equals("Kulibin") && a.epinglee, "quête en cours, pour Kulibin, épinglée");
        check(a.items.size() == 1 && a.items.getFirst().nom.equals("Ampoule") && a.items.getFirst().nombre == 3 && a.items.getFirst().raid, "3 ampoules trouvées en raid");
        check(a.lieux.equals(List.of("Lukoshko", "Locaux techniques")), "lieux : " + a.lieux);
        check(a.resume.startsWith("Kulibin veut de la lumière"), "description");
        Quests.Quest t = q.finished().stream().filter(x -> x.nom.equals("Trois conserves")).findFirst().orElseThrow();
        check(t.etape == 2 && t.etapes == 2 && t.pour.equals("Komendant") && t.items.getFirst().nombre == 3, "étape 2/2 rattachée à la quête nommée à la fin");
        check(q.earned() == 2400, "2 400 kopecks gagnés : " + q.earned());
        check(q.read("Ky0ru s'est extrait", 1, s -> null) == Quests.Event.NONE && q.read("lvl 4 Bob: NOUVELLE QUÊTE!", 1, s -> null) == Quests.Event.NONE, "les autres messages sont ignorés");
        q.read("\n  NOUVELLE QUÊTE!\n  Test [ Ouvrir]\n  \n  Blabla.\n  \n  2 piles et 1 lampe à vide pour\n  Nina.\n", 9e15 > 0 ? System.currentTimeMillis() : 0, s -> Quests.match(s, names));
        Quests.Quest b = q.active().stream().filter(x -> x.nom.equals("Test")).findFirst().orElseThrow();
        check(b.items.size() == 2 && b.items.get(1).nom.equals("Lampe à vide") && !b.items.get(0).raid && !b.epinglee, "deux items demandés, l'épinglée ne change pas");
        q.read("\n  PROGRESSION DE QUÊTE  (2/3)\n  \n  Nouvel objectif:\n  Parle à Nina.\n", 1, s -> null);
        check(b.etape == 2 && b.etapes == 3 && b.items.isEmpty() && b.but.equals("Parle à Nina."), "nouvelle étape : objectif remplacé");
        q.finish(a, 5); check(b.epinglee && q.pinned() == b, "quête finie : la suivante est épinglée");
        q.save(); Quests r = new Quests(dir.resolve("quetes.json"));
        check(r.load() && r.active().size() == 1 && r.finished().size() == 4, "relu depuis le disque");
        var carried = java.util.Map.of("Bandage", 3, "Couteau", 1, "Vodka", 2);
        check(fr.hideoutguide.RaidLog.minus(carried, java.util.Map.of("Couteau", 1, "Bandage", 1)).equals(java.util.Map.of("Bandage", 2, "Vodka", 2)), "perdu : ce qu'on a gardé est retiré");
        check(fr.hideoutguide.RaidLog.minus(carried, java.util.Map.of()).equals(carried), "perdu : tout, si on n'a rien gardé");
        check(Quests.match("flacons de fluconazole", names).equals("Fluconazole") && Quests.match("infectés", names) == null, "item retrouvé dans la phrase");
    }
}
