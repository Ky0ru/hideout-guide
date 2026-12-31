import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import fr.hideoutguide.ItemBase;
import fr.hideoutguide.QoreApi;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.TreeMap;

/** Met à jour la base commune : ce que le jeu a relevé, puis les prix de l'API seulement avec l'argument « api ». */
public class Publier {
    public static void main(String[] a) throws Exception {
        Path config = Path.of(a[0]), out = Path.of(a[1]);
        Gson gson = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
        var type = new TypeToken<TreeMap<String, ItemBase.Item>>() {}.getType();
        TreeMap<String, ItemBase.Item> all = gson.fromJson(Files.readString(out.resolve("base.json")), type);
        if (Files.exists(config.resolve("base.json"))) {
            TreeMap<String, ItemBase.Item> mine = gson.fromJson(Files.readString(config.resolve("base.json")), type);
            mine.forEach((id, item) -> all.merge(id, item, (old, now) -> {
                old.marchands.forEach(now.marchands::putIfAbsent);
                return now;
            }));
        }
        Files.writeString(out.resolve("base.json"), gson.toJson(all));
        System.out.println(all.size() + " items relevés en jeu");
        // Coûts des améliorations seulement : la progression et les dépôts du joueur ne sortent jamais de son dossier.
        var levels = new TypeToken<TreeMap<String, TreeMap<Integer, com.google.gson.JsonObject>>>() {}.getType();
        Path sites = out.resolve("chantiers.json");
        TreeMap<String, TreeMap<Integer, com.google.gson.JsonObject>> costs = Files.exists(sites) ? gson.fromJson(Files.readString(sites), levels) : new TreeMap<>();
        if (Files.exists(config.resolve("chantiers.json"))) {
            TreeMap<String, TreeMap<Integer, com.google.gson.JsonObject>> mine = gson.fromJson(Files.readString(config.resolve("chantiers.json")), levels);
            mine.forEach((name, l) -> costs.computeIfAbsent(name, k -> new TreeMap<>()).putAll(l));
        }
        Files.writeString(sites, gson.toJson(costs));
        System.out.println(costs.size() + " modules relevés en jeu");
        if (a.length < 3 || !a[2].equals("api")) return;
        QoreApi api = new QoreApi(config);
        if (!api.hasKey()) {
            System.out.println("Pas de clé API : prix officiels non mis à jour.");
            return;
        }
        for (String locale : new String[]{"en", "fr"}) {
            QoreApi.Data d = api.refresh(new QoreApi.Data(), locale, true);
            Files.writeString(out.resolve(locale + ".json"), gson.toJson(d));
            System.out.println(locale + " : " + d.vendeurs.size() + " items vendus, " + d.marche.size() + " au marché, " + d.butins.size() + " lâchés par des créatures");
        }
    }
}
