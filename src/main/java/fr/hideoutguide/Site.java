package fr.hideoutguide;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Un chantier lu dans le menu du serveur, par exemple « Générateur – Niveau 2 ». */
public record Site(String module, int level, String time, int kopeks, List<Item> items, Map<String, int[]> requires) {
    public record Item(String name, int given, int count, boolean raid) {}

    /** Module déjà construit, d'après un titre comme « Salle radio – Niveau 1/3 ». */
    public record Built(String module, int level) {}

    /** Sépare deux morceaux de texte de style différent, ou une icône du texte. */
    private static final String CUT = "\u0001";
    private static final String GAP = "[\u0001\\s]*";
    private static final Pattern TITLE = Pattern.compile("([^\u0001\\n]+?)" + GAP + "[–—-]" + GAP + "(?:Niveau|Level)" + GAP + "(\\d+)");
    private static final Pattern BUILT = Pattern.compile(TITLE.pattern() + GAP + "/" + GAP + "\\d+");
    private static final Pattern TIME = Pattern.compile("Construction" + GAP + ":" + GAP + "(\\d[0-9a-z ]*)");
    private static final String NUMBER = "(\\d{1,3}(?: \\d{3})+|\\d+)";
    private static final Pattern AMOUNT = Pattern.compile(NUMBER + GAP + "/" + GAP + NUMBER);

    private static String join(List<String> segments) {
        return String.join(CUT, segments).replaceAll("§.", "").replaceAll("[\\p{Co}\\p{Cn}]+", CUT);
    }

    public static Built built(List<String> segments) {
        Matcher m = BUILT.matcher(join(segments));
        return m.find() ? new Built(GuideData.clean(m.group(1)), Integer.parseInt(m.group(2))) : null;
    }

    /** Titre « Module – Niveau N », quelle que soit la page ouverte. */
    public static Built title(List<String> segments) {
        Matcher m = TITLE.matcher(join(segments));
        return m.find() ? new Built(GuideData.clean(m.group(1)), Integer.parseInt(m.group(2))) : null;
    }

    /**
     * Renvoie null si le texte n'est pas un chantier, ou si une quantité n'a pas pu être rattachée :
     * mieux vaut ne rien importer que des données fausses.
     */
    public static Site read(List<String> segments, Predicate<String> isItem) {
        String text = join(segments);
        if (BUILT.matcher(text).find()) return null;
        Matcher title = TITLE.matcher(text);
        if (!title.find()) return null;
        String module = GuideData.clean(title.group(1));
        int level = Integer.parseInt(title.group(2));
        String rest = text.substring(title.end());
        Matcher t = TIME.matcher(text);
        String time = t.find() ? t.group(1).strip() : "?";
        rest = TIME.matcher(rest).replaceAll(CUT);

        List<Item> items = new ArrayList<>();
        Map<String, int[]> requires = new LinkedHashMap<>();
        Deque<String> names = new ArrayDeque<>();   // noms qui attendent leur quantité
        Deque<int[]> amounts = new ArrayDeque<>();  // quantités suivies de leur nom (kopecks, modules)
        int kopeks = 0;
        Matcher m = AMOUNT.matcher(rest);
        int from = 0;
        while (true) {
            boolean found = m.find();
            for (String raw : rest.substring(from, found ? m.start() : rest.length()).split("[\u0001\\n]| {2,}")) {
                String token = GuideData.clean(raw);
                String key = GuideData.normalize(token);
                if (key.length() < 3 || token.startsWith("(")) continue;
                if (key.equals("trouve en raid") || key.equals("found in raid")) {
                    if (!items.isEmpty()) {
                        Item last = items.removeLast();
                        items.add(new Item(last.name, last.given, last.count, true));
                    }
                } else if (isItem.test(token)) {
                    names.add(token);
                } else if (!amounts.isEmpty()) {
                    int[] a = amounts.poll();
                    if (key.matches("kopec?ks?")) kopeks = a[1];
                    else requires.put(token, a);
                }
            }
            if (!found) break;
            int[] a = {number(m.group(1)), number(m.group(2))};
            if (names.isEmpty()) amounts.add(a);
            else items.add(new Item(names.poll(), a[0], a[1], false));
            from = m.end();
        }
        if (items.isEmpty() || !amounts.isEmpty() || !names.isEmpty() || level < 1 || level > 20) return null;
        return new Site(module, level, time, kopeks, items, requires);
    }

    private static int number(String s) {
        return Integer.parseInt(s.replace(" ", ""));
    }
}
