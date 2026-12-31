package fr.hideoutguide;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Base des items rencontrés : stats, valeur et prix par marchand, enregistrée dans base.json. */
public final class ItemBase {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Pattern PRICE = Pattern.compile("(Achat|Buy|Vendre|Sell|Valeur|Value) ?: ?(\\d[\\d ]*) ?kope[ck]+s?");

    public static final class Offer {
        public Integer achat;
        public Integer vente;
        public List<String> troc;
    }

    public static final class Item {
        public String nom;
        public String type;
        public Integer valeur;
        public Map<String, String> stats = new LinkedHashMap<>();
        public List<String> effets;
        public Map<String, Offer> marchands = new TreeMap<>();
    }

    private final Path file;
    private Map<String, Item> items = new TreeMap<>();

    private QoreApi.Data api = new QoreApi.Data();
    /** Base commune, pour ce que le joueur n'a pas relevé lui-même. */
    private Map<String, Item> shared = Map.of();

    /** Échanges par item demandé (nom normalisé) : « 2× pour Sac d'expédition Abalakov ». Refait quand les offres changent. */
    private Map<String, List<String>> swaps;
    private final Map<String, Boolean> sold = new java.util.HashMap<>();

    private void changed() {
        swaps = null;
        sold.clear();
        read = null;
    }

    /** Marchands dont le joueur a lu presque tout le menu. */
    private java.util.Set<String> read;

    /**
     * Vrai si les relevés communs donnent cet item en vente chez ce marchand, mais que le joueur a lu son menu sans l'y voir :
     * une quête doit d'abord le débloquer. Une seule page lue sur deux ne suffit pas pour l'affirmer.
     */
    boolean locked(String id, String trader) {
        if (read == null) {
            Map<String, int[]> count = new TreeMap<>();
            java.util.Set<String> ids = new java.util.TreeSet<>(shared.keySet());
            ids.addAll(api.vendeurs.keySet());
            for (String i : ids) {
                java.util.Set<String> names = new java.util.TreeSet<>();
                if (shared.containsKey(i)) shared.get(i).marchands.keySet().forEach(n -> names.add(trader(n)));
                api.vendeurs.getOrDefault(i, Map.of()).keySet().forEach(n -> names.add(trader(n)));
                for (String n : names) {
                    int[] c = count.computeIfAbsent(n, k -> new int[2]);
                    c[0]++;
                    if (seen(i, n)) c[1]++;
                }
            }
            read = new java.util.TreeSet<>();
            count.forEach((n, c) -> { if (c[0] >= 20 && c[1] >= c[0] * 0.7) read.add(n); });
        }
        return read.contains(trader) && !seen(id, trader);
    }

    private boolean seen(String id, String trader) {
        Item i = items.get(id);
        return i != null && i.marchands.keySet().stream().anyMatch(n -> trader(n).equals(trader));
    }

    /** Vrai si un marchand le vendra une fois débloqué. */
    public boolean later(String id) {
        return offers(id).entrySet().stream().anyMatch(e -> e.getValue().achat != null && locked(id, e.getKey()));
    }

    /** Vrai si un marchand connu le vend ou l'échange ; un item inconnu compte comme trouvable, pour ne rien affirmer. */
    public boolean obtainable(String id) {
        if (id == null || items.isEmpty() && shared.isEmpty() && api.vendeurs.isEmpty()) return true;
        return sold.computeIfAbsent(id, k -> offers(k).entrySet().stream().anyMatch(e -> (e.getValue().achat != null || e.getValue().troc != null) && !locked(k, e.getKey())));
    }

    /** Ce que les marchands donnent contre cet item. */
    public List<String> swaps(String name) {
        if (swaps == null) {
            Map<String, List<String>> all = new TreeMap<>();
            java.util.Set<String> ids = new java.util.TreeSet<>(items.keySet());
            ids.addAll(shared.keySet());
            ids.addAll(api.vendeurs.keySet());
            for (String id : ids) for (Offer o : offers(id).values()) {
                if (o.troc == null) continue;
                Item i = known(id);
                String title = i != null && i.nom != null ? i.nom : api.noms.getOrDefault(id, id);
                for (String part : o.troc) {
                    Matcher m = SWAP.matcher(part.replaceAll("[\\s\\u00a0\\u202f]+", " ").strip());
                    if (!m.matches()) continue;
                    List<String> l = all.computeIfAbsent(GuideData.normalize(m.group(2)), k -> new ArrayList<>());
                    String line = m.group(1) + Lang.t("× pour ", "× for ") + title;
                    if (!l.contains(line)) l.add(line);
                }
            }
            swaps = all;
        }
        return swaps.getOrDefault(GuideData.normalize(GuideData.clean(name)), List.of());
    }

