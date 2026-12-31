package fr.hideoutguide;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.serialization.JsonOps;
import com.mojang.blaze3d.platform.InputConstants;
import fr.hideoutguide.mixin.DialogAccessor;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.dialog.Dialog;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class HideoutGuide implements ClientModInitializer {
    private static final Logger LOG = LoggerFactory.getLogger("hideoutguide");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private static final int MAX_LINES = 12;

    private static Path dir;
    private static Path file;
    private static GuideData data;
    private static FileTime loadedAt;
    private static Progress progress;
    private static ItemBase base;
    private static Quests quests;
    private static boolean importLogs;
    private static QoreApi api;
    private static Shared shared;
    private static volatile boolean sharedReady;
    private static boolean sharedAsked, updateSeen;
    private static volatile String apiState = "";
    private static volatile boolean apiBusy;
    private static long apiNext;
    private static KeyMapping openKey;
    private static KeyMapping pointKey;
    private static KeyMapping mapKey;
    private static KeyMapping captureKey;
    private static KeyMapping classifyKey;
    private static KeyMapping panelKey;
    private static final KeyMapping.Category KEYS = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("hideoutguide", "keys"));
    private static final List<KeyMapping> ALL_KEYS = new ArrayList<>();
    private static Screen lastScreen;
    /** Vrai pendant le calcul de l'infobulle d'un bouton du serveur. */
    public static boolean onButton;

    @Override
    public void onInitializeClient() {
        dir = FabricLoader.getInstance().getConfigDir().resolve("hideoutguide");
        file = dir.resolve("items.json");
        data = new GuideData(file);
        progress = new Progress(dir.resolve("progression.json"));
        try {
            Files.createDirectories(dir);
            if (Files.notExists(file)) {
                try (InputStream in = HideoutGuide.class.getResourceAsStream("/items-exemple.json")) {
                    Files.copy(in, file);
                }
            }
        } catch (IOException e) {
            LOG.error("Impossible de créer {}", file, e);
        }
        reloadIfChanged();
        try {
            Path saved = dir.resolve("progression.json");
            if (Files.notExists(saved)) Files.writeString(saved, resource("/progression-depart.json"));
            progress.parseNames(resource("/noms.txt"));
            progress.parseModules(resource("/modules.txt"));
            progress.parse(readGuide());
            progress.bundle(resource("/donnees/chantiers.json"));
            progress.load();
            Path given = dir.resolve("depots.json");
            if (Files.notExists(given)) Files.writeString(given, resource("/depots-depart.json"));
            progress.loadGiven(Files.readString(given));
        } catch (IOException e) {
            LOG.error("Guide ou progression illisible", e);
        }
        try {
            SellScreen.load(dir);
            Vitals.load(dir);
            Bonus.load(dir, resource("/donnees/bonus.json"));
            Recipes.load(dir, resource("/donnees/recettes.json"));
            Bodies.load(dir, resource("/donnees/silhouettes.json"));
            ItemIcons.load(dir, resource("/donnees/images.json"));
            junk = Set.copyOf(resource("/donnees/inutiles.txt").lines().map(String::strip).filter(l -> !l.isEmpty() && !l.startsWith("#")).toList());
        } catch (IOException e) {
            LOG.error("Bonus illisibles", e);
        }
        try {
            Path points = dir.resolve("waypoints.json");
            if (Files.notExists(points)) Files.writeString(points, resource("/waypoints-depart.json"));
        } catch (IOException e) {
            LOG.error("Impossible de créer waypoints.json", e);
        }
        quests = new Quests(dir.resolve("quetes.json"));
        try {
            importLogs = !quests.load();
        } catch (IOException e) {
            LOG.error("Quêtes illisibles", e);
        }
        progress.quests(quests.active());
        base = new ItemBase(dir.resolve("base.json"));
        try {
            base.load();
        } catch (IOException e) {
            LOG.error("Base d'items illisible", e);
        }
        api = new QoreApi(dir);
        shared = new Shared(dir, System.getProperty("hideoutguide.donnees", Shared.URL));
        GuideMap.init(dir);
        try {
            Online.init(dir);
        } catch (IOException e) {
            LOG.error("Partage des découvertes indisponible", e);
        }
        useShared();
        openKey = key("progress", "progression", "key.keyboard.h");
        captureKey = key("capture", "capturer", "key.keyboard.j");
        classifyKey = key("classify", "classer", "key.keyboard.k");
        panelKey = key("panel", "panneau", "key.keyboard.l");
        pointKey = key("point", "waypoint", "key.keyboard.b");
        mapKey = key("map", "carte", "key.keyboard.y");
        LOG.info("Hideout Guide prêt : {} modules, {} items classés à la main", progress.tracks.size(), data.size());
    }

    /** Touche modifiable dans les Contrôles de Minecraft. Une touche déjà changée dans items.json reste celle par défaut. */
    private static KeyMapping key(String name, String action, String fallback) {
        KeyMapping k = new KeyMapping("key.hideoutguide." + name, InputConstants.getKey(data.key(action, fallback)).getValue(), KEYS);
        ALL_KEYS.add(k);
        return k;
    }

    public static List<KeyMapping> keys() {
        return ALL_KEYS;
    }

    /** Un guide.txt placé dans le dossier de config remplace celui du mod. */
    private static String readGuide() throws IOException {
        Path own = dir.resolve("guide.txt");
        if (Files.exists(own)) return Files.readString(own);
        return resource("/guide.txt");
    }

    private static String resource(String path) throws IOException {
        try (InputStream in = HideoutGuide.class.getResourceAsStream(path)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    public static void tick(Minecraft mc) {
        // Le serveur renvoie un nouvel écran à chaque dépôt : on relit donc le chantier à chaque changement.
        Bodies.tick(mc);
        Echo.tick(mc);
        SellScreen.tick(mc);
        Screen screen = mc.gui.screen();
        if (screen != lastScreen) {
            lastScreen = screen;
            shop = null;
            LastRaid.close();
            ItemSheet.close();
            Bonus.close();
            if (screen instanceof DialogAccessor dialog && mc.player != null) {
                learn(dialog.hideoutguide$dialog(), false);
                shop = learnItems(dialog.hideoutguide$dialog(), false) ? shopName(dialog.hideoutguide$dialog()) : null;
                Bonus.opened(screen, dialog.hideoutguide$dialog());
                Recipes.opened(dialog.hideoutguide$dialog());
                Vitals.learn(Vitals.menu(DialogCapture.texts(dialog.hideoutguide$dialog())));
                ItemSheet.opened(screen, dialog.hideoutguide$dialog());
                String text = String.join(" ", DialogCapture.texts(dialog.hideoutguide$dialog())).replaceAll("[\\p{Co}\\p{Cn}\\p{Cs}]", "").replaceAll("\\s+", " ");
                if (GuideMap.active()) Exits.menu(mc, text);
                else LastRaid.opened(screen, text);
            }
        }
        // Sans menu ouvert, J relève le panneau affiché devant le joueur.
        while (captureKey.consumeClick()) {
            if (screen == null && mc.player != null && mc.level != null) capturePanel(mc);
        }
        if (Lang.update(mc)) {
            progress.relabel();
            apiNext = 0;
            sharedAsked = false;
            useShared();
        }
        // Dès le menu principal : la base commune et la version du mod sont vérifiées au lancement.
        if (!sharedAsked && (mc.player != null || mc.gui.screen() instanceof net.minecraft.client.gui.screens.TitleScreen)) {
            sharedAsked = true;
            downloadShared();
        }
        if (sharedReady) {
            sharedReady = false;
            useShared();
        }
        if (mc.player != null && System.currentTimeMillis() > apiNext) refreshApi(false);
        // Les noms des items viennent du pack du serveur : on attend qu'il soit chargé pour relire les anciennes quêtes.
        if (importLogs && mc.player != null && ItemIcons.known("Ampoule")) {
            importLogs = false;
            try {
                int n = quests.importLogs(FabricLoader.getInstance().getGameDir().resolve("logs"), HideoutGuide::itemIn);
                LOG.info("Quêtes : {} annonces reprises des logs", n);
            } catch (IOException e) {
                LOG.warn("Anciens logs illisibles : {}", e.toString());
            }
            saveQuests();
        }
        if (Online.arrived()) {
            Online.load();
            useShared();
        }
        if (mc.player != null) Online.tick();
        if (!update.isEmpty() && (mc.gui.screen() instanceof net.minecraft.client.gui.screens.TitleScreen || mc.player != null && mc.gui.screen() == null && !GuideMap.active())) {
            String v = update;
            update = "";
            mc.gui.setScreen(new UpdateScreen(mc.gui.screen(), v, version()));
        }
        GuideMap.tick(mc);
        Shelter.tick(mc);
        RaidLog.tick(mc);
        while (pointKey.consumeClick()) {
            if (mc.player != null && mc.gui.screen() == null) mc.gui.setScreen(new PointScreen(null, mc.player.getBlockX(), mc.player.getBlockY(), mc.player.getBlockZ()));
        }
        while (mapKey.consumeClick()) {
            if (mc.player != null && mc.gui.screen() == null) mc.gui.setScreen(Shelter.active() ? new ShelterScreen() : new MapScreen());
        }
        while (openKey.consumeClick()) {
            if (mc.player != null && mc.gui.screen() == null) mc.gui.setScreen(new ProgressScreen(progress, data));
        }
    }

    /** Prix les plus récents entre la base commune et ceux relevés avec la clé du joueur. */
    private static void useShared() {
        Shared.Base common = shared.load(Lang.french ? "fr" : "en");
        QoreApi.Data mine = new QoreApi.Data();
        try {
            if (api.hasKey()) mine = api.load();
        } catch (IOException e) {
            LOG.error("Données de l'API illisibles", e);
        }
        base.shared(Online.items(common.items()));
        base.api(mine.prixLe > common.prix().prixLe ? mine : common.prix());
        if (!updateSeen && Shared.newer(common.version(), version())) {
            updateSeen = true;
            update = common.version();
        }
    }

    /** Nouvelle version à proposer, vide s'il n'y en a pas. */
    private static String update = "";

    private static String version() {
        return FabricLoader.getInstance().getModContainer("hideoutguide").map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("");
    }

    /** Une fois par lancement, sans clé et sans rien envoyer sur le joueur. */
    private static void downloadShared() {
        String locale = Lang.french ? "fr" : "en";
        Thread.ofPlatform().daemon().name("hideoutguide-base").start(() -> {
            try {
                Online.download();
            } catch (IOException e) {
                LOG.warn("Serveur commun injoignable : {}", e.toString());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            Online.downloaded();
            try {
                shared.download(locale);
                sharedReady = true;
            } catch (IOException e) {
                LOG.warn("Base commune injoignable : {}", e.toString());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
    }

    /** Relève les prix officiels en arrière-plan, au plus toutes les demi-heures. */
    static void refreshApi(boolean force) {
        if (apiBusy || !api.hasKey()) return;
        apiBusy = true;
        apiNext = System.currentTimeMillis() + 31 * 60_000;
        String locale = Lang.french ? "fr" : "en";
        Thread.ofPlatform().daemon().name("hideoutguide-api").start(() -> {
            try {
                QoreApi.Data d = api.refresh(api.load(), locale, force);
                sharedReady = true;
                apiState = d.vendeurs.isEmpty() ? Lang.t("aucun prix reçu", "no prices received") : d.vendeurs.size() + Lang.t(" items à jour", " items up to date");
            } catch (QoreApi.Refused e) {
                apiState = Lang.t("clé refusée", "key refused");
            } catch (IOException | RuntimeException e) {
                LOG.warn("API Qore : {}", e.toString());
                apiState = Lang.t("API injoignable", "API unreachable");
                sharedReady = true;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                apiBusy = false;
            }
        });
    }

    static String apiLabel() {
        if (!api.hasKey()) return Lang.t("facultatif, copie ta clé et clique", "optional, copy your key and click");
        return apiBusy ? Lang.t("mise à jour…", "updating…") : apiState.isEmpty() ? Lang.t("clé enregistrée", "key saved") : apiState;
    }

    /** La clé vient du presse-papiers du joueur ; elle n'est jamais affichée. */
    static void apiButton() {
        try {
            boolean saved = api.saveKey(Minecraft.getInstance().keyboardHandler.getClipboard());
            if (saved) toast(Lang.t("Clé API enregistrée", "API key saved"), Lang.t("Elle reste sur ton PC", "It stays on your PC"));
            else if (!api.hasKey()) toast(Lang.t("Aucune clé copiée", "No key copied"), "Qore Launcher > Settings > Developer");
            refreshApi(true);
        } catch (IOException e) {
            LOG.error("Clé API non enregistrée", e);
        }
    }

    /** Prix d'un exemplaire, null pour un objet qui n'est pas un item du serveur. */
    static Integer price(ItemStack stack) {
        String id = id(stack);
        return id == null ? null : base.worth(id);
    }

    private static String itemIn(String phrase) {
        return Quests.match(phrase, ItemIcons.names());
    }

    /** Message envoyé par le serveur dans le chat. */
    public static void serverMessage(String text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        String line = text.replaceAll("§.|[\\p{Co}\\p{Cn}\\p{Cs}]", "").strip();
        SellScreen.message(line);
        Allies.read(mc, line);
        if (line.matches("(?s)(Si tu meurs ou si ton temps|If you die or).*")) GuideMap.raidStarted(mc);
        else if (line.matches(java.util.regex.Pattern.quote(mc.getUser().getName()) + " (s'est extrait|(has )?extracted).*")) RaidLog.extracted(mc);
        else if (GuideMap.active()) {
            Exits.read(line);
            Locks.read(mc, line);
        }
        Quests.Event e = quests.read(text, System.currentTimeMillis(), HideoutGuide::itemIn);
        if (e != Quests.Event.NONE) saveQuests();
    }

    static Quests quests() {
        return quests;
    }

    static Progress progress() {
        return progress;
    }

    static void saveQuests() {
        progress.quests(quests.active());
        try {
            quests.save();
        } catch (IOException e) {
            LOG.error("Quêtes non enregistrées", e);
        }
    }

    static ItemBase base() {
        return base;
    }

    static boolean bagVisible() {
        return data.bag();
    }

    static void setLevel(String track, int level) {
        try {
            progress.setLevel(track, level);
        } catch (IOException e) {
            LOG.error("Progression non enregistrée", e);
            toast(Lang.t("Progression non enregistrée", "Progress not saved"), Lang.t("Détail dans les logs", "See the logs"));
        }
    }

    /** Appelé à l'ouverture d'un menu : items.json se modifie sans relancer le jeu. */
    public static void reloadIfChanged() {
        try {
            FileTime now = Files.getLastModifiedTime(file);
            if (now.equals(loadedAt)) return;
            loadedAt = now;
            data.load();
        } catch (IOException e) {
            LOG.error("Lecture de {} impossible", file, e);
            if (Minecraft.getInstance() != null && Minecraft.getInstance().player != null) {
                toast(Lang.t("items.json illisible", "items.json unreadable"), Lang.t("Détail dans les logs", "See the logs"));
            }
        }
    }

    /** Le serveur met ses boutons (Radio, Paramètres...) dans les cases de fabrication : ce ne sont pas des items. */
    public static boolean isButton(Slot slot) {
        return slot != null && (slot.container instanceof CraftingContainer || slot.container instanceof ResultContainer);
    }

    /** Coin du cadre : un carré, ou une croix sur ce qui ne sert à rien. */
    public static void corner(net.minecraft.client.gui.GuiGraphicsExtractor g, int x, int y, Verdict v) {
        if (v == Verdict.INUTILE) Ui.cross(g, x, y, v.color);
        else g.fill(x, y, x + 5, y + 5, v.color);
    }

    public static Verdict verdict(Slot slot) {
        return isButton(slot) ? null : verdict(slot.getItem());
    }

    /** La progression passe avant le classement à la main. */
    public static Verdict verdict(ItemStack stack) {
        return stack.isEmpty() ? null : verdict(stack.getHoverName().getString());
    }

    /** Aucun marchand connu ne le vend ni ne l'échange. */
    private static boolean lootOnly(String name) {
        List<String> ids = ItemIcons.ids(name);
        return !ids.isEmpty() && ids.stream().noneMatch(base::obtainable);
    }

    /** Module déjà construit que cet item fait tourner, null sinon. */
    static Bonus.Fuel feeds(String name) {
        List<String> ids = null;
        for (Bonus.Fuel f : Bonus.fuels()) {
            if (progress.level(f.module()) < f.level()) continue;
            if (GuideData.normalize(f.item()).equals(GuideData.normalize(name))) return f;
            if (ids == null) ids = ItemIcons.ids(name);
            if (ItemIcons.ids(f.item()).stream().anyMatch(ids::contains)) return f;
        }
        return null;
    }

    private static String feeding(Bonus.Fuel f) {
        return Lang.t("Fait tourner : ", "Keeps running: ") + progress.shownModule(f.module()) + " (" + f.time() + ")";
    }

    static Verdict verdict(String name) {
        List<Progress.Need> needs = progress.needs(name);
        if (!needs.isEmpty() && lootOnly(name)) return Verdict.IMPORTANT;
        if (!needs.isEmpty()) return needs.getFirst().now() ? Verdict.GARDER : Verdict.PLUS_TARD;
        GuideData.Entry e = data.find(name);
        if (e != null && e.verdict != null) return e.verdict;
        if (feeds(name) != null) return Verdict.GARDER;
        if (!base.swaps(name).isEmpty()) return lootOnly(name) ? Verdict.ECHANGE : null;
        return useless(ItemIcons.ids(name)) ? Verdict.INUTILE : null;
    }

    private static Set<String> junk = Set.of();

    /** Rien de connu ne le demande : un prix appris depuis suffit à lever le doute. */
    private static boolean useless(List<String> ids) {
        return !ids.isEmpty() && junk.containsAll(ids) && !Recipes.used(ids) && ids.stream().allMatch(i -> base.worth(i) == 0);
    }

    private static final int CRAFT = 0x9BD3FC;

    private static boolean crafts(List<String> ids) {
        return Recipes.used(ids) || !Recipes.made(ids).isEmpty();
    }

    /** Marchand dont le menu est ouvert, null ailleurs. */
    private static String shop;

    static String shop() {
        return shop;
    }

    /** Pourquoi garder cet item, null s'il peut partir. */
    static String keepReason(String name) {
        List<Progress.Need> l = progress.needs(name);
        if (!l.isEmpty()) return Lang.t("Il t'en faut ", "You need ") + l.stream().mapToInt(Progress.Need::count).sum() + Lang.t(" : ", ": ") + l.getFirst().label() + (l.size() > 1 ? " +" + (l.size() - 1) : "");
        int often = progress.levels(name);
        if (often >= 3) return Lang.t("Sert souvent : ", "Often needed: ") + often + Lang.t(" améliorations", " upgrades");
        Verdict v = verdict(name);
        if (v == null || !v.wanted()) return null;
        Bonus.Fuel f = feeds(name);
        return f != null ? feeding(f) : v.label();
    }

    static boolean trading() {
        return shop != null;
    }

    /** Chez un marchand, l'avis est écrit à la suite de son prix, sans Maj. */
    static List<Component> advised(List<Component> lines, String id, String shop) {
        List<Component> out = new ArrayList<>(lines);
        for (int i = 1; i < out.size(); i++) {
            int[] price = ItemBase.priced(out.get(i).getString());
            if (price == null) continue;
            List<String> say = base.advice(id, shop, price[0] == 1, price[1]);
            if (say.isEmpty()) continue;
            boolean best = say.size() == 1;
            int color = !best ? Verdict.PLUS_TARD.color : say.getFirst().matches("Meilleur prix|Best price") ? Ui.GREEN : Ui.MUTED;
            out.set(i, out.get(i).copy().append(Component.literal("  " + say.get(best ? 0 : 1)).withStyle(net.minecraft.network.chat.Style.EMPTY.withFont(net.minecraft.network.chat.FontDescription.DEFAULT).withBold(false).withColor(color & 0xFFFFFF))));
        }
        return out;
    }

    /** Ajoute le verdict et ses raisons juste sous le nom de l'item. */
    public static List<Component> tooltip(ItemStack stack, List<Component> original) {
        Verdict v = verdict(stack);
        GuideData.Detail mode = data.detail();
        boolean open = mode == GuideData.Detail.TOUJOURS
                || mode == GuideData.Detail.MAJ && Minecraft.getInstance().hasShiftDown();
        String id = id(stack);
        if (shop != null && id != null && data.prices()) original = advised(original, id, shop);
        // Les prix n'apparaissent qu'avec Maj, toujours avec le nom de qui paie.
        boolean priced = id != null && data.prices() && base.worth(id) > 0;
        List<String> trade = open && data.prices() && id != null ? base.trade(id) : List.of();
        String market = open && data.prices() ? base.market(id) : null, drops = open ? base.drops(id) : null;
        String name = stack.getHoverName().getString();
        List<String> found = open && !stack.isEmpty() ? Containers.where(name) : List.of(), ids = ItemIcons.ids(name);
        if (v == null && !priced && trade.isEmpty() && drops == null && found.isEmpty() && base.swaps(name).isEmpty() && !crafts(ids)) return original;
        List<Component> extra = new ArrayList<>();
        if (v != null) extra.add(Component.literal("■ " + v.label()).withStyle(s -> s.withColor(v.color & 0xFFFFFF).withBold(true)));
        if (v == Verdict.INUTILE) extra.add(Component.literal(Lang.t("Ni vente, ni échange, ni quête, ni module connus", "No known sale, trade, quest or module")).withStyle(ChatFormatting.GRAY));
        List<Progress.Need> needs = progress.needs(name);
        if (v == Verdict.IMPORTANT) {
            boolean quest = needs.stream().anyMatch(Progress.Need::quest), build = needs.stream().anyMatch(n -> !n.quest());
            String use = quest && build ? Lang.t("Utile pour quête et construction", "Needed for a quest and building") : quest ? Lang.t("Utile pour quête", "Needed for a quest") : Lang.t("Utile pour construction", "Needed for building");
            extra.add(Component.literal(use + (ItemIcons.ids(name).stream().anyMatch(base::later) ? Lang.t(", pas encore en vente chez toi", ", not on sale for you yet") : Lang.t(", aucun marchand n'en vend", ", no trader sells it"))).withStyle(s -> s.withColor(Verdict.IMPORTANT.color & 0xFFFFFF)));
        }
        Bonus.Fuel feeds = feeds(name);
        if (feeds != null) extra.add(Component.literal(feeding(feeds)).withStyle(s -> s.withColor(Verdict.GARDER.color & 0xFFFFFF)));
        List<String> swaps = base.swaps(name);
        if (!swaps.isEmpty()) extra.add(Component.literal(Lang.t("Trade : ", "Trade: ") + String.join(", ", swaps.stream().limit(open ? 6 : 2).toList()) + (!open && swaps.size() > 2 ? "…" : "")).withStyle(s -> s.withColor(Verdict.ECHANGE.color & 0xFFFFFF)));
        List<String> crafts = Recipes.brief(ids), made = Recipes.made(ids);
        if (!crafts.isEmpty()) extra.add(Component.literal("Craft : " + String.join(", ", crafts.stream().limit(open ? 6 : 2).toList()) + (!open && crafts.size() > 2 ? "…" : "")).withStyle(s -> s.withColor(CRAFT)));
        if (open) for (String line : made) extra.add(Component.literal(Lang.t("Se fabrique avec : ", "Made from: ") + line).withStyle(s -> s.withColor(CRAFT)));
        boolean raid = needs.stream().anyMatch(Progress.Need::raid);
        if (raid && needs.stream().allMatch(Progress.Need::raid)) {
            extra.add(Component.literal(Lang.t("Doit être trouvé en raid", "Must be found in raid")).withStyle(ChatFormatting.RED));
        } else if (raid) {
            // Une quête peut l'exiger alors que la planque accepte n'importe lequel : chacun sa ligne.
            for (Progress.Share s : Progress.shares(needs)) {
                extra.add(Component.literal((s.quest() ? Lang.t("Quête : ", "Quest: ") : Lang.t("Planque : ", "Hideout: ")) + s.count() + (s.raid() ? Lang.t(" à trouver en raid", " found in raid") : v == Verdict.IMPORTANT ? Lang.t(", peu importe d'où", ", from anywhere") : Lang.t(", même achetés", ", bought ones too")))
                        .withStyle(s.raid() ? ChatFormatting.RED : ChatFormatting.WHITE));
            }
        }
        if ((!needs.isEmpty() || priced && shop == null) && !open && mode == GuideData.Detail.MAJ) {
            extra.add(Component.literal(Lang.t("Maj : besoins et prix", "Shift: needs and prices") + " · " + markKey() + " : wishlist").withStyle(ChatFormatting.DARK_GRAY));
        }
        if (!needs.isEmpty() && open) {
            int now = Progress.sum(needs, true);
            int later = Progress.sum(needs, false);
            String count = Lang.t("Sur toi : ", "On you: ") + owned(stack) + " / " + (now > 0 ? now + Lang.t(" maintenant", " now") : later + Lang.t(" plus tard", " later"));
            if (now > 0 && later > 0) count += ", +" + later + Lang.t(" plus tard", " later");
            extra.add(Component.literal(count).withStyle(ChatFormatting.WHITE));
            addNeeds(extra, Lang.t("Quêtes", "Quests"), needs.stream().filter(Progress.Need::quest).toList());
            addNeeds(extra, Lang.t("Planque", "Hideout"), needs.stream().filter(n -> !n.quest()).toList());
        }
        GuideData.Entry e = data.find(name);
        if (e != null && e.note != null && !e.note.isBlank()) {
            extra.add(Component.literal(e.note).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        }
        if (market != null) extra.add(Component.literal(market).withStyle(ChatFormatting.AQUA));
        for (String line : trade) extra.add(Component.literal(line).withStyle(ChatFormatting.GRAY));
        if (drops != null) extra.add(Component.literal(drops).withStyle(ChatFormatting.GRAY));
        for (String line : found) extra.add(Component.literal(line).withStyle(ChatFormatting.GRAY));
        // Une ligne vide, pour ne pas coller aux étiquettes encadrées du serveur.
        if (original.size() > 1) extra.add(Component.empty());
        List<Component> out = new ArrayList<>(original);
        out.addAll(Math.min(1, out.size()), extra);
        return out;
    }

    private static void addNeeds(List<Component> out, String title, List<Progress.Need> needs) {
        if (needs.isEmpty()) return;
        out.add(Component.literal(title).withStyle(ChatFormatting.YELLOW));
        for (Progress.Need n : needs.subList(0, Math.min(MAX_LINES, needs.size()))) {
            out.add(Component.literal(" • " + n.label() + " ×" + n.count() + Lang.detail(n.detail()) + (n.now() ? "" : Lang.t(" (plus tard)", " (later)")))
                    .withStyle(n.now() ? ChatFormatting.GRAY : ChatFormatting.DARK_GRAY));
        }
        if (needs.size() > MAX_LINES) {
            out.add(Component.literal(Lang.t("   et ", "   and ") + (needs.size() - MAX_LINES) + Lang.t(" de plus", " more")).withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    /** Résumé court pour le panneau : quantité, puis à quoi sert l'item. */
    static String describe(ItemStack stack) {
        String name = stack.getHoverName().getString();
        List<Progress.Need> needs = progress.needs(name);
        if (needs.isEmpty()) {
            GuideData.Entry e = data.find(name);
            List<String> swaps = base.swaps(name);
            if ((e == null || e.verdict == null) && !swaps.isEmpty()) return "Trade : " + swaps.getFirst() + (swaps.size() > 1 ? " +" + (swaps.size() - 1) : "");
            return e != null && e.note != null && !e.note.isBlank() ? e.note : Lang.t("Classé à la main", "Sorted by hand");
        }
        boolean now = needs.getFirst().now();
        List<Progress.Need> same = needs.stream().filter(n -> n.now() == now).toList();
        String more = same.size() > 1 ? " +" + (same.size() - 1) : "";
        return owned(stack) + "/" + Progress.sum(needs, now) + " " + (same.getFirst().quest() ? Lang.t("Quête ", "Quest ") : "") + same.getFirst().label().replace(Lang.t(" niv. ", " lvl "), " ") + more;
    }

    public static boolean panelVisible() {
        return data.panel();
    }

    private static int owned(ItemStack like) {
        return owned(like.getHoverName().getString());
    }

    /** Sur le joueur, conteneur sécurisé compris. */
    static int owned(String name) {
        int n = carried(name);
        var safe = quests.safe();
        if (safe == null) return n;
        String key = GuideData.normalize(name);
        for (var e : safe.entrySet()) if (GuideData.normalize(e.getKey()).equals(key)) n += e.getValue();
        return n;
    }

    /** Dans l'inventaire seulement. */
    static int carried(String name) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return 0;
        String key = GuideData.normalize(name);
        Inventory inv = mc.player.getInventory();
        int n = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isEmpty() && GuideData.normalize(s.getHoverName().getString()).equals(key)) n += s.getCount();
        }
        return n;
    }

    /** Renvoie true si la touche a été utilisée par le mod. */
    public static boolean keyPressed(KeyEvent event, Slot hovered, Component title, List<Slot> slots) {
        if (classifyKey.matches(event)) {
            if (hovered == null || !hovered.hasItem() || isButton(hovered)) return false;
            classify(hovered.getItem().getHoverName().getString());
            return true;
        }
        if (panelKey.matches(event)) {
            reloadIfChanged();
            data.togglePanel();
            save();
            return true;
        }
        if (isCaptureKey(event)) {
            capture(title, slots);
            return true;
        }
        return false;
    }

    /** Infobulle de la roue crantée. */
    public static List<Component> gear(List<Component> original) {
        return Vitals.tooltip(original);
    }

    static String markKey() {
        return classifyKey.getTranslatedKeyMessage().getString();
    }

    static GuideData data() {
        return data;
    }

    static List<Progress.Need> needs(String name) {
        return progress.needs(name);
    }

    static boolean prices() {
        return data.prices();
    }

    /** Dans un menu du serveur : l'item survolé, sinon celui dont le panneau est ouvert. */
    public static boolean markFromMenu(KeyEvent event) {
        if (!classifyKey.matches(event)) return false;
        String name = MenuTags.hovered() != null ? MenuTags.hovered() : ItemSheet.shown() != null ? ItemSheet.shown() : ShopTips.selected();
        if (name == null) return false;
        classify(name);
        return true;
    }

    /** Où trouver un item voulu : le marchand le moins cher, un troc, ou les créatures qui le lâchent. */
    static String source(String name) {
        for (String id : ItemIcons.ids(name)) {
            var e = base.cheapest(id);
            if (e != null) return Lang.t("Moins cher : ", "Cheapest: ") + e.getKey() + ", " + ItemBase.format(e.getValue().achat) + " kop.";
            String drops = base.drops(id);
            if (drops != null) return drops;
        }
        return lootOnly(name) ? Lang.t("Pas en vente chez les marchands connus", "Not sold by known traders") : Lang.t("En troc chez un marchand", "Traded by a trader");
    }

    public static boolean isCaptureKey(KeyEvent event) {
        return captureKey.matches(event);
    }

    /** Met à jour coûts, dépôts et niveaux si la boîte de dialogue est un chantier. */
    private static boolean learn(Dialog dialog, boolean asked) {
        try {
            Site.Built built = Site.built(DialogCapture.texts(dialog));
            if (built != null) {
                if (progress.built(built.module(), built.level()) || asked) {
                    toast(built.module(), Lang.t("Niveau actuel : ", "Current level: ") + built.level());
                }
                return true;
            }
            Site site = Site.read(DialogCapture.texts(dialog), HideoutGuide::isItemName);
            if (site == null) return false;
            boolean changed = progress.learn(site);
            if (changed || asked) {
                int left = site.items().stream().mapToInt(i -> Math.max(0, i.count() - i.given())).sum();
                toast(site.module() + Lang.t(" niv. ", " lvl ") + site.level(), left == 0 ? Lang.t("Tout est déposé", "Everything handed in") : Lang.t("Mis à jour : reste ", "Updated: ") + left + Lang.t(" items", " items left"));
            }
            return true;
        } catch (IOException | RuntimeException e) {
            LOG.error("Lecture du chantier impossible", e);
            return false;
        }
    }

    static String moduleKey(String shown) {
        return progress.key(shown);
    }

    /** Noms d'items du serveur dans la langue du jeu, lus dans son pack de ressources. */
    private static boolean isItemName(String name) {
        return ItemIcons.known(name);
    }

    /** Ajoute à la base les items d'un marchand ; renvoie true s'il y en a à vendre ou à acheter. */
    private static String shopName(Dialog dialog) {
        String first = DialogCapture.texts(dialog).stream().map(GuideData::clean).filter(s -> GuideData.normalize(s).length() >= 4).findFirst().orElse(null);
        // Le menu arrive parfois sans titre : le premier texte est alors un item, et le marchand est celui devant le joueur.
        return first == null || isItemName(first) ? Shelter.trader() : first;
    }

    private static boolean learnItems(Dialog dialog, boolean asked) {
        try {
            String shop = shopName(dialog);
            int fresh = 0, changed = 0, offers = 0;
            for (DialogCapture.Found f : DialogCapture.items(dialog)) {
                int r = base.learn(f.id(), f.name(), f.lore(), shop, f.count());
                if (r == 2) fresh++;
                if (r > 0) changed++;
                ItemBase.Item i = base.get(f.id());
                if (i != null && shop != null && i.marchands.containsKey(shop)) offers++;
            }
            if (changed > 0) base.save();
            if (offers > 0 && (asked || changed > 0)) {
                toast(shop, offers + Lang.t(" items analysés, ", " items read, ") + fresh + Lang.t(" nouveaux", " new"));
            }
            return offers > 0;
        } catch (IOException | RuntimeException e) {
            LOG.error("Lecture du marchand impossible", e);
            return false;
        }
    }

    private static int learnItem(ItemStack stack) {
        String id = id(stack);
        var lore = stack.getComponents().get(DataComponents.LORE);
        if (id == null || lore == null) return 0;
        return base.learn(id, GuideData.clean(stack.getHoverName().getString()), lore.lines().stream().map(Component::getString).toList(), null, stack.getCount());
    }

    /** Identifiant officiel de l'item sur le serveur, null pour un bouton ou un item vanilla. */
    static String id(ItemStack stack) {
        var custom = stack.getComponents().get(DataComponents.CUSTOM_DATA);
        String id = custom == null ? null : custom.copyTag().getStringOr("qitems:id", "");
        return id == null || id.isEmpty() ? null : id;
    }

    private static void capturePanel(Minecraft mc) {
        try {
            List<Map<String, Object>> parts = PanelCapture.read(mc, RegistryOps.create(JsonOps.INSTANCE, mc.player.registryAccess()));
            if (parts.isEmpty()) {
                toast(Lang.t("Rien à capturer", "Nothing to capture"), Lang.t("Aucun panneau devant toi", "No panel in front of you"));
                return;
            }
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("menu", "Panneau");
            out.put("elements", parts);
            write(out, parts.size() + Lang.t(" éléments de panneau enregistrés", " panel elements saved"));
        } catch (RuntimeException e) {
            LOG.error("Lecture du panneau impossible", e);
            toast(Lang.t("Capture impossible", "Capture failed"), Lang.t("Détail dans les logs", "See the logs"));
        }
    }

    public static void captureDialog(Dialog dialog) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        try {
            boolean site = learn(dialog, true);
            boolean shop = learnItems(dialog, true);
            // Un menu compris est déjà enregistré : le fichier brut ne sert que pour les autres.
            if (site || shop) return;
            write(DialogCapture.read(dialog, RegistryOps.create(JsonOps.INSTANCE, mc.player.registryAccess())), Lang.t("Textes et boutons enregistrés", "Text and buttons saved"));
        } catch (RuntimeException e) {
            LOG.error("Lecture de la boîte de dialogue impossible", e);
            toast(Lang.t("Capture impossible", "Capture failed"), Lang.t("Détail dans les logs", "See the logs"));
        }
    }

    private static void classify(String name) {
        if (GuideData.normalize(name).isEmpty()) {
            toast(Lang.t("Item sans nom lisible", "Item has no readable name"), Lang.t("Impossible de le classer", "It can't be sorted"));
            return;
        }
        if (!progress.needs(name).isEmpty()) {
            toast(GuideData.clean(name), Lang.t("Calculé selon ta progression", "Based on your progress"));
            return;
        }
        // Reprend d'abord une éventuelle modification faite à la main, pour ne pas l'écraser.
        reloadIfChanged();
        Verdict v = data.cycle(name);
        if (save()) toast(GuideData.clean(name), v == null ? Lang.t("Non classé", "Not sorted") : v.label());
    }

    static boolean save() {
        try {
            data.save();
            loadedAt = Files.getLastModifiedTime(file);
            return true;
        } catch (IOException e) {
            LOG.error("Écriture de {} impossible", file, e);
            toast(Lang.t("Réglage non enregistré", "Setting not saved"), Lang.t("Détail dans les logs", "See the logs"));
            return false;
        }
    }

    /** Enregistre les items du menu ouvert, sans l'inventaire du joueur. */
    private static void capture(Component title, List<Slot> slots) {
        List<Map<String, Object>> items = new ArrayList<>();
        int fresh = 0;
        for (Slot slot : slots) {
            if (slot.container instanceof Inventory || !slot.hasItem()) continue;
            ItemStack stack = slot.getItem();
            if (learnItem(stack) == 2) fresh++;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("case", slot.index);
            m.put("nom", GuideData.clean(stack.getHoverName().getString()));
            m.put("quantite", stack.getCount());
            m.put("item", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
            var model = stack.getComponents().get(DataComponents.ITEM_MODEL);
            if (model != null) m.put("modele", model.toString());
            var custom = stack.getComponents().get(DataComponents.CUSTOM_MODEL_DATA);
            if (custom != null) m.put("modele_perso", custom.toString());
            var lore = stack.getComponents().get(DataComponents.LORE);
            if (lore != null) m.put("description", lore.lines().stream().map(c -> GuideData.clean(c.getString())).toList());
            items.add(m);
        }
        if (items.isEmpty()) {
            toast(Lang.t("Rien à capturer", "Nothing to capture"), Lang.t("Ce menu ne contient aucun item", "This menu has no items"));
            return;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("menu", GuideData.clean(title.getString()));
        out.put("items", items);
        try {
            base.save();
        } catch (IOException e) {
            LOG.error("Enregistrement de la base impossible", e);
        }
        write(out, items.size() + Lang.t(" items analysés, ", " items read, ") + fresh + Lang.t(" nouveaux", " new"));
    }

    private static void write(Map<String, Object> out, String message) {
        String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss-SSS"));
        try {
            Path captures = Files.createDirectories(dir.resolve("captures"));
            Files.writeString(captures.resolve(stamp + ".json"), GSON.toJson(out));
            toast(Lang.t("Menu capturé", "Menu captured"), message);
        } catch (IOException e) {
            LOG.error("Capture impossible", e);
            toast(Lang.t("Capture impossible", "Capture failed"), Lang.t("Détail dans les logs", "See the logs"));
        }
    }

    static void toast(String title, String text) {
        Notice.show(title, text);
    }
}
