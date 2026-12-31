package fr.hideoutguide;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.dialog.Dialog;
import net.minecraft.server.dialog.body.PlainMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/** Recettes du menu « Artisanat » : livrées avec le mod, complétées dès que le joueur ouvre la page. */
public final class Recipes {
    private static final Logger LOG = LoggerFactory.getLogger("hideoutguide");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    /** Une fabrication : combien on en obtient, et avec quoi (identifiant d'item -> quantité). */
    public record Craft(int n, TreeMap<String, Integer> avec) {}

    /** Un morceau du menu : un item (id rempli), un texte, ou une séparation (les deux à null). */
    public record Token(String id, int count, String text) {}

    private static Path file;
    private static TreeMap<String, List<Craft>> all = new TreeMap<>(), learned = new TreeMap<>();

    private Recipes() {}

    /**
     * Une ligne montre les ingrédients, puis le résultat suivi de son nom écrit.
     * Le nom doit être celui du dernier item : une liste d'achat ou un coffre n'est donc jamais pris pour une recette.
     */
    public static Map<String, List<Craft>> read(List<Token> tokens) {
        Map<String, List<Craft>> out = new TreeMap<>();
        // Chez un marchand, l'item choisi est écrit à côté de la grille : il peut suivre sa propre icône.
        if (tokens.stream().anyMatch(t -> t.id == null && t.text != null && shop(t.text))) return out;
        List<Token> row = new ArrayList<>();
        for (Token t : tokens) {
            if (t.id != null) {
                if (row.isEmpty() || !row.getLast().id.equals(t.id)) row.add(t);
                continue;
            }
            if (t.text == null) {
                row.clear();
                continue;
            }
            String text = GuideData.normalize(t.text);
            if (row.size() < 2 || text.length() < 2 || !text.equals(GuideData.normalize(row.getLast().text))) continue;
            TreeMap<String, Integer> with = new TreeMap<>();
            for (Token i : row.subList(0, row.size() - 1)) with.merge(i.id, i.count, Integer::sum);
            if (with.size() <= MOST) add(out, row.getLast().id, new Craft(row.getLast().count, with));
            row.clear();
        }
        return out;
    }

    /** Aucune recette du serveur ne demande autant d'ingrédients différents : au-delà, c'est une grille d'items. */
    private static final int MOST = 6;

    private static boolean shop(String text) {
        return text.matches("(?is).*(kope[ck]|\\b(achat|vendre|offres|buy|sell|offers)\\b).*");
    }

    /** Les mêmes ingrédients : la recette a changé de quantités, la nouvelle remplace l'ancienne. */
    private static boolean add(Map<String, List<Craft>> to, String id, Craft c) {
        List<Craft> l = to.computeIfAbsent(id, k -> new ArrayList<>());
        if (l.contains(c)) return false;
        l.removeIf(o -> o.avec.keySet().equals(c.avec.keySet()));
        l.add(c);
        return true;
    }

    private static List<Token> tokens(Dialog dialog) {
        List<Token> out = new ArrayList<>();
        for (var body : dialog.common().body()) {
            if (!(body instanceof PlainMessage p)) continue;
            p.contents().visit((style, s) -> {
                if (style.getHoverEvent() instanceof HoverEvent.ShowItem show) {
                    var parts = show.item().components();
                    var custom = parts.get(DataComponentMap.EMPTY, DataComponents.CUSTOM_DATA);
                    var name = parts.get(DataComponentMap.EMPTY, DataComponents.CUSTOM_NAME);
                    String id = custom == null ? "" : custom.copyTag().getStringOr("qitems:id", "");
                    out.add(id.isEmpty() || name == null ? new Token(null, 0, null) : new Token(id, show.item().count(), name.getString()));
                } else if (GuideData.normalize(s).length() >= 2) out.add(new Token(null, 0, s));
                return Optional.empty();
            }, Style.EMPTY);
        }
        return out;
    }

    static void load(Path dir, String bundled) throws IOException {
        file = dir.resolve("recettes.json");
        all = parse(bundled);
        if (Files.notExists(file)) return;
        learned = parse(Files.readString(file));
        learned.forEach((id, l) -> l.forEach(c -> add(all, id, c)));
    }

    public static TreeMap<String, List<Craft>> parse(String json) throws IOException {
        try {
            TreeMap<String, List<Craft>> m = GSON.fromJson(json, new TypeToken<TreeMap<String, ArrayList<Craft>>>() {}.getType());
            if (m == null) return new TreeMap<>();
            // Une version précédente a pu noter la grille d'un marchand comme une recette.
            m.values().forEach(l -> l.removeIf(c -> c == null || c.avec == null || c.avec.size() > MOST));
            m.values().removeIf(List::isEmpty);
            return m;
        } catch (JsonParseException e) {
            throw new IOException("recettes.json invalide : " + e.getMessage(), e);
        }
    }

    static void opened(Dialog dialog) {
        try {
            boolean fresh = false;
            for (var e : read(tokens(dialog)).entrySet()) for (Craft c : e.getValue()) {
                if (!add(all, e.getKey(), c)) continue;
                add(learned, e.getKey(), c);
                fresh = true;
                LOG.info("Recette de {} : {}", e.getKey(), c);
            }
            if (!fresh) return;
            Path tmp = file.resolveSibling("recettes.json.tmp");
            Files.writeString(tmp, GSON.toJson(learned));
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException e) {
            LOG.error("Lecture des recettes impossible", e);
        }
    }

    static int size() {
        return all.size();
    }

    private static String name(String id) {
        return GuideData.clean(Language.getInstance().getOrDefault("qore.items." + id + ".name", id));
    }

    private static String amount(int n, String id) {
        return (n > 1 ? n + "× " : "") + name(id);
    }

    static String with(Craft c) {
        return String.join(" + ", c.avec.entrySet().stream().map(e -> amount(e.getValue(), e.getKey())).toList());
    }

    /** Façons de fabriquer cet item : « 2× Fil emmêlé ». */
    static List<String> made(List<String> ids) {
        List<String> out = new ArrayList<>();
        for (String id : ids) for (Craft c : all.getOrDefault(id, List.of())) out.add(with(c) + (c.n > 1 ? " → ×" + c.n : ""));
        return out;
    }

    /** Ce que cet item sert à fabriquer : « Bandage (Serviette + Savon) ». */
    static List<String> uses(List<String> ids) {
        List<String> out = new ArrayList<>();
        for (var e : all.entrySet()) for (Craft c : e.getValue()) if (ids.stream().anyMatch(c.avec::containsKey)) out.add(amount(c.n, e.getKey()) + " (" + with(c) + ")");
        return out;
    }

    /** Version courte pour l'infobulle : « 2 → Paracorde ». */
    static List<String> brief(List<String> ids) {
        List<String> out = new ArrayList<>();
        for (var e : all.entrySet()) for (Craft c : e.getValue()) for (String id : ids) if (c.avec.containsKey(id)) {
            out.add(c.avec.get(id) + " → " + amount(c.n, e.getKey()));
            break;
        }
        return out;
    }

    static boolean used(List<String> ids) {
        return all.values().stream().flatMap(List::stream).anyMatch(c -> ids.stream().anyMatch(c.avec::containsKey));
    }
}
