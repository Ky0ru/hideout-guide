package fr.hideoutguide;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.locale.Language;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;

/** Note, sans les afficher, les endroits fouillés en raid. Enregistrés dans conteneurs.json, sur le PC du joueur. */
public final class Containers {
    private static final Logger LOG = LoggerFactory.getLogger("hideoutguide");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    /** Forcer une serrure prend du temps avant que le contenu ne s'ouvre. */
    private static final long DELAY = 30_000;

    public static final class Box {
        public int carte, x, y, z;
        /** Titre du menu, identifiant du décor visé et type de bloc ou d'entité. */
        public String titre = "", modele = "", type = "";
        /** Nom du mob ou du joueur dont c'est le corps. */
        public String nom = "";
        /** Corps d'un mob ou d'un joueur : à écarter de la liste des coffres. */
        public boolean corps;
        /** Nombre de raids où il a été ouvert ici : un vrai coffre revient, un corps non. */
        public int raids = 1;
        public long dernier;
        /** Contenu à chaque fouille, une par raid. */
        public List<Map<String, Integer>> contenus = new ArrayList<>();
        /** Repere en se baladant, pas encore ouvert : position connue, contenu inconnu. */
        public boolean repere;
    }

    /** Part des fouilles où l'item était présent. */
    public record Rate(String item, int hits, int percent) {}

    public record Kind(String name, int opened, int places, int empty, List<Rate> items, String model) {}

    /** Fouille en cours : premier contenu vu dans chaque case, sans ce que le joueur y dépose. */
    private static Box open;
    private static Run.Moment moment;
    private static long closedAt;
    private static final Map<Integer, ItemStack> slots = new HashMap<>();
    private static Map<String, Integer> held = new HashMap<>();

    private static Path file;
    private static List<Box> boxes = new ArrayList<>(), bundled = List.of();
    private static final List<Box> pending = new ArrayList<>();
    private static final List<Box> opened = new ArrayList<>();
    private static Box target;
    private static Vec3 targetAt;
    private static long usedAt;
    private static Screen last;

    private Containers() {}

    static void init(Path config) {
        file = config.resolve("conteneurs.json");
        try {
            if (Files.exists(file)) {
                List<Box> l = GSON.fromJson(Files.readString(file), new TypeToken<ArrayList<Box>>() {}.getType());
                if (l != null) boxes = l;
                dedupe(boxes);
            }
        } catch (IOException | JsonParseException e) {
            LOG.error("conteneurs.json illisible", e);
        }
    }

    /** Mob, joueur ou airdrop : il change de place, l'endroit de son corps ne dit rien du lieu. */
    public static boolean moving(Box b) {
        return b.corps || b.modele.contains("skin_figure") || airdrop(b.titre);
    }

    /** Coffres connus, sans les corps. */
    static long count() {
        return all().stream().filter(b -> !moving(b)).count();
    }

    static void reset() {
        opened.clear();
        pending.clear();
        target = open = null;
        moment = null;
        fresh = false;
        slots.clear();
    }

    /** Fouille qui vient d'être refermée : c'est là que le joueur a pris ses nouveaux items. */
    static Run.Moment justClosed() {
        if (!fresh) return null;
        // Le joueur a pu passer par son inventaire entre-temps : le premier relevé sans menu compte toujours.
        if (System.currentTimeMillis() - closedAt > 1500) fresh = false;
        return moment;
    }

    private static boolean fresh;

