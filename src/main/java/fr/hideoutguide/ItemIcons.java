package fr.hideoutguide;

import fr.hideoutguide.mixin.LanguageAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.locale.Language;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Noms et icônes des items du serveur, lus dans son pack de ressources. */
final class ItemIcons {
    private static Language from;
    private static final Map<String, List<String>> IDS = new HashMap<>();
    private static final Map<String, ItemStack> ICONS = new HashMap<>();
    private static final java.util.Set<String> NAMES = new java.util.TreeSet<>();

    private ItemIcons() {}

    /** Items dont l'image ne porte pas le même nom que leur texte : relevés sur de vrais exemplaires. */
    private static final Map<String, String> SEEN = new java.util.TreeMap<>();
    private static java.nio.file.Path file;

    static void load(java.nio.file.Path dir, String bundled) throws java.io.IOException {
        var type = new com.google.gson.reflect.TypeToken<Map<String, String>>() {}.getType();
        var gson = new com.google.gson.Gson();
        file = dir.resolve("images.json");
        Map<String, String> all = new HashMap<>(gson.fromJson(bundled, type));
        if (java.nio.file.Files.exists(file)) all.putAll(gson.fromJson(java.nio.file.Files.readString(file), type));
        SEEN.putAll(all);
    }

    /** Retient l'image d'un item que son nom ne permet pas de trouver. */
    static void saw(String name, ItemStack stack) {
        var model = stack.get(DataComponents.ITEM_MODEL);
        if (file == null || model == null || !model.getNamespace().matches("hideout|qore") || !known(name) || SEEN.containsKey(name) || !find(name).isEmpty()) return;
        SEEN.put(name, model.toString());
        ICONS.remove(GuideData.normalize(name));
        try {
            java.nio.file.Files.writeString(file, new com.google.gson.GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(SEEN));
        } catch (java.io.IOException e) {
            org.slf4j.LoggerFactory.getLogger("hideoutguide").error("images.json impossible à écrire", e);
        }
    }

    private static void refresh() {
        Language language = Language.getInstance();
        if (language == from || !(language instanceof LanguageAccessor a)) return;
        IDS.clear();
        ICONS.clear();
        NAMES.clear();
        a.hideoutguide$storage().forEach((k, v) -> {
            if (k.startsWith("qore.items.") && k.endsWith(".name")) {
                NAMES.add(GuideData.clean(v));
                IDS.computeIfAbsent(GuideData.normalize(v), n -> new ArrayList<>()).add(k.substring(11, k.length() - 5));
            }
        });
        from = language;
    }

    /** Noms affichés de tous les items du serveur ; vide tant que son pack n'est pas chargé. */
    static java.util.Set<String> names() {
        refresh();
        return NAMES;
    }

    static boolean known(String name) {
        refresh();
        return IDS.containsKey(GuideData.normalize(name));
    }

    /** Identifiant d'un item du serveur d'après son nom affiché, null s'il est inconnu. */
    static String id(String name) {
        ItemStack icon = find(name);
        var model = icon.isEmpty() ? null : icon.get(DataComponents.ITEM_MODEL);
        if (model != null) return model.getPath();
        List<String> ids = IDS.get(GuideData.normalize(name));
        return ids == null ? null : ids.getFirst();
    }

    /** Tous les identifiants qui portent ce nom : le serveur et son API n'emploient pas toujours le même. */
    static List<String> ids(String name) {
        refresh();
        return IDS.getOrDefault(GuideData.normalize(name), List.of());
    }

    /** Icône d'un item d'après son nom affiché ; pile vide s'il n'en a pas. */
    static ItemStack find(String name) {
        refresh();
        return ICONS.computeIfAbsent(GuideData.normalize(name), key -> {
            var resources = Minecraft.getInstance().getResourceManager();
            // Deux items peuvent porter le même nom (« Jerrycan » en anglais) : celui des menus du serveur passe devant.
            List<String> ids = new ArrayList<>(IDS.getOrDefault(key, List.of()));
            ids.sort(Comparator.comparing(id -> resources.getResource(
                    Identifier.fromNamespaceAndPath("hideout", "textures/item/sprites/hideout/" + id + ".png")).isEmpty()));
            for (String space : List.of("hideout", "qore")) {
                for (String id : ids) {
                    if (resources.getResource(Identifier.fromNamespaceAndPath(space, "items/" + id + ".json")).isEmpty()) continue;
                    ItemStack icon = new ItemStack(Items.PAPER);
                    icon.set(DataComponents.ITEM_MODEL, Identifier.fromNamespaceAndPath(space, id));
                    return icon;
                }
            }
            String model = SEEN.get(name);
            if (model == null) return ItemStack.EMPTY;
            ItemStack icon = new ItemStack(Items.PAPER);
            icon.set(DataComponents.ITEM_MODEL, Identifier.parse(model));
            return icon;
        });
    }
}
