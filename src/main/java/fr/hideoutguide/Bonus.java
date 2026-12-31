package fr.hideoutguide;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.server.dialog.Dialog;
import net.minecraft.server.dialog.body.DialogBody;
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

/** Ce qu'apporte chaque niveau d'un module, lu sur la page « Bonus » du serveur et jamais inventé. */
public final class Bonus {
    private static final Logger LOG = LoggerFactory.getLogger("hideoutguide");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    /** Gris du serveur, repris tel quel. */
    private static final String GREY = "#9D9D9C";

    /** Un bonus ; gris si le serveur l'affiche en gris. */
    public record Line(String texte, boolean gris) {}

    public record Page(List<Line> bonus, String requis) {}

    /** Un morceau de texte et sa place : texte vide = espace entre deux colonnes, « → » = puce. */
    public record Piece(int line, float x, String text, boolean grey) {}

    static final String ARROW = "→";
    /** Début d'un morceau qui porte le nom de l'item d'une icône. */
    static final String ICON = "\u0002";

    private static Path file;
    /** Langue -> module -> niveau : les phrases viennent du serveur, dans la langue du jeu. */
    private static Map<String, Map<String, Map<Integer, Page>>> bundled = new TreeMap<>(), learned = new TreeMap<>();

    private static Screen host;
    private static String module;
    private static int level;

    private Bonus() {}

    /** Recolle les phrases coupées sur deux colonnes ; null si ce n'est pas une page « Bonus ». */
    public static Page read(List<Piece> pieces) {
        List<StringBuilder> texts = new ArrayList<>();
        List<Float> places = new ArrayList<>();
        List<Boolean> greys = new ArrayList<>();
        StringBuilder needed = null, last = null;
        boolean arrow = false, back = false, craft = false;
        var made = new java.util.LinkedHashSet<String>();
        int line = -1, title = -1;
        // Le titre a aussi son icône : les bonus commencent après sa ligne.
        for (Piece p : pieces) if (title < 0 && p.text.matches(".*[–—-] *(?:Niveau|Level) *\\d+.*")) title = p.line;
        for (Piece p : pieces) {
            if (p.line <= title) continue;
            if (p.line != line) {
                line = p.line;
                last = null;
                arrow = false;
            }
            if (p.text.startsWith(ICON)) {
                if (craft) made.add(p.text.substring(1));
                continue;
            }
            // « Fabrication » : la suite est une rangée d'icônes, plus des phrases.
            if (p.text.strip().matches("Fabrication|Crafting|Crafts?")) {
                craft = true;
                last = null;
                continue;
            }
            if (p.text.isEmpty()) {
                last = null;
                continue;
            }
            if (craft && !p.text.strip().matches("Retour|Back")) continue;
            if (p.text.equals(ARROW)) {
                arrow = true;
                last = null;
                continue;
            }
            String t = p.text;
            if (t.strip().matches("Retour|Back")) {
                back = true;
                break;
            }
            if (last != null) {
                last.append(t);
                continue;
            }
            if (t.strip().matches("(?:Requis pour|Required for)\\b.*")) {
                last = needed = new StringBuilder(t);
            } else if (arrow) {
                texts.add(last = new StringBuilder(t));
                places.add(p.x);
                greys.add(p.grey);
            } else if (needed != null) {
                last = needed.append(' ').append(t);
            } else if (!texts.isEmpty()) {
                int best = 0;
                // La suite d'une phrase commence sous son début ; à égalité, sous la plus basse.
                for (int i = 0; i < texts.size(); i++) if (Math.abs(places.get(i) - p.x) <= Math.abs(places.get(best) - p.x) + 2) best = i;
                last = texts.get(best).append(' ').append(t);
            }
            arrow = false;
        }
        if (!back || texts.isEmpty() && made.isEmpty()) return null;
        List<Line> out = new ArrayList<>();
        for (int i = 0; i < texts.size(); i++) out.add(new Line(tidy(texts.get(i)), greys.get(i)));
        if (!made.isEmpty()) out.add(new Line(Lang.t("Fabrique : ", "Crafts: ") + String.join(", ", made), false));
        return new Page(out, needed == null ? "" : tidy(needed).replaceFirst("^[^:]*:\\s*", ""));
    }