    private static final Pattern SWAP = Pattern.compile("(\\d+) ?[×x] ?(.+)");

    public void shared(Map<String, Item> items) {
        changed();
        clean(items);
        shared = items;
    }

    /** Fiches relevées par le joueur. */
    Map<String, Item> mine() {
        return items;
    }

    private Item known(String id) {
        Item i = items.get(id);
        return i == null ? shared.get(id) : i;
    }

    public void api(QoreApi.Data data) {
        api = data;
        changed();
        repair();
        changed();
    }

    /** Le même marchand s'appelle autrement dans son menu (« Dépôt ») et dans l'API (« Kulibin »). */
    public static String trader(String name) {
        for (String n : new String[]{"Komendant", "Zhanna", "Tamara", "Nina"}) if (name.contains(n)) return n;
        // Mêmes prix sur tous leurs items : l'enseigne et la personne sont un seul marchand.
        if (name.matches("(?i).*(infirmerie|infirmary).*")) return "Tamara";
        if (name.matches("(?i)la kassa")) return "Nina";
        return name.matches("(?i).*(Kulibin|D[ée]p[ôo]t).*") ? Lang.t("Kulibin (Dépôt)", "Kulibin (Depot)") : name;
    }

    /** Offres de tous les marchands : base commune, puis API, puis ce que le joueur a vu en jeu. */
    private Map<String, Offer> offers(String id) {
        if (id == null) return Map.of();
        Map<String, Offer> all = new TreeMap<>();
        Item common = shared.get(id), mine = items.get(id);
        if (common != null) merge(all, common.marchands, false);
        merge(all, api.vendeurs.getOrDefault(id, Map.of()), false);
        if (mine != null) merge(all, mine.marchands, true);
        return all;
    }

    /** seen : prix vus en jeu. Un exemplaire usé se revend moins cher, on garde donc le meilleur prix de vente. */
    private static void merge(Map<String, Offer> all, Map<String, Offer> more, boolean seen) {
        more.forEach((name, o) -> {
            Offer to = all.computeIfAbsent(trader(name), k -> new Offer());
            if (o.achat != null) to.achat = o.achat;
            if (o.vente != null) to.vente = seen && to.vente != null ? Integer.valueOf(Math.max(to.vente, o.vente)) : o.vente;
            if (o.troc != null) to.troc = o.troc;
        });
    }

    /** Meilleur prix qu'un marchand paie, 0 si inconnu. */
    public int sale(String id) {
        return offers(id).values().stream().filter(o -> o.vente != null).mapToInt(o -> o.vente).max().orElse(0);
    }

    /** Marchand au meilleur prix ; here : c'est celui dont le menu est ouvert. */
    public record Better(String trader, int price, boolean here) {}

    /** Compare le prix d'un marchand à ceux des autres. null s'il est le seul connu : on ne peut rien en dire. */
    public Better compare(String id, String shop, boolean buy) {
        Map<String, Offer> all = offers(id);
        String me = trader(shop);
        Integer mine = all.get(me) == null ? null : buy ? all.get(me).achat : all.get(me).vente;
        if (mine == null) return null;
        Better best = null;
        for (var e : all.entrySet()) {
            Integer price = buy ? e.getValue().achat : e.getValue().vente;
            if (price == null || e.getKey().equals(me) || buy && locked(id, e.getKey())) continue;
            if (best == null || (buy ? price < best.price : price > best.price)) best = new Better(e.getKey().replaceAll(" \\(.*", ""), price, false);
        }
        if (best == null) return null;
        return (buy ? best.price < mine : best.price > mine) ? best : new Better(me, mine, true);
    }

