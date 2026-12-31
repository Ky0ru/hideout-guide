import fr.hideoutguide.Atlas;
import fr.hideoutguide.Containers;
import java.nio.file.*;
import java.util.*;

public class AtlasTest {
    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        System.out.println("ok  " + what);
    }
    static int[] chunk(int seed, int cx, int cz, double noise) {
        Random r = new Random(seed * 31L + Atlas.key(cx, cz)), n = new Random(7);
        int[] c = new int[256];
        for (int i = 0; i < 256; i++) { c[i] = 0xFF000000 | r.nextInt(5) * 40; if (n.nextDouble() < noise) c[i] = 0xFFFFFFFF; }
        return c;
    }
    static int[] filled() { int[] c = new int[256]; Arrays.fill(c, Atlas.VOID); return c; }
    static void walk(Atlas a, int seed, int x0, int x1, double noise) {
        for (int x = x0; x < x1; x++) for (int z = -30; z < 30; z++) a.put(x, z, chunk(seed, x, z, noise));
    }
    public static void main(String[] args) throws Exception {
        Path dir = Files.createTempDirectory("atlas");
        Files.copy(Path.of("src/test/resources/waypoints-depart.json"), dir.resolve("waypoints.json"));
        Atlas a = new Atlas(dir); a.load(); a.begin();
        check(a.visible().size() == 1 && a.visible().get(0).x == 140 && a.visible().get(0).y == null, "waypoint 140 / 100 fourni, visible partout");
        walk(a, 1, 0, 2, 0); check(!a.identify() && a.current() == null, "trop peu de terrain : pas de carte créée");
        walk(a, 1, 2, 8, 0); check(a.identify() && a.current().name.equals("Carte 1"), "1re carte créée");
        a.rename("Planque"); Atlas.Point p = new Atlas.Point(); p.carte = a.current().id; a.add(p); a.save();
        a.begin(); walk(a, 2, 0, 8, 0); a.identify();
        check(a.current().id == 2 && a.visible().size() == 1, "autre terrain : 2e carte, sans les waypoints de la 1re");
        a.save(); a.begin(); walk(a, 1, 0, 3, 0.05); a.identify();
        check(a.current().name.equals("Planque") && a.visible().size() == 2, "1re carte reconnue malgré 5 % de changements");
        a.begin(); walk(a, 1, 20, 28, 0); a.identify();
        check(a.current().id == 3, "arrivée dans une zone inconnue : carte provisoire");
        Atlas.Point q = new Atlas.Point(); q.carte = 3; a.add(q); a.save();
        walk(a, 1, 4, 20, 0); check(a.identify() && a.current().name.equals("Planque") && a.visible().size() == 3, "carte provisoire fusionnée avec la bonne, waypoints compris");
        a.save();
        Atlas b = new Atlas(dir); b.load(); b.begin(); walk(b, 1, 21, 24, 0); b.identify();
        check(b.current().name.equals("Planque") && b.color(5 * 16, 0) == chunk(1, 5, 0, 0)[0] && b.visible().size() == 3, "cartes et waypoints relus depuis le disque");
        check(Arrays.equals(b.bounds(), new int[]{0, -480, 448, 480}) && !Files.exists(dir.resolve("cartes/carte-3.map")), "limites de la carte, provisoire supprimée");
        int id = b.current().id;
        b.begin(); b.preview(); check(b.current() != null && b.current().name.equals("Planque"), "au lobby, Y montre la carte de raid connue");
        b.begin(); for (int x = -11; x < 11; x++) for (int z = -11; z < 11; z++) { int[] c = chunk(3, x, z, 0); if (Math.abs(x) > 4 || Math.abs(z) > 5) Arrays.fill(c, Atlas.VOID); b.put(x, z, c); }
        check(!b.inRaid() && !b.identify() && b.current() == null, "lobby et planque : îlot dans le vide, pas de carte (" + b.ground() + " chunks)");
        check(b.corner().equals("haut gauche"), "réglage par défaut : haut gauche");
        Path other = Files.createTempDirectory("atlas2"); Atlas c = new Atlas(other); c.load();
        try (var in = Files.newInputStream(dir.resolve("cartes/carte-" + id + ".map"))) { c.addBundled(in); }
        c.begin(); walk(c, 1, 0, 3, 0.05); c.identify();
        c.put(60, 60, filled()); check(c.bounds()[2] == 448 && c.bounds()[3] == 480, "le vide autour de la carte ne compte pas");
        check(Atlas.center(10, 0, 500, 100) == 50 && Atlas.center(490, 0, 500, 100) == 450 && Atlas.center(200, 0, 500, 100) == 200 && Atlas.center(10, 0, 500, 600) == 250, "vue arrêtée aux bordures");
        check(c.addSpawn(10, 64, 20) && !c.addSpawn(15, 64, 25) && c.addSpawn(100, 64, 20), "points de départ retenus une seule fois");
        check(Atlas.near(c.visible(), 10, 20).stream().map(o -> o.x).toList().equals(List.of(100)) && Atlas.near(c.visible(), 900, 20).isEmpty(), "départs voisins : ni le sien, ni les trop lointains");
        var met = fr.hideoutguide.Stats.once(List.of(fr.hideoutguide.Stats.parse("211 435 rat_sewer 1"), fr.hideoutguide.Stats.parse("211 436 rat_sewer 1"), fr.hideoutguide.Stats.parse("215 440 rager 1"), fr.hideoutguide.Stats.parse("212 436 rat_sewer 2"), fr.hideoutguide.Stats.parse("600 600 rager 2")));
        check(met.size() == 4, "une créature touchée puis tuée compte une fois : " + met.size());
        var zones = fr.hideoutguide.Stats.zones(met);
        check(zones.size() == 2 && zones.getFirst().sure() && zones.getFirst().mobs().equals(Map.of("rat_sewer", 2, "rager", 1)) && !zones.get(1).sure(), "zone de spawn confirmée à partir de deux raids : " + zones);
        var all = new ArrayList<Containers.Box>(); var raid = new ArrayList<Containers.Box>();
        for (int i = 0; i < 2; i++) { Containers.Box k = new Containers.Box(); k.x = 5; k.modele = "hideout:cash_register_loot"; Containers.merge(all, raid, k); }
        check(all.size() == 1 && all.get(0).raids == 1, "coffre ouvert deux fois dans le même raid : compté une fois");
        raid.clear(); Containers.Box again = new Containers.Box(); again.x = 5; again.modele = "hideout:cash_register_loot"; Containers.merge(all, raid, again);
        check(all.size() == 1 && all.get(0).raids == 2, "retrouvé au raid suivant : confirmé");
        var one = new Containers.Box(); one.titre = "Caisse"; one.contenus = List.of(Map.of("Savon", 1), Map.of("Savon", 2, "Vis", 1), Map.of()); var two = new Containers.Box(); two.titre = "Caisse"; two.x = 50; two.contenus = List.of(Map.of("Vis", 1));
        List<Containers.Box> dead = new java.util.ArrayList<>(), run = new java.util.ArrayList<>();
        for (int i = 0; i < 2; i++) { Containers.Box k = new Containers.Box(); k.x = 156 - i; k.z = 380 - 2 * i; k.corps = true; k.nom = "Rager"; k.modele = i == 0 ? "qore:outline_box" : "corps"; k.contenus.add(java.util.Map.of("Boîte", 1)); Containers.merge(dead, run, k); if (i == 1) dead.add(k); }
        check(dead.size() == 2, "corps rouvert : fusionné pendant le raid"); Containers.dedupe(dead); check(dead.size() == 1, "corps noté deux fois : doublon retiré");
        var kind = Containers.kinds(List.of(one, two), k -> k.titre).get(0);
        check(kind.opened() == 4 && kind.places() == 2 && kind.items().stream().allMatch(r -> r.hits() == 2 && r.percent() == 50), "taux de loot par type de coffre, fouilles vides comprises");
        check(Containers.corpse("hideout:body_bag_loot") && Containers.corpse("Housse mortuaire") && !Containers.corpse("hideout:cash_register_loot"), "corps distingués des coffres");
        c.addExit(c.current(), 200, 200); c.addExit(c.current(), 210, 205);
        check(c.visible().stream().filter(Atlas.Point::exit).count() == 1, "sortie livrée : pas de doublon");
        int base = chunk(1, 40, 40, 0)[0]; c.put(40, 40, chunk(1, 40, 40, 0)); int[] skin = new int[256]; Arrays.fill(skin, 0xFF112233); c.skin(40, 40, skin); c.put(41, 40, chunk(1, 40, 40, 0));
        check(c.tile(40, 40)[0] == 0xFF112233 && c.tile(41, 40)[0] == 0xFF112233 && c.chunk(40, 40)[0] == base, "couleurs du pack affichées, traduites ailleurs, sans gêner la reconnaissance");
        c.save(); Atlas d = new Atlas(other); d.load(); d.preview(); check(d.tile(40, 40)[0] == 0xFF112233, "couleurs du pack relues depuis le disque");
        check(c.bounds()[2] > 448, "carte livrée avec le mod : entière dès la 1re partie");
    }
}
