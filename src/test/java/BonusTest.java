import fr.hideoutguide.*;
import java.util.*;

/** Pages « Bonus » relevées en jeu : phrases coupées sur deux colonnes. */
public class BonusTest {
    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        System.out.println("ok  " + what);
    }
    static Bonus.Piece p(int line, float x, String t) { return new Bonus.Piece(line, x, t, false); }
    public static void main(String[] a) {
        var e = Bonus.read(List.of(p(0, 0, "→"), p(0, 10, "Éclairage - Niveau 1"), p(0, 90, ""), p(0, 300, "Construction: 2h"), p(3, 10, "Éclaire l'abri."), p(4, 0, "→"), p(4, 8, ""), p(4, 13, "Des lampes dans les espaces"), p(4, 150, ""), p(4, 190, "→"), p(4, 198, ""), p(4, 203, "Tâches hors ligne 10% plus"),
                p(5, 0, ""), p(5, 13, "communs"), p(5, 50, ""), p(5, 203, "rapides"), p(7, 0, "→"), p(7, 13, "Consomme 1 de courant"), p(8, 0, "Requis pour : Dortoir 3, Établi 3"), p(11, 0, "→"), p(11, 5, ""), p(11, 30, "→"), p(11, 40, "Retour")));
        check(e != null && e.bonus().stream().map(Bonus.Line::texte).toList().equals(List.of("Des lampes dans les espaces communs", "Tâches hors ligne 10% plus rapides", "Consomme 1 de courant")), "bonus de l'éclairage recollés par colonne");
        check(e.requis().equals("Dortoir 3, Établi 3"), "« Requis pour » lu à part");
        var g = Bonus.read(List.of(p(1, 0, "→"), p(1, 13, "Brûle moins de carburant quand"), p(1, 160, ""), p(1, 190, "→"), p(1, 203, "Produit 10 de courant"), p(2, 13, "peu de courant est tiré"),
                p(3, 0, "→"), p(3, 13, "Fonctionne avec "), p(3, 90, "Jerrican"), p(4, 13, "d'essence (120h)"), p(4, 99, " à pleine"), p(5, 13, "charge"), p(6, 0, "Retour")));
        check(g != null && g.bonus().get(0).texte().equals("Brûle moins de carburant quand peu de courant est tiré") && g.bonus().get(1).texte().equals("Produit 10 de courant") && g.bonus().get(2).texte().equals("Fonctionne avec Jerrican d'essence (120h) à pleine charge"), "bonus du générateur : la suite va à la bonne puce");
        check(Bonus.read(List.of(p(1, 0, "→"), p(1, 13, "Bonus"), p(1, 50, "Tout donner"))) == null, "la page des matériaux n'est pas prise pour des bonus");
        var k = Bonus.columns(List.of(p(0, 10, "Cuisine - Niveau 1/3"), p(0, 300, "En marche"), p(2, 0, "Des plats copieux."), p(4, 4, "Niveau 1"), p(4, 60, ""), p(4, 197, "Le niveau 2 ajoute"), p(6, 4, "Kacha : faim et soif 30 % plus"), p(6, 160, ""), p(6, 197, "Prochain raid : du thé, tu bouges"),
                p(7, 4, "lentes pendant 20 min"), p(7, 150, ""), p(7, 197, "4% plus vite"), p(8, 197, "Consomme 1 de courant"), p(9, 197, "Requis pour : Alambic 1,"), p(10, 197, "Serre 2"), p(12, 20, "Retour"), p(12, 60, ""), p(12, 80, "Améliorer")));
        check(k.size() == 2 && k.get(1).bonus().equals(List.of(new Bonus.Line("Kacha : faim et soif 30 % plus lentes pendant 20 min", false))), "module construit : colonne du niveau actuel " + k.get(1));
        check(k.get(2).bonus().stream().map(Bonus.Line::texte).toList().equals(List.of("Prochain raid : du thé, tu bouges 4% plus vite", "Consomme 1 de courant")) && k.get(2).requis().equals("Alambic 1, Serre 2"), "module construit : colonne du niveau suivant " + k.get(2));
        check(Bonus.columns(List.of(p(0, 10, "Cuisine - Niveau 1/3"), p(2, 4, "Travaux"), p(3, 20, "Kacha"))).isEmpty(), "la page des travaux n'est pas prise pour des bonus");
        var n = Bonus.read(List.of(p(0, 0, "Alambic - Niveau 1"), p(3, 0, "→"), p(3, 13, "Consomme 1 de courant"), p(5, 4, "Fabrication"), p(6, 4, ""), p(6, 5, "\u0002Samogon"), p(7, 5, "\u0002Samogon"), p(9, 0, "Retour")));
        check(n != null && n.bonus().stream().map(Bonus.Line::texte).toList().equals(List.of("Consomme 1 de courant", "Fabrique : Samogon")), "rangée « Fabrication » : noms des items, sans carrés " + n);
        check(new Bonus.Fuel("Kennel", 1, "Touchonka", "24h").equals(Bonus.fuel("Kennel", 1, "Fonctionne avec Touchonka (24h)")), "le chenil tourne à la Touchonka");
        check(Bonus.fuel("Generator", 1, "Fonctionne avec Jerrican d'essence (120h) à pleine charge, moins si peu de courant est tiré").item().equals("Jerrican d'essence"), "carburant du générateur");
        check(Bonus.fuel("Kennel", 1, "Fabrique : Ruban adhésif") == null, "une fabrication n'est pas un carburant");
        var mob = box(10, Map.of("Vodka", 1)); mob.corps = true; var piece = box(10, Map.of("Vodka", 1)); piece.modele = "hideout:skin_figure/right_forearm";
        check(Containers.moving(mob) && Containers.moving(piece) && !Containers.moving(box(10, Map.of("Vodka", 1))), "un mob n'est pas un lieu de fouille");
        var car = new fr.hideoutguide.Locks.Lock(); car.consigne = "Clés de voiture ou pied-de-biche"; var door = new fr.hideoutguide.Locks.Lock(); door.consigne = "Clé rouillée ou crochet";
        check(!fr.hideoutguide.Locks.sure(car, List.of()) && fr.hideoutguide.Locks.sure(car, List.of(car)) && fr.hideoutguide.Locks.sure(door, List.of()), "voiture fermée : seulement pour le raid en cours");
        var team = new java.util.TreeSet<String>();
        for (String s : List.of("Moi est prêt !", "Ami_1 est prêt !", "Ennemi est tombé", "Autre: Ennemi est prêt !", "Ennemi a rejoint la partie")) fr.hideoutguide.Allies.read(team, s, "Moi");
        check(team.equals(java.util.Set.of("Ami_1")), "allié : seulement un membre du groupe prêt " + team);
        fr.hideoutguide.Allies.read(team, "Ami_1 a quitté ton groupe.", "Moi");
        check(team.isEmpty(), "allié parti du groupe : retiré");
        check(fr.hideoutguide.Allies.label(null).isEmpty() && fr.hideoutguide.Allies.label(List.of()).equals("Solo") && fr.hideoutguide.Allies.label(List.of("A", "B")).equals("Avec A, B"), "raid solo ou à plusieurs");
        // Fouilles du mod et du joueur réunies, sans compter deux fois celles qui viennent de lui.
        var one = box(10, Map.of("Vodka", 1)); var both = box(10, Map.of("Vodka", 1)); both.contenus.add(Map.of("Fusible", 2)); var other = box(10, Map.of("Sucre", 1));
        var same = Containers.together(List.of(both), List.of(one));
        check(same.size() == 1 && same.getFirst().contenus.size() == 2, "fouille du joueur déjà livrée avec le mod : comptée une fois");
        var sum = Containers.together(List.of(other), List.of(one));
        check(sum.size() == 1 && sum.getFirst().contenus.size() == 2 && other.contenus.size() == 1, "autre joueur au même coffre : les fouilles s'ajoutent");
        check(Containers.together(List.of(), List.of(one)).size() == 1, "nouveau joueur : il a déjà les relevés du mod");
    }
    static Containers.Box box(int x, Map<String, Integer> items) {
        var b = new Containers.Box(); b.x = x; b.contenus.add(items); return b;
    }
}
