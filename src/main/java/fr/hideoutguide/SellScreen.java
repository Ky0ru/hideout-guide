package fr.hideoutguide;

import fr.hideoutguide.mixin.DialogAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.dialog.DialogScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** « Tout vendre » : liste validée une fois dans l'inventaire, chaque item au marchand qui le paie le mieux. */
public final class SellScreen extends Screen {
    private static final int ROW = 22, TOP = 44, FOOT = 34;
    /** Choix faits à la main, gardés jusqu'à la fermeture du jeu. */
    private static final Map<String, Boolean> CHOICES = new HashMap<>();

    private static final class Row {
        String id, name, why, trader;
        ItemStack icon;
        int count, price;
        boolean kit, worn;

        boolean on() {
            return !kit && CHOICES.getOrDefault(id, why == null);
        }
    }

    private final Screen parent;
    private final List<Row> rows = new ArrayList<>();
    private int scroll;
    private boolean sure;
    private Ui.Themed sell;

    SellScreen(Screen parent) {
        super(Component.literal(Lang.t("Tout vendre", "Sell all")));
        this.parent = parent;
        plan = null;
        collect();
    }

    private static Path flag;

    /** Réservé à qui a créé vente.txt dans le dossier du mod, tant que le serveur ne l'a pas approuvé. */
    static void load(Path dir) {
        flag = dir.resolve("vente.txt");
    }

    public static boolean allowed() {
        return flag != null && Files.exists(flag);
    }

