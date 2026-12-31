package fr.hideoutguide;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.Map;
import java.util.TreeMap;

/**
 * Base commune à tous les joueurs, sans clé : livrée dans le mod, puis remplacée par celle du projet GitHub.
 * Ne télécharge que des données, jamais de code, et n'envoie rien sur le joueur.
 */
public final class Shared {
    public static final String URL = "https://raw.githubusercontent.com/Ky0ru/hideout-guide/main/src/main/resources/donnees/";
    private static final Gson GSON = new Gson();
    private static final int MAX = 8 << 20;

    /** items : relevés en jeu ; prix : relevés par l'API ; version : dernière version du mod, vide si inconnue. */
    public record Base(Map<String, ItemBase.Item> items, QoreApi.Data prix, String version) {}

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final Path dir;
    private final String url;

    public Shared(Path dir, String url) {
        this.dir = dir.resolve("en-ligne");
        this.url = url;
    }

    /** Dernière base téléchargée, sinon celle du mod. */
    public Base load(String locale) {
        Map<String, ItemBase.Item> items = null;
        QoreApi.Data prices = null;
        String version = "";
        try {
            items = items(read("base.json"));
        } catch (IOException | JsonParseException ignored) {
        }
        try {
            prices = prices(read(locale + ".json"));
        } catch (IOException | JsonParseException ignored) {
        }
        try {
            version = version(read("version.json"));
        } catch (IOException | JsonParseException | IllegalStateException ignored) {
        }
        return new Base(items == null ? Map.of() : items, prices == null ? new QoreApi.Data() : prices, version);
    }

    /** Télécharge les fichiers du projet. Un fichier absent ou invalide laisse l'ancien en place. Bloquant. */
    public void download(String locale) throws IOException, InterruptedException {
        Files.createDirectories(dir);
        for (String name : new String[]{"version.json", "base.json", locale + ".json"}) {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url + name)).timeout(Duration.ofSeconds(20)).header("User-Agent", "hideout-guide").GET().build();
            HttpResponse<InputStream> r = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
            String text;
            try (InputStream in = r.body()) {
                if (r.statusCode() != 200) continue;
                byte[] bytes = in.readNBytes(MAX + 1);
                if (bytes.length > MAX) continue;
                text = new String(bytes, StandardCharsets.UTF_8);
            }
            try {
                boolean ok = switch (name) {
                    case "version.json" -> !version(text).isEmpty();
                    case "base.json" -> items(text) != null;
                    default -> prices(text) != null;
                };
                if (!ok) continue;
            } catch (JsonParseException | IllegalStateException e) {
                continue;
            }
            Path tmp = dir.resolve(name + ".tmp");
            Files.writeString(tmp, text);
            Files.move(tmp, dir.resolve(name), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private String read(String name) throws IOException {
        Path file = dir.resolve(name);
        if (Files.exists(file)) return Files.readString(file);
        try (InputStream in = Shared.class.getResourceAsStream("/donnees/" + name)) {
            return in == null ? "null" : new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** null si une entrée est incomplète. */
    private static Map<String, ItemBase.Item> items(String json) {
        Map<String, ItemBase.Item> m = GSON.fromJson(json, new TypeToken<TreeMap<String, ItemBase.Item>>() {}.getType());
        if (m == null) return null;
        for (ItemBase.Item i : m.values()) if (i == null || i.marchands == null || i.stats == null || i.marchands.containsValue(null)) return null;
        return m;
    }

    private static QoreApi.Data prices(String json) {
        QoreApi.Data d = GSON.fromJson(json, QoreApi.Data.class);
        return d == null || d.vendeurs == null || d.marche == null || d.butins == null || d.noms == null
                || d.vendeurs.containsValue(null) || d.butins.containsValue(null) || d.marche.containsValue(null) ? null : d;
    }

    private static String version(String json) {
        JsonObject o = GSON.fromJson(json, JsonObject.class);
        String v = o == null || !o.has("version") ? "" : o.get("version").getAsString();
        return v.matches("\\d{1,4}(\\.\\d{1,4}){1,3}") ? v : "";
    }

    /** a est-elle plus récente que b ? */
    public static boolean newer(String a, String b) {
        if (!a.matches("\\d+(\\.\\d+)*") || !b.matches("\\d+(\\.\\d+)*")) return false;
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int d = (i < x.length ? Integer.parseInt(x[i]) : 0) - (i < y.length ? Integer.parseInt(y[i]) : 0);
            if (d != 0) return d > 0;
        }
        return false;
    }
}