    /** Clic droit ou touche d'interaction du serveur : retient ce que vise le joueur, au cas où un inventaire s'ouvrirait. */
    public static void used(Minecraft mc) {
        target = null;
        HitResult hit = mc.hitResult;
        if (mc.player != null && mc.level != null && GuideMap.active() && !(hit instanceof EntityHitResult)) {
            Entity decor = aimed(mc);
            if (decor != null) {
                Box b = new Box();
                BlockPos at = decor.blockPosition();
                b.x = at.getX();
                b.y = at.getY();
                b.z = at.getZ();
                b.type = "decor";
                b.modele = decorOf(decor);
                b.corps = corpse(b.modele);
                target = b;
                targetAt = decor.position();
                usedAt = System.currentTimeMillis();
                return;
            }
        }
        if (mc.player == null || mc.level == null || hit == null || !GuideMap.active()) return;
        Box b = new Box();
        BlockPos at;
        if (hit instanceof EntityHitResult e) {
            Entity entity = e.getEntity();
            at = entity.blockPosition();
            targetAt = entity.position();
            b.type = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString();
            b.corps = entity instanceof LivingEntity;
            if (b.corps || entity.hasCustomName()) b.nom = Run.name(entity);
        } else if (hit instanceof BlockHitResult e && hit.getType() == HitResult.Type.BLOCK) {
            at = e.getBlockPos();
            targetAt = Vec3.atCenterOf(at);
            b.type = BuiltInRegistries.BLOCK.getKey(mc.level.getBlockState(at).getBlock()).toString();
        } else return;
        b.x = at.getX();
        b.y = at.getY();
        b.z = at.getZ();
        b.modele = model(mc, targetAt);
        b.corps |= corpse(b.modele);
        target = b;
        usedAt = System.currentTimeMillis();
    }

    /** Ce que le joueur a sous le viseur, à portée de main ; null s'il ne vise rien. */
    static BlockPos looking(Minecraft mc) {
        HitResult hit = mc.hitResult;
        if (hit instanceof EntityHitResult e) return e.getEntity().blockPosition();
        Entity decor = aimed(mc);
        if (decor != null) return decor.blockPosition();
        return hit instanceof BlockHitResult b && hit.getType() == HitResult.Type.BLOCK ? b.getBlockPos() : null;
    }

    private static String decorOf(Entity e) {
        if (!(e instanceof Display.ItemDisplay i) || i.itemRenderState() == null) return "";
        var model = i.itemRenderState().itemStack().get(DataComponents.ITEM_MODEL);
        return model == null ? "" : model.toString();
    }

    /** Meuble que regarde le joueur : le serveur le dessine avec un item affiché, sans vraie entité à viser. */
    private static Entity aimed(Minecraft mc) {
        Vec3 eye = mc.player.getEyePosition(), look = mc.player.getViewVector(1);
        Entity best = null;
        // Une voiture se fouille de loin de son centre : la tolérance suit la taille du décor.
        double near = 1;
        for (Entity e : mc.level.entitiesForRendering()) {
            String model = decorOf(e);
            boolean big = vehicle(model);
            if (e.distanceTo(mc.player) > (big ? 8 : 6) || !furniture(model)) continue;
            Vec3 to = e.position().add(0, big ? 0.8 : 0.4, 0).subtract(eye);
            double along = to.dot(look);
            if (along < (big ? -1 : 0) || along > (big ? 7 : 5)) continue;
            // Un petit meuble bien visé passe avant la voiture d'à côté.
            double off = to.subtract(look.scale(along)).length() / (big ? 3.2 : 1.1);
            if (off >= near) continue;
            near = off;
            best = e;
        }
        return best;
    }

    /** Épave ou engin : assez grand pour qu'on en fouille un bout loin de son centre. */
    public static boolean vehicle(String model) {
        return model.matches("hideout:.*(_wreck|tractor|trailer|combine|_car|_bus|truck|_van)(_.*)?");
    }

    /** Écarte les pièces de personnages et les repères invisibles du serveur. */
    public static boolean furniture(String model) {
        return !model.isEmpty() && !model.startsWith("qore:") && !model.startsWith("minecraft:") && !model.contains("/");
    }

    /** Modeles de decor fouillables connus, en secours quand le pack de langue du serveur n'est pas charge. */
    private static final java.util.Set<String> SEARCHABLE = java.util.Set.of(
            "cash_register", "duffel_bag", "filing_cabinet", "floor_stash", "hoarder_nest", "kitchen_cupboard",
            "locker_dented", "mailboxes_wall", "medical_cabinet", "nightstand", "pc_tower", "ration_crate",
            "sideboard", "tool_box", "trash_bin", "uaz_van", "wall_unit", "weapon_crate");