    /** Quantité possédée d'un item, sans les exemplaires du kit. */
    private static int have(String id) {
        int n = 0;
        var bag = Minecraft.getInstance().player.getInventory();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack s = bag.getItem(i);
            if (id.equals(HideoutGuide.id(s)) && !kit(s)) n += s.getCount();
        }
        return n;
    }

    private static boolean kit(ItemStack s) {
        var lore = s.get(DataComponents.LORE);
        return lore != null && Selling.kit(lore.lines().stream().map(Component::getString).toList());
    }

    private void collect() {
        Map<String, Row> all = new LinkedHashMap<>();
        var bag = Minecraft.getInstance().player.getInventory();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack s = bag.getItem(i);
            String id = HideoutGuide.id(s);
            if (id == null) continue;
            boolean kit = kit(s);
            Row r = all.computeIfAbsent(id + kit, k -> new Row());
            r.id = id;
            r.kit = kit;
            r.name = GuideData.clean(s.getHoverName().getString());
            r.icon = s;
            r.count += s.getCount();
            r.worn |= i >= 36;
        }
        for (Row r : all.values()) {
            r.why = r.kit ? Lang.t("Item du kit : invendable", "Kit item: cannot be sold") : r.worn ? Lang.t("Équipé sur toi", "Equipped") : HideoutGuide.keepReason(r.name);
            var prices = HideoutGuide.base().prices(r.id, false);
            if (!prices.isEmpty()) {
                r.price = prices.getFirst().price();
                r.trader = prices.getFirst().trader();
            }
            rows.add(r);
        }
        // À vendre d'abord, puis ce qui est gardé, puis le kit.
        rows.sort(java.util.Comparator.<Row>comparingInt(r -> r.kit ? 2 : r.why != null ? 1 : 0).thenComparing(r -> -(long) r.price * r.count));
    }

    private static boolean same(String a, String b) {
        return GuideData.normalize(ItemBase.trader(a)).equals(GuideData.normalize(ItemBase.trader(b)));
    }

    private List<Row> chosen() {
        return rows.stream().filter(r -> r.on() && r.price > 0).toList();
    }

    private int w() {
        return Math.min(360, width - 20);
    }

    private int x() {
        return (width - w()) / 2;
    }

    private int bottom() {
        return height - 10 - FOOT;
    }

    private int most() {
        return Math.max(0, rows.size() * ROW - (bottom() - TOP));
    }

    @Override
    protected void init() {
        addRenderableWidget(Ui.button(Component.literal(Lang.t("Retour", "Back")), b -> onClose()).bounds(x() + 10, bottom() + 8, 70, 20).build());
        sell = addRenderableWidget(Ui.button(Component.empty(), b -> confirm()).bounds(x() + 86, bottom() + 8, w() - 96, 20).build());
        relabel();
    }

    private void relabel() {
        List<Row> l = chosen();
        long worth = l.stream().mapToLong(r -> (long) r.price * r.count).sum();
        sell.active = !l.isEmpty();
        sell.selected = sure;
        String what = l.size() + Lang.t(l.size() > 1 ? " items, " : " item, ", l.size() > 1 ? " items, " : " item, ") + ItemBase.format(worth) + " kop.";
        sell.setMessage(Component.literal(l.isEmpty() ? Lang.t("Rien à vendre", "Nothing to sell")
                : sure ? Lang.t("Confirmer la vente : ", "Confirm sale: ") + what : Lang.t("Vendre ", "Sell ") + what));
    }

    private void confirm() {
        if (!sure) {
            sure = true;
            relabel();
            return;
        }
        plan = new LinkedHashMap<>();
        worth = new HashMap<>();
        for (Row r : chosen()) {
            plan.computeIfAbsent(r.trader, k -> new ArrayList<>()).add(new Selling.Item(r.id, r.name, r.count));
            worth.merge(r.trader, (long) r.price * r.count, Long::sum);
        }
        minecraft.gui.setScreen(null);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean twice) {
        if (super.mouseClicked(e, twice)) return true;
        if (e.button() != Ui.LEFT || e.x() < x() || e.x() >= x() + w() || e.y() < TOP || e.y() >= bottom()) return false;
        int i = (int) (e.y() - TOP + scroll) / ROW;
        if (i >= rows.size() || rows.get(i).kit) return false;
        Row r = rows.get(i);
        CHOICES.put(r.id, !r.on());
        sure = false;
        relabel();
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        scroll = Math.clamp(scroll - (int) (sy * ROW), 0, most());
        return true;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractBackground(g, mouseX, mouseY, delta);
        Ui.panel(g, x(), 8, w(), height - 16);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        int x = x() + 10, w = w() - 20;
        Ui.title(g, font, getTitle().getString(), x, 16, w);
        g.text(font, Lang.t("Clique sur un item pour le garder ou le vendre", "Click an item to keep or sell it"), x, 31, Ui.MUTED);
        g.enableScissor(x, TOP, x + w, bottom());
        for (int i = 0; i < rows.size(); i++) {
            int y = TOP + i * ROW - scroll;
            if (y + ROW < TOP || y > bottom()) continue;
            row(g, rows.get(i), i, x, y, w);
        }
        g.disableScissor();
        if (rows.isEmpty()) g.centeredText(font, Lang.t("Ton inventaire est vide", "Your inventory is empty"), width / 2, TOP + 20, Ui.MUTED);
    }

    private void row(GuiGraphicsExtractor g, Row r, int i, int x, int y, int w) {
        boolean on = r.on(), sold = on && r.price > 0;
        Ui.stripe(g, i, x, y, w, ROW - 1);
        g.fill(x + 4, y + 6, x + 13, y + 15, 0xFF101110);
        g.outline(x + 4, y + 6, 9, 9, r.kit ? Ui.MUTED : sold ? Ui.GREEN : Ui.TEXT);
        if (sold) g.fill(x + 6, y + 8, x + 11, y + 13, Ui.GREEN);
        g.item(r.icon, x + 18, y + 2);
        String right = sold ? ItemBase.format((long) r.price * r.count) + " kop." : on ? Lang.t("aucun marchand connu", "no known trader") : Lang.t("gardé", "kept");
        g.text(font, right, x + w - 4 - font.width(right), y + 2, sold ? Ui.TITLE : Ui.MUTED);
        g.text(font, RaidLog.cut(font, r.name + (r.count > 1 ? " x" + r.count : ""), w - 48 - font.width(right)), x + 38, y + 2, sold ? Ui.TEXT : Ui.MUTED);
        String note = r.why != null ? r.why : r.trader;
        if (note != null) g.text(font, RaidLog.cut(font, note, w - 42), x + 38, y + 11, r.why != null && !r.kit ? Verdict.PLUS_TARD.color : Ui.MUTED);
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // --- Dans le menu du marchand ---

    private static Selling running;
    private static Screen last;
    /** Ventes validées qui restent à faire, par marchand, et ce qu'elles doivent rapporter. */
    private static Map<String, List<Selling.Item>> plan;
    private static Map<String, Long> worth = Map.of();

    private static long greeted;
    private static int greets;
    private static String greeting = "";

    /** Marchand prévu que le joueur vise, à portée de main : la touche F est faite pour lui. Il en faut trois sur le serveur (il parle avant), six au plus. */
    private static void greet(Minecraft mc, Screen screen) {
        String who = null;
        if (plan != null && screen == null && mc.player != null && mc.hitResult instanceof net.minecraft.world.phys.EntityHitResult hit) {
            for (String t : plan.keySet()) {
                Shelter.Mark m = Shelter.trader(t);
                if (m != null && Math.hypot(m.x() - hit.getEntity().getX(), m.z() - hit.getEntity().getZ()) < 1.5 && Math.abs(m.y() - hit.getEntity().getY()) < 3) who = t;
            }
        }
        if (who == null) {
            greeting = "";
            return;
        }
        long now = System.currentTimeMillis();
        if (!who.equals(greeting)) {
            greeting = who;
            greets = 0;
        }
        if (greets >= 6 || now - greeted < 900) return;
        greets++;
        greeted = now;
        net.minecraft.client.KeyMapping.click(com.mojang.blaze3d.platform.InputConstants.getKey(mc.options.keySwapOffhand.saveString()));
    }

    static void message(String line) {
        if (running != null) running.message(line);
    }

    static void tick(Minecraft mc) {
        Screen screen = mc.gui.screen();
        if (plan != null && (plan.isEmpty() || !Shelter.inHub() || !allowed())) plan = null;
        // Le menu d'un marchand de la liste vient de s'ouvrir : sa part, déjà validée, se vend toute seule.
        String shop = HideoutGuide.shop();
        if (running == null && plan != null && shop != null && screen instanceof DialogScreen<?>) {
            String who = plan.keySet().stream().filter(t -> same(t, shop)).findFirst().orElse(null);
            if (who != null) {
                running = new Selling(plan.remove(who));
                last = screen;
            }
        }
        if (running == null) {
            greet(mc, screen);
            return;
        }
        if (mc.player == null || !(screen instanceof DialogScreen<?> menu)) running.stop(Lang.t("menu fermé", "menu closed"));
        else {
            if (screen != last) running.refreshed();
            last = screen;
            var click = running.step(Selling.read(((DialogAccessor) menu).hideoutguide$dialog()), System.currentTimeMillis(), SellScreen::have);
            if (click != null) menu.runAction(Optional.of(click));
        }
        if (!running.over()) return;
        Selling r = running;
        running = null;
        // Tout s'est bien passé : le menu se referme comme avec Échap.
        if (r.problem() == null && mc.gui.screen() instanceof DialogScreen<?> done) done.onClose();
        HideoutGuide.toast(r.problem() == null ? Lang.t("Vente terminée", "Sale done") : Lang.t("Vente arrêtée : ", "Sale stopped: ") + r.problem(),
                r.sold() + Lang.t(" vendus, +", " sold, +") + ItemBase.format(r.earned()) + " kop." + (r.left().isEmpty() ? "" : Lang.t(", reste ", ", left ") + r.left().size()));
    }

    /** Bouton en haut de l'écran du marchand, ou avancement de la vente. */
    public static void draw(Screen screen, GuiGraphicsExtractor g, int mouseX, int mouseY) {
        if (!(screen instanceof DialogScreen<?>) || running == null) return;
        Font font = Minecraft.getInstance().font;
        String s = running.label() + Lang.t(" · clique pour arrêter", " · click to stop");
        // À gauche de l'icône d'avertissement du jeu, au milieu en haut.
        int w = font.width(s) + 20, x = Math.max(4, screen.width / 2 - 16 - w), y = 4;
        boolean lit = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + 20;
        Ui.panel(g, x, y, w, 20);
        g.text(font, s, x + 10, y + 6, lit ? Ui.TITLE : Ui.TEXT);
    }

    /** Pendant une vente, n'importe quel clic l'arrête. */
    public static boolean clicked(Screen screen, MouseButtonEvent e) {
        if (running == null) return false;
        running.stop(Lang.t("arrêtée par toi", "stopped by you"));
        return true;
    }

    /** Marchands à voir pour finir la vente, le plus proche en premier. */
    static void hud(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        if (plan == null || plan.isEmpty() || mc.player == null || mc.gui.screen() != null) return;
        record Stop(String text, double far) {}
        List<Stop> stops = new ArrayList<>();
        plan.forEach((who, l) -> {
            Shelter.Mark m = Shelter.trader(who);
            double far = m == null ? 1e6 : Math.hypot(m.x() - mc.player.getX(), m.z() - mc.player.getZ());
            String way = m == null ? "" : arrow(m.x() - mc.player.getX(), m.z() - mc.player.getZ(), mc.player.getYRot()) + " " + Math.round(far) + " m · ";
            stops.add(new Stop(way + who + " · " + ItemBase.format(worth.getOrDefault(who, 0L)) + " kop.", far));
        });
        stops.sort(java.util.Comparator.comparingDouble(Stop::far));
        String title = Lang.t("Vente prête : vise ces marchands de près", "Sale ready: look at these traders up close");
        int w = Math.max(mc.font.width(title), stops.stream().mapToInt(s -> mc.font.width(s.text)).max().orElse(0)) + 16, x = (g.guiWidth() - w) / 2, y = 24;
        Hud.panel(g, x, y, w, 18 + stops.size() * 11);
        g.text(mc.font, title, x + 8, y + 5, Ui.TITLE);
        for (int i = 0; i < stops.size(); i++) g.text(mc.font, stops.get(i).text, x + 8, y + 17 + i * 11, Ui.TEXT);
    }

    /** Flèche vers (dx, dz) pour un joueur tourné de yaw degrés. */
    public static String arrow(double dx, double dz, float yaw) {
        double turn = Math.toDegrees(Math.atan2(-dx, dz)) - yaw;
        return "↑↗→↘↓↙←↖".substring(Math.floorMod(Math.round(turn / 45), 8), Math.floorMod(Math.round(turn / 45), 8) + 1);
    }

    /** Boutons sous l'inventaire : le stockage au hub et dans la planque, la vente au hub seulement. */
    public static List<net.minecraft.client.gui.components.Button> buttons(int left, int right, int y, Screen inventory) {
        List<net.minecraft.client.gui.components.Button> out = new ArrayList<>();
        if (Shelter.active()) out.add(Ui.button(Component.literal(Lang.t("Stockage", "Storage")), b -> storage()).bounds(left, y, 84, 20).build());
        if (Shelter.inHub() && allowed()) out.add(Ui.button(Component.literal(Lang.t("Tout vendre…", "Sell all…")), b -> open(inventory)).bounds(right - 84, y, 84, 20).build());
        return out;
    }

    /** La commande du serveur que les joueurs tapent pour ouvrir leur stockage. */
    private static void storage() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        mc.player.closeContainer();
        mc.player.connection.sendCommand("enderchest");
    }

    /** Rouvrir la liste annule la vente prévue : elle se valide de nouveau. */
    public static void open(Screen inventory) {
        Minecraft.getInstance().gui.setScreen(new SellScreen(inventory));
    }
}
