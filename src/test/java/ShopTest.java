import com.google.gson.*;
import com.mojang.serialization.JsonOps;
import fr.hideoutguide.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.dialog.Dialog;
import java.nio.file.*;
import java.util.List;

/** Lit la vraie capture du Komendant (sans le pack du serveur : les libellés traduits restent des clés). */
public class ShopTest {
    static void check(boolean ok, String what) { if (!ok) throw new AssertionError("absent : " + what); System.out.println("ok  " + what); }
    public static void main(String[] a) throws Exception {
        try {
            SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
            var json = JsonParser.parseString(Files.readString(Path.of("src/test/resources/shop-komendant.json"))).getAsJsonObject().get("dialogue");
            Dialog d = Dialog.DIRECT_CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
            selling(d);
            var stacks = DialogCapture.items(d);
            check(stacks.size() == 54, "54 items trouvés dans le vrai shop : " + stacks.size());
            Path dir = Files.createTempDirectory("base");
            ItemBase b = new ItemBase(dir.resolve("base.json"));
            for (var s : stacks) b.learn(s.id(), s.name(), s.lore().stream().map(l -> l.replace("qore.kopeks", "kopecks")).toList(), "Komendant");
            int priced = 0; for (var s : stacks) { var o = b.get(s.id()).marchands.get("Komendant"); if (o != null && o.achat != null) priced++; }
            check(priced == 54, "prix d'achat des 54 items : " + priced);
            var v = b.get("army_vest").marchands.get("Komendant");
            check(v.achat == 14000 && v.vente == 7000 && v.troc.size() == 2 && v.troc.get(0).startsWith("1× ") && !v.troc.get(0).contains("("), "Gilet 6B5 : achat, vente et troc " + v.troc + " " + v.achat + "/" + v.vente);
            String p = "\uDB80\uDC4E";
            List<String> lore = List.of(p + "FIR" + p + "ARME" + p, "Dégâts" + p + "20-30", "Durabilité" + p + "250 / 250", "Poids" + p + "1.5 kg", "", "Chaque problème ressemble", "", "Valeur : 150 kopecks");
            check(b.learn("hammer", "Marteau", lore, null) == 2 && b.learn("hammer", "Marteau", lore, null) == 0, "marteau ajouté une seule fois");
            var h = b.get("hammer");
            check(h.type.equals("ARME") && h.valeur == 150 && h.stats.toString().equals("{Dégâts=20-30, Durabilité=250, Poids=1.5 kg}"), "stats du marteau : " + h.stats);
            b.learn("army_vest", "Gilet", List.of("Vendre : 9 000 kopecks"), "Medic"); b.learn("army_vest", "Gilet", List.of("Achat : 12 000 kopecks"), "Fixer");
            List<String> t = b.trade("army_vest");
            check(t.get(0).equals("Vendre : 9 000 · Medic") && t.get(1).equals("Vendre : 7 000 · Komendant") && t.get(2).equals("Acheter : 12 000 · Fixer") && t.get(3).equals("Acheter : 14 000 · Komendant") && t.get(4).startsWith("Troc : 1× "), "meilleur vendeur en premier : " + t);
            check(b.trade("inconnu").equals(List.of("Vente : aucun prix connu (3 vendeurs analysés)", "Achat : pas proposé, à looter (3 vendeurs analysés)")), "item absent des vendeurs : " + b.trade("inconnu"));
            b.save(); ItemBase c = new ItemBase(dir.resolve("base.json")); c.load();
            check(c.size() == 55 && c.get("hammer").valeur == 150, "base relue depuis le disque");
            System.exit(0);
        } catch (Throwable t) { t.printStackTrace(System.out); System.exit(1); }
    }

    private static net.minecraft.network.chat.ClickEvent click(String s) {
        var tag = new net.minecraft.nbt.CompoundTag();
        tag.putString("menu_element", s);
        return new net.minecraft.network.chat.ClickEvent.Custom(net.minecraft.resources.Identifier.parse("minemenu:menu"), java.util.Optional.of(tag));
    }

    private static void sure(boolean ok, String what) {
        System.out.println((ok ? "ok   " : "ECHEC ") + what);
        if (!ok) throw new AssertionError(what);
    }

