import com.google.gson.Gson;
import fr.hideoutguide.Containers;
import fr.hideoutguide.ItemBase;
import fr.hideoutguide.Online;
import fr.hideoutguide.Quests;
import fr.hideoutguide.Run;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

public class OnlineTest {
    static int failures;
    static void check(boolean ok, String what) { System.out.println((ok ? "ok  " : "ECHEC ") + "en ligne : " + what); if (!ok) failures++; }

    static Run.Moment moment(String type, String mob, String texte, Map<String, Integer> contenu) {
        Run.Moment m = new Run.Moment();
        m.type = type; m.mob = mob; m.texte = texte; m.x = 34; m.y = 67; m.z = 244; m.contenu = contenu;
        return m;
    }

    public static void main(String[] a) {
        check(Online.id(5).equals("f41dd365e7c8c55be0e994af389d6fd8") && Online.id(5).matches("[0-9a-f]{32}"), "numéro de raid : " + Online.id(5));
        Quests.Raid r = new Quests.Raid();
        r.fin = 1234; r.valeur = 999_777; r.trajet = "112,500;113,501"; r.sorties = new TreeMap<>(Map.of("Sortie gratuite", "268,509"));
        r.depart = new TreeMap<>(Map.of("Mon stuff secret", 1));
        Run.Moment chest = moment("fouille", null, "Sac de sport", new TreeMap<>(Map.of("Balles 9x18", 9)));
        chest.modele = "hideout:duffel_bag";
        r.moments = List.of(chest, moment("kill", "drowner", "Drowner", new TreeMap<>(Map.of("Tissu", 2))), moment("corps", "", "UnJoueur", new TreeMap<>(Map.of("Arme", 1))), moment("subi", null, "UnJoueur", null));
        Online.Raid p = Online.pack(r);
        String json = new Gson().toJson(p);
        check(p.fouilles.size() == 2 && p.creatures.size() == 1 && p.depart[0] == 112 && p.sorties.get("Sortie gratuite")[1] == 509, "raid préparé : " + json);
        check(!json.contains("UnJoueur") && !json.contains("Arme") && !json.contains("999777") && !json.contains("113") && !json.contains("secret"), "ni joueur, ni stuff, ni trajet, ni valeur envoyés");
        Online.Data d = Online.read("{\"raids\":[" + json + "," + json.replace(p.id, "0".repeat(32)) + "],\"items\":{}}");
        List<Containers.Box> boxes = Online.boxes(d.raids, 4);
        check(boxes.size() == 2 && boxes.getFirst().raids == 2 && boxes.getFirst().contenus.size() == 2, "fouilles réunies par endroit");
        check(Containers.sum(boxes, boxes).getFirst().raids == 4, "fouilles des autres ajoutées aux siennes");
        check(Online.read("{\"raids\":[null]}") == null && Online.read("{") == null && Online.read("{\"raids\":[{\"depart\":[1]}]}") == null, "base abîmée refusée");
        ItemBase.Item mine = new ItemBase.Item(), other = new ItemBase.Item();
        ItemBase.Offer o1 = new ItemBase.Offer(), o2 = new ItemBase.Offer();
        o1.achat = 10; o2.achat = 12;
        mine.nom = "Kit"; mine.marchands.put("Dépôt", o1); other.marchands.put("Infirmerie", o2);
        var all = Online.items(Map.of("k", mine), Map.of("k", other));
        check(all.get("k").marchands.size() == 2 && all.get("k").nom.equals("Kit") && mine.marchands.size() == 1, "prix des autres joueurs ajoutés à la fiche");
        System.exit(failures == 0 ? 0 : 1);
    }
}
