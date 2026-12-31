package hgtest;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.ItemLore;
import java.nio.file.*;
import java.util.List;

/** Ouvre un coffre de test, survole un item, classe et capture, puis quitte. */
public class Scenario {
    static boolean again;
    public static boolean shift;
    static Object beforeArea; private static fr.hideoutguide.Quests.Raid lost;
    private static int pageAt;
    static int step = 0, wait = 0, total = 0;
    static ItemStack item(Item i, String name, int n) {
        ItemStack s = new ItemStack(i, n);
        s.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        s.set(DataComponents.LORE, new ItemLore(List.of(Component.literal("§7Objet de raid"))));
        return s;
    }
    static void hover(Minecraft mc, int slot) throws Exception {
        var scr = (ContainerScreen) mc.gui.screen();
        var s = scr.getMenu().slots.get(slot);
        int left = (scr.width - 176) / 2, top = (scr.height - 168) / 2;
        double scale = mc.getWindow().getGuiScale();
        for (var e : new Object[][]{{"xpos", (left + s.x + 8) * scale}, {"ypos", (top + s.y + 8) * scale}}) {
            var f = mc.mouseHandler.getClass().getDeclaredField((String) e[0]);
            f.setAccessible(true); f.setDouble(mc.mouseHandler, (Double) e[1]);
        }
    }
    static fr.hideoutguide.Progress progress() throws Exception {
        var f = fr.hideoutguide.HideoutGuide.class.getDeclaredField("progress"); f.setAccessible(true);
        return (fr.hideoutguide.Progress) f.get(null);
    }
    static void site(Minecraft mc, String wires) {
        var lines = new java.util.ArrayList<net.minecraft.server.dialog.body.DialogBody>();
        for (String l : new String[]{"Construction: 8h", "Batterie de voiture\n0/1 Trouvé en raid", "Jerrican d'essence\n0/2 (tu en as 1)", "Câble Emmêlé\n" + wires, "Fusible\n1/1", "Tuyau en caoutchouc\n0/1", "Huile machine\n1/1", "100/100 kopecks"})
            lines.add(new net.minecraft.server.dialog.body.PlainMessage(Component.literal(l), 200));
        var common = new net.minecraft.server.dialog.CommonDialogData(Component.literal("Générateur – Niveau 2"), java.util.Optional.empty(), true, false, net.minecraft.server.dialog.DialogAction.CLOSE, lines, List.of());
        var button = new net.minecraft.server.dialog.ActionButton(new net.minecraft.server.dialog.CommonButtonData(Component.literal("Tout donner"), java.util.Optional.empty(), 80), java.util.Optional.empty());
        mc.player.connection.showDialog(net.minecraft.core.Holder.direct(new net.minecraft.server.dialog.NoticeDialog(common, button)), null);
    }
    static fr.hideoutguide.Quests quests() throws Exception {
        var f = fr.hideoutguide.HideoutGuide.class.getDeclaredField("quests"); f.setAccessible(true);
        return (fr.hideoutguide.Quests) f.get(null);
    }
    static void say(Minecraft mc, String text) { mc.player.connection.handleSystemChat(new net.minecraft.network.protocol.game.ClientboundSystemChatPacket(Component.literal("\uDBC0\uDC03 " + text), false)); }
    /** Le monde de test est trop uni pour être reconnu : on lui donne une carte. */
    static void carte() throws Exception {
        var c = fr.hideoutguide.Atlas.Area.class.getDeclaredConstructor(int.class, String.class, String.class); c.setAccessible(true); var a = c.newInstance(77, "", "Test");
        var f = fr.hideoutguide.Atlas.class.getDeclaredField("session"); f.setAccessible(true); var g = fr.hideoutguide.Atlas.Area.class.getDeclaredField("chunks"); g.setAccessible(true);
        ((java.util.Map<Long, int[]>) g.get(a)).putAll((java.util.Map<Long, int[]>) f.get(atlas()));
        var h = fr.hideoutguide.Atlas.class.getDeclaredField("current"); h.setAccessible(true); h.set(atlas(), a);
    }
    /** Couleur, dans le pack, de tous les blocs de chaque teinte de Minecraft. */
    static void teintes(net.minecraft.client.Minecraft mc) {
        for (var b : net.minecraft.core.registries.BuiltInRegistries.BLOCK) {
            var s = b.defaultBlockState(); int c = s.getMapColor(mc.level, mc.player.blockPosition()).col;
            if (c == 0) continue;
            try { System.out.println(String.format("TEINTE %06x %06x %s", c, fr.hideoutguide.Skin.sample(mc.level, mc.player.blockPosition(), s) & 0xFFFFFF, net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(b).getPath())); } catch (Exception e) { System.out.println("TEINTE ERREUR " + b + " " + e); }
        }
    }
    static String EXIT;
    static void sortie(Minecraft mc, int far, int near) {
        var eye = mc.player.getEyePosition(); var v = mc.player.getViewVector(1f); var at = eye.add(v.scale(near)); var real = eye.add(v.scale(far));
        EXIT = (int) Math.floor(real.x) + "," + (int) Math.floor(real.z);
        mc.player.connection.sendCommand(String.format(java.util.Locale.ROOT, "summon text_display %.3f %.3f %.3f {text:\"%dm\",billboard:\"center\"}", at.x, at.y, at.z, far));
    }
    static int now(String item) throws Exception { return fr.hideoutguide.Progress.sum(progress().needs(item), true); }
    static fr.hideoutguide.GuideData data() throws Exception {
        var f = fr.hideoutguide.HideoutGuide.class.getDeclaredField("data"); f.setAccessible(true);
        return (fr.hideoutguide.GuideData) f.get(null);
    }
    private static Object wasRaid;
    private static int wasGround;

    /** Fait croire au mod que le joueur est au hub, puis remet tout en place. */
    static void hub(boolean on) throws Exception {
        var sc = Class.forName("fr.hideoutguide.Shelter");
        var h = sc.getDeclaredField("hub"); h.setAccessible(true); h.setBoolean(null, on);
        var l = sc.getDeclaredField("level"); l.setAccessible(true); l.set(null, net.minecraft.client.Minecraft.getInstance().level);
        var r = Class.forName("fr.hideoutguide.GuideMap").getDeclaredField("raid"); r.setAccessible(true);
        var g = fr.hideoutguide.Atlas.class.getDeclaredField("ground"); g.setAccessible(true);
        if (on) { wasRaid = r.get(null); wasGround = g.getInt(atlas()); r.set(null, null); g.setInt(atlas(), 0); }
        else { r.set(null, wasRaid); g.setInt(atlas(), wasGround); }
    }