    /**
     * Avis à écrire à côté d'un prix affiché, du plus long au plus court. Le prix montré peut être celui d'une pile
     * ou d'un objet usé : celui de l'autre marchand est mis à la même échelle. Vide si le prix n'est pas connu.
     */
    public List<String> advice(String id, String shop, boolean buy, int shown) {
        Offer o = offers(id).get(trader(shop));
        Integer mine = o == null ? null : buy ? o.achat : o.vente;
        if (mine == null || mine <= 0 || shown <= 0) return List.of();
        Better best = compare(id, shop, buy);
        if (best == null) return List.of(Lang.t("Seul prix connu", "Only known price"));
        if (best.here) return List.of(Lang.t("Meilleur prix", "Best price"));
        String price = (shown % mine == 0 ? "" : "≈ ") + format(Math.round(best.price * (double) shown / mine)), who = best.trader + " " + price;
        return List.of((buy ? Lang.t("Moins cher : ", "Cheaper: ") : Lang.t("Se vend mieux : ", "Sells better: ")) + who, Lang.t("Mieux : ", "Better: ") + who, who);
    }

    /** Prix écrit sur une ligne d'infobulle : {1 si achat, montant} ; null si ce n'est pas un prix de marchand. */
    public static int[] priced(String line) {
        Matcher m = PRICE.matcher(GuideData.clean(line).replaceAll("[\\p{Co}\\p{Cn}]", "").replaceAll("[\\s\\u00a0\\u202f]+", " ").strip());
        if (!m.matches() || m.group(1).matches("Valeur|Value")) return null;
        return new int[]{m.group(1).matches("Achat|Buy") ? 1 : 0, Integer.parseInt(m.group(2).replace(" ", ""))};
    }

    /** Marchand le moins cher, null si personne ne le vend. */
    public Map.Entry<String, Offer> cheapest(String id) {
        return offers(id).entrySet().stream().filter(e -> e.getValue().achat != null && !locked(id, e.getKey())).min(Comparator.comparingInt(e -> e.getValue().achat)).orElse(null);
    }

    /** Ce que rapporte un exemplaire au mieux : marchand, marché, ou valeur affichée. 0 si inconnu. */
    public int worth(String id) {
        if (id == null) return 0;
        int best = Math.max(sale(id), api.marche.getOrDefault(id, 0));
        Item i = known(id);
        return best > 0 || i == null || i.valeur == null ? best : i.valeur;
    }

    /** Conseil « vends-le plutôt au marché », ou null s'il ne rapporte pas plus qu'un marchand. */
    public String market(String id) {
        int market = id == null ? 0 : api.marche.getOrDefault(id, 0), sale = sale(id);
        if (market <= sale) return null;
        return Lang.t("Mieux au marché : ", "Better on the market: ") + format(market) + (sale == 0 ? "" : " (+" + format(market - sale) + ")");
    }

    /** Créatures qui lâchent l'item, de la plus probable à la moins probable. */
    public String drops(String id) {
        List<QoreApi.Drop> l = id == null ? null : api.butins.get(id);
        if (l == null || l.isEmpty()) return null;
        return Lang.t("Lâché par : ", "Dropped by: ") + String.join(", ", l.stream().limit(3)
                .map(d -> d.creature() + (d.chance() > 0 ? " " + percent(d.chance()) : "")).toList());
    }

    List<QoreApi.Drop> dropped(String id) {
        return api.butins.getOrDefault(id, List.of());
    }

    public record Price(String trader, int price, boolean locked) {}

    /** Prix de tous les marchands : achat du moins cher au plus cher, vente du plus cher au moins cher ; à débloquer en dernier. */
    public List<Price> prices(String id, boolean buy) {
        List<Price> out = new ArrayList<>();
        offers(id).forEach((who, o) -> {
            Integer p = buy ? o.achat : o.vente;
            if (p != null) out.add(new Price(who, p, buy && locked(id, who)));
        });
        out.sort(Comparator.comparing(Price::locked).thenComparing(Comparator.comparingInt(p -> buy ? p.price : -p.price)));
        return out;
    }

    /** « Zhanna : 2× Vodka, 1× Savon » */
    List<String> barters(String id) {
        List<String> out = new ArrayList<>();
        offers(id).forEach((who, o) -> {
            if (o.troc != null) out.add(who.replaceAll(" \\(.*", "") + " : " + String.join(", ", o.troc));
        });
        return out;
    }

    static String percent(double chance) {
        double p = chance <= 1 ? chance * 100 : chance;
        return p < 1 ? "<1 %" : Math.round(p) + " %";
    }

    public ItemBase(Path file) {
        this.file = file;
    }

