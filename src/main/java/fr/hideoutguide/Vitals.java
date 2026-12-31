package fr.hideoutguide;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** État du personnage, lu dans la page TAB que le serveur tient à jour : jauges, effets et stats. */
public record Vitals(List<Gauge> gauges, List<Effect> effects, Map<String, String> stats) {
    /** max : 100 pour un pourcentage. */
    public record Gauge(String name, int value, int max) {
        /** Contamination, froid et chaud : mieux vaut 0. */
        boolean bad() {
            return name.matches("(?i)(radiations?|.*gr[ia]y?s?|the grey|froid|cold|chaud|hot|heat)");
        }
    }

    /** Lignes du panneau : le Gris et la radiation restent affichés même à 0, le froid et le chaud seulement quand ils montent. */
    public List<Gauge> shown() {
        return gauges.stream().filter(x -> !x.bad() || x.value > 0 || x.name.matches("(?i)radiations?|.*gr[ia]y?s?|the grey")).toList();
    }

    public record Effect(String name, String time, String advice) {}

    private static final Pattern STAT = Pattern.compile("[+−-]?\\d+(?:[.,]\\d+)? ?(?:%|°C|kg)");
    private static final Pattern TIMED = Pattern.compile("(?:x\\d+ )?\\d+:\\d\\d|x\\d+");

    /** Dernières stats vues : au hub, la page TAB ne les donne pas. */
    private static Map<String, String> known = new LinkedHashMap<>();
    private static Path file;

    public static List<String> clean(List<String> parts) {
        return parts.stream().map(p -> p.replaceAll("[\\p{Co}\\p{Cn}\\p{Cs}]", "").replaceAll("[\\s\\u00a0\\u202f]+", " ").strip()).filter(s -> !s.isEmpty()).toList();
    }

    /** Le serveur écrit chaque valeur avant son nom : « /100 », « 98 », « Santé », ou « +14% », « Vitesse de fouille ». */
    public static Vitals parse(List<String> parts) {
        List<String> l = clean(parts), rest = new ArrayList<>();
        List<Gauge> gauges = new ArrayList<>();
        Map<String, String> stats = new LinkedHashMap<>();
        Map<String, String> times = new LinkedHashMap<>();
        int count = 0;
        for (int i = 0; i < l.size(); i++) {
            String s = l.get(i);
            if (i + 2 < l.size() && s.matches("/\\d{1,6}|%") && l.get(i + 1).matches("\\d{1,6}")) {
                String name = l.get(i + 2).replaceFirst("^Nourritu.*", "Nourriture");
                gauges.add(new Gauge(name, Integer.parseInt(l.get(i + 1)), s.equals("%") ? 100 : Math.max(1, Integer.parseInt(s.substring(1)))));
                i += 2;
            } else if (i + 1 < l.size() && STAT.matcher(s).matches()) {
                stats.put(l.get(++i), s);
            } else if (i + 1 < l.size() && TIMED.matcher(s).matches()) {
                times.put(l.get(++i), s);
                rest.add(l.get(i));
            } else if (i + 1 < l.size() && s.matches("\\d{1,2}") && l.get(i + 1).matches("(?i)effets actifs|active effects")) {
                count = Integer.parseInt(s);
                rest.clear();
                i++;
            } else rest.add(s);
        }
        List<Effect> effects = new ArrayList<>();
        for (int i = 0; i + 1 < rest.size() && effects.size() < count; i += 2) effects.add(new Effect(rest.get(i), times.getOrDefault(rest.get(i), ""), rest.get(i + 1)));
        return new Vitals(gauges, effects, stats);
    }

    /** Page « Stats » du menu Personnage : chaque nom y est suivi de sa valeur. */
    public static Map<String, String> menu(List<String> parts) {
        List<String> l = clean(parts);
        Map<String, String> out = new LinkedHashMap<>();
        if (l.stream().noneMatch(s -> s.matches("(?i)personnage|character")) || l.stream().noneMatch(s -> s.matches("(?i)sources au survol|.*hover.*sources?.*|sources? on hover"))) return out;
        for (int i = 0; i + 1 < l.size(); i++) {
            if (!l.get(i).matches("\\D{3,}") || !l.get(i + 1).matches("[+−-]?\\d+(?:[.,]\\d+)? ?(?:%|°C|kg)?")) continue;
            out.put(l.get(i), l.get(i + 1));
            i++;
        }
        return out;
    }

    static void load(Path dir) throws IOException {
        file = dir.resolve("personnage.json");
        if (Files.notExists(file)) return;
        try {
            Map<String, String> m = new Gson().fromJson(Files.readString(file), new TypeToken<LinkedHashMap<String, String>>() {}.getType());
            if (m != null) known = m;
        } catch (JsonParseException e) {
            throw new IOException("personnage.json invalide : " + e.getMessage(), e);
        }
    }

    static void learn(Map<String, String> stats) {
        Map<String, String> next = new LinkedHashMap<>(known);
        next.putAll(stats);
        if (next.equals(known)) return;
        known = next;
        try {
            if (file != null) Files.writeString(file, new Gson().toJson(known));
        } catch (IOException e) {
            org.slf4j.LoggerFactory.getLogger("hideoutguide").error("personnage.json impossible à écrire", e);
        }
    }

    /** Stats sous l'infobulle de la roue crantée. */
    static List<Component> tooltip(List<Component> original) {
        if (known.isEmpty()) return original;
        List<Component> out = new ArrayList<>(original);
        out.add(Component.empty());
        out.add(Component.literal(Lang.t("Ton personnage", "Your character")).withStyle(ChatFormatting.GOLD));
        known.forEach((k, v) -> out.add(Component.literal(k + " ").withStyle(ChatFormatting.GRAY).append(Component.literal(v).withStyle(v.matches("[+−-]?0\\D*") ? ChatFormatting.DARK_GRAY : ChatFormatting.WHITE))));
        return out;
    }

