package fr.hideoutguide;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Données publiques de l'API officielle Qore. Chaque joueur utilise sa propre clé, lue dans cle-api.txt :
 * elle n'est ni livrée avec le mod, ni affichée, ni écrite dans les logs. Rien sur le joueur n'est envoyé.
 */
public final class QoreApi {
    public static final String URL = "https://api.qore.games";
    private static final String KEY = "qore_[A-Za-z0-9_.-]{8,200}";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final int PAGES = 60;

    public record Drop(String creature, double chance) {}

    /** Ce que le mod garde de l'API, enregistré dans api.json. */
    public static final class Data {
        public long prixLe, donneesLe;
        public String langue = "";
        /** Par item, puis par marchand. */
        public Map<String, Map<String, ItemBase.Offer>> vendeurs = new TreeMap<>();
        /** Ce que le marché entre joueurs paie. Son prix d'achat n'est volontairement pas gardé. */
        public Map<String, Integer> marche = new TreeMap<>();
        public Map<String, String> noms = new TreeMap<>();
        public Map<String, List<Drop>> butins = new TreeMap<>();
    }

    /** La clé est absente, inconnue ou révoquée. */
    public static final class Refused extends IOException {
        Refused() {
            super("clé refusée");
        }
    }

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final String url;
    private final Path dir;
    private final long pause;
    private long last;

    public QoreApi(Path dir) {
        this(dir, URL, 600);
    }

    /** pause : temps minimal entre deux requêtes, pour rester sous les 120 par minute. */
    public QoreApi(Path dir, String url, long pause) {
        this.dir = dir;
        this.url = url;
        this.pause = pause;
    }

    public boolean hasKey() {
        return Files.exists(dir.resolve("cle-api.txt"));
    }

    /** Enregistre une clé copiée par le joueur. Renvoie false si le texte n'en est pas une. */
    public boolean saveKey(String text) throws IOException {
        if (text == null || !text.strip().matches(KEY)) return false;
        Files.writeString(dir.resolve("cle-api.txt"), text.strip());
        return true;
    }

    public Data load() throws IOException {
        Path file = dir.resolve("api.json");
        if (Files.notExists(file)) return new Data();
        try {
            Data d = GSON.fromJson(Files.readString(file), Data.class);
            return d == null ? new Data() : d;
        } catch (JsonParseException e) {
            return new Data();
        }
    }

    /**
     * Relève ce qui est trop vieux. Une partie en échec garde ses anciennes données.
     * Bloquant : à lancer hors du fil du jeu.
     */
    public Data refresh(Data old, String locale, boolean force) throws IOException, InterruptedException {
        long now = System.currentTimeMillis();
        Data d = GSON.fromJson(GSON.toJson(old), Data.class);
        boolean names = !locale.equals(d.langue);
        JsonObject samples = new JsonObject();
        IOException failure = null;
        if (force || names || now - d.donneesLe > Duration.ofHours(24).toMillis()) {
            try {
                Map<String, String> found = new TreeMap<>();
                for (JsonObject o : pages("/items", "items", 50, "page", "&locale=" + locale, samples)) {
                    if (!text(o, "id").isEmpty() && !text(o, "name").isEmpty()) found.put(id(text(o, "id")), text(o, "name"));
                }
                if (!found.isEmpty()) d.noms = found;
                d.butins = drops(locale, samples);
                d.langue = locale;
                d.donneesLe = now;
            } catch (Refused e) {
                throw e;
            } catch (IOException e) {
                failure = e;
            }
        }
        if (force || names || now - d.prixLe > Duration.ofMinutes(30).toMillis()) {
            JsonArray shops = list(get("/shops", ""), "items");
            sample(samples, "shops", shops);
            Map<String, Map<String, ItemBase.Offer>> sellers = sellers(shops, d.noms);
            if (!sellers.isEmpty()) d.vendeurs = sellers;
            try {
                Map<String, Integer> market = new TreeMap<>();
                for (JsonObject o : pages("/market/bazaar", "items", 100, "offset", "", samples)) {
                    int pays = number(o, "sell_price");
                    if (pays > 0) market.merge(id(text(o, "item_id")), pays, Math::max);
                }
                d.marche = market;
            } catch (Refused e) {
                throw e;
            } catch (IOException e) {
                failure = e;
            }
            d.prixLe = now;
        }
        write("api.json", d);
        // Quelques lignes brutes, pour vérifier le format si l'API change.
        if (!samples.isEmpty()) write("api-exemples.json", samples);
        if (failure != null) throw failure;
        return d;
    }