    public void load() throws IOException {
        if (Files.notExists(file)) return;
        try {
            Map<String, Item> m = GSON.fromJson(Files.readString(file), new TypeToken<TreeMap<String, Item>>() {}.getType());
            if (m != null) items = m;
            clean(items);
            changed();
        } catch (JsonParseException e) {
            throw new IOException("base.json invalide : " + e.getMessage(), e);
        }
    }

    public void save() throws IOException {
        Path tmp = file.resolveSibling("base.json.tmp");
        Files.writeString(tmp, GSON.toJson(items));
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
    }

    /** Des relevés plus anciens ont pris le nom d'un item pour celui d'un marchand : ces prix sont écartés. */
    static void clean(Map<String, Item> all) {
        java.util.Set<String> names = new java.util.HashSet<>();
        for (Item i : all.values()) if (i.nom != null) names.add(GuideData.normalize(i.nom));
        for (Item i : all.values()) i.marchands.keySet().removeIf(t -> t.equals("?") || names.contains(GuideData.normalize(t)));
    }

    public int size() {
        return items.size();
    }

    public Item get(String id) {
        return id == null ? null : items.get(id);
    }

    /**
     * Ajoute ou met à jour un item d'après sa description. shop est null hors d'un marchand.
     * Renvoie 2 si l'item est nouveau, 1 s'il a changé, 0 sinon.
     */
    public int learn(String id, String name, List<String> lore, String shop) {
        return learn(id, name, lore, shop, 1);
    }

    /** Prix d'une pile ramené à un seul item, quand il vaut plusieurs fois celui qu'on connaît déjà. */
    private static int unit(int price, int known) {
        return known > 0 && price > known && price % known == 0 ? known : price;
    }

    /** « 1 / 3 » utilisations ou « 189 / 200 » de durabilité : l'exemplaire vaut moins qu'un neuf. */
    private static final Pattern LEFT = Pattern.compile("(?i)(?:durabilité|utilisations|durability|uses) ?:? ?(\\d+) ?/ ?(\\d+)");

    /** Répare les prix relevés avant que les piles et les objets usés soient reconnus. */
    private void repair() {
        items.forEach((id, i) -> {
            if (i.valeur != null) i.valeur = unit(i.valeur, sale(id));
            if (i.stats == null || i.stats.keySet().stream().noneMatch(s -> s.matches("(?i)durabilité|utilisations|durability|uses"))) return;
            Map<String, Offer> official = new TreeMap<>();
            merge(official, api.vendeurs.getOrDefault(id, Map.of()), false);
            i.marchands.forEach((shop, o) -> {
                Offer real = official.get(trader(shop));
                if (o.vente != null && real != null && real.vente != null && o.vente < real.vente) o.vente = real.vente;
            });
        });
    }

