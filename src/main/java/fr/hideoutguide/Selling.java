package fr.hideoutguide;

import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.dialog.Dialog;
import net.minecraft.server.dialog.body.PlainMessage;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.ToIntFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Vend, un par un, les items que le joueur vient de valider chez le marchand ouvert.
 * N'utilise que les boutons présents dans le menu affiché, et s'arrête au premier imprévu.
 */
public final class Selling {
    /** Un item validé : count est la quantité que le joueur a vue en validant. */
    public record Item(String id, String name, int count) {}

    /** Ce que le menu d'un marchand propose : cases d'items, item choisi, onglet « Tes objets », « Tout vendre », page suivante. */
    public record View(Map<String, ClickEvent> items, List<String> chosen, ClickEvent mine, ClickEvent sell, ClickEvent next) {
        boolean shows(String name) {
            return chosen.contains(GuideData.normalize(name));
        }
    }

    private enum State {PICK, LISTED, CHOSEN, SOLD, OVER}

    private static final long GAP = 350, LATE = 4000;
    private static final Pattern SALE = Pattern.compile("(?:Tu as vendu|You(?: have|'ve)? sold) (\\d+)x (.+) (?:pour|for) ([\\d\\s\\u00a0\\u202f]+) ?kope.*");

    private final List<Item> todo;
    private final int total;
    private State state = State.PICK;
    private boolean opened, fresh, paid;
    private long acted;
    private int pages;
    int sold;
    long earned;
    /** Raison d'un arrêt avant la fin, null si tout s'est bien passé. */
    String problem;

    public Selling(List<Item> items) {
        todo = new ArrayList<>(items);
        total = todo.size();
    }

    public boolean over() {
        return state == State.OVER;
    }

    public int sold() {
        return sold;
    }

    public long earned() {
        return earned;
    }

    public String problem() {
        return problem;
    }

    /** Items validés que ce marchand n'a pas pris. */
    public List<Item> left() {
        return List.copyOf(todo);
    }

    public String label() {
        return Lang.t("Vente ", "Selling ") + Math.min(total, sold + 1) + " / " + total;
    }

    /** Le serveur a envoyé un nouveau menu. */
    public void refreshed() {
        fresh = true;
    }

    public void stop(String why) {
        if (state != State.OVER) problem = why;
        state = State.OVER;
    }

    /** Message du serveur, sans ses glyphes. */
    public void message(String line) {
        Matcher m = SALE.matcher(line);
        if (state != State.SOLD || todo.isEmpty() || !m.matches() || !GuideData.normalize(m.group(2)).equals(GuideData.normalize(todo.getFirst().name))) return;
        paid = true;
        earned += Long.parseLong(m.group(3).replaceAll("\\D", ""));
    }

    private ClickEvent act(State next, ClickEvent click, long now) {
        state = next;
        fresh = false;
        acted = now;
        return click;
    }

    /** Prochain clic à faire, null s'il faut attendre. have : quantité possédée en ce moment, hors kit. */
    public ClickEvent step(View v, long now, ToIntFunction<String> have) {
        if (state == State.OVER || now - acted < GAP) return null;
        if (!opened) {
            if (v.mine == null) {
                stop(Lang.t("onglet « Tes objets » introuvable", "“Your items” tab not found"));
                return null;
            }
            opened = true;
            return act(State.LISTED, v.mine, now);
        }
        if (state != State.PICK && !fresh || state == State.SOLD && !paid) {
            if (now - acted > LATE) stop(Lang.t("le serveur n'a pas répondu", "no answer from the server"));
            return null;
        }
        if (state == State.SOLD) {
            todo.removeFirst();
            sold++;
            paid = false;
            state = State.PICK;
        }
        if (state == State.CHOSEN) {
            Item i = todo.getFirst();
            if (!v.shows(i.name) || v.sell == null) {
                stop(i.name + Lang.t(" : le menu montre un autre item", ": the menu shows another item"));
                return null;
            }
            if (have.applyAsInt(i.id) > i.count) {
                stop(i.name + Lang.t(" : tu en as plus qu'au moment de valider", ": you now have more than you confirmed"));
                return null;
            }
            return act(State.SOLD, v.sell, now);
        }
        for (int n = 0; n < todo.size(); n++) {
            ClickEvent click = v.items.get(todo.get(n).id);
            if (click == null) continue;
            todo.addFirst(todo.remove(n));
            return act(State.CHOSEN, click, now);
        }
        if (!todo.isEmpty() && v.next != null && pages++ < 10) return act(State.LISTED, v.next, now);
        state = State.OVER;
        return null;
    }

    public static View read(Dialog dialog) {
        Map<String, ClickEvent> items = new LinkedHashMap<>();
        List<String> texts = new ArrayList<>();
        ClickEvent[] found = new ClickEvent[3];
        int[] wait = {-1};
        for (var body : dialog.common().body()) if (body instanceof PlainMessage p) p.contents().visit((style, s) -> {
            ClickEvent click = style.getClickEvent() instanceof ClickEvent.Custom c && c.id().toString().equals("minemenu:menu") ? c : null;
            if (click != null && style.getHoverEvent() instanceof HoverEvent.ShowItem show) {
                var parts = show.item().components();
                var custom = parts.get(DataComponentMap.EMPTY, DataComponents.CUSTOM_DATA);
                String id = custom == null ? "" : custom.copyTag().getStringOr("qitems:id", "");
                var lore = parts.get(DataComponentMap.EMPTY, DataComponents.LORE);
                if (!id.isEmpty()) items.putIfAbsent(id, click);
                else if (lore != null && lore.lines().stream().map(Component::getString).anyMatch(l -> clean(l).matches("Suivant|Next"))) found[2] = click;
            }
            String text = clean(s);
            // La zone cliquable d'un bouton est écrite juste après son texte.
            if (click != null && wait[0] >= 0) {
                if (found[wait[0]] == null) found[wait[0]] = click;
                wait[0] = -1;
            }
            if (text.isEmpty()) return Optional.empty();
            texts.add(text);
            wait[0] = text.matches("(?i)Tes objets|Your items|Your objects") ? 0 : text.matches("(?i)Tout vendre|Sell all") ? 1 : -1;
            return Optional.empty();
        }, Style.EMPTY);
        List<String> chosen = new ArrayList<>();
        for (int i = 0; i < texts.size(); i++) {
            if (!texts.get(i).matches("(Achat|Buy|Vendre|Sell) ?:")) continue;
            // Le nom de l'item choisi précède son premier prix, parfois suivi de « x2 ».
            for (int k = Math.max(0, i - 4); k < i; k++) chosen.add(GuideData.normalize(texts.get(k)));
            break;
        }
        return new View(items, chosen, found[0], found[1], found[2]);
    }

    private static String clean(String s) {
        return s.replaceAll("[\\p{Co}\\p{Cn}\\p{Cs}]", "").replaceAll("[\\s\\u00a0\\u202f]+", " ").strip();
    }

    /** Badge « KIT » : le serveur refuse de vendre ces items. */
    public static boolean kit(List<String> lore) {
        return lore.stream().limit(3).map(Selling::clean).anyMatch(l -> l.matches("(.*\\W)?KIT(\\W.*)?") || l.matches("KIT[A-ZÉÈ ]*"));
    }
}