    /** Vendeurs : le nom du champ varie selon le jeu, on accepte les formes décrites par la doc. */
    static Map<String, Map<String, ItemBase.Offer>> sellers(JsonArray items, Map<String, String> names) {
        Map<String, Map<String, ItemBase.Offer>> out = new TreeMap<>();
        for (JsonElement e : items) {
            if (!e.isJsonObject()) continue;
            JsonObject o = e.getAsJsonObject();
            String item = id(text(o, "id"));
            String seller = first(o, "trader_name", "trader", "shop_name", "shop", "category");
            if (item.isEmpty() || seller.isEmpty()) continue;
            ItemBase.Offer offer = new ItemBase.Offer();
            int buy = number(o, "buy_price"), sell = number(o, "sell_price");
            if (buy > 0) offer.achat = buy;
            if (sell > 0) offer.vente = sell;
            List<String> swap = new ArrayList<>();
            if (o.get("barter") instanceof JsonArray barter) {
                for (JsonElement b : barter) {
                    if (!b.isJsonObject()) continue;
                    String wanted = id(first(b.getAsJsonObject(), "item_id", "id", "item"));
                    int count = Math.max(1, Math.max(number(b.getAsJsonObject(), "amount"), Math.max(number(b.getAsJsonObject(), "quantity"), number(b.getAsJsonObject(), "count"))));
                    if (!wanted.isEmpty()) swap.add(count + "× " + names.getOrDefault(wanted, wanted.replace('_', ' ')));
                }
            }
            if (!swap.isEmpty()) offer.troc = swap;
            if (offer.achat != null || offer.vente != null || offer.troc != null) out.computeIfAbsent(item, k -> new TreeMap<>()).put(seller, offer);
        }
        return out;
    }

    private Map<String, List<Drop>> drops(String locale, JsonObject samples) throws IOException, InterruptedException {
        List<String> ids = new ArrayList<>();
        for (JsonObject o : pages("/bestiary", "creatures", 50, "page", "&locale=" + locale, samples)) {
            if (!text(o, "id").isEmpty()) ids.add(text(o, "id"));
        }
        Map<String, List<Drop>> out = new TreeMap<>();
        for (int i = 0; i < ids.size(); i += 50) {
            String some = URLEncoder.encode(String.join(",", ids.subList(i, Math.min(ids.size(), i + 50))), StandardCharsets.UTF_8);
            JsonObject batch = get("/bestiary/batch", "&ids=" + some + "&locale=" + locale);
            for (String creature : batch.keySet()) {
                if (!(batch.get(creature) instanceof JsonObject o)) continue;
                if (i == 0 && !samples.has("creature")) samples.add("creature", o);
                String name = text(o, "name").isEmpty() ? creature : text(o, "name");
                Map<String, Double> best = new HashMap<>();
                for (JsonElement e : list(o, "drops")) {
                    if (!e.isJsonObject()) continue;
                    JsonObject drop = e.getAsJsonObject();
                    String item = id(first(drop, "item_id", "id"));
                    double chance = drop.get("chance") != null && drop.get("chance").isJsonPrimitive() ? drop.get("chance").getAsDouble() : 0;
                    if (!item.isEmpty()) best.merge(item, chance, Math::max);
                }
                best.forEach((item, chance) -> out.computeIfAbsent(item, k -> new ArrayList<>()).add(new Drop(name, chance)));
            }
        }
        out.values().forEach(l -> l.sort((a, b) -> Double.compare(b.chance, a.chance)));
        return out;
    }