    private static String tidy(StringBuilder s) {
        return s.toString().replaceAll("\\s+", " ").strip();
    }

    static void load(Path dir, String json) throws IOException {
        file = dir.resolve("bonus.json");
        fuels = null;
        bundled = parse(json);
        if (Files.exists(file)) learned = parse(Files.readString(file));
        // Pages lues par une version qui recopiait les icônes en carrés : elles seront relues.
        for (var m : learned.values()) for (var levels : m.values()) levels.values().removeIf(p -> p.bonus.stream().anyMatch(l -> l.texte.contains("\uFFFC") || l.texte.matches(".* Fabrication")));
        Path levels = dir.resolve("niveaux.json");
        if (Files.notExists(levels)) return;
        try {
            Map<String, Integer> m = GSON.fromJson(Files.readString(levels), new TypeToken<TreeMap<String, Integer>>() {}.getType());
            if (m != null) tops.putAll(m);
        } catch (JsonParseException e) {
            throw new IOException("niveaux.json invalide : " + e.getMessage(), e);
        }
    }

    private static Map<String, Map<String, Map<Integer, Page>>> parse(String json) throws IOException {
        try {
            Map<String, Map<String, Map<Integer, Page>>> m = GSON.fromJson(json, new TypeToken<TreeMap<String, TreeMap<String, TreeMap<Integer, Page>>>>() {}.getType());
            return m == null ? new TreeMap<>() : m;
        } catch (JsonParseException e) {
            throw new IOException("bonus.json invalide : " + e.getMessage(), e);
        }
    }

    /** Ce qui fait tourner un module : « Fonctionne avec Touchonka (24h) ». */
    public record Fuel(String module, int level, String item, String time) {}

    private static final java.util.regex.Pattern FUEL = java.util.regex.Pattern.compile("(?:Fonctionne avec|Runs on|Works with|Powered by) (.+?) \\((\\d+ ?h)\\).*");
    private static List<Fuel> fuels;

    public static Fuel fuel(String module, int level, String text) {
        var m = FUEL.matcher(text);
        return m.matches() ? new Fuel(module, level, m.group(1), m.group(2)) : null;
    }

    /** Lu dans toutes les langues relevées : la page du joueur peut manquer dans la sienne. */
    static List<Fuel> fuels() {
        if (fuels != null) return fuels;
        List<Fuel> out = new ArrayList<>();
        for (var all : List.of(learned, bundled)) for (var modules : all.values()) modules.forEach((name, levels) -> levels.forEach((n, page) -> {
            for (Line l : page.bonus) {
                Fuel f = fuel(name, n, l.texte);
                if (f != null && !out.contains(f)) out.add(f);
            }
        }));
        return fuels = out;
    }

    private static String lang() {
        return Lang.t("fr", "en");
    }

    /** Page connue d'un niveau, celle du joueur d'abord ; null sinon. */
    public static Page of(String module, int level) {
        Page p = learned.getOrDefault(lang(), Map.of()).getOrDefault(module, Map.of()).get(level);
        return p != null ? p : bundled.getOrDefault(lang(), Map.of()).getOrDefault(module, Map.of()).get(level);
    }

    private static final java.util.regex.Pattern HEAD = java.util.regex.Pattern.compile("(?i).*?\\b(?:niveau|level) *(\\d+)\\b.*");

