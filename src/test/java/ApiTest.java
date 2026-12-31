import com.sun.net.httpserver.HttpServer;
import fr.hideoutguide.Bag;
import fr.hideoutguide.Exits;
import fr.hideoutguide.Containers;
import fr.hideoutguide.Mobs;
import fr.hideoutguide.ItemBase;
import fr.hideoutguide.QoreApi;
import fr.hideoutguide.Shelter;

import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

public class ApiTest {
    static int failures;
    static void check(boolean ok, String what) { System.out.println((ok ? "ok  " : "ECHEC ") + what); if (!ok) failures++; }

    static void shared(Path dir) throws Exception {
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        java.util.Map<String, String> files = new java.util.HashMap<>();
        s.createContext("/", x -> {
            String body = files.get(x.getRequestURI().getPath().substring(1));
            byte[] b = (body == null ? "404" : body).getBytes("UTF-8");
            x.sendResponseHeaders(body == null ? 404 : 200, b.length); x.getResponseBody().write(b); x.close();
        });
        s.start();
        try {
            var c = new fr.hideoutguide.Shared(dir, "http://127.0.0.1:" + s.getAddress().getPort() + "/");
            c.download("fr");
            check(c.load("fr").items().isEmpty(), "projet pas encore en ligne : aucune erreur");
            files.put("version.json", "{\"version\":\"0.10.0\"}");
            files.put("base.json", "{\"soap\":{\"nom\":\"Savon\",\"marchands\":{\"Zhanna\":{\"achat\":90,\"vente\":40}}}}");
            files.put("fr.json", "{\"prixLe\":5,\"marche\":{\"soap\":70}}");
            c.download("fr");
            var b = c.load("fr");
            check(b.items().size() == 1 && b.prix().marche.get("soap") == 70 && b.version().equals("0.10.0"), "base commune téléchargée sans clé");
            ItemBase base = new ItemBase(dir.resolve("vide.json")); base.shared(b.items());
            check(base.sale("soap") == 40 && base.cheapest("soap").getValue().achat == 90, "la base commune sert quand le joueur n'a rien relevé");
            base.learn("helmet", "Casque lourd", List.of("Achat: 14000 kopecks", "En échange :", "• 1× Jerrican d'essence (tu en as 0)", "• 2× Vodka (tu en as 0)"), "Komendant");
            base.learn("vodka", "Vodka", List.of("Vendre: 200 kopecks"), "Komendant");
            check(base.swaps("Vodka").contains("2× pour Casque lourd") && base.swaps("Jerrican d'essence").contains("1× pour Casque lourd") && !base.obtainable("vodka") && base.obtainable("helmet"), "trade : vodka utile et introuvable à l'achat " + base.swaps("Vodka"));
            base.learn("vodka", "Vodka", List.of("Achat: 400 kopecks"), "Zhanna");
            check(base.obtainable("vodka"), "trade : vodka vendue par un marchand, plus introuvable");
            base.learn("soap", "Savon", List.of("Vendre: 55 kopecks"), "Zhanna");
            check(base.sale("soap") == 55, "ce que le joueur relève passe devant : " + base.sale("soap"));
            files.put("base.json", "{\"soap\":null}"); files.put("fr.json", "<html>"); files.put("version.json", "[]");
            c.download("fr"); b = c.load("fr");
            check(b.items().size() == 1 && b.prix().marche.size() == 1 && b.version().equals("0.10.0"), "un fichier abîmé ne remplace pas le bon");
            check(fr.hideoutguide.Shared.newer("0.10.0", "0.9.0") && !fr.hideoutguide.Shared.newer("0.9.0", "0.9.0") && !fr.hideoutguide.Shared.newer("", "0.9.0"), "comparaison des versions");
        } finally { s.stop(0); }
    }