    private List<JsonObject> pages(String path, String field, int size, String mode, String extra, JsonObject samples) throws IOException, InterruptedException {
        List<JsonObject> out = new ArrayList<>();
        for (int page = 0; page < PAGES; page++) {
            JsonObject answer = get(path, extra + (mode.equals("page") ? "&page=" + (page + 1) + "&pageSize=" + size : "&limit=" + size + "&offset=" + page * size));
            JsonArray items = list(answer, field);
            if (page == 0) sample(samples, path.substring(1), items);
            for (JsonElement e : items) if (e.isJsonObject()) out.add(e.getAsJsonObject());
            if (items.isEmpty() || out.size() >= number(answer, "total")) break;
        }
        return out;
    }

    private JsonObject get(String path, String query) throws IOException, InterruptedException {
        String key = Files.exists(dir.resolve("cle-api.txt")) ? Files.readString(dir.resolve("cle-api.txt")).strip() : "";
        if (!key.matches(KEY)) throw new Refused();
        HttpRequest request = HttpRequest.newBuilder(URI.create(url + path + "?game=hideout" + query))
                .timeout(Duration.ofSeconds(20)).header("Authorization", "Bearer " + key).header("User-Agent", "hideout-guide").GET().build();
        for (int attempt = 0; ; attempt++) {
            long wait = last + pause - System.currentTimeMillis();
            if (wait > 0) Thread.sleep(wait);
            HttpResponse<String> r = http.send(request, HttpResponse.BodyHandlers.ofString());
            last = System.currentTimeMillis();
            if (r.statusCode() == 401) throw new Refused();
            if (r.statusCode() == 429 && attempt < 2) {
                Thread.sleep(1000L * Math.clamp(r.headers().firstValueAsLong("Retry-After").orElse(30), 1, 90));
                continue;
            }
            if (r.statusCode() != 200) throw new IOException(path + " : réponse " + r.statusCode());
            try {
                return JsonParser.parseString(r.body()).getAsJsonObject();
            } catch (JsonParseException | IllegalStateException e) {
                throw new IOException(path + " : réponse illisible");
            }
        }
    }

    private void write(String name, Object value) throws IOException {
        Path tmp = dir.resolve(name + ".tmp");
        Files.writeString(tmp, GSON.toJson(value));
        Files.move(tmp, dir.resolve(name), StandardCopyOption.REPLACE_EXISTING);
    }

    private static void sample(JsonObject samples, String name, JsonArray items) {
        JsonArray some = new JsonArray();
        for (int i = 0; i < Math.min(5, items.size()); i++) {
            JsonElement e = items.get(i).deepCopy();
            if (e.isJsonObject()) e.getAsJsonObject().remove("icon");
            some.add(e);
        }
        samples.add(name, some);
    }

    /** Le marché et les vendeurs préfixent les items du serveur par « qi- ». */
    static String id(String s) {
        return s.startsWith("qi-") ? s.substring(3) : s;
    }

    private static JsonArray list(JsonObject o, String field) {
        return o.get(field) instanceof JsonArray a ? a : new JsonArray();
    }

    /** Texte d'un champ, ou nom de l'objet qu'il contient. */
    private static String text(JsonObject o, String field) {
        JsonElement e = o.get(field);
        if (e instanceof JsonObject inner) return first(inner, "name", "id");
        return e != null && e.isJsonPrimitive() ? e.getAsString() : "";
    }

    private static String first(JsonObject o, String... fields) {
        for (String f : fields) if (!text(o, f).isEmpty()) return text(o, f);
        return "";
    }

    private static int number(JsonObject o, String field) {
        try {
            return o.get(field) != null && o.get(field).isJsonPrimitive() ? (int) Math.round(o.get(field).getAsDouble()) : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
