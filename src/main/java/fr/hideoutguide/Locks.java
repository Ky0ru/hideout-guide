package fr.hideoutguide;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import fr.hideoutguide.mixin.HudAccessor;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Portes, voitures et coffres fermés. Le serveur écrit au viseur ce qu'il faut pour ouvrir :
 * regarder la serrure, ou essayer de l'ouvrir, suffit à la noter. Rien n'est noté sans que le jeu l'ait montré.
 */
public final class Locks {
    private static final Logger LOG = LoggerFactory.getLogger("hideoutguide");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    public static final class Lock {
        public int carte, x, y, z;
        /** Consigne au viseur, puis message reçu en essayant d'ouvrir. */
        public String consigne = "", message = "";
        public int raids = 1;
        public long dernier;

        /** L'état d'une voiture change à chaque raid ; celui d'une porte reste. */
        public boolean car() {
            return icon(consigne + " " + message).equals("hideout:car_keys");
        }
    }

    private static Path file;
    private static List<Lock> locks = new ArrayList<>(), bundled = List.of();
    private static final List<Lock> pending = new ArrayList<>(), seen = new ArrayList<>();
    private static int ticks;

    private Locks() {}

    static void init(Path config) {
        file = config.resolve("portes.json");
        try {
            if (!Files.exists(file)) return;
            List<Lock> l = GSON.fromJson(Files.readString(file), new TypeToken<ArrayList<Lock>>() {}.getType());
            if (l != null) locks = l;
        } catch (IOException | JsonParseException e) {
            LOG.error("portes.json illisible", e);
        }
    }

    static void bundle(String json, int map) {
        List<Lock> l = GSON.fromJson(json, new TypeToken<ArrayList<Lock>>() {}.getType());
        if (l == null) return;
        for (Lock k : l) k.carte = map;
        bundled = l;
    }

    static void reset() {
        pending.clear();
        seen.clear();
    }

    /** Vrai si cette phrase parle d'une ouverture bloquée, et pas d'une simple fouille. */
    public static boolean locked(String text) {
        return text.matches("(?isU).*(verrouill|pied-de-biche|\\bclés?\\b|bloquée? par|barricad|cadenas|molettes|\\blocked\\b|crowbar|\\bkeys?\\b|blocked by|padlock|\\bdials?\\b).*");
    }

    /** Un message d'achat ou de quête peut citer une clé : seuls ceux d'une serrure commencent ainsi. */
    public static boolean refusal(String line) {
        return line.matches("(?isU)(verrouillée?s?|bloquée?s?|fermée?s?|barricadée?s?|locked|blocked|barricaded)\\b.*");
    }

    /** Ce que le serveur écrit sous le viseur, sans la touche ni les jauges de la même ligne. */
    public static String prompt(Component overlay) {
        if (overlay == null) return "";
        String[] out = {""};
        overlay.visit((Style style, String s) -> {
            String font = String.valueOf(style.getFont()), text = s.replaceAll("[\\p{Co}\\p{Cn}\\p{Cs}]", "").strip();
            if (!font.contains("ui_crosshair") || font.contains("_back") || text.length() < 4) return Optional.empty();
            out[0] = text;
            return Optional.of(true);
        }, Style.EMPTY);
        return out[0];
    }

    static void tick(Minecraft mc) {
        if (++ticks % 5 != 0) return;
        String text = prompt(((HudAccessor) mc.gui.hud).hideoutguide$overlay());
        if (!text.isEmpty() && ((HudAccessor) mc.gui.hud).hideoutguide$overlayTime() > 0 && locked(text)) note(mc, text, "");
        if (pending.isEmpty() || GuideMap.atlas.current() == null) return;
        for (Lock l : pending) {
            l.carte = GuideMap.atlas.current().id;
            if (merge(locks, seen, l)) LOG.info("Serrure notée : {} {} {} « {} » {}", l.x, l.y, l.z, l.consigne, l.message);
        }
        pending.clear();
    }

    /** Message du serveur quand le joueur essaie d'ouvrir. */
    static void read(Minecraft mc, String line) {
        if (refusal(line) && locked(line)) note(mc, "", line);
    }

    private static void note(Minecraft mc, String prompt, String message) {
        var at = Containers.looking(mc);
        if (at == null) return;
        Lock l = new Lock();
        l.x = at.getX();
        l.y = at.getY();
        l.z = at.getZ();
        l.consigne = prompt;
        l.message = message;
        l.dernier = System.currentTimeMillis();
        pending.add(l);
    }

    /** Une double porte ou une voiture se vise à plusieurs endroits ; l'étage du dessus est une autre porte. */
    private static boolean same(Lock a, Lock b) {
        return a.carte == b.carte && Math.abs(a.y - b.y) <= 2 && Math.hypot(a.x - b.x, a.z - b.z) <= (a.car() || b.car() ? 5 : 2.5);
    }