    public static void main(String[] a) throws Exception {
        Path dir = Files.createTempDirectory("api");
        AtomicInteger busy = new AtomicInteger(), calls = new AtomicInteger();
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        s.createContext("/", x -> {
            calls.incrementAndGet();
            String path = x.getRequestURI().getPath(), q = x.getRequestURI().getQuery(), body;
            int code = 200;
            if (!"Bearer qore_test_12345678".equals(x.getRequestHeaders().getFirst("Authorization"))) { code = 401; body = "{\"error\":\"api_key_required\"}"; }
            else if (path.equals("/shops") && busy.getAndIncrement() == 0) { code = 429; x.getResponseHeaders().add("Retry-After", "1"); body = "{}"; }
            else body = switch (path) {
                case "/shops" -> "{\"items\":[{\"id\":\"army_vest\",\"category\":\"depot\",\"trader\":{\"id\":\"depot\",\"name\":\"Dépôt\"},\"buy_price\":14000,\"sell_price\":7000,\"icon\":\"data:x\"},"
                        + "{\"id\":\"army_vest\",\"trader_name\":\"Zhanna\",\"buy_price\":0,\"sell_price\":9000,\"barter\":[{\"item_id\":\"soap\",\"amount\":2}]},{\"id\":\"rags\",\"trader_name\":\"Zhanna\",\"buy_price\":50,\"sell_price\":20}],\"total\":3}";
                case "/items" -> q.contains("page=1") ? "{\"items\":[{\"id\":\"soap\",\"name\":\"Savon\"}],\"total\":2}" : "{\"items\":[{\"id\":\"army_vest\",\"name\":\"Gilet\"}],\"total\":2}";
                case "/market/bazaar" -> "{\"items\":[{\"item_id\":\"qi-army_vest\",\"buy_price\":15555,\"sell_price\":12000},{\"item_id\":\"rags\",\"buy_price\":30,\"sell_price\":10}],\"total\":2}";
                case "/bestiary" -> "{\"creatures\":[{\"id\":\"rodeur\",\"name\":\"Rôdeur\"}],\"total\":1}";
                case "/bestiary/batch" -> "{\"rodeur\":{\"name\":\"Rôdeur\",\"drops\":[{\"item_id\":\"rags\",\"chance\":0.15}]}}";
                default -> "{}";
            };
            byte[] b = body.getBytes("UTF-8");
            x.sendResponseHeaders(code, b.length); x.getResponseBody().write(b); x.close();
        });
        s.start();
        try {
            QoreApi api = new QoreApi(dir, "http://127.0.0.1:" + s.getAddress().getPort(), 0);
            check(!api.hasKey() && !api.saveKey("mon mot de passe") && !api.saveKey(null) && !api.hasKey(), "un texte qui n'est pas une clé est refusé");
            check(api.saveKey(" qore_mauvaise_cle_1 \n") && api.hasKey(), "clé enregistrée");
            boolean refused = false; try { api.refresh(api.load(), "fr", true); } catch (QoreApi.Refused e) { refused = true; }
            check(refused, "clé inconnue signalée");
            api.saveKey("qore_test_12345678");
            QoreApi.Data d = api.refresh(api.load(), "fr", false);
            check(busy.get() == 2, "trop de requêtes : attend puis recommence");
            check(d.vendeurs.get("army_vest").size() == 2 && d.noms.size() == 2, "vendeurs et noms, toutes les pages");
            int before = calls.get(); api.refresh(d, "fr", false);
            check(calls.get() == before, "rien n'est redemandé tant que c'est récent");
            String files = Files.readString(dir.resolve("api.json")) + Files.readString(dir.resolve("api-exemples.json"));
            check(!files.contains("qore_test"), "la clé n'est écrite nulle part ailleurs");
            check(!Files.readString(dir.resolve("api.json")).contains("15555"), "le prix d'achat du marché n'est pas gardé");
            ItemBase b = new ItemBase(dir.resolve("base.json")); b.api(api.load());
            check(b.trade("army_vest").equals(List.of("Vendre : 9 000 · Zhanna", "Vendre : 7 000 · Kulibin (Dépôt)", "Acheter : 14 000 · Kulibin (Dépôt)", "Troc : 2× Savon · Zhanna")), "ventes, achat et troc : " + b.trade("army_vest"));
            check("Mieux au marché : 12 000 (+3 000)".equals(b.market("army_vest")) && b.market("rags") == null, "marché conseillé seulement s'il rapporte plus");
            check("Lâché par : Rôdeur 15 %".equals(b.drops("rags")) && b.drops("soap") == null, "butin des créatures : " + b.drops("rags"));
            b.learn("army_vest", "Gilet", List.of("Achat: 15000 kopecks", "Vendre: 4000 kopecks"), "Dépôt");
            check(b.trade("army_vest").contains("Vendre : 7 000 · Kulibin (Dépôt)") && b.trade("army_vest").contains("Acheter : 15 000 · Kulibin (Dépôt)"), "prix vu en jeu et API réunis sous un seul marchand : " + b.trade("army_vest"));
            check(b.worth("army_vest") == 12000 && b.cheapest("army_vest").getKey().equals("Kulibin (Dépôt)") && b.cheapest("inconnu") == null, "meilleure valeur et vendeur le moins cher");
        } finally { s.stop(0); }
        // Quête de Kulibin : les ampoules ne sont en vente qu'une fois débloquées.
        ItemBase k = new ItemBase(dir.resolve("base-k.json")); var data = new QoreApi.Data();
        for (int i = 0; i < 40; i++) { var o = new ItemBase.Offer(); o.achat = 75; o.vente = 25; data.vendeurs.put("item" + i, new java.util.TreeMap<>(java.util.Map.of("Kulibin", o))); }
        k.api(data);
        for (int i = 0; i < 22; i++) k.learn("item" + i, "Item " + i, List.of("Achat: 75 kopecks"), "Dépôt");
        check(k.obtainable("item39") && !k.later("item39"), "une seule page du marchand lue : on n'affirme rien");
        for (int i = 22; i < 39; i++) k.learn("item" + i, "Item " + i, List.of("Achat: 75 kopecks"), "Dépôt");
        check(!k.obtainable("item39") && k.later("item39") && k.obtainable("item5") && k.cheapest("item39") == null && k.trade("item39").contains("Acheter : 75 · Kulibin (Dépôt), à débloquer"), "menu lu en entier sans l'item : à débloquer " + k.trade("item39"));
        k.learn("item5", "Item 5", List.of("Vendre: 20 kopecks"), "Dépôt");
        check(k.cheapest("item5") != null && k.cheapest("item5").getValue().achat == 75, "page sans prix d'achat : celui déjà connu est gardé");
        k.learn("item39", "Item 39", List.of("Achat: 75 kopecks"), "Dépôt");
        check(k.obtainable("item39") && !k.later("item39"), "quête rendue : l'item redevient achetable");
        shared(dir);
        var bag = List.of(new Bag.Line("Gilet", 1, 9000, 9, true), new Bag.Line("Chiffons", 3, 20, 0.2, true), new Bag.Line("Câble", 1, 5, 1, false), new Bag.Line("Plume", 1, 50, 0.01, true));
        var t = Bag.total(bag, false);
        check(t.value() == 9115 && t.drop().equals("Chiffons ×3") && t.perKg() == 100 && t.price() == 60, "sac : total, et le moins rentable au kilo hors items à garder : " + t);
        t = Bag.total(bag, true);
        check(t.drop().equals("Plume") && t.price() == 50 && t.perKg() == 5000 && t.full(), "sac plein : le moins rentable par case : " + t);
        check(Mobs.key("qore.bestiary.hideout_hostqore.bestiary.hideout_hostToiToi").equals("host") && Mobs.key("qore.bestiary.hideout_rager_sleeper · Corps").equals("rager") && Mobs.name("qore:fpv_host_face/jaw").equals("Host") && Mobs.name("qore:fpv_gun_bow/gun").isEmpty(), "nom du mob lu dans le titre du corps et quand il agrippe");
        check(Containers.dead("Corps de qore.bestiary.hideout_host").equals("qore.bestiary.hideout_host") && Containers.dead("Conteneur").isEmpty(), "corps reconnu à son onglet");
        check(Mobs.name("qore:mob_infected_rager_2/arm_l").equals("Rager") && Mobs.name("qore:mob_cult_cultist_censer/head").equals("Cultist (censer)") && Mobs.name("qore:alisa_npc/head").isEmpty(), "nom des créatures tiré de leur modèle");
        var l = new java.util.ArrayList<Shelter.Line>();
        for (String w : List.of("", "[hideout:item/sprites/hideout/soap@items]", "Éclairage", "[hideout:item/sprites/hideout/soap@items]", "Niveau 1", "0/2", "[light_bulb]", "1/1", "", "Donner les matériaux")) l.add(new Shelter.Line(9.9, 65.6, -17.5, w));
        for (String w : List.of("Générateur", "Niveau 2", "2/2", "1/1", "100")) l.add(new Shelter.Line(9.9, 67.1, -26.5, w));
        l.add(new Shelter.Line(0.5, 67.9, 17.5, "Lancer un raid")); l.add(new Shelter.Line(3, 65, 3, "[F] Parler"));
        check(java.util.Arrays.equals(ItemBase.priced("Vendre: 6 kopecks"), new int[]{0, 6}) && java.util.Arrays.equals(ItemBase.priced("Achat: 1 200 kopecks"), new int[]{1, 1200}) && ItemBase.priced("Quantité: 7") == null && ItemBase.priced("Valeur: 5 kopecks") == null, "prix lus dans une infobulle");
        var shopBase = new ItemBase(Files.createTempDirectory("hg").resolve("base.json"));
        shopBase.learn("vodka", "Vodka", List.of("Vendre: 99 kopecks"), "Le conteneur de Zhanna"); 
        check(shopBase.advice("vodka", "Le conteneur de Zhanna", false, 99).equals(List.of("Seul prix connu")), "un seul marchand connu");
        shopBase.learn("vodka", "Vodka", List.of("Vendre: 150 kopecks"), "Infirmerie");
        check(shopBase.advice("vodka", "Le conteneur de Zhanna", false, 99).getLast().equals("Tamara 150") && shopBase.advice("vodka", "Le conteneur de Zhanna", false, 198).getLast().equals("Tamara 300") && shopBase.advice("vodka", "Infirmerie", false, 150).equals(List.of("Meilleur prix")) && shopBase.advice("vodka", "Le conteneur de Zhanna", true, 99).isEmpty(), "avis à côté du prix : " + shopBase.advice("vodka", "Le conteneur de Zhanna", false, 198));
        var T = new Object() { fr.hideoutguide.Recipes.Token item(String id, int n, String name) { return new fr.hideoutguide.Recipes.Token(id, n, name); } fr.hideoutguide.Recipes.Token text(String s) { return new fr.hideoutguide.Recipes.Token(null, 0, s); } };
        var page = List.of(T.text("Artisanat"), T.text(null), T.item("towel", 1, "Serviette"), T.item("towel", 1, "Serviette"), T.item("soap", 1, "Savon"), T.item("bandage", 1, "Bandage"), T.text("Bandage"), T.text(null), T.item("towel", 1, "Serviette"), T.item("soap", 1, "Savon"), T.item("bandage", 1, "Bandage"), T.text(null),
                T.item("tangled_wire", 2, "Fil emmêlé"), T.item("paracord", 1, "Paracorde"), T.text("Paracorde"), T.text(null));
        var crafts = fr.hideoutguide.Recipes.read(page);
        check(crafts.size() == 2 && crafts.get("bandage").getFirst().avec().equals(java.util.Map.of("towel", 1, "soap", 1)) && crafts.get("paracord").getFirst().avec().equals(java.util.Map.of("tangled_wire", 2)), "recettes du menu Artisanat : " + crafts);
        check(fr.hideoutguide.Recipes.read(List.of(T.item("soap", 1, "Savon"), T.item("towel", 1, "Serviette"), T.text("120 kopecks"), T.text(null), T.item("soap", 1, "Savon"), T.text("Savon"))).isEmpty(), "une liste d'achat n'est pas une recette");
        // Vu le 31 décembre : les graines, choisies chez le Komendant, suivent leur propre icône au bout de la première rangée.
        check(fr.hideoutguide.Recipes.read(List.of(T.text("Les réserves du Komendant"), T.text("Offres"), T.item("army_vest", 1, "Gilet 6B5"), T.item("tarpaulin", 1, "Bâche"), T.item("seeds", 1, "Graines"), T.text("Graines"), T.text("Achat:"), T.text("20 kopecks"))).isEmpty(), "marchand jamais pris pour une recette");
        check(fr.hideoutguide.Recipes.parse("{\"seeds\":[{\"n\":1,\"avec\":{\"a\":1,\"b\":1,\"c\":1,\"d\":1,\"e\":1,\"f\":1,\"g\":1,\"h\":1}}],\"bandage\":[{\"n\":1,\"avec\":{\"soap\":1}}]}").keySet().equals(java.util.Set.of("bandage")), "fausse recette retirée au chargement");
        check(fr.hideoutguide.Recipes.parse(Files.readString(Path.of("src/main/resources/donnees/recettes.json"))).size() == 8, "8 recettes livrées");
        var marks = Shelter.modules(l);
        check(marks.size() == 3 && marks.stream().anyMatch(m -> m.name().equals("Éclairage") && m.detail().equals("Niveau 1 · 1/2") && !m.ready()) && marks.stream().anyMatch(m -> m.name().equals("Générateur") && m.ready()) && marks.stream().anyMatch(m -> m.name().equals("Raid")), "marqueurs du bunker et du hub : " + marks);
        check(Shelter.bundled().size() == 13 && Shelter.bundled().get(3).name().equals("Générateur"), "modules du bunker livrés : " + Shelter.bundled().size());
        check(fr.hideoutguide.KeepPanel.beside(312, 100, 100, 80, 300, 400, 90, 500, 200) == 188 && fr.hideoutguide.KeepPanel.beside(212, 100, 100, 80, 200, 400, 90, 500, 200) == 212 && fr.hideoutguide.KeepPanel.beside(112, 100, 300, 80, 100, 400, 90, 500, 200) == 4, "infobulle à côté du panneau, jamais dessus");
        check(fr.hideoutguide.LastRaid.seconds("Dernier raid Échec de l'extraction Le Quartier · 3:39 Ennemis éliminés 2") == 219 && fr.hideoutguide.LastRaid.seconds("Radio Alisa 144.30 MHz") == -1, "écran « Dernier raid » reconnu");
        var links = java.util.List.of(fr.hideoutguide.Links.parse("112 500 | Sortie gratuite | 2 240"), fr.hideoutguide.Links.parse("112 501 | Sortie gratuite | 4 241"), fr.hideoutguide.Links.parse("30 180 | Sortie gratuite | 268 509"));
        var from = fr.hideoutguide.Links.from(links, 113, 500);
        check(from.size() == 1 && from.getFirst().raids() == 2 && from.getFirst().x() == 2, "sorties regroupées par départ");
        var exit = Exits.unlift(new net.minecraft.world.phys.Vec3(330.5, 67.62, 18.5), new net.minecraft.world.phys.Vec3(419.25, 8228.1, 299.7));
        check(Math.abs(exit.x - 419.25) < 0.01 && Math.abs(exit.z - 299.7) < 0.01 && exit.y == 67.62, "repère du serveur posé 8192 blocs plus haut : " + exit);
        var radio = Exits.radio("Radio Alisa 144.30 MHz Marquer une sortie gratuite · 296 m Marquer une sortie sans sac · 347 m");
        check(radio.size() == 2 && radio.get(0).kind().equals("Sortie gratuite") && radio.get(0).distance() == 296 && radio.get(1).kind().equals("Sortie sans sac"), "sorties lues dans la radio : " + radio);
        check(Exits.distance("100 kopecks\n\uDB80\uDC4E\n345m") == 345 && Exits.distance("\uDB80\uDC4E 296 m") == 296 && Exits.distance("100 kopecks") == -1, "distance du repère lue sous le prix d'une sortie payante");
        Path pile = Files.createTempDirectory("hideoutguide").resolve("base.json");
        ItemBase p = new ItemBase(pile);
        p.learn("lucky", "Lucky", List.of("Achat: 110 kopecks", "Vendre: 100 kopecks"), "La kassa");
        p.learn("lucky", "Lucky", List.of("Vendre: 400 kopecks", "Valeur: 400 kopecks"), "La kassa", 4);
        check(p.sale("lucky") == 100 && p.get("lucky").valeur == 100, "pile de 4 en vente : prix à l'unité gardé");
        p.learn("lucky", "Lucky", List.of("Vendre: 500 kopecks", "Valeur: 500 kopecks"), "La kassa");
        check(p.sale("lucky") == 100 && p.get("lucky").valeur == 100, "pile sans quantité lisible : multiple du prix connu ignoré");
        p.learn("vis", "Vis", List.of("Vendre: 60 kopecks", "Valeur: 60 kopecks"), "La kassa", 3);
        check(p.sale("vis") == 0 && p.get("vis").valeur == 20, "pile jamais vue : aucun prix de marchand inventé");
        p.learn("kit", "Kit", List.of("Utilisations: 3 / 3", "Vendre: 300 kopecks"), "Infirmerie");
        p.learn("kit", "Kit", List.of("Utilisations: 1 / 3", "Vendre: 100 kopecks"), "Infirmerie");
        check(p.sale("kit") == 300, "objet entamé : prix du neuf gardé");
        ItemBase c = new ItemBase(pile.resolveSibling("compare.json"));
        c.learn("sprats", "Sprats", List.of("Achat: 300 kopecks", "Vendre: 150 kopecks"), "Les réserves du Komendant");
        check(c.compare("sprats", "Les réserves du Komendant", true) == null, "un seul marchand connu : pas de comparaison");
        c.learn("sprats", "Sprats", List.of("Achat: 250 kopecks", "Vendre: 90 kopecks"), "Le conteneur de Zhanna");
        var cheaper = c.compare("sprats", "Les réserves du Komendant", true);
        check(cheaper != null && !cheaper.here() && cheaper.trader().equals("Zhanna") && cheaper.price() == 250, "moins cher ailleurs : " + cheaper);
        check(c.compare("sprats", "Les réserves du Komendant", false).here(), "meilleur prix de vente ici");
        check(ItemBase.trader("Infirmerie").equals(ItemBase.trader("Tamara Ivanovna")) && ItemBase.trader("La kassa").equals(ItemBase.trader("Nina Petrovna")), "enseigne et marchand réunis");
        List<String> tab = List.of("\uDB80\uDC4E", "52\u202f278", "", "Ky0ru", "MA PLANQUE", "21 ms", "/100", "100", "Santé", "Au repos", "11.6 / 29 kg", "Charge", "9 sur Hideout");
        check(Bag.status(tab, "Ky0ru").equals(new Bag.Status(52278, 11.6, 29)), "argent et charge lus dans la page TAB : " + Bag.status(tab, "Ky0ru"));
        check(Bag.status(List.of("Ky0ru", "100", "Santé"), "Ky0ru").equals(new Bag.Status(-1, -1, -1)), "page TAB sans argent ni charge : rien d'inventé");
        var raid = fr.hideoutguide.Vitals.parse(List.of("Temps", "RAID", "Le Quartier", "\n", "État", "2", "Effets actifs", "/100", "64", "Santé", "0:57", "Saignement", "Mets un bandage", "/116", "93", "Stamina", "/100", "91", "Eau", "Frissons", "/100", "93", "Nourritu...", "Trouve de la chaleur", "/1000", "0", "Radiations", "0%", "Radioprotection", "%", "10", "Le Gris", "0 °C", "Chaleur", "%", "52", "Froid", "+14%", "Vitesse de fouille", "%", "0", "Chaud", "+2%", "Vitesse de recharge", "10.4 / 29 kg", "Léger", "Prêt", "Radio d'extraction", "9 sur Hideout"));
        check(raid.gauges().size() == 8 && raid.gauges().get(3).name().equals("Nourriture") && raid.gauges().get(6).value() == 52, "jauges du raid : " + raid.gauges());
        var calm = new fr.hideoutguide.Bag.Status(-1, 11.6, 29);
        check(fr.hideoutguide.Vitals.alerts(raid, calm).stream().map(z -> z.name()).toList().equals(List.of("Saignement", "Frissons", "Froid")), "alertes en raid : " + fr.hideoutguide.Vitals.alerts(raid, calm));
        check(fr.hideoutguide.Vitals.alerts(fr.hideoutguide.Vitals.parse(List.of("/100", "98", "Santé", "%", "10", "Froid")), calm).isEmpty(), "aucune alerte quand tout va bien");
        check(fr.hideoutguide.Vitals.alerts(fr.hideoutguide.Vitals.parse(List.of("/100", "14", "Eau")), new fr.hideoutguide.Bag.Status(-1, 29.5, 29)).stream().allMatch(z -> z.urgent()), "eau basse et surcharge urgentes");
        check(raid.effects().equals(List.of(new fr.hideoutguide.Vitals.Effect("Saignement", "0:57", "Mets un bandage"), new fr.hideoutguide.Vitals.Effect("Frissons", "", "Trouve de la chaleur"))), "effets en cours : " + raid.effects());
        check("+14%".equals(raid.stats().get("Vitesse de fouille")) && raid.stats().size() == 4, "stats du raid : " + raid.stats());
        check(fr.hideoutguide.Vitals.menu(List.of("Personnage", "Ky0ru", "Santé max", "100", "Charge maximale", "29 kg", "Vitesse de fouille", "+14%", "Sources au survol", "1/2")).size() == 3, "stats lues dans le menu Personnage");
        check(Mobs.named("Rager (asleep)").equals("rager") && Mobs.named("Gribnik (old woman)").equals("gribnik_baba") && Mobs.named("Cultist (censer)").equals("cultist_censer"), "têtes de mobs retrouvées par leur nom");
        check(fr.hideoutguide.ItemSheet.sheet("Infos\nS'obtient sur\n • Drowner\n sprats", List.of("sprats")) && !fr.hideoutguide.ItemSheet.sheet("Achat: 300 kopecks", List.of("sprats")), "fiche F reconnue");
        check(c.prices("sprats", true).getFirst().trader().equals("Zhanna") && c.prices("sprats", false).getFirst().price() == 150, "fiche : meilleur prix en premier");
        check(Containers.titled("Caisse de ravitaill...Caisse de ravitaill...ToiToiCaisse de ravitaill...", "Caisse de ravitaillement") && !Containers.titled("ToiToiToi · Conteneur sécuri...", "Caisse de ravitaillement") && !Containers.titled("ToiToiToi · Sac de soldat", "Conteneur") && Containers.titled("CaisseCaisseToiToiCaisse", "Caisse"), "titre coupé par le serveur : la caisse larguée est une fouille");
        check(Containers.airdrop("Caisse de ravitaillement") && !Containers.airdrop("Caisse"), "airdrop reconnu");
        check(Containers.safe("Conteneur sécurisé") && !Containers.safe("Conteneur") && Containers.safe("ToiToiToi · Conteneur sécuri...") && !Containers.safe("ToiToiToi · Sac de soldat") && !Containers.safe("ConteneurConteneurToiToiConteneur"), "conteneur sécurisé reconnu");
        check(Bag.weight("Poids\uDB80\uDC4E1.5 kg") == 1.5 && Bag.weight("Weight: 250 g") == 0.25 && Bag.weight("Portée 90 m") == 0, "poids lu sur l'item");
        check(Containers.vehicle("hideout:moskvich_wreck") && Containers.vehicle("hideout:lada_wreck_red_slab") && Containers.vehicle("hideout:tractor_trailer") && !Containers.vehicle("hideout:tool_box") && !Containers.vehicle("hideout:cardboard_box"), "voitures reconnues, pas les petits meubles");
        check(Containers.searchable("hideout:ration_crate") && Containers.searchable("hideout:weapon_crate_2") && Containers.searchable("hideout:tool_box")
                && !Containers.searchable("hideout:cardboard_box") && !Containers.searchable("minecraft:chest") && !Containers.searchable("qore:outline_box") && !Containers.searchable("hideout:mob/body"),
                "conteneurs fouillables reconnus par leur modele");
        check(Containers.car("hideout:moskvich_wreck_loot").equals("Épave de Moskvich") && Containers.car("hideout:volga_taxi_wreck").equals("Épave de taxi Volga"), "nom des épaves");
        check(fr.hideoutguide.Echo.useful("minecraft:block.stone.step", net.minecraft.sounds.SoundSource.PLAYERS) && !fr.hideoutguide.Echo.useful("hideout:amb.hub.canal.loop", net.minecraft.sounds.SoundSource.AMBIENT) && !fr.hideoutguide.Echo.useful("minecraft:block.pointed_dripstone.drip_water", net.minecraft.sounds.SoundSource.BLOCKS), "bruits utiles triés");
        fr.hideoutguide.Silhouette.load("{\"a\":{\"score\":1,\"parts\":{\"q:x\":[1,0,0,2,0,1,0,3,0,0,1,4]}},\"b\":{\"parts\":{\"q:x\":[1]}}}");
        fr.hideoutguide.Silhouette.load("pas du json");
        var place = fr.hideoutguide.Silhouette.matrix(fr.hideoutguide.Silhouette.known.get("a").parts.get("q:x")).transformPosition(new org.joml.Vector3f(1, 1, 1));
        check(place.equals(new org.joml.Vector3f(3, 4, 5)) && !fr.hideoutguide.Silhouette.known.containsKey("b"), "silhouette relue, abîmée ignorée : " + place);
        check(!fr.hideoutguide.Echo.useful("hideout:player.gear_rattle.self", net.minecraft.sounds.SoundSource.PLAYERS) && fr.hideoutguide.Echo.useful("hideout:gribnik.rush.close", net.minecraft.sounds.SoundSource.HOSTILE), "ses propres bruits écartés");
        var a1 = new Containers.Box(); a1.contenus.add(new java.util.TreeMap<>()); a1.contenus.add(new java.util.TreeMap<>(java.util.Map.of("Tissu", 1)));
        var kinds = Containers.kinds(List.of(a1), z -> "Sac");
        check(kinds.getFirst().empty() == 1 && kinds.getFirst().opened() == 2 && kinds.getFirst().items().getFirst().percent() == 50, "fouille vide comptée : " + kinds);
        check(fr.hideoutguide.Hud.crisp(1.25, 2) == 1.5f && fr.hideoutguide.Hud.crisp(0.1, 2) == 0.5f && fr.hideoutguide.Hud.crisp(9, 3) == 3f && fr.hideoutguide.Hud.crisp(0.1, 1) == 1f, "taille du texte toujours nette");
        int[] spot = fr.hideoutguide.Hud.save(1280 - 112, 300, 107, 60, 1280, 720);
        check(java.util.Arrays.equals(fr.hideoutguide.Hud.at(spot, 107, 60, 1280, 720), new int[]{1168, 300}) && fr.hideoutguide.Hud.at(spot, 107, 60, 640, 360)[0] == 528, "place gardée depuis le bord droit quand l'échelle change");
        check(fr.hideoutguide.Hud.at(new int[]{0, 0, 900, -50}, 100, 50, 640, 360)[0] == 540 && fr.hideoutguide.Hud.at(new int[]{0, 0, 900, -50}, 100, 50, 640, 360)[1] == 0, "jamais hors de l'écran");
        check(fr.hideoutguide.HudScreen.snap(8, 100, 640, List.of(), 0)[0] == 5 && fr.hideoutguide.HudScreen.snap(272, 100, 640, List.of(), 0)[0] == 270 && fr.hideoutguide.HudScreen.snap(120, 100, 640, List.of(new int[]{5, 5, 112, 150}), 0)[0] == 119 && fr.hideoutguide.HudScreen.snap(200, 100, 640, List.of(), 0)[1] == -1, "aimant : bord, milieu, voisin, et rien au loin");
        var cross = net.minecraft.network.chat.Style.EMPTY.withFont(new net.minecraft.network.chat.FontDescription.Resource(net.minecraft.resources.Identifier.parse("qore:ui_crosshair")));
        var bar = net.minecraft.network.chat.Component.empty().append(net.minecraft.network.chat.Component.literal("[F").withStyle(cross)).append(net.minecraft.network.chat.Component.literal("Clés de voiture ou pied-de-biche").withStyle(cross)).append("100/100");
        check(fr.hideoutguide.Locks.prompt(bar).equals("Clés de voiture ou pied-de-biche") && fr.hideoutguide.Locks.prompt(net.minecraft.network.chat.Component.literal("Saignement : utilise un bandage")).isEmpty(), "consigne du viseur lue : " + fr.hideoutguide.Locks.prompt(bar));
        check(fr.hideoutguide.Locks.locked("Clés de voiture ou pied-de-biche") && fr.hideoutguide.Locks.locked("Clé rouillée") && fr.hideoutguide.Locks.locked("Bloquée par la peinture") && fr.hideoutguide.Locks.locked("Car keys or crowbar") && !fr.hideoutguide.Locks.locked("Fouiller") && !fr.hideoutguide.Locks.locked("Fouiller l'arrière") && !fr.hideoutguide.Locks.locked("Donner les matériaux"), "serrure reconnue, fouille ignorée");
        check(fr.hideoutguide.Locks.refusal("Verrouillée : sa clé, ou un pied-de-biche et beaucoup de bruit.") && !fr.hideoutguide.Locks.refusal("Tu as acheté 1x Clé de coffre pour 6 700 kopecks"), "message de serrure, pas un achat");
        check(fr.hideoutguide.Locks.icon("Clés de voiture ou pied-de-biche").equals("hideout:car_keys") && fr.hideoutguide.Locks.icon("Verrouillée : sa clé").equals("hideout:crate_key_bag") && fr.hideoutguide.Locks.icon("Pied-de-biche").equals("hideout:crowbar") && fr.hideoutguide.Locks.icon("Bloquée par la peinture").isEmpty(), "logo selon ce qu'il faut");
        var known = new java.util.ArrayList<fr.hideoutguide.Locks.Lock>(); var lockRaid = new java.util.ArrayList<fr.hideoutguide.Locks.Lock>();
        java.util.function.Function<int[], fr.hideoutguide.Locks.Lock> lock = at0 -> { var lk = new fr.hideoutguide.Locks.Lock(); lk.x = at0[0]; lk.y = at0[1]; lk.z = at0[2]; lk.consigne = "Clé"; return lk; };
        fr.hideoutguide.Locks.merge(known, lockRaid, lock.apply(new int[]{10, 64, 10})); fr.hideoutguide.Locks.merge(known, lockRaid, lock.apply(new int[]{11, 65, 10})); fr.hideoutguide.Locks.merge(known, lockRaid, lock.apply(new int[]{10, 68, 10}));
        check(known.size() == 2 && known.getFirst().raids == 1, "même porte une seule fois, étage à part");
        lockRaid.clear(); fr.hideoutguide.Locks.merge(known, lockRaid, lock.apply(new int[]{10, 64, 10}));
        check(known.getFirst().raids == 2, "un raid de plus");
        check(fr.hideoutguide.MenuTags.offer("\uE001 Achat: 14 000 kopecks") && fr.hideoutguide.MenuTags.offer("En échange :") && fr.hideoutguide.MenuTags.offer("Buy: 300 kopecks") && !fr.hideoutguide.MenuTags.offer("Vendre: 25 kopecks") && !fr.hideoutguide.MenuTags.offer("Stock journalier: 0"), "achetable ou seulement repris");
        check(fr.hideoutguide.Vitals.parse(List.of("/100", "100", "Santé", "/1000", "0", "Radiations", "%", "0", "Le Gris", "%", "0", "Froid", "%", "0", "Chaud")).shown().stream().map(x -> x.name()).toList().equals(List.of("Santé", "Radiations", "Le Gris")), "Gris et radiation affichés à 0");
        if (failures > 0) System.exit(1);
    }
}