    /** Comme le menu TAB : jauges en lignes sous « État », puis effets en cours. */
    List<Bag.Block> blocks(GuiGraphicsExtractor g, Font font, int width) {
        List<Bag.Block> out = new ArrayList<>();
        List<Gauge> shown = shown();
        for (int i = 0; i < shown.size(); i++) {
            int row = i;
            out.add(new Bag.Block(12, (x, y, w) -> gauge(g, font, shown.get(row), row, x, y, w)));
        }
        if (effects.isEmpty()) return out;
        out.add(new Bag.Block(18, (x, y, w) -> Ui.header(g, font, Lang.t("Effets actifs", "Active effects"), "" + effects.size(), x, y + 5, w)));
        for (Effect e : effects) out.add(new Bag.Block(22, (x, y, w) -> {
            Ui.stripe(g, 1, x, y, w, 21);
            int in = Icons.draw(g, e.name, x + 2, y + 2) ? 14 : 4;
            g.text(font, e.time, x + w - 3 - font.width(e.time), y + 2, Ui.TEXT);
            g.text(font, RaidLog.cut(font, e.name, w - in - 6 - font.width(e.time)), x + in, y + 2, Ui.TITLE);
            g.text(font, RaidLog.cut(font, e.advice, w - in - 2), x + in, y + 11, Ui.MUTED);
        }));
        return out;
    }

    /** Ce qui demande d'agir en raid ; rien quand tout va bien. */
    public record Alert(String name, String value, String advice, boolean urgent) {}

    public static List<Alert> alerts(Vitals v, Bag.Status s) {
        List<Alert> out = new ArrayList<>();
        for (Effect e : v.effects) out.add(new Alert(e.name, e.time, e.advice, true));
        for (Gauge i : v.gauges) {
            int part = i.value * 100 / i.max;
            if (i.bad() ? part >= 50 : part <= 30) out.add(new Alert(i.name, i.max == 100 && i.bad() ? i.value + " %" : "" + i.value, "", i.bad() ? part >= 75 : part <= 15));
        }
        if (s.max() > 0 && s.kg() >= s.max() * 0.8) out.add(new Alert(Lang.t("Charge", "Load"), Bag.kilos(s.kg()) + " / " + Bag.kilos(s.max()), "", s.kg() >= s.max()));
        return out.subList(0, Math.min(5, out.size()));
    }

    private static List<Alert> now = List.of();
    private static long read;

    /** Alertes sous la minimap ; y est le haut du cadre, ou son bas quand la minimap est en bas. */
    static void hud(GuiGraphicsExtractor g, Font font, int x, int y, int w, boolean above) {
        long time = System.currentTimeMillis();
        if (time - read > 250) {
            read = time;
            List<String> page = Bag.page();
            now = alerts(parse(page), Bag.status(page, net.minecraft.client.Minecraft.getInstance().getUser().getName()));
        }
        List<Alert> now = Vitals.now;
        if (now.isEmpty() && Hud.editing) now = List.of(new Alert(Lang.t("Saignement", "Bleeding"), "0:57", Lang.t("Mets un bandage", "Use a bandage"), true));
        if (now.isEmpty()) return;
        int line = GuideMap.line(), room = (int) ((w - 14) / GuideMap.zoom()), h = 9;
        for (Alert a : now) h += a.advice.isEmpty() ? line : line * 2;
        if (above) y -= Hud.scaled(Hud.ALERTS, h);
        int[] place = Hud.begin(g, Hud.ALERTS, w, h, x, y);
        x = place[0];
        y = place[1];
        Hud.panel(g, x, y, w, h);
        int at = y + 6;
        for (Alert a : now) {
            int tone = a.urgent ? Ui.RED : Verdict.PLUS_TARD.color, value = font.width(a.value);
            float zoom = GuideMap.zoom();
            g.pose().pushMatrix();
            g.pose().translate(x + 7, at - 1);
            g.pose().scale(zoom, zoom);
            int in = Icons.draw(g, a.name, 0, 0) ? 12 : 0;
            g.pose().popMatrix();
            GuideMap.text(g, font, RaidLog.cut(font, a.name, room - value - 4 - in), x + 7 + Math.round(in * zoom), at, tone);
            GuideMap.text(g, font, a.value, x + w - 7 - Math.round(value * GuideMap.zoom()), at, tone);
            at += line;
            if (a.advice.isEmpty()) continue;
            GuideMap.text(g, font, RaidLog.cut(font, a.advice, room), x + 7, at, Ui.TEXT);
            at += line;
        }
        Hud.end(g);
    }

    private static void gauge(GuiGraphicsExtractor g, Font font, Gauge i, int row, int x, int y, int w) {
        double part = Math.clamp(i.value / (double) i.max, 0, 1), risk = i.bad() ? part : 1 - part;
        String value = i.max == 100 && i.bad() ? i.value + "%" : "" + i.value;
        int bar = w >= 110 ? 28 : 0, number = 26;
        Ui.stripe(g, row, x, y, w, 12);
        int in = Icons.draw(g, i.name, x + 2, y + 1) ? 14 : 4;
        g.text(font, RaidLog.cut(font, i.name, w - in - bar - number - 4), x + in, y + 2, Ui.TEXT);
        if (bar > 0) Ui.bar(g, x + w - number - bar, y + 3, bar, part, Icons.color(i.name));
        g.text(font, value, x + w - 3 - font.width(value), y + 2, risk >= 0.75 ? Ui.RED : risk >= 0.45 ? Verdict.PLUS_TARD.color : Ui.TEXT);
    }
}