    /** Un decor est fouillable si le serveur l'annonce (cle de langue (searchable)), s'il est connu, ou si le joueur en a deja ouvert un. */
    public static boolean searchable(String model) {
        if (!model.startsWith("hideout:") || !furniture(model)) return false;
        String base = model.substring("hideout:".length()).replaceAll("_[0-9]+$", "");
        if (SEARCHABLE.contains(base)) return true;
        String key = "qore.items." + base + "_loot.name";
        if (Language.getInstance().has(key) && Language.getInstance().getOrDefault(key).matches(".*\\((searchable|fouillable)\\).*")) return true;
        for (Box b : all()) if (!b.contenus.isEmpty() && !moving(b) && b.modele.equals(model)) return true;
        return false;
    }

    private static int spotTick;

    /** En se baladant, repertorie tout seul les conteneurs fouillables autour du joueur, sans les ouvrir. */
    static void spot(Minecraft mc) {
        if (mc.level == null || mc.player == null || GuideMap.atlas.current() == null) return;
        if (spotTick++ % 20 != 0) return;
        int map = GuideMap.atlas.current().id;
        boolean added = false;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof Display.ItemDisplay) || e.position().distanceTo(mc.player.position()) > 48) continue;
            String model = decorOf(e);
            if (!searchable(model)) continue;
            BlockPos at = e.blockPosition();
            Box b = new Box();
            b.carte = map;
            b.x = at.getX();
            b.y = at.getY();
            b.z = at.getZ();
            b.type = "decor";
            b.modele = model;
            b.repere = true;
            b.dernier = System.currentTimeMillis();
            if (noteSpot(b)) added = true;
        }
        if (added) save();
    }

    /** N'ajoute un repere que si rien de connu (fouille ou deja repere) n'occupe deja cette place. */
    private static boolean noteSpot(Box b) {
        for (Box old : all()) if (old.carte == b.carte && old.modele.equals(b.modele)
                && Math.abs(old.x - b.x) <= 1 && Math.abs(old.y - b.y) <= 1 && Math.abs(old.z - b.z) <= 1) return false;
        boxes.add(b);
        return true;
    }

    /** Nombre de conteneurs repperes mais pas encore fouilles, chez le joueur. */
    public static long spotted() {
        return boxes.stream().filter(b -> b.repere && b.contenus.isEmpty() && !moving(b)).count();
    }

    /** Décor le plus proche : le serveur dessine ses meubles avec des items affichés. */
    private static String model(Minecraft mc, Vec3 at) {
        String best = "";
        double near = 1.6;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof Display.ItemDisplay i) || i.itemRenderState() == null) continue;
            var model = i.itemRenderState().itemStack().get(DataComponents.ITEM_MODEL);
            double d = e.position().distanceTo(at);
            if (model == null || d >= near || model.toString().matches("qore:(outline_box|probe)")) continue;
            near = d;
            best = model.toString();
        }
        return best;
    }

    public static boolean corpse(String s) {
        return s.toLowerCase(java.util.Locale.ROOT).matches("(?s).*(body_?bag|corpse|cadav|housse mortuaire|body bag|d.pouille|corps d).*");
    }

    static void tick(Minecraft mc) {
        Screen screen = mc.gui.screen();
        if (screen != last) {
            last = screen;
            if (open != null) closed();
            if (screen instanceof AbstractContainerScreen<?> && !(screen instanceof InventoryScreen) && !(screen instanceof CreativeModeInventoryScreen)) opened(mc, screen);
        }
        if (open != null && screen instanceof AbstractContainerScreen<?> s) look(mc, s);
        if (screen instanceof AbstractContainerScreen<?> s && safe(title(s))) secure(mc, s);
        else secured = 0;
        if (!pending.isEmpty() && GuideMap.atlas.current() != null) {
            int map = GuideMap.atlas.current().id;
            for (Box b : pending) {
                b.carte = map;
                merge(boxes, opened, b);
            }
            pending.clear();
            save();
        }
    }

    /** Hors raid, seul le conteneur sécurisé est lu : le joueur le range au hub et dans l'abri. */
    static void outside(Minecraft mc) {
        if (mc.gui.screen() instanceof AbstractContainerScreen<?> s && safe(title(s))) secure(mc, s);
        else secured = 0;
    }

    /** Le conteneur sécurisé garde ses items même après une mort. En raid, le serveur coupe son titre : « Toi · Conteneur sécuri... ». */
    public static boolean safe(String title) {
        return title.matches("(?i)(?:(?:toi|you)+ · )?(?:conteneur sécuri|secure contai).*");
    }

    private static int secured;

    private static void secure(Minecraft mc, AbstractContainerScreen<?> s) {
        // Le contenu arrive un peu après l'ouverture.
        if (++secured < 6) return;
        boolean bar = bar(s);
        int size = (int) s.getMenu().slots.stream().filter(x -> x.container != mc.player.getInventory()).count();
        Map<String, Integer> items = new TreeMap<>();
        for (Slot slot : s.getMenu().slots) {
            if (slot.container == mc.player.getInventory() || bar && slot.index >= size - 9 || !slot.hasItem() || HideoutGuide.isButton(slot) || filler(slot.getItem())) continue;
            String name = name(slot.getItem());
            if (name.isEmpty() || name.matches("Verrouillé|Locked")) continue;
            ItemIcons.saw(name, slot.getItem());
            items.merge(name, slot.getItem().getCount(), Integer::sum);
        }
        if (!GuideMap.active()) RaidLog.secured(items);
        if (items.equals(HideoutGuide.quests().safe())) return;
        HideoutGuide.quests().safe(items);
        HideoutGuide.saveQuests();
    }

    /** Case vide ou bouton du menu : certains vrais items (câble, chaîne) sont aussi dans « qore: ». */
    private static boolean filler(ItemStack s) {
        return String.valueOf(s.get(DataComponents.ITEM_MODEL)).startsWith("qore:storage");
    }

    /** Menu de Hideout : une barre d'onglets en bas, avec « Conteneur » et les poches du joueur. Renvoie le nom de l'onglet du conteneur. */
    private static String tab(AbstractContainerScreen<?> s) {
        for (Slot slot : s.getMenu().slots) {
            var model = slot.getItem().get(DataComponents.ITEM_MODEL);
            if (bar(s) && model != null && (model.toString().equals("minecraft:chest") || model.toString().equals("minecraft:skeleton_skull"))) return name(slot.getItem());
        }
        return "";
    }

    /** Nom de qui est ce corps, d'après l'onglet « Corps de … » ; vide si ce n'est pas un corps. */
    public static String dead(String tab) {
        var m = java.util.regex.Pattern.compile("(?i)(?:corps (?:de |du |d')|(?:body|corpse) of )(.+)|(.+)'s (?:body|corpse)").matcher(tab);
        return m.matches() ? (m.group(1) == null ? m.group(2) : m.group(1)).strip() : "";
    }

    private static boolean bar(AbstractContainerScreen<?> s) {
        for (Slot slot : s.getMenu().slots) if (slot.hasItem() && String.valueOf(slot.getItem().get(DataComponents.ITEM_MODEL)).equals("qore:storage_close")) return true;
        return false;
    }

    /** Vrai si le menu montre le contenu du conteneur, et non le sac du joueur. */
    private static boolean shown(AbstractContainerScreen<?> s) {
        String tab = tab(s);
        String dead = dead(tab);
        return !bar(s) || !tab.isEmpty() && titled(title(s), dead.isEmpty() ? tab : dead);
    }

    /** Le serveur coupe les longs noms dans le titre : « Caisse de ravitaill... ». */
    public static boolean titled(String title, String name) {
        int cut = title.replace("…", "...").indexOf("...");
        return title.startsWith(name) || cut > 3 && name.startsWith(title.substring(0, cut));
    }

    /** Caisse larguée : elle ne tombe jamais deux fois au même endroit. */
    public static boolean airdrop(String name) {
        return name.matches("(?i)airdrop.*|caisse de ravitaill.*|supply (?:crate|drop|box).*");
    }

    private static String title(Screen s) {
        return GuideData.clean(s.getTitle().getString().replaceAll("[\\p{Co}\\p{Cn}\\p{Cs}]", "")).strip();
    }

    private static void opened(Minecraft mc, Screen screen) {
        AbstractContainerScreen<?> menu = (AbstractContainerScreen<?>) screen;
        if (safe(title(menu)) || !shown(menu)) return;
        String dead = bar(menu) ? dead(tab(menu)) : "";
        if (!dead.isEmpty() && GuideMap.active()) {
            body(mc, menu, dead);
            return;
        }
        // Hideout fait fouiller avec sa propre touche : on prend alors ce que le joueur regarde.
        if (bar(menu) && (target == null || System.currentTimeMillis() - usedAt > 2000)) used(mc);
        Box b = target;
        target = null;
        if (b == null || !GuideMap.active() || System.currentTimeMillis() - usedAt > DELAY || targetAt.distanceTo(mc.player.position()) > 8) return;
        b.titre = bar(menu) ? tab(menu) : title(screen);
        if (airdrop(b.titre)) {
            b.corps = false;
            b.nom = "";
            b.modele = "hideout:airdrop_flare";
        }
        b.corps |= corpse(b.titre);
        b.dernier = System.currentTimeMillis();
        // Un corps sans nom porte celui de la créature tuée au même endroit.
        if (b.corps && b.nom.isEmpty()) b.nom = Run.killedNear(b.x, b.y, b.z);
        open = b;
        slots.clear();
        held = held(mc, (AbstractContainerScreen<?>) screen);
        moment = null;
        if (RaidLog.running()) {
            moment = b.corps ? Run.body(mc, "", label(b)) : Run.chest(mc, label(b), b.modele, b.x, b.y, b.z);
        }
        if (vehicle(b.modele)) Locks.opened(b.x, b.y, b.z);
        LOG.info("Fouille notée : {} {} {} « {} » {} {}{}", b.x, b.y, b.z, b.titre, b.type, b.modele, b.corps ? " (corps)" : "");
    }

    /** Corps d'un mob ou d'un joueur : le menu dit de qui il s'agit. */
    private static void body(Minecraft mc, AbstractContainerScreen<?> menu, String dead) {
        String id = Mobs.key(dead), name = id.isEmpty() ? dead : Mobs.title(id);
        moment = null;
        BlockPos at = mc.player.blockPosition();
        if (RaidLog.running()) {
            moment = Run.body(mc, id, name);
            at = new BlockPos(moment.x, moment.y, moment.z);
        }
        Box b = new Box();
        b.x = at.getX();
        b.y = at.getY();
        b.z = at.getZ();
        b.corps = true;
        b.nom = name;
        b.titre = name;
        b.type = b.modele = "corps";
        b.dernier = System.currentTimeMillis();
        open = b;
        target = null;
        slots.clear();
        held = held(mc, menu);
        LOG.info("Corps fouillé : {} {} {} « {} »", b.x, b.y, b.z, name);
    }

    private static String name(ItemStack s) {
        return GuideData.clean(s.getHoverName().getString().replaceAll("[\\p{Co}\\p{Cn}\\p{Cs}]", "")).strip();
    }

    private static Map<String, Integer> held(Minecraft mc, AbstractContainerScreen<?> s) {
        Map<String, Integer> out = new HashMap<>();
        for (int i = 0; i < mc.player.getInventory().getContainerSize(); i++) {
            ItemStack stack = mc.player.getInventory().getItem(i);
            if (!stack.isEmpty()) out.merge(name(stack), stack.getCount(), Integer::sum);
        }
        ItemStack hand = s.getMenu().getCarried();
        if (!hand.isEmpty()) out.merge(name(hand), hand.getCount(), Integer::sum);
        return out;
    }

    /** Le contenu peut apparaître peu à peu : une case garde le dernier item que le joueur n'y a pas mis lui-même. */
    private static void look(Minecraft mc, AbstractContainerScreen<?> s) {
        Map<String, Integer> now = held(mc, s);
        boolean bar = bar(s);
        if (!shown(s)) {
            held = now;
            return;
        }
        int size = (int) s.getMenu().slots.stream().filter(x -> x.container != mc.player.getInventory()).count();
        for (Slot slot : s.getMenu().slots) {
            // La dernière ligne porte les onglets, et les cases vides un item transparent.
            if (bar && (slot.index >= size - 9 || filler(slot.getItem()))) continue;
            if (slot.container == mc.player.getInventory() || HideoutGuide.isButton(slot) || !slot.hasItem()) continue;
            ItemStack stack = slot.getItem(), old = slots.get(slot.index);
            String name = name(stack);
            if (name.isEmpty() || old != null && name(old).equals(name)) continue;
            if (now.getOrDefault(name, 0) < held.getOrDefault(name, 0)) continue;
            ItemIcons.saw(name, stack);
            slots.put(slot.index, stack.copy());
        }
        held = now;
    }

    private static void closed() {
        Map<String, Integer> items = new TreeMap<>();
        for (ItemStack s : slots.values()) items.merge(name(s), s.getCount(), Integer::sum);
        open.contenus.add(items);
        if (moment != null) {
            // Rouvert après avoir été vidé : on garde ce qu'il contenait la première fois.
            if (moment.contenu == null) moment.contenu = items;
            else for (var e : items.entrySet()) moment.contenu.merge(e.getKey(), e.getValue(), Math::max);
        }
        fresh = moment != null;
        LOG.info("Contenu : {}", items);
        pending.add(open);
        open = null;
        closedAt = System.currentTimeMillis();
    }

    /** Nom lisible : celui du décor dans la langue du jeu, sinon le titre du menu. */
    private static String label(Box b) {
        if (b.corps && !b.nom.isEmpty()) return b.nom;
        if (airdrop(b.titre)) return "Airdrop";
        if (Lang.french && vehicle(b.modele)) return car(b.modele);
        String key = "qore.items." + b.modele.substring(b.modele.indexOf(':') + 1) + ".name";
        if (!b.modele.isEmpty() && Language.getInstance().has(key)) return Language.getInstance().getOrDefault(key).replaceAll("\\s*\\((searchable|fouillable)\\)", "");
        return b.titre.isEmpty() ? b.type : b.titre;
    }

    /** Le serveur n'a pas traduit le nom de ses épaves. */
    public static String car(String model) {
        String s = model.substring(model.indexOf(':') + 1).replaceAll("_(loot|slab)", "");
        if (s.startsWith("tractor_trailer")) return "Remorque de tracteur";
        if (s.startsWith("tractor")) return "Tracteur Belarus";
        if (s.startsWith("combine")) return "Moissonneuse Niva";
        if (s.startsWith("volga_taxi")) return "Épave de taxi Volga";
        String name = s.replaceAll("_.*", "");
        return "Épave de " + Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    /** Fouilles livrées avec le mod. À appeler une fois leur carte connue. */
    static void bundle(String json, int map) {
        List<Box> l = GSON.fromJson(json, new TypeToken<ArrayList<Box>>() {}.getType());
        if (l == null) return;
        for (Box b : l) b.carte = map;
        bundled = l;
    }

    /** Fouilles des autres joueurs. */
    private static List<Box> online = List.of();

    static void online(List<Box> l) {
        online = l;
    }

    private static List<Box> all() {
        List<Box> known = together(boxes, bundled);
        return online.isEmpty() ? known : sum(known, online);
    }

    /** Ajoute des fouilles faites par d'autres : aucune n'est déjà comptée. */
    public static List<Box> sum(List<Box> a, List<Box> b) {
        List<Box> out = new ArrayList<>(a);
        for (Box o : b) {
            int at = -1;
            for (int i = 0; i < out.size(); i++) if (same(out.get(i), o)) at = i;
            if (at < 0) out.add(o);
            else out.set(at, sum(out.get(at), o));
        }
        return out;
    }

    private static boolean same(Box m, Box b) {
        return m.carte == b.carte && m.corps == b.corps && m.x == b.x && m.y == b.y && m.z == b.z && m.modele.equals(b.modele) && m.nom.equals(b.nom);
    }

    private static Box sum(Box same, Box b) {
        Box sum = new Box();
        sum.carte = b.carte;
        sum.x = b.x;
        sum.y = b.y;
        sum.z = b.z;
        sum.titre = same.titre;
        sum.modele = b.modele;
        sum.type = same.type;
        sum.nom = b.nom;
        sum.corps = b.corps;
        sum.raids = same.raids + b.raids;
        sum.dernier = same.dernier;
        sum.contenus.addAll(b.contenus);
        sum.contenus.addAll(same.contenus);
        return sum;
    }

    /** Fouilles du joueur et du mod. Un relevé du mod qui vient de ce joueur ne compte pas deux fois : le sien commence par les mêmes contenus. */
    public static List<Box> together(List<Box> mine, List<Box> bundled) {
        if (bundled.isEmpty()) return mine;
        List<Box> out = new ArrayList<>(mine);
        for (Box b : bundled) {
            Box same = null;
            for (Box m : mine) if (same(m, b)) same = m;
            if (same == null) {
                out.add(b);
                continue;
            }
            if (same.contenus.size() >= b.contenus.size() && same.contenus.subList(0, b.contenus.size()).equals(b.contenus)) continue;
            out.set(out.indexOf(same), sum(same, b));
        }
        return out;
    }

    /** Nombre de lieux où le joueur a trouvé cet item. */
    static int places(String item) {
        return (int) boxes.stream().filter(b -> !moving(b) && b.contenus.stream().anyMatch(c -> c.containsKey(item))).count();
    }

    /** Lieux fouillés par le joueur sur cette carte, sans ceux des autres. */
    static List<Looted.Spot> mine(int carte) {
        List<Looted.Spot> out = new ArrayList<>();
        for (Box b : boxes) {
            if (b.carte != carte || moving(b)) continue;
            if (!b.contenus.isEmpty()) out.add(new Looted.Spot(b.x, b.z, label(b), b.modele, List.copyOf(b.contenus), false));
            else if (b.repere) out.add(new Looted.Spot(b.x, b.z, Lang.t("Repere", "Spotted"), b.modele, List.of(), true));
        }
        return out;
    }

    /** Types de lieux fouillés, sans les mobs. */
    static List<Kind> kinds() {
        return kinds(all().stream().filter(b -> !moving(b)).toList(), Containers::label);
    }

    /** Fouilles des corps d'un mob, null s'il n'y en a pas. */
    static Kind bodies(String mob) {
        return kinds(all().stream().filter(b -> b.corps && b.nom.equals(mob)).toList(), Containers::label).stream().findFirst().orElse(null);
    }

    /** Avec les mobs : ce qu'ils portent reste utile pour savoir qui a un item. */
    private static List<Kind> sources() {
        return kinds(all(), Containers::label);
    }

    /** Les types les plus fouillés d'abord, leurs items du plus au moins fréquent. */
    public static List<Kind> kinds(List<Box> all, Function<Box, String> label) {
        Map<String, List<Box>> by = new TreeMap<>();
        for (Box b : all) if (!b.contenus.isEmpty()) by.computeIfAbsent(label.apply(b), k -> new ArrayList<>()).add(b);
        List<Kind> out = new ArrayList<>();
        by.forEach((name, l) -> {
            int opened = l.stream().mapToInt(b -> b.contenus.size()).sum();
            Map<String, Integer> hits = new TreeMap<>();
            for (Box b : l) for (var items : b.contenus) for (String i : items.keySet()) hits.merge(i, 1, Integer::sum);
            List<Rate> rates = new ArrayList<>();
            hits.forEach((i, n) -> rates.add(new Rate(i, n, Math.round(100f * n / opened))));
            rates.sort((a, b) -> b.hits() - a.hits());
            out.add(new Kind(name, opened, l.size(), (int) l.stream().flatMap(b -> b.contenus.stream()).filter(Map::isEmpty).count(), rates,
                    l.stream().map(b -> b.modele).filter(m -> m.startsWith("hideout:") && !m.contains("/")).findFirst().orElse("")));
        });
        out.sort((a, b) -> b.opened() - a.opened());
        return out;
    }

    /** Types de conteneurs où l'item a été trouvé, du meilleur taux au moins bon. */
    static List<Map.Entry<Kind, Rate>> rates(String item) {
        String name = GuideData.clean(item);
        return sources().stream().flatMap(k -> k.items().stream().filter(r -> r.item().equals(name)).map(r -> Map.entry(k, r)))
                .sorted((a, b) -> b.getValue().percent() - a.getValue().percent()).toList();
    }

    /** Où chercher un item, d'après les fouilles du joueur : les 3 meilleurs types de coffres, puis le meilleur endroit. */
    static List<String> where(String item) {
        String name = GuideData.clean(item.replaceAll("[\\p{Co}\\p{Cn}\\p{Cs}]", "")).strip();
        List<String> out = new ArrayList<>();
        sources().stream().flatMap(k -> k.items().stream().filter(r -> r.item().equals(name)).map(r -> Map.entry(k, r)))
                .sorted((a, b) -> b.getValue().percent() - a.getValue().percent()).limit(3)
                .forEach(e -> out.add(Lang.t("Trouvé : ", "Found: ") + e.getKey().name() + " " + e.getValue().percent() + "% (" + e.getValue().hits() + "/" + e.getKey().opened() + ")"));
        Box best = null;
        double rate = 0;
        for (Box b : all()) {
            if (moving(b) || b.contenus.size() < 2) continue;
            double r = b.contenus.stream().filter(c -> c.containsKey(name)).count() / (double) b.contenus.size();
            if (r > rate) {
                rate = r;
                best = b;
            }
        }
        if (best != null) out.add(Lang.t("Meilleur endroit : ", "Best spot: ") + best.x + " / " + best.z + " (" + Math.round(rate * 100) + "%)");
        return out;
    }

    /** Ajoute un endroit, ou compte un raid de plus s'il est déjà connu. session : déjà ouverts pendant ce raid. */
    public static void merge(List<Box> all, List<Box> session, Box b) {
        // Un corps rouvert peut être noté à un pas de là, ou d'abord comme un simple conteneur.
        if (b.corps) for (Box old : session) if (body(old, b)) {
            old.dernier = b.dernier;
            return;
        }
        for (Box old : all) {
            if (old.carte != b.carte || old.corps != b.corps || Math.abs(old.x - b.x) > 1 || Math.abs(old.y - b.y) > 1 || Math.abs(old.z - b.z) > 1 || !old.modele.equals(b.modele) || !old.nom.equals(b.nom)) continue;
            if (!session.contains(old)) {
                old.raids++;
                old.contenus.addAll(b.contenus);
                session.add(old);
            }
            old.dernier = b.dernier;
            return;
        }
        all.add(b);
        session.add(b);
    }

    private static boolean body(Box a, Box b) {
        return a.corps && b.corps && a.carte == b.carte && a.nom.equals(b.nom) && !a.nom.isEmpty() && Math.abs(a.x - b.x) <= 3 && Math.abs(a.y - b.y) <= 3 && Math.abs(a.z - b.z) <= 3;
    }

    /** Retire les corps notés deux fois en moins d'une minute par les versions précédentes. */
    public static void dedupe(List<Box> all) {
        for (int i = all.size() - 1; i > 0; i--) for (int j = 0; j < i; j++) {
            if (body(all.get(j), all.get(i)) && Math.abs(all.get(j).dernier - all.get(i).dernier) < 60_000 && all.get(j).contenus.equals(all.get(i).contenus)) {
                all.remove(i);
                break;
            }
        }
    }

    private static void save() {
        try {
            Path tmp = file.resolveSibling("conteneurs.json.tmp");
            Files.writeString(tmp, GSON.toJson(boxes));
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            LOG.error("Coffres non enregistrés", e);
        }
    }
}