    /**
     * Page d'un module construit : une colonne « Niveau 1 », une colonne « Le niveau 2 ajoute ».
     * Une phrase commence par une majuscule ; sinon elle continue celle du dessus. Vide si ce n'est pas cette page.
     */
    public static Map<Integer, Page> columns(List<Piece> pieces) {
        Map<Integer, Page> out = new TreeMap<>();
        int title = -1, head = -1;
        List<Float> places = new ArrayList<>();
        List<Integer> levels = new ArrayList<>();
        for (Piece p : pieces) {
            if (title < 0 && p.text.matches(".*[–—-] *(?:Niveau|Level) *\\d+.*")) title = p.line;
            else if (title >= 0 && p.line > title && (head < 0 || p.line == head) && p.text.strip().matches("(?i)(?:niveau|level) *\\d+|(?:le )?(?:niveau|level) *\\d+ (?:ajoute|adds)|adds? (?:at|with) level *\\d+")) {
                head = p.line;
                var m = HEAD.matcher(p.text);
                if (!m.matches()) continue;
                places.add(p.x);
                levels.add(Integer.parseInt(m.group(1)));
            }
        }
        if (head < 0) return out;
        List<List<StringBuilder>> texts = new ArrayList<>();
        List<List<Boolean>> greys = new ArrayList<>();
        for (int i = 0; i < levels.size(); i++) {
            texts.add(new ArrayList<>());
            greys.add(new ArrayList<>());
        }
        StringBuilder last = null;
        int line = head;
        for (Piece p : pieces) {
            if (p.line <= head) continue;
            String t = p.text;
            if (t.strip().matches("Retour|Back|Améliorer|Upgrade|Utiliser|Use")) break;
            if (t.startsWith(ICON)) continue;
            if (p.line != line || t.isBlank() || t.equals(ARROW)) last = null;
            line = p.line;
            if (t.isBlank() || t.equals(ARROW)) continue;
            if (last != null) {
                last.append(t);
                continue;
            }
            int c = 0;
            for (int i = 1; i < places.size(); i++) if (Math.abs(places.get(i) - p.x) < Math.abs(places.get(c) - p.x)) c = i;
            List<StringBuilder> l = texts.get(c);
            boolean next = Character.isUpperCase(t.strip().codePointAt(0)) && (l.isEmpty() || !l.getLast().toString().strip().endsWith(","));
            if (next || l.isEmpty()) {
                l.add(last = new StringBuilder(t));
                greys.get(c).add(p.grey);
            } else last = l.getLast().append(' ').append(t);
        }
        for (int i = 0; i < levels.size(); i++) {
            List<Line> bonus = new ArrayList<>();
            String needed = "";
            for (int j = 0; j < texts.get(i).size(); j++) {
                String t = tidy(texts.get(i).get(j));
                if (t.matches("(?:Requis pour|Required for)\\b.*")) needed = t.replaceFirst("^[^:]*:\\s*", "");
                else bonus.add(new Line(t, greys.get(i).get(j)));
            }
            if (!bonus.isEmpty()) out.put(levels.get(i), new Page(bonus, needed));
        }
        return out;
    }

    /** Nombre de niveaux d'un module, écrit dans le titre « Niveau 1/3 ». */
    private static Map<String, Integer> tops = new TreeMap<>(Map.of("Kitchen", 3, "Med Station", 3, "Stash", 4, "Water Collector", 3, "Workbench", 4, "Training Corner", 3));

    private static int top(String module) {
        var track = HideoutGuide.progress().tracks.get(module);
        int n = Math.max(tops.getOrDefault(module, 0), track == null ? 0 : track.max());
        // « Requis pour : Établi 3 » prouve aussi qu'un niveau 3 existe.
        for (var all : List.of(bundled, learned)) for (var levels : all.getOrDefault(lang(), Map.of()).entrySet()) for (var e : levels.getValue().entrySet()) {
            if (levels.getKey().equals(module)) n = Math.max(n, e.getKey());
            for (String s : e.getValue().requis.split(",")) {
                int cut = s.strip().lastIndexOf(' ');
                if (cut < 0 || !s.strip().substring(cut + 1).matches("\\d{1,2}")) continue;
                if (module.equals(HideoutGuide.moduleKey(s.strip().substring(0, cut)))) n = Math.max(n, Integer.parseInt(s.strip().substring(cut + 1)));
            }
        }
        return n;
    }

    private static boolean keep(String name, int number, Page page) {
        if (page.equals(of(name, number))) return false;
        fuels = null;
        learned.computeIfAbsent(lang(), k -> new TreeMap<>()).computeIfAbsent(name, k -> new TreeMap<>()).put(number, page);
        LOG.info("Bonus de {} {} : {}", name, number, page);
        return true;
    }

    private static void save(Path to, Object value) throws IOException {
        Path tmp = to.resolveSibling(to.getFileName() + ".tmp");
        Files.writeString(tmp, GSON.toJson(value));
        Files.move(tmp, to, StandardCopyOption.REPLACE_EXISTING);
    }