    /** Vente chez un marchand : boutons lus dans un vrai menu, puis déroulé et arrêts. */
    private static void selling(Dialog d) {
        var real = fr.hideoutguide.Selling.read(d);
        System.out.println("vente : " + real.items().size() + " items, choisi " + real.chosen() + ", onglet " + real.mine() + ", vendre " + real.sell() + ", suite " + real.next());
        sure(real.items().size() > 20 && real.mine() != null && real.sell() != null && real.next() != null, "boutons du marchand trouvés");
        // Mêmes numéros que lors d'une vraie vente faite à la main : onglet 2, « Tout vendre » 59.
        sure(real.mine().toString().contains("\"ui:2\"") && real.sell().toString().contains("\"ui:59\"") && real.next().toString().contains("\"ui:0\""), "numéros des boutons");
        sure(!real.mine().equals(real.sell()) && !real.items().containsValue(real.sell()) && !real.items().containsValue(real.mine()) && !real.items().containsValue(real.next()), "boutons tous différents");

        var a = new fr.hideoutguide.Selling.Item("a", "Chiffons", 2);
        var b = new fr.hideoutguide.Selling.Item("b", "Pile", 1);
        net.minecraft.network.chat.ClickEvent tab = click("onglet"), sell = click("vendre"), ca = click("a"), cb = click("b");
        var both = new java.util.HashMap<String, net.minecraft.network.chat.ClickEvent>(java.util.Map.of("a", ca, "b", cb, "z", click("z")));
        java.util.function.BiFunction<java.util.Map<String, net.minecraft.network.chat.ClickEvent>, String, fr.hideoutguide.Selling.View> menu = (m, n) -> new fr.hideoutguide.Selling.View(m, java.util.List.of(fr.hideoutguide.GuideData.normalize(n)), tab, sell, null);
        var r = new fr.hideoutguide.Selling(java.util.List.of(a, b));
        sure(r.step(menu.apply(both, "Autre"), 1000, i -> 1) == tab, "ouvre d'abord Tes objets");
        sure(r.step(menu.apply(both, "Autre"), 2000, i -> 1) == null, "attend la réponse du serveur");
        r.refreshed();
        sure(r.step(menu.apply(both, "Autre"), 2100, i -> 1) == ca, "choisit le premier item");
        r.refreshed();
        sure(r.step(menu.apply(both, "Chiffons"), 2200, i -> 1) == null, "laisse un délai entre deux clics");
        sure(r.step(menu.apply(both, "Chiffons"), 2600, i -> 2) == sell, "vend l'item affiché");
        r.refreshed();
        sure(r.step(menu.apply(both, "Chiffons"), 3100, i -> 0) == null, "attend le message de vente");
        r.message("Tu as vendu 2x Chiffons pour 1 400 kopecks");
        both.remove("a");
        sure(r.step(menu.apply(both, "Pile"), 3200, i -> 1) == cb && r.sold() == 1 && r.earned() == 1400, "passe au suivant et compte le gain");
        r.refreshed();
        sure(r.step(menu.apply(both, "Autre"), 3700, i -> 1) == null && r.over() && r.problem() != null, "s'arrête si un autre item est affiché");

        r = new fr.hideoutguide.Selling(java.util.List.of(b));
        r.step(menu.apply(both, "Pile"), 1000, i -> 1);
        r.refreshed();
        r.step(menu.apply(both, "Pile"), 1500, i -> 1);
        r.refreshed();
        sure(r.step(menu.apply(both, "Pile"), 2000, i -> 3) == null && r.over(), "s'arrête si la quantité a augmenté");
        r = new fr.hideoutguide.Selling(java.util.List.of(b));
        r.step(menu.apply(both, "Pile"), 1000, i -> 1);
        sure(r.step(menu.apply(both, "Pile"), 6000, i -> 1) == null && r.over() && r.left().size() == 1, "s'arrête sans réponse du serveur");
        r = new fr.hideoutguide.Selling(java.util.List.of(a));
        r.step(menu.apply(both, "Pile"), 1000, i -> 1);
        r.refreshed();
        sure(r.step(menu.apply(both, "Pile"), 1500, i -> 1) == null && r.over() && r.problem() == null && r.left().size() == 1, "laisse ce que le marchand ne reprend pas");

        sure(fr.hideoutguide.SellScreen.arrow(0, 5, 0).equals("↑") && fr.hideoutguide.SellScreen.arrow(-5, 0, 0).equals("→") && fr.hideoutguide.SellScreen.arrow(0, -5, 0).equals("↓") && fr.hideoutguide.SellScreen.arrow(0, 5, 90).equals("←") && fr.hideoutguide.SellScreen.arrow(0, 5, 720).equals("↑"), "flèche vers le marchand");
        try {
            var file = java.nio.file.Files.createTempFile("base", ".json");
            java.nio.file.Files.writeString(file, "{\"tape\":{\"nom\":\"Ruban adhésif\",\"stats\":{},\"marchands\":{\"Ruban adhésif\":{\"vente\":9},\"Dépôt\":{\"vente\":5}}}}");
            var base = new fr.hideoutguide.ItemBase(file);
            base.load();
            sure(base.prices("tape", false).size() == 1 && base.sale("tape") == 5, "un item n'est jamais un marchand");
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
        sure(fr.hideoutguide.Selling.kit(java.util.List.of("\uDB80\uDC4B KIT  ARME ", "Dégâts 30-45")) && !fr.hideoutguide.Selling.kit(java.util.List.of("FIR  CONSOMMABLE", "Kit de soin")), "badge KIT reconnu");
    }
}