    static fr.hideoutguide.Atlas atlas() throws Exception {
        var f = Class.forName("fr.hideoutguide.GuideMap").getDeclaredField("atlas"); f.setAccessible(true);
        return (fr.hideoutguide.Atlas) f.get(null);
    }
    static void button(Minecraft mc, String text) {
        for (var c : List.copyOf(mc.gui.screen().children())) if (c instanceof net.minecraft.client.gui.components.Button b && b.getMessage().getString().equals(text)) { b.onPress(new KeyEvent(0, 0, 0)); return; }
        System.out.println("HGTEST bouton absent " + text);
    }
    static java.util.List<net.minecraft.client.gui.components.events.GuiEventListener> all(net.minecraft.client.gui.components.events.ContainerEventHandler h) {
        var out = new java.util.ArrayList<net.minecraft.client.gui.components.events.GuiEventListener>();
        for (var c : h.children()) { out.add(c); if (c instanceof net.minecraft.client.gui.components.events.ContainerEventHandler k) out.addAll(all(k)); }
        return out;
    }
    static boolean waited;
    static long before;
    static long captures(Minecraft mc) throws Exception {
        try (var s = Files.list(mc.gameDirectory.toPath().resolve("config/hideoutguide/captures"))) { return s.count(); }
    }
    static void press(Minecraft mc, String key) {
        boolean used = mc.gui.screen().keyPressed(new KeyEvent(InputConstants.getKey(key).getValue(), 0, 0));
        System.out.println("HGTEST touche " + key + " utilisee=" + used);
    }
    static void glisse(Minecraft mc, String what) throws Exception {
        var s = mc.gui.screen(); var f = s.getClass().getSuperclass().getDeclaredField("x"); f.setAccessible(true); double avant = f.getDouble(s);
        var e = new net.minecraft.client.input.MouseButtonEvent(s.width / 2.0, s.height / 2.0 + 40, new net.minecraft.client.input.MouseButtonInfo(1, 0));
        s.mouseClicked(e, false); s.mouseDragged(e, 25, 0); s.mouseReleased(e);
        System.out.println("HGTEST glisser " + what + " : " + avant + " -> " + f.getDouble(s));
    }
    /** Même chemin que la vraie souris : bouton, mouvement, relâché. */
    static void vraieSouris(Minecraft mc, String what, String view, double fx, double fy) throws Exception {
        var h = mc.mouseHandler; Object s = mc.gui.screen(); Class<?> c = s.getClass();
        if (view.isEmpty()) c = c.getSuperclass(); else { var p = c.getDeclaredField(view); p.setAccessible(true); s = p.get(s); c = s.getClass(); }
        var f = c.getDeclaredField("x"); f.setAccessible(true); double avant = f.getDouble(s);
        for (var e : java.util.Map.of("xpos", mc.getWindow().getScreenWidth() * fx, "ypos", mc.getWindow().getScreenHeight() * fy).entrySet()) { var p = h.getClass().getDeclaredField(e.getKey()); p.setAccessible(true); p.setDouble(h, e.getValue()); }
        var gauche = new net.minecraft.client.input.MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0);
        h.onButton(mc.getWindow().handle(), gauche, 1);
        var dx = h.getClass().getDeclaredField("accumulatedDX"); dx.setAccessible(true); dx.setDouble(h, 60);
        h.handleAccumulatedMovement();
        h.onButton(mc.getWindow().handle(), gauche, 0);
        System.out.println("HGTEST FIN souris " + what + " : " + avant + " -> " + f.getDouble(s) + " fenetre active=" + mc.isWindowActive());
    }
    static void fiche(Minecraft mc, String button) throws Exception {
        var f = Class.forName("fr.hideoutguide.ItemSheet").getDeclaredField(button); f.setAccessible(true); int[] b = (int[]) f.get(null);
        System.out.println("HGTEST FIN fiche " + button + "=" + java.util.Arrays.toString(b) + (b == null ? "" : " clic=" + mc.gui.screen().mouseClicked(new net.minecraft.client.input.MouseButtonEvent((b[0] + b[2]) / 2.0, (b[1] + b[3]) / 2.0, new net.minecraft.client.input.MouseButtonInfo(1, 0)), false)));
    }
    static void abri(String what) throws Exception {
        var v = Class.forName("fr.hideoutguide.Shelter").getDeclaredMethod("visible"); v.setAccessible(true); var a = Class.forName("fr.hideoutguide.Shelter").getDeclaredMethod("active"); a.setAccessible(true);
        System.out.println("HGTEST abri " + what + " actif=" + a.invoke(null) + " " + v.invoke(null));
    }
    static ChestMenu fouille(String what, boolean box) {
        var c = new SimpleContainer(54);
        for (int i = 0; i < 54; i++) c.setItem(i, model(item(Items.PAPER, "Papier", 1), "qore:storage_blank"));
        c.setItem(2, item(Items.IRON_NUGGET, box ? "Arbalète" : "Mon marteau", 1)); if (box) c.setItem(3, item(Items.STICK, "Carreau", 4));
        c.setItem(45, model(item(Items.CHEST, "Conteneur", 2), "minecraft:chest")); c.setItem(51, model(item(Items.PAPER, "Sac de soldat (à toi)", 1), "hideout:sidor")); c.setItem(53, model(item(Items.PAPER, "Fermer", 1), "qore:storage_close"));
        return ChestMenu.sixRows(77, Minecraft.getInstance().player.getInventory(), c);
    }
    static ChestMenu corps() {
        var c = new SimpleContainer(54);
        for (int i = 0; i < 54; i++) c.setItem(i, model(item(Items.PAPER, "\uDBC0\uDC01", 1), "qore:storage_blank"));
        c.setItem(5, item(Items.STICK, "Bocal de cornichons", 1)); c.setItem(3, item(Items.IRON_NUGGET, "Clé Rouillée", 1));
        c.setItem(45, model(item(Items.PAPER, "Corps de qore.bestiary.hideout_host", 1), "minecraft:skeleton_skull")); c.setItem(53, model(item(Items.PAPER, "Fermer", 1), "qore:storage_close"));
        return ChestMenu.sixRows(78, Minecraft.getInstance().player.getInventory(), c);
    }
    static void exits(String when) throws Exception {
        var e = Class.forName("fr.hideoutguide.Exits"); var n = e.getDeclaredMethod("name", fr.hideoutguide.Atlas.Point.class); n.setAccessible(true); var o = e.getDeclaredMethod("mine", fr.hideoutguide.Atlas.Point.class); o.setAccessible(true);
        StringBuilder s = new StringBuilder(); for (var p : atlas().visible()) if (p.exit()) s.append(p.x).append(',').append(p.z).append(' ').append(n.invoke(null, p)).append(' ').append(o.invoke(null, p)).append(" ; ");
        System.out.println("HGTEST noms sorties " + when + "=" + s);
    }
    static ItemStack model(ItemStack s, String id) { s.set(DataComponents.ITEM_MODEL, net.minecraft.resources.Identifier.parse(id)); return s; }
    public static void tick(Minecraft mc) {
        if (++total > 4800) { System.out.println("HGTEST DELAI DEPASSE etape " + step + " ecran " + mc.gui.screen()); mc.stop(); return; }
        if (wait-- > 0) return;
        try { switch (step) {
            case 0 -> { if (!(mc.gui.screen() instanceof TitleScreen) || mc.gui.overlay() != null) return;
                CreateWorldScreen.testWorld(mc, () -> {}); step++; }
            case 1 -> { if (mc.gui.screen() instanceof CreateWorldScreen s) { var m = CreateWorldScreen.class.getDeclaredMethod("onCreate"); m.setAccessible(true); m.invoke(s); wait = 20; return; }
                if (mc.gui.screen() instanceof net.minecraft.client.gui.screens.ConfirmScreen s) { var f = net.minecraft.client.gui.screens.ConfirmScreen.class.getDeclaredField("callback"); f.setAccessible(true); ((it.unimi.dsi.fastutil.booleans.BooleanConsumer) f.get(s)).accept(true); wait = 20; return; }
                if (mc.player == null || mc.gui.screen() != null) return;
                fr.hideoutguide.Progress p = progress(); p.setLevel("Generator", 1);
                mc.player.getInventory().setItem(9, item(Items.STICK, "Planches", 2));
                var c = new SimpleContainer(27);
                c.setItem(0, item(Items.STICK, "§ePlanches", 1));
                c.setItem(2, item(Items.GLASS_BOTTLE, "Tube en cuivre", 1));
                c.setItem(4, item(Items.BONE, "Vieil os", 3));
                c.setItem(6, item(Items.PAPER, "Item inconnu", 1));
                String[] inv = {"Écrous et boulons", "Tôle", "Bocal en verre", "Fluconazole", "Savon", "Ampoule", "Touchonka", "Câble Emmêlé", "Graines"};
                for (int i = 0; i < inv.length; i++) mc.player.getInventory().setItem(10 + i, item(Items.IRON_NUGGET, inv[i], 1 + i));
                mc.gui.setScreen(new ContainerScreen(ChestMenu.threeRows(99, mc.player.getInventory(), c), mc.player.getInventory(), Component.literal("Caisse de raid")));
                hover(mc, 0); step++; wait = 20; }
            // Menu de fouille de Hideout : fausse barre d'onglets, touche F et décor affiché.
            case 700 -> { mc.gui.setScreen(null); carte(); for (String c : List.of("setblock 175 5 177 air", "summon item_display 175.5 5 178.5 {item:{id:\"minecraft:paper\",count:1,components:{\"minecraft:item_model\":\"hideout:ground_stash\"}}}", "tp @s 175.5 4 175.5 0 0")) mc.player.connection.sendCommand(c); step = 701; wait = 30; }
            case 701 -> { mc.gui.setScreen(new ContainerScreen(fouille("ConteneurConteneurToiToiConteneur", true), mc.player.getInventory(), Component.literal("ConteneurConteneurToiToiConteneur"))); step = 702; wait = 10; }
            case 702 -> { mc.gui.setScreen(new ContainerScreen(fouille("sac", false), mc.player.getInventory(), Component.literal("Sac de soldatConteneurToiToiConteneur"))); step = 703; wait = 10; }
            case 703 -> { mc.gui.setScreen(null); step = 704; wait = 25; }
            case 704 -> { var p = mc.gameDirectory.toPath().resolve("config/hideoutguide/conteneurs.json"); System.out.println("HGTEST fouille F=" + Files.readString(p).replaceAll("\\s+", " ")); step = 710; wait = 5; }
            // Mob tué puis fouillé, et radio en attente : comme dans un vrai raid.
            case 710 -> { var m = Class.forName("fr.hideoutguide.Exits").getDeclaredMethod("menu", Minecraft.class, String.class); m.setAccessible(true); int d = (int) Math.round(Math.hypot(60.5 - mc.player.getX(), -59.5 - mc.player.getZ()));
                m.invoke(null, mc, "Radio [Alisa] Rappelle dans 30 s. Marquer une sortie gratuite · " + d + " m Marquer une sortie sans sac · 999 m"); exits("deux types"); atlas().addExit(atlas().current(), 178, 215);
                for (String c : List.of("kill @e[type=item_display]", "summon area_effect_cloud 175.5 5 178.5 {Duration:100000,Radius:0.5f,Tags:[\"mob\"],Passengers:[{id:\"minecraft:item_display\",item:{id:\"minecraft:paper\",count:1,components:{\"minecraft:item_model\":\"qore:mob_infected_host/head\"}}}]}", "tp @s 175.5 4 175.5 0 0")) mc.player.connection.sendCommand(c); step = 711; wait = 25; }
            case 711 -> { Screenshot.grab(mc, false); net.minecraft.client.KeyMapping.click(InputConstants.getKey("key.mouse.left")); step = 712; wait = 6; }
            case 712 -> { data().toggleHitboxes(); for (String c : List.of("kill @e[type=item_display]", "kill @e[tag=mob]", "kill @e[type=interaction]", "summon item_display 174.5 4 180.5 {item:{id:\"minecraft:paper\",count:1,components:{\"minecraft:item_model\":\"qore:mob_infected_host/head\"}}}", "summon area_effect_cloud 174.7 4 180.5 {Duration:100000,Radius:0.5f,Tags:[\"mob\"],Passengers:[{id:\"minecraft:interaction\",width:0.8f,height:1.9f}]}",
                    "summon area_effect_cloud 177.5 4 180.5 {Duration:100000,Radius:0.5f,Tags:[\"mob\"],Passengers:[{id:\"minecraft:interaction\",width:0.8f,height:1.9f}]}", "tp @s 175.5 4 175.5 0 0")) mc.player.connection.sendCommand(c); step = 7120; wait = 40; }
            case 7120 -> { Screenshot.grab(mc, false); var fm = Class.forName("fr.hideoutguide.Hitboxes").getDeclaredMethod("find", net.minecraft.client.Minecraft.class); fm.setAccessible(true); System.out.println("HGTEST hitbox mobs=" + ((List<?>) fm.invoke(null, mc)).size() + " (1, la zone sans creature est ignoree)"); mc.player.connection.sendCommand("fill 173 4 178 176 6 178 stone"); step = 7121; wait = 20; }
            case 7121 -> { Screenshot.grab(mc, false); mc.player.connection.sendCommand("fill 173 4 178 176 6 178 air"); mc.player.connection.sendCommand("kill @e[type=interaction]"); mc.gui.setScreen(new fr.hideoutguide.SettingsScreen(null, data())); step = 7122; wait = 10; }
            case 7122 -> { Screenshot.grab(mc, false); data().toggleHitboxes(); mc.gui.setScreen(null); step = 7123; wait = 10; }
            case 7123 -> { for (String c : List.of("kill @e[type=item_display]", "kill @e[tag=mob]", "summon item_display 175.5 5 178.5 {item:{id:\"minecraft:paper\",count:1,components:{\"minecraft:item_model\":\"qore:mob_infected_host/head\"}}}")) mc.player.connection.sendCommand(c); step = 713; wait = 50; }
            case 713 -> { mc.gui.setScreen(new ContainerScreen(corps(), mc.player.getInventory(), Component.literal("qore.bestiary.hideout_hostqore.bestiary.hideout_hostToiToiqore.bestiary.hideout_host · Corps"))); step = 714; wait = 10; }
            case 714 -> { mc.player.connection.sendCommand("give @s stick[custom_name=\"Bocal de cornichons\"] 1"); step = 715; wait = 8; }
            case 715 -> { mc.gui.setScreen(new ContainerScreen(corps(), mc.player.getInventory(), Component.literal("qore.bestiary.hideout_host · Corps"))); step = 716; wait = 6; }
            case 716 -> { mc.gui.setScreen(null); exits("apres corps"); step = 7160; wait = 25; }
            case 7160 -> { var fo = mc.gameDirectory.toPath().resolve("formes.json"); if (Files.exists(fo)) fr.hideoutguide.Silhouette.load(Files.readString(fo)); System.out.println("HGTEST silhouettes=" + fr.hideoutguide.Silhouette.known.keySet());
                data().nextSounds(); mc.player.connection.sendCommand("scoreboard objectives add quete dummy \"DE LA LUMIERE AU DEP\uE002...\uE0023 ampoules de raid\uE002pour Kulibin. Fouille\uE002Lukoshko ou les locaux\uE002techniques.\uE002Toutes les quetes : \uE002G\""); mc.player.connection.sendCommand("scoreboard objectives setdisplay sidebar quete"); step = 7161; wait = 20; }
            case 7161 -> { var to = fr.hideoutguide.HideoutGuide.class.getDeclaredMethod("toast", String.class, String.class); to.setAccessible(true); to.invoke(null, "Ampoule : 1 / 3", "Pour De la lumière au dépôt"); to.invoke(null, "Bilan du raid : +259 kop.", "5 mobs tués, 3 conteneurs. Le détail est dans l'onglet Raids de la touche H"); mc.player.connection.sendCommand("playsound minecraft:entity.zombie.hurt hostile @s ~8 ~ ~-8 2"); step = 7162; wait = 6; }
            case 7162 -> { Screenshot.grab(mc, false); mc.player.connection.sendCommand("playsound minecraft:entity.generic.explode hostile @s ~-9 ~ ~ 4"); step = 7163; wait = 12; }
            case 7163 -> { Screenshot.grab(mc, false); var he = Class.forName("fr.hideoutguide.Echo").getDeclaredField("heard"); he.setAccessible(true); System.out.println("HGTEST bruits=" + he.get(null)); data().nextSounds(); mc.player.connection.sendCommand("playsound minecraft:entity.zombie.hurt hostile @s ~8 ~ ~-8 2"); step = 7164; wait = 5; }
            case 7164 -> { Screenshot.grab(mc, false); data().nextSounds(); mc.options.guiScale().set(1); mc.resizeGui(); mc.gui.setScreen(new fr.hideoutguide.HudScreen(null)); step = 7165; wait = 10; }
            case 7165 -> { Screenshot.grab(mc, false); drag(mc, 60, 60, 640, 640); drag(mc, 1180, 100, 60, 400); step = 71651; wait = 6; }
            case 71651 -> { drag(mc, 640, 640, 640, 640); for (int k = 0; k < 6; k++) mc.gui.screen().mouseScrolled(640, 640, 0, 1); mc.gui.screen().mouseScrolled(80, 395, 0, 1); step = 71652; wait = 6; }
            case 71652 -> { Screenshot.grab(mc, false); for (String el : List.of("sac", "quete", "alertes")) { var bx = Class.forName("fr.hideoutguide.Hud").getDeclaredField("boxes"); bx.setAccessible(true); int[] b = ((java.util.Map<String, int[]>) bx.get(null)).get(el); System.out.println("HGTEST boite " + el + "=" + java.util.Arrays.toString(b)); if (b != null) { mc.gui.screen().mouseScrolled(b[0] + 6, b[1] + b[3] / 2.0, 0, 1); } } step = 71653; wait = 6; }
            case 71653 -> { Screenshot.grab(mc, false); System.out.println("HGTEST tailles=" + new com.google.gson.Gson().toJson(data().sizes())); step = 7166; wait = 5; }
            case 7166 -> { Screenshot.grab(mc, false); System.out.println("HGTEST hud places=" + new com.google.gson.Gson().toJson(data().hud())); mc.gui.setScreen(null);
                var to = fr.hideoutguide.HideoutGuide.class.getDeclaredMethod("toast", String.class, String.class); to.setAccessible(true); to.invoke(null, "Ampoule : 2 / 3", "Pour De la lumière au dépôt"); step = 7167; wait = 20; }
            case 7167 -> { Screenshot.grab(mc, false); data().hud().clear(); data().sizes().clear(); step = 7168; wait = 10; }
            case 7168 -> { Screenshot.grab(mc, false); data().nextStyle(); step = 7169; wait = 5; }
            case 7169 -> { Screenshot.grab(mc, false); data().nextStyle(); mc.options.guiScale().set(3); mc.resizeGui(); mc.player.connection.sendCommand("scoreboard objectives remove quete"); step = 500; wait = 80; }
            // Faux bunker à deux étages : murs, pièces et panneaux comme sur le serveur.
            case 950 -> { mc.gui.setScreen(null); for (String c : List.of("fill 0 4 0 24 14 24 stone", "fill 2 5 2 11 8 22 air", "fill 13 5 2 22 8 22 air", "fill 11 5 11 13 7 13 air", "fill 2 4 2 11 4 22 oak_planks", "fill 13 4 2 22 4 22 bricks", "fill 2 10 2 22 13 22 air", "fill 2 9 2 22 9 22 polished_andesite",
                    "summon text_display 4.5 7 4.5 {text:\"Générateur\"}", "summon text_display 4.5 7 4.5 {text:\"Niveau 2\"}", "summon text_display 4.5 7 4.5 {text:\"2/2\"}", "summon text_display 19.5 6 18.5 {text:\"Éclairage\"}", "summon text_display 19.5 6 18.5 {text:\"Niveau 1\"}", "summon text_display 19.5 6 18.5 {text:\"0/2\"}", "summon text_display 10.5 11 10.5 {text:\"Cuisine\"}", "summon text_display 10.5 11 10.5 {text:\"Niveau 1\"}",
                    "gamemode survival", "tp @s 8.5 5 12.5")) mc.player.connection.sendCommand(c);
                var f = Class.forName("fr.hideoutguide.Shelter").getDeclaredField("bunker"); f.setAccessible(true); f.setBoolean(null, true);
                var m = Class.forName("fr.hideoutguide.Shelter").getDeclaredField("marks"); m.setAccessible(true); ((java.util.Map<?, ?>) m.get(null)).clear(); step = 951; wait = 80; }
            case 951 -> { abri("bas"); Screenshot.grab(mc, false); net.minecraft.client.KeyMapping.click(InputConstants.getKey("key.keyboard.y")); step = 952; wait = 30; }
            case 952 -> { System.out.println("HGTEST abri écran=" + mc.gui.screen()); Screenshot.grab(mc, false); mc.gui.setScreen(null); mc.player.connection.sendCommand("tp @s 8.5 10 12.5"); step = 953; wait = 80; }
            case 953 -> { abri("haut"); net.minecraft.client.KeyMapping.click(InputConstants.getKey("key.keyboard.y")); step = 954; wait = 30; }
            case 954 -> { Screenshot.grab(mc, false); mc.gui.setScreen(null); var f = Class.forName("fr.hideoutguide.Shelter").getDeclaredField("bunker"); f.setAccessible(true); f.setBoolean(null, false);
                for (String c : List.of("tp @s 40.5 6 12.5", "fill 32 4 4 38 4 20 bricks", "fill 41 4 4 47 4 20 oak_planks")) mc.player.connection.sendCommand(c); step = 955; wait = 100; }
            case 955 -> { mc.gui.setScreen(new fr.hideoutguide.MapScreen()); step = 956; wait = 20; }
            case 956 -> { for (int i = 0; i < 8; i++) mc.gui.screen().mouseScrolled(mc.gui.screen().width / 2.0, mc.gui.screen().height / 2.0, 0, 1); step = 957; wait = 20; }
            case 957 -> { Screenshot.grab(mc, false); vraieSouris(mc, "grande carte", "", 0.5, 0.6); glisse(mc, "zoom fort"); for (int i = 0; i < 40; i++) mc.gui.screen().mouseScrolled(mc.gui.screen().width / 2.0, mc.gui.screen().height / 2.0, 0, -1); step = 958; wait = 20; }
            case 958 -> { glisse(mc, "tout dézoomé"); Screenshot.grab(mc, false); step = 959; wait = 10; }
            // Une maison fermée : son intérieur remplace le toit.
            case 959 -> { mc.gui.setScreen(null); for (String c : List.of("fill 30 4 30 44 9 40 stone_bricks", "fill 31 4 31 43 7 39 air", "fill 31 3 31 43 3 39 oak_planks", "fill 37 4 31 37 7 36 stone_bricks", "tp @s 34.5 4 34.5 40 0")) mc.player.connection.sendCommand(c); step = 960; wait = 160; }
            case 960 -> { Screenshot.grab(mc, false); mc.gui.setScreen(new fr.hideoutguide.MapScreen()); step = 961; wait = 10; }
            case 961 -> { for (var w : mc.gui.screen().children()) if (w instanceof net.minecraft.client.gui.components.Button b && b.getMessage().getString().equals("Ma position")) b.onPress(new net.minecraft.client.input.KeyEvent(257, 0, 0)); step = 962; wait = 60; }
            case 962 -> { Screenshot.grab(mc, false); mc.gui.setScreen(null); step = 17; wait = 10; }
            case 900 -> { total = 0; if (Files.exists(mc.gameDirectory.toPath().resolve("config/hgpilote/fin"))) step = 17; wait = 20; }
            // Mode court : l'éditeur de l'affichage, puis « Tout vendre » et ses marchands à voir.
            case 7000 -> { fr.hideoutguide.HideoutGuide.serverMessage("Ami_1 est prêt !");
                for (String n : List.of("Ami_1", "Ennemi")) { var rp = new net.minecraft.client.player.RemotePlayer(mc.level, new com.mojang.authlib.GameProfile(java.util.UUID.nameUUIDFromBytes(n.getBytes()), n)); rp.setId(n.equals("Ennemi") ? 990001 : 990002); rp.setPos(mc.player.getX() + (n.equals("Ennemi") ? -12 : 12), mc.player.getY(), mc.player.getZ() + 8); mc.level.addEntity(rp); }
                var hf = Class.forName("fr.hideoutguide.Allies").getDeclaredMethod("here", net.minecraft.client.Minecraft.class); hf.setAccessible(true); System.out.println("HGTEST allies=" + ((List<net.minecraft.world.entity.player.Player>) hf.invoke(null, mc)).stream().map(p -> p.getGameProfile().name()).toList());
                step = 69990; wait = 20; }
            case 69990 -> { var bx = fr.hideoutguide.Containers.class.getDeclaredField("boxes"); bx.setAccessible(true);
                var box = new fr.hideoutguide.Containers.Box(); box.carte = atlas().current() == null ? 0 : atlas().current().id; box.x = mc.player.getBlockX() + 2; box.y = mc.player.getBlockY(); box.z = mc.player.getBlockZ() + 2; box.modele = "hideout:ration_crate"; box.type = "decor"; box.repere = true; box.dernier = System.currentTimeMillis();
                ((List<fr.hideoutguide.Containers.Box>) bx.get(null)).add(box);
                System.out.println("HGTEST reperes=" + fr.hideoutguide.Containers.spotted() + " searchable ration=" + fr.hideoutguide.Containers.searchable("hideout:ration_crate") + " carton=" + fr.hideoutguide.Containers.searchable("hideout:cardboard_box"));
                var st = new fr.hideoutguide.StatsScreen(null); mc.gui.setScreen(st); step = 69991; wait = 15; }
            case 69991 -> { Screenshot.grab(mc, false);
                var m = fr.hideoutguide.Containers.class.getDeclaredMethod("mine", int.class); m.setAccessible(true); var spots = (List<?>) m.invoke(null, atlas().current() == null ? 0 : atlas().current().id);
                boolean rep = spots.stream().anyMatch(s -> { try { var f = s.getClass().getDeclaredField("spotted"); f.setAccessible(true); return f.getBoolean(s); } catch (Exception e) { return false; } });
                System.out.println("HGTEST mine spots=" + spots.size() + " dont repere=" + rep); if (!rep) System.out.println("HGTEST ERREUR repere absent de la carte");
                if (!data().looted()) data().toggleLooted(); mc.gui.setScreen(new fr.hideoutguide.MapScreen()); step = 69992; wait = 15; }
            case 69992 -> { Screenshot.grab(mc, false); mc.gui.setScreen(null); step = 70001; wait = 10; }
            case 70001 -> { Screenshot.grab(mc, false); mc.gui.setScreen(new fr.hideoutguide.MapScreen()); step = 70002; wait = 15; }
            case 70002 -> { Screenshot.grab(mc, false); var bf = Class.forName("fr.hideoutguide.Details").getDeclaredField("bundled"); bf.setAccessible(true); var cf = fr.hideoutguide.Atlas.class.getDeclaredField("current"); cf.setAccessible(true); var af = fr.hideoutguide.Atlas.class.getDeclaredField("areas"); af.setAccessible(true); beforeArea = cf.get(atlas()); for (var a : (List<?>) af.get(atlas())) { var idf = a.getClass().getDeclaredField("id"); idf.setAccessible(true); if (idf.getInt(a) == bf.getInt(null)) cf.set(atlas(), a); }
                var st = new fr.hideoutguide.StatsScreen(null); mc.gui.setScreen(st); st.open("loot"); step = 70003; wait = 15; }
            case 70003 -> { Screenshot.grab(mc, false); ((fr.hideoutguide.StatsScreen) mc.gui.screen()).open("mobs"); step = 70004; wait = 15; }
            case 70004 -> { Screenshot.grab(mc, false); var cf = fr.hideoutguide.Atlas.class.getDeclaredField("current"); cf.setAccessible(true); cf.set(atlas(), beforeArea);
                var rs = quests().raids(); for (int i = 0; i < rs.size() && i < 2; i++) rs.get(i).groupe = i == 0 ? List.of("Ami_1") : List.of(); mc.gui.setScreen(null); net.minecraft.client.KeyMapping.click(InputConstants.getKey("key.keyboard.h")); step = 70006; wait = 10; }
            case 70006 -> { button(mc, "Raids"); step = 70007; wait = 15; }
            case 70007 -> { Screenshot.grab(mc, false); if (!quests().raids().isEmpty()) mc.gui.setScreen(new fr.hideoutguide.RunScreen(null, quests().raids().getFirst())); step = 70008; wait = 15; }
            case 70008 -> { Screenshot.grab(mc, false); mc.gui.setScreen(null); step = 70005; wait = 5; }
            case 70005 -> { mc.gui.setScreen(new fr.hideoutguide.HudScreen(null)); step = 7001; wait = 30; }
            case 7001 -> { Screenshot.grab(mc, false); mc.gui.setScreen(null); Files.writeString(mc.gameDirectory.toPath().resolve("config/hideoutguide/vente.txt"), ""); hub(true);
                var sh = Class.forName("fr.hideoutguide.Shelter"); var tf = sh.getDeclaredField("traders"); tf.setAccessible(true); var mf = sh.getDeclaredField("marks"); mf.setAccessible(true);
                for (String n : List.of("Zhanna", "Komendant")) { ((java.util.Set<String>) tf.get(null)).add(n); ((java.util.Map<String, Object>) mf.get(null)).put(n, new fr.hideoutguide.Shelter.Mark(n, "", mc.player.getX() + (n.equals("Zhanna") ? 14 : -30), mc.player.getY(), mc.player.getZ() + 3, false)); }
                mc.player.connection.sendCommand("tp @s 20.5 4 20.5"); mc.player.connection.sendCommand("setblock 20 4 23 barrel{CustomName:\"Conteneur sécurisé\",Items:[{Slot:0b,id:\"minecraft:iron_nugget\",count:3}]}"); step = 70010; wait = 40; }
            case 70010 -> { quests().safe(new java.util.TreeMap<>(java.util.Map.of("Vieil item", 1))); var uf = Class.forName("fr.hideoutguide.RaidLog").getDeclaredField("unchecked"); uf.setAccessible(true); var old = new fr.hideoutguide.Quests.Raid(); old.securise = quests().safe(); uf.set(null, old); lost = old;
                mc.gameMode.useItemOn(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(new net.minecraft.world.phys.Vec3(20.5, 4.5, 23), net.minecraft.core.Direction.NORTH, new net.minecraft.core.BlockPos(20, 4, 23), false)); step = 70011; wait = 30; }
            case 70011 -> { System.out.println("HGTEST conteneur au hub ecran=" + (mc.gui.screen() == null ? null : mc.gui.screen().getTitle().getString()) + " lu=" + quests().safe() + " recap=" + lost.securise); Screenshot.grab(mc, false); mc.player.closeContainer(); step = 51111; wait = 20; }
            case 2 -> { if (Boolean.getBoolean("hgtest.vente")) { mc.gui.setScreen(null); step = 7000; wait = 20; return; } if (Boolean.getBoolean("hgtest.abri")) { step = 950; wait = 5; return; } if (Boolean.getBoolean("hgtest.pilote")) { mc.gui.setScreen(null); for (String c : List.of("gamemode survival", "tp @s 20.5 4 20.5", "fill 17 4 23 23 6 23 stone", "setblock 20 5 28 barrel{Items:[{Slot:0b,id:\"minecraft:iron_nugget\",count:2}]}")) mc.player.connection.sendCommand(c); step = 900; wait = 60; System.out.println("HGTEST PRET"); return; } if (Boolean.getBoolean("hgtest.recap")) { mc.gui.setScreen(null); mc.player.connection.sendCommand("gamemode survival"); say(mc, "Si tu meurs ou si ton temps s'écoule, tu perds tout."); step = 400; wait = 80; return; } if (Boolean.getBoolean("hgtest.teintes")) { teintes(mc); step = 17; return; } hover(mc, 0); if (!again) { again = true; wait = 5; return; } Screenshot.grab(mc, false); shift = true; step = 20; wait = 10; }
            case 20 -> { hover(mc, 0); if (again) { again = false; wait = 5; return; } Screenshot.grab(mc, false); shift = false; step = 3; wait = 15; }
            case 3 -> { hover(mc, 6); step++; wait = 10; }
            case 4 -> { press(mc, "key.keyboard.k"); step++; wait = 20; }
            case 5 -> { hover(mc, 6); Screenshot.grab(mc, false); press(mc, "key.keyboard.j"); step++; wait = 40; }
            case 6 -> { mc.gui.setScreen(null); mc.player.connection.sendCommand("gamemode survival"); step = 59; wait = 60; }
            case 59 -> { var s = item(Items.STICK, "Planches", 2); mc.player.getInventory().setItem(9, s);
                String[] inv = {"Écrous et boulons", "Tôle", "Bocal en verre", "Fluconazole", "Savon", "Ampoule", "Touchonka"};
                for (int i = 0; i < inv.length; i++) mc.player.getInventory().setItem(10 + i, item(Items.IRON_NUGGET, inv[i], 1 + i));
                mc.gui.hud.getTabList().setHeader(Component.literal("52278").append(Component.literal(mc.getUser().getName()).withStyle(st -> st.withColor(1))).append(Component.literal("11.6 / 29 kg").withStyle(st -> st.withColor(2))).append("Charge"));
                { var hd = Component.empty(); int hc = 1; for (String hs : new String[]{"52278", mc.getUser().getName(), "2", "Effets actifs", "/100", "64", "Santé", "0:57", "Saignement", "Mets un bandage", "/116", "93", "Stamina", "/100", "91", "Eau", "Frissons", "/100", "93", "Nourritu...", "Trouve de la chaleur", "/1000", "0", "Radiations", "%", "10", "Le Gris", "%", "52", "Froid", "+14%", "Vitesse de fouille", "+2%", "Précision au tir", "11.6 / 29 kg", "Charge"}) { int hk = hc++; hd.append(Component.literal(hs).withStyle(st -> st.withColor(hk))); } mc.gui.hud.getTabList().setHeader(hd); } mc.gui.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player)); step = 60; wait = 40; }
            case 60 -> { bagItem(mc); mc.options.guiScale().set(1); mc.resizeGui(); step = 601; wait = 10; }
            case 601 -> { System.out.println("HGTEST jauges echelle=" + mc.getWindow().getGuiScale() + " ecran=" + mc.gui.screen().width + "x" + mc.gui.screen().height); Screenshot.grab(mc, false); step = 6011; wait = 10; }
            case 6011 -> { mouse(mc, 0.02, 0.02); mc.options.guiScale().set(2); mc.resizeGui(); step = 6012; wait = 8; }
            case 6012 -> { Screenshot.grab(mc, false); step = 6013; wait = 10; }
            case 6013 -> { mc.options.guiScale().set(3); mc.resizeGui(); step = 602; wait = 8; }
            case 602 -> { var slots = mc.player.inventoryMenu.slots;
                slots.get(1).set(item(Items.PAPER, "Radio", 1)); slots.get(36).set(item(Items.PAPER, "Radio", 1));
                System.out.println("HGTEST bouton Radio=" + fr.hideoutguide.HideoutGuide.verdict(slots.get(1)) + " vraie Radio=" + fr.hideoutguide.HideoutGuide.verdict(slots.get(36)));
                step = 63; wait = 4; }
            case 63 -> { if (!waited) { waited = true; wait = 15; return; } step = 61; wait = 15; Screenshot.grab(mc, false); }
            case 61 -> { press(mc, "key.keyboard.l"); step++; wait = 10; }
            case 62 -> { System.out.println("HGTEST panneau visible=" + fr.hideoutguide.HideoutGuide.panelVisible()); mc.gui.setScreen(null); progress().setLevel("Generator", 0); step = 70; wait = 5; }
            case 70 -> { site(mc, "3/4"); step++; wait = 10; }
            case 71 -> { System.out.println("HGTEST menu=" + mc.gui.screen().getClass().getSimpleName() + " generateur=" + progress().level("Generator") + " (attendu 1) fusible=" + now("Fusible") + " (0) jerrican=" + now("Jerrican d'essence") + " (2) cable=" + now("Câble Emmêlé"));
                Screenshot.grab(mc, false); site(mc, "4/4"); step++; wait = 10; }
            case 72 -> { System.out.println("HGTEST apres depot cable=" + now("Câble Emmêlé") + " (1 de moins)");
                long n = captures(mc); press(mc, "key.keyboard.j"); System.out.println("HGTEST J dans le menu : fichiers en plus=" + (captures(mc) - n));
                mc.gui.setScreen(null); mc.player.connection.sendCommand("summon text_display ^ ^1 ^3 {text:\"Salle radio Niveau 2\",billboard:\"center\"}"); step++; wait = 25; }
            case 73 -> { long n = captures(mc); var m = fr.hideoutguide.HideoutGuide.class.getDeclaredMethod("capturePanel", Minecraft.class); m.setAccessible(true); m.invoke(null, mc);
                System.out.println("HGTEST panneau : fichiers en plus=" + (captures(mc) - n)); step = 80; wait = 60; }
            case 80 -> { net.minecraft.client.KeyMapping.click(InputConstants.getKey("key.keyboard.b")); step++; wait = 40; }
            case 81 -> { System.out.println("HGTEST ecran B=" + mc.gui.screen().getClass().getSimpleName()); Screenshot.grab(mc, false); button(mc, "Enregistrer"); 
                var v = mc.player.getViewVector(1f); var p = new fr.hideoutguide.Atlas.Point(); p.nom = "Caisse"; p.x = (int) (mc.player.getX() + v.x * 30); p.z = (int) (mc.player.getZ() + v.z * 30); p.y = mc.player.getBlockY(); atlas().add(p); step++; wait = 15; }
            case 82 -> { System.out.println("HGTEST carte=" + (atlas().current() == null ? null : atlas().current().name) + " waypoints=" + atlas().visible().size() + " (attendu 3) limites=" + java.util.Arrays.toString(atlas().bounds()));
                Screenshot.grab(mc, false); net.minecraft.client.KeyMapping.click(InputConstants.getKey("key.keyboard.y")); step++; wait = 15; }
            case 83 -> { System.out.println("HGTEST ecran Y=" + mc.gui.screen().getClass().getSimpleName()); mc.gui.screen().mouseScrolled(mc.gui.screen().width / 2.0, mc.gui.screen().height / 2.0, 0, 1); step++; wait = 10; }
            case 84 -> { Screenshot.grab(mc, false); mc.gui.setScreen(null); step = 90; wait = 10; }
            case 90 -> { var json = com.google.gson.JsonParser.parseString(Files.readString(mc.gameDirectory.toPath().resolve("../../src/test/resources/shop-komendant.json"))).getAsJsonObject().get("dialogue");
                var d = net.minecraft.server.dialog.Dialog.DIRECT_CODEC.parse(net.minecraft.resources.RegistryOps.create(com.mojang.serialization.JsonOps.INSTANCE, mc.player.registryAccess()), json).getOrThrow();
                long t = System.nanoTime(); mc.player.connection.showDialog(net.minecraft.core.Holder.direct(d), null); System.out.println("HGTEST shop ouvert en ms=" + (System.nanoTime() - t) / 1000000); step++; wait = 10; }
            case 91 -> { for (var c : all(mc.gui.screen())) if (c instanceof net.minecraft.client.gui.components.AbstractStringWidget w) {
                    var l = fr.hideoutguide.MenuTags.spots(w); System.out.println("HGTEST icones du menu=" + l.size() + " widget=" + w.getX() + "," + w.getY() + " " + w.getWidth() + "x" + w.getHeight());
                    for (var s : l.subList(0, Math.min(12, l.size()))) System.out.println("HGTEST  zone " + s.name + " " + s.left + "," + s.top + " -> " + s.right + "," + s.bottom); }
                Screenshot.grab(mc, false); step = 191; wait = 5; }
            case 191 -> { long n = captures(mc); press(mc, "key.keyboard.j"); var f = fr.hideoutguide.HideoutGuide.class.getDeclaredField("base"); f.setAccessible(true);
                System.out.println("HGTEST base=" + ((fr.hideoutguide.ItemBase) f.get(null)).size() + " (attendu 54) fichiers en plus=" + (captures(mc) - n));
                System.out.println("HGTEST bulle dans un menu serveur=" + net.minecraft.client.gui.screens.Screen.getTooltipFromItem(mc, item(Items.STICK, "Planches", 1)).stream().map(Component::getString).toList()); mc.gui.setScreen(null); step = 300; wait = 10; }
            case 300 -> { say(mc, "\n  NOUVELLE QUÊTE!\n  Du courant [ Ouvrir]\n  \n  Kulibin a froid.\n  \n  \n  2 piles et 1 fusible pour\n  Kulibin. Fouille Lukoshko.\n  ");
                mc.player.getInventory().setItem(15, item(Items.IRON_NUGGET, "Ampoule", 2)); step++; wait = 45; }
            case 301 -> { System.out.println("HGTEST rouge=" + net.minecraft.client.gui.screens.Screen.getTooltipFromItem(mc, item(Items.STICK, "Batterie de voiture", 1)).stream().filter(c -> c.getString().startsWith("Doit")).map(c -> "" + c.getStyle().getColor()).toList()); System.out.println("HGTEST quetes en cours=" + quests().active().stream().map(q -> q.nom + q.lieux).toList() + " finies=" + quests().finished().size() + " gagne=" + quests().earned() + " epinglee=" + quests().pinned().nom + " ampoules demandees=" + now("Ampoule"));
                Screenshot.grab(mc, false); mc.player.getInventory().setItem(15, item(Items.IRON_NUGGET, "Ampoule", 3)); step++; wait = 20; }
            case 400 -> { mc.gui.setScreen(null); carte(); sortie(mc, 120, 20); say(mc, "[Alisa] Sortie à 120 m. Repère actif pendant 45 s."); step++; wait = 40; }
            case 401 -> { var l = atlas().visible().stream().filter(fr.hideoutguide.Atlas.Point::exit).toList(); System.out.println("HGTEST sorties=" + l.size() + " (1) barre et repere, attendu=" + EXIT + " lu=" + l.stream().map(p -> p.x + "," + p.z + " marge " + p.marge).toList());
                var f = Class.forName("fr.hideoutguide.Exits").getDeclaredField("until"); f.setAccessible(true); f.setLong(null, 0);
                mc.player.connection.sendCommand("kill @e[type=text_display]"); var o = new fr.hideoutguide.Atlas.Point(); o.nom = "Sortie"; o.x = 60; o.z = -60; o.y = 5; o.marge = 5; atlas().add(o); atlas().addSpawn(-80, 4, 40); atlas().addSpawn(90, 4, 90); mc.player.connection.sendCommand("tp @s 175 4 175");
                var u = java.util.UUID.randomUUID(); var bar = new net.minecraft.client.gui.components.LerpingBossEvent(u, Component.literal("Extraction... 3 s"), 0.5f, net.minecraft.world.BossEvent.BossBarColor.GREEN, net.minecraft.world.BossEvent.BossBarOverlay.PROGRESS, false, false, false);
                ((fr.hideoutguide.mixin.BossAccessor) mc.gui.hud.getBossOverlay()).hideoutguide$events().put(u, bar); step++; wait = 40; }
            case 402 -> { System.out.println("HGTEST sorties avec barre=" + atlas().visible().stream().filter(fr.hideoutguide.Atlas.Point::exit).map(p -> p.x + "," + p.z + " marge " + p.marge).toList() + " joueur=" + mc.player.getBlockX() + "," + mc.player.getBlockZ()); mc.gui.hud.getBossOverlay().reset(); Screenshot.grab(mc, false); net.minecraft.client.KeyMapping.click(InputConstants.getKey("key.keyboard.y")); step++; wait = 40; }
            case 403 -> { Screenshot.grab(mc, false); mc.gui.setScreen(null); mc.player.connection.sendCommand("tp @s 175.5 4 175.5 0 0"); step = 406; wait = 20; }
            case 406 -> { mc.player.connection.sendCommand("setblock 175 5 177 barrel{Items:[{Slot:0b,id:\"minecraft:iron_nugget\",count:2},{Slot:5b,id:\"minecraft:stick\",count:1}]}"); step = 404; wait = 20; }
            case 404 -> { var cross = net.minecraft.network.chat.Style.EMPTY.withFont(new net.minecraft.network.chat.FontDescription.Resource(net.minecraft.resources.Identifier.parse("qore:ui_crosshair")));
                mc.gui.hud.setOverlayMessage(Component.literal("[F").withStyle(cross).append(Component.literal("Clés de voiture ou pied-de-biche").withStyle(cross)), false); step = 4041; wait = 15; }
            case 4041 -> { mc.gui.hud.setOverlayMessage(Component.empty(), false); fr.hideoutguide.HideoutGuide.serverMessage("Verrouillé : les clés, ou un pied-de-biche."); step = 4042; wait = 15; }
            case 4042 -> { var p = mc.gameDirectory.toPath().resolve("config/hideoutguide/portes.json"); System.out.println("HGTEST FIN portes=" + (Files.exists(p) ? Files.readString(p).replaceAll("\\s+", " ") : "RIEN")); mc.gui.setScreen(new fr.hideoutguide.MapScreen()); step = 4043; wait = 15; }
            case 4043 -> { var mf = Class.forName("fr.hideoutguide.MapView").getDeclaredField("map"); mf.setAccessible(true); var map = mf.get(mc.gui.screen()); var sx = map.getClass().getDeclaredMethod("screenX", double.class); var sz = map.getClass().getDeclaredMethod("screenY", double.class); sx.setAccessible(true); sz.setAccessible(true);
                mouse(mc, ((Number) sx.invoke(map, 175.5)).doubleValue() / mc.gui.screen().width, ((Number) sz.invoke(map, 177.5)).doubleValue() / mc.gui.screen().height); step = 4044; wait = 10; }
            case 4044 -> { Screenshot.grab(mc, false); mc.gui.setScreen(null); step = 4045; wait = 10; }
            case 4045 -> { System.out.println("HGTEST coffre vise=" + mc.hitResult.getType() + " " + mc.hitResult.getLocation() + " bloc=" + mc.level.getBlockState(new net.minecraft.core.BlockPos(175, 5, 177)) + " joueur=" + mc.player.position() + " rot=" + mc.player.getYRot() + "/" + mc.player.getXRot() + " main=" + mc.player.getMainHandItem() + " mode=" + mc.gameMode.getPlayerMode() + " touche=" + mc.options.keyUse.saveString() + " actif=" + fr.hideoutguide.HideoutGuide.class.getSimpleName()); net.minecraft.client.KeyMapping.click(InputConstants.getKey("key.mouse.right")); step = 405; wait = 30; }
            case 405 -> { var p = mc.gameDirectory.toPath().resolve("config/hideoutguide/conteneurs.json"); System.out.println("HGTEST coffre ecran=" + (mc.gui.screen() == null ? null : mc.gui.screen().getClass().getSimpleName()) + " " + (Files.exists(p) ? Files.readString(p).replaceAll("\\s+", " ") : "RIEN")); mc.gameMode.handleContainerInput(mc.player.containerMenu.containerId, 0, 0, net.minecraft.world.inventory.ContainerInput.QUICK_MOVE, mc.player); step = 700; wait = 10; }
            case 500 -> { mc.player.closeContainer(); mc.player.connection.sendCommand("setblock 175 5 177 air"); step = 5001; wait = 10; }
            case 5001 -> { mc.player.connection.sendCommand("setblock 175 5 177 barrel{CustomName:\"Conteneur sécurisé\",Items:[{Slot:0b,id:\"minecraft:iron_nugget\",count:3},{Slot:5b,id:\"minecraft:stick\",count:1}]}"); step = 5002; wait = 20; }
            case 5002 -> { net.minecraft.client.KeyMapping.click(InputConstants.getKey("key.mouse.right")); step = 5003; wait = 30; }
            case 5003 -> { System.out.println("HGTEST securise ecran=" + (mc.gui.screen() == null ? null : mc.gui.screen().getTitle().getString()) + " lu=" + quests().safe()); step = 5004; wait = 5; }
            case 5004 -> { mc.player.closeContainer(); mc.player.connection.sendCommand("summon pig 175 4 179 {NoAI:1b}"); step = 501; wait = 30; }
            case 501 -> { mc.player.connection.sendCommand("damage @e[type=pig,limit=1,sort=nearest] 4 minecraft:player_attack by @s"); mc.player.connection.sendCommand("damage @s 3 minecraft:fall"); step++; wait = 30; }
            case 502 -> { mc.player.connection.sendCommand("damage @e[type=pig,limit=1,sort=nearest] 20 minecraft:player_attack by @s"); mc.player.connection.sendCommand("damage @s 2 minecraft:mob_attack by @e[type=pig,limit=1,sort=nearest]"); step++; wait = 40; }
            case 503 -> { say(mc, "Testeur s'est extrait"); var r = quests().raids().getFirst(); System.out.println("HGTEST recap=" + new com.google.gson.Gson().toJson(r)); net.minecraft.client.KeyMapping.click(InputConstants.getKey("key.keyboard.h")); step++; wait = 10; }
            case 504 -> { button(mc, "Raids"); step++; wait = 10; }
            case 505 -> { Screenshot.grab(mc, false); mc.gui.setScreen(new fr.hideoutguide.RunScreen(mc.gui.screen(), quests().raids().getFirst())); step++; wait = 15; }
            case 506 -> { Screenshot.grab(mc, false); mc.gui.setScreen(new fr.hideoutguide.StatsScreen(null)); step = 5061; wait = 15; }
            case 5061 -> { Screenshot.grab(mc, false); ((fr.hideoutguide.StatsScreen) mc.gui.screen()).open("loot"); step = 5062; wait = 10; }
            case 5062 -> { Screenshot.grab(mc, false); mc.gui.screen().mouseScrolled(mc.gui.screen().width * 0.25, mc.gui.screen().height * 0.5, 0, 1); vraieSouris(mc, "stats", "pan", 0.25, 0.5); step = 507; wait = 10; }
            case 507 -> { Screenshot.grab(mc, false); mc.gui.setScreen(null); mc.options.guiScale().set(1); mc.resizeGui(); var v = mc.gameDirectory.toPath().resolve("vrais.json");
                if (Files.exists(v)) { var l = new com.google.gson.Gson().fromJson(Files.readString(v), com.google.gson.JsonObject.class).getAsJsonArray("raids"); for (int i = l.size() - 1; i >= 0; i--) quests().add(new com.google.gson.Gson().fromJson(l.get(i), fr.hideoutguide.Quests.Raid.class)); }
                quests().raids().getFirst().minutes = 3; net.minecraft.client.KeyMapping.click(InputConstants.getKey("key.keyboard.h")); step = 5071; wait = 10; }
            case 5071 -> { button(mc, "Raids"); step = 5072; wait = 10; }
            case 5072 -> { Screenshot.grab(mc, false); mc.gui.setScreen(new fr.hideoutguide.RunScreen(null, quests().raids().getFirst())); step = 5073; wait = 10; }
            case 5073 -> { Screenshot.grab(mc, false); System.out.println("HGTEST raid perdu capture"); mc.gui.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player)); step = 5074; wait = 10; }
            case 5074 -> { Screenshot.grab(mc, false); mc.gui.setScreen(null); step = 508; wait = 5; }
            case 508 -> { var lines = new java.util.ArrayList<net.minecraft.server.dialog.body.DialogBody>();
                for (String l : new String[]{"Échec de l'extraction", "Le Quartier · 3:39", "Ennemis éliminés 2"}) lines.add(new net.minecraft.server.dialog.body.PlainMessage(Component.literal(l), 200));
                var common = new net.minecraft.server.dialog.CommonDialogData(Component.literal("Dernier raid"), java.util.Optional.empty(), true, false, net.minecraft.server.dialog.DialogAction.CLOSE, lines, List.of());
                var close = new net.minecraft.server.dialog.ActionButton(new net.minecraft.server.dialog.CommonButtonData(Component.literal("Fermer"), java.util.Optional.empty(), 150), java.util.Optional.empty());
                var f = Class.forName("fr.hideoutguide.LastRaid").getDeclaredMethod("opened", net.minecraft.client.gui.screens.Screen.class, String.class); f.setAccessible(true);
                mc.player.connection.showDialog(net.minecraft.core.Holder.direct(new net.minecraft.server.dialog.NoticeDialog(common, close)), null); step = 509; wait = 10; }
            case 509 -> { var f = Class.forName("fr.hideoutguide.LastRaid").getDeclaredMethod("opened", net.minecraft.client.gui.screens.Screen.class, String.class); f.setAccessible(true); f.invoke(null, mc.gui.screen(), "Dernier raid Le Quartier · 3:39"); step = 510; wait = 10; }
            case 512 -> { mc.options.guiScale().set(2); mc.resizeGui(); atlas().nextSize(); atlas().nextSize(); mc.gui.setScreen(null); step = 5121; wait = 15; }
            case 5121 -> { for (int[] s : new int[][]{{175, 235}, {175, 115}, {235, 175}, {115, 175}}) atlas().addSpawn(s[0], 5, s[1]);
                var f = Class.forName("fr.hideoutguide.GuideMap").getDeclaredMethod("landed", int.class, int.class); f.setAccessible(true); f.invoke(null, 175, 175); step = 5122; wait = 15; }
            case 5122 -> { Screenshot.grab(mc, false); step = 5123; wait = 640; }
            case 513, 5123 -> { step = 513; Screenshot.grab(mc, false); System.out.println("HGTEST minimap taille=" + atlas().size() + " " + atlas().sizeName()); atlas().nextSize(); atlas().nextSize(); mc.options.guiScale().set(1); mc.resizeGui(); mc.gui.setScreen(new fr.hideoutguide.SettingsScreen(null, data())); step++; wait = 10; }
            case 514 -> { Screenshot.grab(mc, false); mc.gui.setScreen(null); step = 520; wait = 5; }
            // Recettes oubliées, puis relues dans la vraie page « Artisanat ».
            case 510 -> { var f = Class.forName("fr.hideoutguide.Recipes").getDeclaredField("all"); f.setAccessible(true); System.out.println("HGTEST FIN recettes livrees=" + ((java.util.Map<?, ?>) f.get(null)).size()); f.set(null, new java.util.TreeMap<>());
                var ops = net.minecraft.resources.RegistryOps.create(com.mojang.serialization.JsonOps.INSTANCE, mc.player.registryAccess()); mc.player.connection.showDialog(net.minecraft.core.Holder.direct(net.minecraft.server.dialog.Dialog.DIRECT_CODEC.parse(ops, com.google.gson.JsonParser.parseString(Files.readString(mc.gameDirectory.toPath().resolve("craft.json")))).getOrThrow()), null); step = 5091; wait = 20; }
            case 5091 -> { Screenshot.grab(mc, false); var f = Class.forName("fr.hideoutguide.Recipes").getDeclaredField("all"); f.setAccessible(true); System.out.println("HGTEST FIN recettes relues=" + f.get(null));
                for (String n : new String[]{"Fil emmêlé", "Savon", "Paracorde"}) System.out.println("HGTEST FIN infobulle " + n + " : " + fr.hideoutguide.HideoutGuide.tooltip(item(Items.PAPER, n, 1), List.of(Component.literal(n))).stream().map(Component::getString).toList());
                { var bf = fr.hideoutguide.HideoutGuide.class.getDeclaredField("base"); bf.setAccessible(true); var ib = (fr.hideoutguide.ItemBase) bf.get(null); ib.learn("vodka", "Vodka", List.of("Vendre: 99 kopecks"), "Le conteneur de Zhanna"); ib.learn("vodka", "Vodka", List.of("Vendre: 150 kopecks"), "Infirmerie");
                  var am = fr.hideoutguide.HideoutGuide.class.getDeclaredMethod("advised", List.class, String.class, String.class); am.setAccessible(true); System.out.println("HGTEST FIN au shop : " + ((List<?>) am.invoke(null, List.of(Component.literal("Vodka"), Component.literal("Vendre: 99 kopecks")), "vodka", "Le conteneur de Zhanna")).stream().map(c -> ((Component) c).getString()).toList()); }
                var tops = new java.util.ArrayList<Float>();
                for (String n : new String[]{"Ruban", "Ruban adhésif", "Écrous"}) { var gl = Class.forName("fr.hideoutguide.MenuTags").getDeclaredMethod("glyphs", net.minecraft.client.gui.components.AbstractStringWidget.class); gl.setAccessible(true); var fi = gl.invoke(null, new net.minecraft.client.gui.components.StringWidget(Component.literal(n), mc.font)); var z = fi.getClass().getDeclaredMethod("zone", net.minecraft.network.chat.Style.class); z.setAccessible(true); tops.add(((float[]) z.invoke(fi, net.minecraft.network.chat.Style.EMPTY))[1]); }
                System.out.println("HGTEST FIN hauteur des etiquettes : " + tops);
                { var st = item(Items.PAPER, "Pain moisi", 1); var tag = new net.minecraft.nbt.CompoundTag(); tag.putString("qitems:id", "moldy_bread"); st.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(tag));
                  var cf = Class.forName("fr.hideoutguide.Containers").getDeclaredField("boxes"); cf.setAccessible(true); var bx = (List<?>) cf.get(null); System.out.println("HGTEST FIN lieux du joueur=" + bx.size()); if (!bx.isEmpty()) { var ct = bx.getFirst().getClass().getDeclaredField("contenus"); ct.setAccessible(true); ((java.util.List) ct.get(bx.getFirst())).add(new java.util.HashMap<>(java.util.Map.of("Pain moisi", 1))); }
                  var body = Component.literal("\uE001").withStyle(z -> z.withHoverEvent(new net.minecraft.network.chat.HoverEvent.ShowItem(net.minecraft.world.item.ItemStackTemplate.fromNonEmptyStack(st))));
                  var common = new net.minecraft.server.dialog.CommonDialogData(Component.literal("Pain moisi"), java.util.Optional.empty(), true, false, net.minecraft.server.dialog.DialogAction.CLOSE, List.of(new net.minecraft.server.dialog.body.PlainMessage(body, 200)), List.of());
                  var close = new net.minecraft.server.dialog.ActionButton(new net.minecraft.server.dialog.CommonButtonData(Component.literal("Fermer"), java.util.Optional.empty(), 150), java.util.Optional.empty());
                  mc.player.connection.showDialog(net.minecraft.core.Holder.direct(new net.minecraft.server.dialog.NoticeDialog(common, close)), null); }
                step = 5093; wait = 15; }
            case 5093 -> { Screenshot.grab(mc, false); fiche(mc, "moreButton"); step = 5094; wait = 8; }
            case 5094 -> { Screenshot.grab(mc, false); fiche(mc, "moreButton"); step = 5095; wait = 8; }
            case 5095 -> { fiche(mc, "mapButton"); step = 5096; wait = 15; }
            case 5096 -> { Screenshot.grab(mc, false); mc.gui.screen().onClose(); System.out.println("HGTEST FIN retour carte -> " + (mc.gui.screen() == null ? "rien" : mc.gui.screen().getClass().getSimpleName())); step = 5092; wait = 5; }
            case 5092 -> { mc.gui.setScreen(new fr.hideoutguide.UpdateScreen(null, "9.9.9", "0.14.0")); step = 5100; wait = 12; }
            case 5100 -> { Screenshot.grab(mc, false); mc.gui.setScreen(new fr.hideoutguide.RunScreen(null, quests().raids().get(1))); step = 5101; wait = 15; }
            case 5101 -> { Screenshot.grab(mc, false); var bf = Class.forName("fr.hideoutguide.Details").getDeclaredField("bundled"); bf.setAccessible(true); var cf = fr.hideoutguide.Atlas.class.getDeclaredField("current"); cf.setAccessible(true); var af = fr.hideoutguide.Atlas.class.getDeclaredField("areas"); af.setAccessible(true); beforeArea = cf.get(atlas()); for (var a : (List<?>) af.get(atlas())) { var idf = a.getClass().getDeclaredField("id"); idf.setAccessible(true); if (idf.getInt(a) == bf.getInt(null)) cf.set(atlas(), a); } mc.gui.setScreen(new fr.hideoutguide.StatsScreen(null)); step = 5102; wait = 15; }
            case 5102, 5103, 5104 -> { Screenshot.grab(mc, false); ((fr.hideoutguide.StatsScreen) mc.gui.screen()).open(List.of("sorties", "mobs", "loot").get(step - 5102)); step++; wait = 10; }
            case 5105 -> { Screenshot.grab(mc, false); var cf = fr.hideoutguide.Atlas.class.getDeclaredField("current"); cf.setAccessible(true); cf.set(atlas(), beforeArea); var p = mc.gameDirectory.toPath().resolve("menu.json");
                if (Files.exists(p)) { var ops = net.minecraft.resources.RegistryOps.create(com.mojang.serialization.JsonOps.INSTANCE, mc.player.registryAccess()); mc.player.connection.showDialog(net.minecraft.core.Holder.direct(net.minecraft.server.dialog.Dialog.DIRECT_CODEC.parse(ops, com.google.gson.JsonParser.parseString(Files.readString(p))).getOrThrow()), null); }
                step = 511; wait = 15; }
            case 511 -> { Screenshot.grab(mc, false); var f = fr.hideoutguide.HideoutGuide.class.getDeclaredField("base"); f.setAccessible(true); ((fr.hideoutguide.ItemBase) f.get(null)).learn("army_vest", "Gilet 6B5", List.of("Achat: 12000 kopecks", "Vendre: 5000 kopecks"), "Le conteneur de Zhanna"); mouse(mc, 0.02, 0.02); press(mc, "key.keyboard.k"); step = 5111; wait = 10; }
            case 5111 -> { System.out.println("HGTEST wishlist=" + data().wanted().stream().map(e -> e.nom + " " + e.verdict).toList()); Screenshot.grab(mc, false); Files.writeString(mc.gameDirectory.toPath().resolve("config/hideoutguide/vente.txt"), ""); hub(true); step = 51111; wait = 10; }
            case 51111 -> { Screenshot.grab(mc, false); var bag = mc.player.getInventory(); String[][] put = {{"bolts", "Écrous et boulons", "FIR  RESSOURCE", "30"}, {"bow", "Arc", "KIT  ARME", "1"}, {"deck_of_cards", "Jeu de cartes", "FIR  DIVERS", "3"}, {"toilet_paper", "Papier toilette", "FIR  RESSOURCE", "2"}, {"army_vest", "Gilet 6B5", "FIR  PLASTRON", "1"}, {"canned_meat", "Touchonka", "CONSOMMABLE", "2"}};
                var prf = fr.hideoutguide.HideoutGuide.class.getDeclaredField("progress"); prf.setAccessible(true); var pro = (fr.hideoutguide.Progress) prf.get(null); int was = pro.level("Kennel"); var vm = fr.hideoutguide.HideoutGuide.class.getDeclaredMethod("keepReason", String.class); vm.setAccessible(true);
                pro.setLevel("Kennel", 0); String without = (String) vm.invoke(null, "Touchonka"); pro.setLevel("Kennel", 1); System.out.println("HGTEST touchonka sans chenil=" + without + " avec=" + vm.invoke(null, "Touchonka") + " verdict=" + fr.hideoutguide.HideoutGuide.verdict(net.minecraft.world.item.ItemStack.EMPTY)); if (!Boolean.getBoolean("hgtest.vente")) pro.setLevel("Kennel", was);
                for (int i = 0; i < put.length; i++) { var st = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.PAPER, Integer.parseInt(put[i][3])); var tag = new net.minecraft.nbt.CompoundTag(); tag.putString("qitems:id", put[i][0]);
                    st.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(tag)); st.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal(put[i][1])); st.set(net.minecraft.core.component.DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(List.of(Component.literal(put[i][2])))); bag.setItem(9 + i, st); }
                fr.hideoutguide.SellScreen.open(null); step = 51112; wait = 10; }
            case 51112 -> { Screenshot.grab(mc, false); System.out.println("HGTEST vente ecran=" + (mc.gui.screen() instanceof fr.hideoutguide.SellScreen)); var go = fr.hideoutguide.SellScreen.class.getDeclaredMethod("confirm"); go.setAccessible(true); var sc = mc.gui.screen(); go.invoke(sc); go.invoke(sc); step = 511121; wait = 30; }
            case 511121 -> { Screenshot.grab(mc, false); var pf = fr.hideoutguide.SellScreen.class.getDeclaredField("plan"); pf.setAccessible(true); System.out.println("HGTEST vente prevue=" + pf.get(null)); if (Boolean.getBoolean("hgtest.vente")) { mc.player.setYRot(0); mc.player.setXRot(0);
                var mf = Class.forName("fr.hideoutguide.Shelter").getDeclaredField("marks"); mf.setAccessible(true); double tx = mc.player.getX(), ty = mc.player.getY(), tz = mc.player.getZ() + 2; ((java.util.Map<String, Object>) mf.get(null)).put("Zhanna", new fr.hideoutguide.Shelter.Mark("Zhanna", "", tx, ty, tz, false));
                mc.player.connection.sendCommand("summon interaction " + tx + " " + ty + " " + tz + " {width:1f,height:3f}"); step = 511122; wait = 30; return; } mc.gui.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player)); step = 51113; wait = 10; }
            case 511122 -> { var gf = fr.hideoutguide.SellScreen.class.getDeclaredField("greets"); gf.setAccessible(true); System.out.println("HGTEST vente F automatique=" + gf.get(null) + " vise=" + mc.hitResult.getType()); mc.gui.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player)); step = 51113; wait = 10; }
            case 51113 -> { Screenshot.grab(mc, false); System.out.println("HGTEST vente boutons=" + mc.gui.screen().children().stream().filter(c -> c instanceof net.minecraft.client.gui.components.Button).map(c -> ((net.minecraft.client.gui.components.Button) c).getMessage().getString()).toList()); hub(false); Files.deleteIfExists(mc.gameDirectory.toPath().resolve("config/hideoutguide/vente.txt")); for (int i = 9; i < 15; i++) mc.player.getInventory().setItem(i, net.minecraft.world.item.ItemStack.EMPTY); mc.gui.setScreen(null); net.minecraft.client.KeyMapping.click(InputConstants.getKey("key.keyboard.h")); step = Boolean.getBoolean("hgtest.vente") ? 17 : 5112; wait = 10; }
            case 5112 -> { button(mc, "Wishlist"); step = 5113; wait = 10; }
            case 5113 -> { Screenshot.grab(mc, false); var info = new net.minecraft.network.chat.HoverEvent.ShowText(Component.literal("Infos\n\nS'obtient sur\n • qore.bestiary.hideout_rager\n\nVoir plus\nbandage"));
                var body = Component.literal("Bandage").append(Component.literal("\n\n[i]").withStyle(s -> s.withHoverEvent(info))).append("\n\nRetour");
                var common = new net.minecraft.server.dialog.CommonDialogData(Component.literal(""), java.util.Optional.empty(), true, false, net.minecraft.server.dialog.DialogAction.CLOSE, List.of(new net.minecraft.server.dialog.body.PlainMessage(body, 300)), List.of());
                var close = new net.minecraft.server.dialog.ActionButton(new net.minecraft.server.dialog.CommonButtonData(Component.literal("Fermer"), java.util.Optional.empty(), 150), java.util.Optional.empty());
                mc.player.connection.showDialog(net.minecraft.core.Holder.direct(new net.minecraft.server.dialog.NoticeDialog(common, close)), null); step = 5114; wait = 15; }
            case 5114 -> { Screenshot.grab(mc, false); mc.gui.setScreen(null); step = 512; wait = 5; }
            case 520, 522, 524, 526, 528, 530, 532 -> { var p = mc.gameDirectory.toPath().resolve("module" + (step - 520) / 2 + ".json");
                if (Files.exists(p)) { var ops = net.minecraft.resources.RegistryOps.create(com.mojang.serialization.JsonOps.INSTANCE, mc.player.registryAccess()); mc.player.connection.showDialog(net.minecraft.core.Holder.direct(net.minecraft.server.dialog.Dialog.DIRECT_CODEC.parse(ops, com.google.gson.JsonParser.parseString(Files.readString(p))).getOrThrow()), null); }
                step++; wait = 15; }
            case 521, 523, 525, 527, 529, 531 -> { Screenshot.grab(mc, false); mc.gui.setScreen(null); step++; wait = 5; }
            case 533 -> { Screenshot.grab(mc, false); mc.gui.setScreen(null); step = 5330; wait = 5; }
            case 5330 -> { var pages = mc.gameDirectory.toPath().resolve("pages").toFile().listFiles(); if (pages != null && pageAt < pages.length) { java.util.Arrays.sort(pages); var ops = net.minecraft.resources.RegistryOps.create(com.mojang.serialization.JsonOps.INSTANCE, mc.player.registryAccess()); mc.player.connection.showDialog(net.minecraft.core.Holder.direct(net.minecraft.server.dialog.Dialog.DIRECT_CODEC.parse(ops, com.google.gson.JsonParser.parseString(Files.readString(pages[pageAt++].toPath()))).getOrThrow()), null); wait = 4; } else { mc.gui.setScreen(null); net.minecraft.client.KeyMapping.click(InputConstants.getKey("key.keyboard.h")); step = 5331; wait = 10; } }
            case 5331 -> { Screenshot.grab(mc, false); var sc = mc.gui.screen(); sc.mouseClicked(new net.minecraft.client.input.MouseButtonEvent(sc.width / 2.0 - Math.min(400, sc.width - 36) / 2.0 + 20, 60 + 28, new net.minecraft.client.input.MouseButtonInfo(1, 0)), false); step = 5332; wait = 8; }
            case 5332 -> { Screenshot.grab(mc, false); mc.gui.screen().mouseScrolled(100, 100, 0, -1); step = 5333; wait = 8; }
            case 5333 -> { Screenshot.grab(mc, false); mc.gui.screen().onClose(); System.out.println("HGTEST sous-menu replie, ecran=" + (mc.gui.screen() != null)); mc.options.guiScale().set(mc.getWindow().getGuiScale() == 1 ? 3 : 1); mc.resizeGui(); step = 5334; wait = 10; }
            case 5334 -> { var sc = mc.gui.screen(); sc.mouseClicked(new net.minecraft.client.input.MouseButtonEvent(sc.width / 2.0 - Math.min(400, sc.width - 36) / 2.0 + 20, 60, new net.minecraft.client.input.MouseButtonInfo(1, 0)), false); step = 5335; wait = 8; }
            case 5335 -> { Screenshot.grab(mc, false); mc.gui.setScreen(null); step = 5336; wait = 5; }
            case 5336 -> { var p = mc.gameDirectory.toPath().resolve("config/hideoutguide/bonus.json"); System.out.println("HGTEST bonus appris=" + (Files.exists(p) ? Files.readString(p).replaceAll("\\s+", " ") : "RIEN, identiques a ceux du mod"));
                mc.gui.setScreen(null); step = Boolean.getBoolean("hgtest.recap") ? 17 : 7; wait = 20; }
            case 302 -> { Screenshot.grab(mc, false); say(mc, "Autre s'est extrait"); System.out.println("HGTEST bilans autre joueur=" + quests().raids().size() + " (0)"); say(mc, "Testeur s'est extrait"); System.out.println("HGTEST bilans=" + quests().raids().size() + " (1)"); step++; wait = 95; }
            case 303 -> { Screenshot.grab(mc, false); net.minecraft.client.KeyMapping.click(InputConstants.getKey("key.keyboard.h")); step++; wait = 10; }
            case 304 -> { button(mc, "Quêtes"); step++; wait = 10; }
            case 305 -> { Screenshot.grab(mc, false); button(mc, "Terminées (3)"); step++; wait = 10; }
            case 306 -> { Screenshot.grab(mc, false); button(mc, "Raids"); step++; wait = 10; }
            case 307 -> { Screenshot.grab(mc, false); mc.gui.setScreen(null); net.minecraft.client.KeyMapping.click(InputConstants.getKey("key.keyboard.b")); step++; wait = 10; }
            case 308 -> { button(mc, "Lukoshko"); step++; wait = 40; }
            case 309 -> { Screenshot.grab(mc, false); button(mc, "Enregistrer"); System.out.println("HGTEST lieu place=" + atlas().visible().stream().anyMatch(p -> p.nom.equals("Lukoshko"))); step++; wait = 15; }
            case 310 -> { Screenshot.grab(mc, false); step = 400; wait = 20; }
            case 7 -> { net.minecraft.client.KeyMapping.click(InputConstants.getKey("key.keyboard.h")); step++; wait = 15; }
            case 8 -> { System.out.println("HGTEST ecran H=" + mc.gui.screen()); Screenshot.grab(mc, false); step = 180; wait = 5; }
            case 180 -> { mouse(mc, 637 / 960.0, 132 / 540.0); step++; wait = 2; }
            case 181 -> { mouse(mc, 637 / 960.0, 132 / 540.0); Screenshot.grab(mc, false); step = 9; wait = 15; }
            case 9 -> { for (var c : mc.gui.screen().children()) if (c instanceof net.minecraft.client.gui.components.Button b && b.getMessage().getString().equals("+")) { b.onPress(new KeyEvent(0, 0, 0)); break; }
                System.out.println("HGTEST Stash niveau=" + progress().level("Stash")); step++; wait = 15; }
            case 10 -> { for (var c : mc.gui.screen().children()) if (c instanceof net.minecraft.client.gui.components.Button b && b.getMessage().getString().equals("Paramètres")) { b.onPress(new KeyEvent(0, 0, 0)); break; }
                step++; wait = 15; }
            case 11 -> { for (var c : List.copyOf(mc.gui.screen().children())) if (c instanceof net.minecraft.client.gui.components.Button b && b.getMessage().getString().startsWith("Détail")) b.onPress(new KeyEvent(0, 0, 0));
                step++; wait = 30; }
            case 12 -> { Screenshot.grab(mc, false); bulle(mc, "army_vest", "Gilet 6B5"); bulle(mc, "car_battery", "Batterie de voiture"); mc.gui.setScreen(null); mc.getLanguageManager().setSelected("en_us"); step = 98; mc.reloadResourcePacks().thenRunAsync(() -> { step = 100; wait = 20; }, mc); }
            case 100 -> { if (mc.gui.overlay() != null) { wait = 10; return; } net.minecraft.client.KeyMapping.click(InputConstants.getKey("key.keyboard.h")); step++; wait = 15; }
            case 101 -> { icons(); System.out.println("HGTEST H anglais 1=" + mc.gui.screen() + " touche=" + java.util.Arrays.stream(mc.options.keyMappings).filter(k -> k.getName().equals("key.hideoutguide.progress")).map(k -> k.saveString()).toList());
                if (mc.gui.screen() == null) press2(mc); step++; wait = 20; }
            case 102 -> { System.out.println("HGTEST H anglais 2=" + mc.gui.screen()); Screenshot.grab(mc, false); step = 13; wait = 10; }
            case 13 -> { var mine = java.util.Arrays.stream(mc.options.keyMappings).filter(k -> k.getName().startsWith("key.hideoutguide.")).toList();
                System.out.println("HGTEST controles=" + mine.stream().map(k -> k.getName() + ":" + k.saveString()).toList());
                var j = net.minecraft.client.KeyMapping.get("key.hideoutguide.capture"); j.setKey(InputConstants.getKey("key.keyboard.g")); net.minecraft.client.KeyMapping.resetMapping(); mc.options.save();
                System.out.println("HGTEST change : G=" + fr.hideoutguide.HideoutGuide.isCaptureKey(new KeyEvent(InputConstants.getKey("key.keyboard.g").getValue(), 0, 0)) + " J=" + fr.hideoutguide.HideoutGuide.isCaptureKey(new KeyEvent(InputConstants.getKey("key.keyboard.j").getValue(), 0, 0))
                    + " enregistre=" + Files.readString(mc.gameDirectory.toPath().resolve("options.txt")).lines().filter(x -> x.contains("hideoutguide.capture")).toList());
                mc.gui.setScreen(null); step = 14; wait = 5; }
            case 14 -> { long n = captures(mc); net.minecraft.client.KeyMapping.click(InputConstants.getKey("key.keyboard.g")); before = n; step = 15; wait = 10; }
            case 15 -> { System.out.println("HGTEST G sans menu : fichiers en plus=" + (captures(mc) - before));
                var scr = new net.minecraft.client.gui.screens.options.controls.KeyBindsScreen(null, mc.options); mc.gui.setScreen(scr);
                for (var c : scr.children()) if (c instanceof net.minecraft.client.gui.components.AbstractScrollArea s) s.setScrollAmount(100000); step = 16; wait = 10; }
            case 16 -> { atlas().nextCorner(); mc.gui.setScreen(null); step = 18; wait = 10; }
            case 18 -> { Screenshot.grab(mc, false); atlas().begin(); step = 19; wait = 10; }
            case 19 -> { Screenshot.grab(mc, false); step = 17; wait = 10; }
            case 17 -> { System.out.println("HGTEST FIN"); step++; mc.stop(); }
            default -> {}
        } } catch (Throwable t) { t.printStackTrace(); System.out.println("HGTEST ERREUR"); mc.stop(); step = 99; }
    }

    private static void icons() throws Exception {
        var c = Class.forName("fr.hideoutguide.ItemIcons"); var ids = c.getDeclaredField("IDS"); ids.setAccessible(true); var find = c.getDeclaredMethod("find", String.class); find.setAccessible(true);
        var from = c.getDeclaredField("from"); from.setAccessible(true);
        System.out.println("HGTEST langue a jour=" + (from.get(null) == net.minecraft.locale.Language.getInstance()));
        for (String n : List.of("Car Battery", "Jerrycan", "Rubber Hose", "Tangled Wire", "Planks", "Insulating Tape")) {
            var icon = (net.minecraft.world.item.ItemStack) find.invoke(null, n);
            System.out.println("HGTEST icone " + n + " ids=" + ((java.util.Map<?, ?>) ids.get(null)).get(fr.hideoutguide.GuideData.normalize(n)) + " -> " + icon.get(net.minecraft.core.component.DataComponents.ITEM_MODEL) + " vide=" + icon.isEmpty());
        }
    }

    private static void mouse(Minecraft mc, double x, double y) throws Exception {
        for (var e : java.util.Map.of("xpos", x * mc.getWindow().getScreenWidth(), "ypos", y * mc.getWindow().getScreenHeight()).entrySet()) {
            var f = net.minecraft.client.MouseHandler.class.getDeclaredField(e.getKey()); f.setAccessible(true); f.setDouble(mc.mouseHandler, e.getValue());
        }
    }

    private static void bulle(Minecraft mc, String id, String name) {
        ItemStack s = item(Items.PAPER, name, 1); var tag = new net.minecraft.nbt.CompoundTag(); tag.putString("qitems:id", id);
        s.set(DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(tag));
        try {
            var f = fr.hideoutguide.HideoutGuide.class.getDeclaredField("data"); f.setAccessible(true); var d = (fr.hideoutguide.GuideData) f.get(null);
            var old = d.detail(); while (d.detail() != fr.hideoutguide.GuideData.Detail.MAJ) d.nextDetail();
            System.out.println("HGTEST sans Maj " + id + "=" + net.minecraft.client.gui.screens.Screen.getTooltipFromItem(mc, s).stream().map(Component::getString).toList());
            for (String n : List.of("Ampoule", "Jerrican d'essence", "Vodka", "Cognac arménien", "Montre", "Médaillon", "Planches", "Câble Emmêlé", "Fusible", "Batterie de voiture", "Bocal en verre", "Croix en bois", "Allumettes")) { var i = item(Items.PAPER, n, 1); System.out.println("HGTEST important " + n + " = " + fr.hideoutguide.HideoutGuide.verdict(i) + " " + fr.hideoutguide.HideoutGuide.tooltip(i, List.of(Component.literal(n))).stream().map(Component::getString).toList()); }
            while (d.detail() != old) d.nextDetail();
        } catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
        System.out.println("HGTEST detail " + id + "=" + net.minecraft.client.gui.screens.Screen.getTooltipFromItem(mc, s).stream().map(Component::getString).toList());
    }

    private static void press2(Minecraft mc) { net.minecraft.client.KeyMapping.click(InputConstants.getKey("key.keyboard.h")); }

    /** Un item du serveur dans le sac, avec son poids, pour la valeur et le conseil « à jeter ». */
    /** Glisse à la souris dans l'écran ouvert. */
    private static void drag(Minecraft mc, int x, int y, int tx, int ty) {
        var b = new net.minecraft.client.input.MouseButtonInfo(1, 0);
        var s = mc.gui.screen();
        s.mouseClicked(new net.minecraft.client.input.MouseButtonEvent(x, y, b), false);
        s.mouseDragged(new net.minecraft.client.input.MouseButtonEvent(tx, ty, b), tx - x, ty - y);
        s.mouseReleased(new net.minecraft.client.input.MouseButtonEvent(tx, ty, b));
    }

    private static void bagItem(Minecraft mc) {
        int slot = 27;
        for (String[] d : new String[][]{{"army_vest", "Gilet 6B5", "Poids 9 kg"}, {"rags", "Chiffons bizarres", "Poids 0.5 kg"}}) {
            ItemStack s = item(Items.PAPER, d[1], 1); var tag = new net.minecraft.nbt.CompoundTag(); tag.putString("qitems:id", d[0]);
            s.set(DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(tag));
            s.set(DataComponents.LORE, new ItemLore(List.of(Component.literal(d[2]))));
            mc.player.getInventory().setItem(slot++, s);
        }
        mc.player.getInventory().setItem(slot, item(Items.PAPER, "Ours en peluche", 2));
    }
}