    /** Menu ouvert : retient les bonus écrits dessus et prépare l'encadré des niveaux. */
    static void opened(Screen screen, Dialog dialog) {
        host = null;
        try {
            List<String> segments = DialogCapture.texts(dialog);
            Site.Built title = Site.title(segments);
            if (title == null) return;
            String name = HideoutGuide.moduleKey(title.module());
            if (name == null) return;
            List<Piece> pieces = pieces(dialog, Minecraft.getInstance().font);
            Map<Integer, Page> found = columns(pieces);
            if (found.isEmpty()) {
                Page page = read(pieces);
                if (page != null) found = Map.of(title.level(), page);
            }
            boolean fresh = false;
            for (var e : found.entrySet()) fresh |= keep(name, e.getKey(), e.getValue());
            if (fresh) save(file, learned);
            boolean built = Site.built(segments) != null;
            if (built) {
                var m = java.util.regex.Pattern.compile("(?:Niveau|Level) *\\d+ */ *(\\d{1,2})").matcher(String.join("", segments));
                if (m.find() && !Integer.valueOf(m.group(1)).equals(tops.get(name))) {
                    tops.put(name, Integer.parseInt(m.group(1)));
                    save(file.resolveSibling("niveaux.json"), tops);
                }
            }
            // La demande de confirmation d'un chantier annulé porte le même titre : rien à y ajouter.
            if (!built && segments.stream().noneMatch(s -> s.strip().equals("Bonus") || s.strip().matches("Commencer la construction|Start (?:the )?construction"))) return;
            host = screen;
            module = name;
            level = title.level();
        } catch (IOException | RuntimeException e) {
            LOG.error("Lecture des bonus impossible", e);
        }
    }

    static List<Piece> pieces(Dialog dialog, Font font) {
        List<Piece> out = new ArrayList<>();
        int[] line = {0};
        float[] x = {0};
        for (DialogBody body : dialog.common().body()) {
            if (!(body instanceof PlainMessage p)) continue;
            p.contents().visit((style, s) -> {
                for (String part : s.split("(?=\n)|(?<=\n)")) {
                    if (part.equals("\n")) {
                        line[0]++;
                        x[0] = 0;
                        continue;
                    }
                    int first = part.isEmpty() ? 0 : part.codePointAt(0);
                    boolean sign = first == 0xFFFC || Character.getType(first) == Character.PRIVATE_USE || Character.getType(first) == Character.UNASSIGNED;
                    boolean plain = style.getFont().toString().contains("minecraft:default");
                    boolean grey = style.getColor() != null && style.getColor().serialize().equalsIgnoreCase(GREY);
                    if (sign && style.getHoverEvent() instanceof net.minecraft.network.chat.HoverEvent.ShowItem show) {
                        var custom = show.item().components().get(net.minecraft.core.component.DataComponentMap.EMPTY, net.minecraft.core.component.DataComponents.CUSTOM_DATA);
                        var name = show.item().components().get(net.minecraft.core.component.DataComponentMap.EMPTY, net.minecraft.core.component.DataComponents.CUSTOM_NAME);
                        if (custom != null && name != null && !custom.copyTag().getStringOr("qitems:id", "").isEmpty()) out.add(new Piece(line[0], x[0], ICON + GuideData.clean(name.getString()), false));
                    }
                    if (!part.isEmpty()) out.add(new Piece(line[0], x[0], !sign ? part : plain ? ARROW : "", grey));
                    x[0] += font.getSplitter().stringWidth(Component.literal(part).withStyle(style));
                }
                return Optional.empty();
            }, Style.EMPTY);
            line[0]++;
        }
        return out;
    }

    static void close() {
        host = null;
    }

    /** Une ligne de l'encadré : du texte, ou les cases des items demandés. */
    private record Row(net.minecraft.util.FormattedCharSequence text, int x, int color, boolean arrow, Progress.Level items, int height) {}