    /** Ajoute une serrure, ou complète celle déjà connue. session : déjà comptées pendant ce raid. Vrai si quelque chose est nouveau. */
    public static boolean merge(List<Lock> all, List<Lock> session, Lock l) {
        for (Lock old : all) {
            if (!same(old, l)) continue;
            boolean news = false;
            if (old.consigne.isEmpty() && !l.consigne.isEmpty()) {
                old.consigne = l.consigne;
                news = true;
            }
            if (!l.message.isEmpty() && !old.message.equals(l.message)) {
                old.message = l.message;
                news = true;
            }
            old.dernier = l.dernier;
            if (!session.contains(old)) {
                session.add(old);
                old.raids++;
                news = true;
            }
            if (news) save();
            return news;
        }
        all.add(l);
        session.add(l);
        save();
        return true;
    }

    private static void save() {
        if (file == null) return;
        try {
            Path tmp = file.resolveSibling("portes.json.tmp");
            Files.writeString(tmp, GSON.toJson(locks));
            Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            LOG.error("Serrures non enregistrées", e);
        }
    }

    /** Une voiture vue fermée dans un autre raid peut être ouverte dans celui-ci. */
    public static boolean sure(Lock l, List<Lock> session) {
        return !l.car() || session.contains(l);
    }

    /** Voiture fouillée : elle n'est plus fermée, ou ne l'était pas. */
    static void opened(int x, int y, int z) {
        seen.removeIf(l -> l.car() && Math.abs(l.y - y) <= 3 && Math.hypot(l.x - x, l.z - z) <= 5);
    }

    static List<Lock> here() {
        var area = GuideMap.atlas.current();
        if (area == null) return List.of();
        List<Lock> out = new ArrayList<>(locks.stream().filter(l -> l.carte == area.id && sure(l, seen)).toList());
        for (Lock b : bundled) if (!b.car() && b.carte == area.id && out.stream().noneMatch(o -> same(o, b))) out.add(b);
        return out;
    }

    /** Objet qui résume ce qu'il faut : la clé quand on la connaît, sinon le pied-de-biche. */
    public static String icon(String text) {
        String s = text.toLowerCase(java.util.Locale.ROOT);
        if (s.matches("(?s).*(voiture|car key).*")) return "hideout:car_keys";
        if (s.matches("(?s).*(molettes|dial).*")) return "hideout:safe";
        if (s.matches("(?s).*(scellé|sealed).*")) return "hideout:crate_key_army";
        if (s.matches("(?sU).*(cl[ée]s?\\b|keys?\\b|cadenas|padlock|verrouill|locked).*")) return "hideout:crate_key_bag";
        if (s.matches("(?s).*(pied-de-biche|crowbar).*")) return "hideout:crowbar";
        return "";
    }

    static void draw(GuiGraphicsExtractor g, Font font, MapTexture map, int w, int h, int mouseX, int mouseY) {
        int half = Looted.BOX / 2;
        Lock over = null;
        for (Lock l : here()) {
            int x = (int) map.screenX(l.x + 0.5), y = (int) map.screenY(l.z + 0.5);
            if (x < -half || y < -half || x > w + half || y > h + half) continue;
            boolean on = Math.abs(mouseX - x) <= half && Math.abs(mouseY - y) <= half;
            if (on) over = l;
            g.fill(x - half - 1, y - half - 1, x + half + 2, y + half + 2, on ? Ui.TITLE : 0xFFD2553C);
            g.fill(x - half, y - half, x + half + 1, y + half + 1, 0xFF000000);
            String model = icon(l.consigne + " " + l.message);
            ItemStack icon = new ItemStack(model.isEmpty() ? Items.BARRIER : Items.TRIPWIRE_HOOK);
            if (!model.isEmpty()) icon.set(DataComponents.ITEM_MODEL, Identifier.parse(model));
            g.pose().pushMatrix();
            g.pose().translate(x - half + 1, y - half + 1);
            g.pose().scale((Looted.BOX - 2) / 16f, (Looted.BOX - 2) / 16f);
            g.item(icon, 0, 0);
            g.pose().popMatrix();
        }
        if (over == null) return;
        List<Component> tip = new ArrayList<>();
        tip.add(Component.literal(over.car() ? Lang.t("Fermée dans ce raid", "Locked this raid") : Lang.t("Fermé", "Locked")).withStyle(ChatFormatting.GOLD));
        if (!over.consigne.isEmpty()) tip.add(Component.literal(over.consigne));
        if (!over.message.isEmpty()) tip.add(Component.literal(over.message));
        tip.add(Component.literal(over.x + " / " + over.z + Lang.t(" · vu dans ", " · seen in ") + over.raids + (over.raids > 1 ? " raids" : " raid")).withStyle(ChatFormatting.GRAY));
        g.setComponentTooltipForNextFrame(font, tip, mouseX, mouseY);
    }
}