    /** count : taille de la pile décrite ; ses prix valent alors pour toute la pile. */
    public int learn(String id, String name, List<String> lore, String shop, int count) {
        Integer value = null;
        boolean worn = false;
        Item old = items.get(id);
        Item item = old == null ? new Item() : GSON.fromJson(GSON.toJson(old), Item.class);
        item.nom = name;
        Offer offer = new Offer();
        List<String> effects = new ArrayList<>(), swap = new ArrayList<>();
        Map<String, String> stats = new LinkedHashMap<>();
        boolean inEffects = false, inSwap = false, first = true;
        for (String raw : lore) {
            // Les icônes et espacements du serveur séparent le libellé de sa valeur.
            List<String> parts = new ArrayList<>();
            for (String p : raw.replaceAll("§.", "").split("[\\p{Co}\\p{Cn}]+")) {
                String s = p.replaceAll("[\\s\\u00a0\\u202f]+", " ").strip();
                if (!s.isEmpty()) parts.add(s);
            }
            if (parts.isEmpty()) {
                inEffects = inSwap = false;
                continue;
            }
            String line = String.join(" ", parts);
            Matcher left = LEFT.matcher(line);
            if (left.find() && Integer.parseInt(left.group(1)) < Integer.parseInt(left.group(2))) worn = true;
            Matcher price = PRICE.matcher(line);
            if (first && parts.getLast().equals(parts.getLast().toUpperCase()) && parts.getLast().matches("\\D{3,}")) {
                item.type = parts.getLast();
            } else if (price.matches()) {
                inSwap = false;
                int n = Integer.parseInt(price.group(2).replace(" ", ""));
                switch (price.group(1)) {
                    case "Achat", "Buy" -> offer.achat = n;
                    case "Vendre", "Sell" -> offer.vente = n;
                    default -> value = n;
                }
            } else if (line.matches("(En échange|In exchange|Trade).*")) {
                inSwap = true;
            } else if (inSwap && line.startsWith("•")) {
                swap.add(line.substring(1).replaceAll("\\((tu en as|you have).*", "").strip());
            } else if (line.matches("Effets|Effects")) {
                inEffects = true;
            } else if (inEffects && line.matches("[+−-]?\\d.*")) {
                effects.add(line);
            } else if (parts.size() == 2 && (parts.get(1).matches(".*\\d.*") || parts.get(0).equals("Zones"))) {
                // « 12 / 60 » dépend de l'exemplaire : seul le maximum décrit l'item.
                stats.put(parts.get(0), parts.get(1).replaceFirst("^\\d+ ?/ ?(?=\\d)", ""));
            }
            first = false;
        }
        if (!stats.isEmpty()) item.stats = stats;
        if (!effects.isEmpty()) item.effets = effects;
        if (!swap.isEmpty()) offer.troc = swap;
        if (offer.achat == null && offer.vente != null && shop != null) {
            // Page où le joueur vend ses propres items : le prix suit la taille de la pile et l'usure.
            Offer known = offers(id).get(trader(shop));
            int before = known == null || known.vente == null ? 0 : known.vente;
            if (count > 1 || worn) offer.vente = before > 0 ? Integer.valueOf(before) : null;
            else offer.vente = unit(offer.vente, before);
        }
        if (value != null && !(worn && item.valeur != null)) item.valeur = unit(count > 1 && value % count == 0 ? value / count : value, sale(id));
        if (shop != null && (offer.achat != null || offer.vente != null)) {
            // Certaines pages ne montrent que le prix de revente : le prix d'achat déjà connu reste valable.
            Offer before = item.marchands.get(shop);
            if (before != null && offer.achat == null && offer.troc == null) {
                offer.achat = before.achat;
                offer.troc = before.troc;
            }
            if (before != null && offer.vente == null) offer.vente = before.vente;
            item.marchands.put(shop, offer);
        }
        if (old != null && GSON.toJson(old).equals(GSON.toJson(item))) return 0;
        items.put(id, item);
        changed();
        return old == null ? 2 : 1;
    }

    /**
     * Où vendre (du plus cher au moins cher) et où acheter (du moins cher au plus cher).
     * Ne parle que des marchands analysés : un item absent chez eux peut exister chez un autre.
     */
    public List<String> trade(String id) {
        long shops = java.util.stream.Stream.of(items.values().stream().map(i -> i.marchands), shared.values().stream().map(i -> i.marchands), api.vendeurs.values().stream())
                .flatMap(s -> s).flatMap(m -> m.keySet().stream()).map(ItemBase::trader).distinct().count();
        if (shops == 0) return List.of();
        String seen = " (" + shops + (shops == 1 ? Lang.t(" vendeur analysé)", " trader scanned)") : Lang.t(" vendeurs analysés)", " traders scanned)"));
        Map<String, Offer> offers = offers(id);
        List<String> out = new ArrayList<>();
        offers.entrySet().stream().filter(e -> e.getValue().vente != null)
                .sorted((a, b) -> b.getValue().vente - a.getValue().vente).limit(4)
                .forEach(e -> out.add(Lang.t("Vendre : ", "Sell: ") + format(e.getValue().vente) + " · " + e.getKey()));
        if (out.isEmpty()) out.add(Lang.t("Vente : aucun prix connu", "Sell: no known price") + seen);
        int sells = out.size();
        offers.entrySet().stream().filter(e -> e.getValue().achat != null)
                .sorted((a, b) -> a.getValue().achat - b.getValue().achat).limit(4)
                .forEach(e -> out.add(Lang.t("Acheter : ", "Buy: ") + format(e.getValue().achat) + " · " + e.getKey() + (locked(id, e.getKey()) ? Lang.t(", à débloquer", ", locked") : "")));
        offers.forEach((shop, o) -> {
            if (o.troc != null) out.add(Lang.t("Troc : ", "Trade: ") + String.join(", ", o.troc) + " · " + shop);
        });
        if (out.size() == sells) out.add(Lang.t("Achat : pas proposé, à looter", "Buy: not offered, loot it") + seen);
        return out;
    }

    static String format(long n) {
        return String.format(java.util.Locale.ROOT, "%,d", n).replace(',', ' ');
    }
}