    private static List<Row> rows(Font font, String module, int level, int number, int w, boolean menu) {
        List<Row> out = new ArrayList<>();
        boolean active = number == level;
        Page p = of(module, number);
        Progress progress = HideoutGuide.progress();
        Progress.Track t = progress.tracks.get(module);
        Progress.Level cost = t != null && number <= t.levels.size() && t.levels.get(number - 1).known() ? t.levels.get(number - 1) : null;
        if (p != null) {
            for (Line l : p.bonus) {
                boolean first = true;
                for (var r : font.split(Component.literal(l.texte), w - 12)) {
                    out.add(new Row(r, 12, active && !l.gris ? Ui.TEXT : Ui.MUTED, first, null, 11));
                    first = false;
                }
            }
            if (active && !p.requis.isEmpty()) for (var r : font.split(Component.literal(needed(p)), w)) out.add(new Row(r, 0, Ui.MUTED, false, null, 11));
        } else for (var r : font.split(Component.literal(Lang.t("Bonus pas encore lus", "Bonuses not read yet")), w)) out.add(new Row(r, 0, Ui.MUTED, false, null, 11));
        // Un niveau construit n'a plus rien à demander ; pendant un chantier, le menu du serveur montre déjà ses items.
        if (number <= progress.level(module) || active && menu) return out;
        if (cost == null) {
            for (var r : font.split(Component.literal(Lang.t("Items requis pas encore connus", "Required items not known yet")), w)) out.add(new Row(r, 0, Ui.MUTED, false, null, 11));
            return out;
        }
        List<String> first = progress.missing(cost);
        if (!first.isEmpty()) for (var r : font.split(Component.literal(Lang.t("Il faut d'abord : ", "First you need: ") + String.join(", ", first)), w)) out.add(new Row(r, 0, Verdict.PLUS_TARD.color, false, null, 11));
        if (!cost.items().isEmpty() || cost.kopeks() > 0) out.add(new Row(null, 0, 0, false, cost, 24));
        return out;
    }

    private static final int HEADER = 14;

    /** Encadré sous le menu du serveur : tous les niveaux, celui en cours mis en avant. */
    public static void draw(Screen screen, GuiGraphicsExtractor g, int mouseX, int mouseY) {
        if (host == null || screen != host) return;
        Font font = Minecraft.getInstance().font;
        int w = Math.min(396, screen.width - 24), x = (screen.width - w) / 2, y = LastRaid.bottom(screen, screen.height) + 22, room = screen.height - 32 - y;
        Map<Integer, List<Row>> levels = new TreeMap<>();
        for (int i = 1; i <= Math.max(level, top(module)); i++) levels.put(i, rows(font, module, level, i, w - 28, true));
        // Sans place pour tout montrer, les niveaux les plus éloignés de celui en cours partent d'abord.
        while (height(levels) > room && levels.size() > 1) {
            int first = ((TreeMap<Integer, List<Row>>) levels).firstKey(), last = ((TreeMap<Integer, List<Row>>) levels).lastKey();
            levels.remove(last - level > level - first ? last : first == level ? last : first);
        }
        int h = height(levels);
        if (h > room) return;
        paint(g, font, module, level, levels, x, y, w, h, mouseX, mouseY);
    }

    /** Sous-menu de « Ma progression » : tous les niveaux d'un module, à partir du numéro from. Renvoie { haut, hauteur, dernier montré, dernier niveau }. */
    static int[] unfold(GuiGraphicsExtractor g, Font font, String module, int from, int x, int above, int below, int w, int height, int mouseX, int mouseY) {
        int level = Math.max(1, HideoutGuide.progress().level(module)), top = Math.max(level, top(module));
        TreeMap<Integer, List<Row>> levels = new TreeMap<>();
        for (int i = from; i <= top; i++) levels.put(i, rows(font, module, level, i, w - 28, false));
        while (height(levels) > height - 12 && levels.size() > 1) levels.pollLastEntry();
        int h = height(levels), y = below + h <= height - 6 ? below : above - h >= 6 ? above - h : Math.max(6, height - 6 - h);
        paint(g, font, module, level, levels, x, y, w, h, mouseX, mouseY);
        return new int[]{y, h, levels.lastKey(), top};
    }

    /** Bonus d'un niveau sur une ligne ; vide s'ils n'ont pas été lus. */
    static String summary(String module, int level) {
        Page p = of(module, level);
        return p == null ? "" : String.join(" · ", p.bonus.stream().map(Line::texte).toList());
    }

    private static void paint(GuiGraphicsExtractor g, Font font, String module, int level, Map<Integer, List<Row>> levels, int x, int y, int w, int h, int mouseX, int mouseY) {
        Ui.panel(g, x, y, w, h);
        int at = y + 7;
        for (var e : levels.entrySet()) {
            int number = e.getKey(), size = HEADER + e.getValue().stream().mapToInt(Row::height).sum();
            boolean active = number == level;
            if (active) {
                g.fill(x + 5, at - 2, x + w - 5, at + size, 0xFF2D3027);
                g.fill(x + 5, at - 2, x + 7, at + size, Ui.TITLE);
            }
            int done = HideoutGuide.progress().level(module);
            String state = active && number <= done ? Lang.t("Niveau actuel", "Current level") : active ? Lang.t("À construire", "To build") : number <= done ? Lang.t("Construit", "Built") : "";
            g.text(font, Lang.t("Niveau ", "Level ") + number, x + 14, at + 1, active ? Ui.TITLE : Ui.MUTED);
            g.text(font, state, x + w - 14 - font.width(state), at + 1, active ? Ui.GREEN : Ui.MUTED);
            int line = at + HEADER;
            for (Row r : e.getValue()) {
                if (r.items != null) items(g, font, module, r.items, x + 14, line, x + w - 14, mouseX, mouseY);
                else {
                    if (r.arrow) g.text(font, ARROW, x + 14, line, active ? Ui.GREEN : Ui.MUTED);
                    g.text(font, r.text, x + 14 + r.x, line, r.color);
                }
                line += r.height;
            }
            at += size + 5;
        }
    }

    private static int height(Map<Integer, List<Row>> levels) {
        int h = 9;
        for (List<Row> l : levels.values()) h += HEADER + 5 + l.stream().mapToInt(Row::height).sum();
        return h;
    }

    /** Cases des items demandés : ce qui est déjà donné ou sur le joueur, puis le total. */
    private static void items(GuiGraphicsExtractor g, Font font, String module, Progress.Level cost, int x, int y, int right, int mouseX, int mouseY) {
        Progress progress = HideoutGuide.progress();
        Progress.Track t = progress.tracks.get(module);
        for (Progress.Cost c : cost.items()) {
            String name = progress.shown(c.item());
            int have = Math.min(c.count(), c.count() - progress.left(t, cost, c) + HideoutGuide.owned(name));
            String n = have + "/" + c.count();
            if (x + 24 + font.width(n) > right) return;
            boolean enough = have >= c.count();
            Ui.item(g, font, ItemIcons.find(name), 0, enough, x, y);
            g.text(font, n, x + 23, y + 6, enough ? Ui.GREEN : Ui.MUTED);
            if (mouseX >= x && mouseX < x + 23 + font.width(n) && mouseY >= y && mouseY < y + 20) {
                List<Component> tip = new ArrayList<>(List.of(Component.literal(name + " ×" + c.count())));
                if (c.detail() != null && c.detail().contains("trouvé en raid")) tip.add(Component.literal(Lang.t("Doit être trouvé en raid", "Must be found in raid")).withStyle(ChatFormatting.RED));
                tip.add(Component.literal(HideoutGuide.source(name)).withStyle(ChatFormatting.GRAY));
                g.setComponentTooltipForNextFrame(font, tip, mouseX, mouseY);
            }
            x += 32 + font.width(n);
        }
        String money = cost.kopeks() > 0 ? ItemBase.format(cost.kopeks()) + " kop." : "";
        if (!money.isEmpty() && x + font.width(money) <= right) g.text(font, money, x, y + 6, Ui.MUTED);
    }

    private static String needed(Page p) {
        return Lang.t("Requis pour : ", "Required for: ") + p.requis;
    }

    /** Lignes d'infobulle pour l'écran Progression. */
    static List<Component> tooltip(Page p) {
        List<Component> out = new ArrayList<>();
        for (Line l : p.bonus) out.add(Component.literal(ARROW + " " + l.texte).withStyle(l.gris ? ChatFormatting.GRAY : ChatFormatting.WHITE));
        if (!p.requis.isEmpty()) out.add(Component.literal(needed(p)).withStyle(ChatFormatting.GRAY));
        return out;
    }
}
