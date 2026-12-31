package fr.hideoutguide;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/** Réglage de l'avancement : une ligne par module, avec − et +. */
public final class ProgressScreen extends Screen {
    private static final int ROW = 28, CARD = 62;
    private static final int TOP = 48;
    private final Progress progress;
    private final GuideData data;
    private final List<String> types;
    private String type;
    private int page;
    private boolean history;

    private int raidsTop, raidRows = 1, raidScroll;

    /** Module dont le sous-menu des niveaux est déplié, premier niveau montré et place occupée. */
    private Progress.Track open;
    private int from = 1;
    private int[] unfolded = {0, 0, 1, 1};

    /** Ligne d'un module sous la souris, sans ses boutons − et +. */
    private int moduleAt(double mx, double my) {
        if (!type.equals("planque") || mx < left() - 4 || mx >= left() + panel() - 88 || my < TOP - 3) return -1;
        int i = (int) (my - TOP + 3) / ROW;
        return i < visible().size() ? i : -1;
    }

    /** Échap replie d'abord le sous-menu. */
    @Override
    public void onClose() {
        if (open == null) super.onClose();
        else open = null;
    }

    public ProgressScreen(Progress progress, GuideData data) {
        super(Component.literal(Lang.t("Ma progression", "My progress")));
        this.progress = progress;
        this.data = data;
        this.types = List.of("planque", "quête", "raids", "wishlist");
        this.type = types.getFirst();
    }

    private int left() {
        return width / 2 - panel() / 2;
    }

    private int panel() {
        return Math.min(400, width - 36);
    }

    private boolean quests() {
        return type.equals("quête");
    }

    private boolean wishes() {
        return type.equals("wishlist");
    }

    private static List<String> wished() {
        return HideoutGuide.data().wanted().stream().map(e -> e.nom).toList();
    }

    private int row() {
        return quests() && !history ? CARD : ROW;
    }

    private int perPage() {
        return Math.max(1, (height - TOP - 34) / row());
    }

    private List<Quests.Quest> cards() {
        return page(history ? HideoutGuide.quests().finished() : HideoutGuide.quests().active());
    }

    private <T> List<T> page(List<T> l) {
        return l.stream().skip((long) page * perPage()).limit(perPage()).toList();
    }

    private List<Progress.Track> all() {
        return progress.tracks.values().stream().filter(t -> t.type.equals(type)).toList();
    }

    private int pages() {
        int n = wishes() ? wished().size() : quests() ? (history ? HideoutGuide.quests().finished() : HideoutGuide.quests().active()).size() : all().size();
        return Math.max(1, (n + perPage() - 1) / perPage());
    }

    private List<Progress.Track> visible() {
        return page(all());
    }

    @Override
    protected void init() {
        page = Math.min(page, pages() - 1);
        int x = left(), tab = Math.min(80, (panel() - 4 * types.size()) / (types.size() + 1));
        for (String t : types) {
            Ui.Themed b = addRenderableWidget(Ui.button(Component.literal(title(t)), w -> {
                type = t;
                page = 0;
                rebuildWidgets();
            }).bounds(x, 22, tab, 18).build());
            b.selected = t.equals(type);
            x += tab + 4;
        }
        addRenderableWidget(Ui.button(Component.literal(Lang.t("Paramètres", "Settings")), w -> minecraft.gui.setScreen(new SettingsScreen(this, data)))
                .bounds(left() + panel() - tab, 22, tab, 18).build());
        int y = TOP;
        for (Progress.Track t : visible()) {
            int level = progress.level(t.name);
            addButton("−", left() + panel() - 84, y + 1, level > 0, () -> change(t, level - 1));
            addButton("+", left() + panel() - 20, y + 1, level < t.max(), () -> change(t, level + 1));
            y += ROW;
        }
        int bottom = height - 28;
        if (type.equals("raids")) {
            addRenderableWidget(Ui.button(Component.literal(Lang.t("Stats et spawns", "Stats and spawns")), w -> minecraft.gui.setScreen(new StatsScreen(this))).bounds(left(), bottom, 130, 20).build());
            return;
        }
        for (String name : wishes() ? page(wished()) : List.<String>of()) {
            addRenderableWidget(Ui.button(Component.literal(Lang.t("Retirer", "Remove")), w -> {
                data.unmark(name);
                HideoutGuide.save();
                rebuildWidgets();
            }).bounds(left() + panel() - 60, y + 1, 60, 18).build());
            y += ROW;
        }
        if (quests()) {
            addRenderableWidget(Ui.button(Component.literal(history ? Lang.t("En cours", "Active") : Lang.t("Terminées", "Finished") + " (" + HideoutGuide.quests().finished().size() + ")"), w -> {
                history = !history;
                page = 0;
                rebuildWidgets();
            }).bounds(left(), bottom, 84, 20).build());
            if (!history) for (Quests.Quest q : cards()) {
                int right = left() + panel();
                Ui.Themed pin = addRenderableWidget(Ui.button(Component.literal(q.epinglee ? Lang.t("Épinglée", "Pinned") : Lang.t("Épingler", "Pin")), w -> {
                    HideoutGuide.quests().pin(q, !q.epinglee);
                    HideoutGuide.saveQuests();
                    rebuildWidgets();
                }).bounds(right - 104, y, 60, 16).build());
                pin.selected = q.epinglee;
                addRenderableWidget(Ui.button(Component.literal(Lang.t("Finie", "Done")), w -> {
                    HideoutGuide.quests().finish(q, System.currentTimeMillis());
                    HideoutGuide.saveQuests();
                    rebuildWidgets();
                }).bounds(right - 40, y, 40, 16).build());
                y += CARD;
            }
        }
        addButton("<", width / 2 - 50, bottom, page > 0, () -> turn(-1));
        addButton(">", width / 2 + 30, bottom, page < pages() - 1, () -> turn(1));
    }

    private void addButton(String label, int x, int y, boolean active, Runnable action) {
        Button b = addRenderableWidget(Ui.button(Component.literal(label), w -> action.run()).bounds(x, y, 20, 20).build());
        b.active = active;
    }

    private void turn(int by) {
        page += by;
        rebuildWidgets();
    }

    private void change(Progress.Track t, int level) {
        HideoutGuide.setLevel(t.name, level);
        rebuildWidgets();
    }

    private static String title(String t) {
        return switch (t) {
            case "planque" -> Lang.t("Planque", "Hideout");
            case "quête" -> Lang.t("Quêtes", "Quests");
            case "wishlist" -> "Wishlist";
            default -> Lang.t("Raids", "Raids");
        };
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractBackground(g, mouseX, mouseY, delta);
        Ui.panel(g, left() - 12, 2, panel() + 24, height - 4);
        for (int i = 0; quests() && i < cards().size(); i++) Ui.slot(g, left() - 4, TOP - 3 + i * row(), panel() + 8, row());
        for (int i = 0; wishes() && i < page(wished()).size(); i++) Ui.slot(g, left() - 4, TOP - 3 + i * ROW, panel() + 8, ROW);
        for (int i = 0; i < visible().size(); i++) Ui.slot(g, left() - 4, TOP - 3 + i * ROW, panel() + 8, ROW);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        if (open == null) {
            content(g, mouseX, mouseY, delta);
            int i = moduleAt(mouseX, mouseY);
            if (i >= 0) g.outline(left() - 4, TOP - 3 + i * ROW, panel() + 8, ROW, Ui.TITLE);
            return;
        }
        // Le sous-menu est devant : rien ne réagit à la souris derrière lui.
        content(g, -1, -1, delta);
        int row = visible().indexOf(open), y = TOP - 3 + Math.max(0, row) * ROW;
        g.nextStratum();
        g.fill(0, 0, width, height, 0x60000000);
        unfolded = Bonus.unfold(g, font, open.name, from, left() - 4, y, y + ROW, panel() + 8, height, mouseX, mouseY);
        String title = progress.shownModule(open.name);
        g.text(font, title, left() + panel() / 2 - font.width(title) / 2, unfolded[0] + 8, Ui.TITLE);
        if (from > 1 || unfolded[2] < unfolded[3]) {
            String more = Lang.t("molette", "scroll");
            g.text(font, more, left() + panel() / 2 - font.width(more) / 2, unfolded[0] + unfolded[1] - 11, Ui.MUTED);
        }
    }

    private void content(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        Ui.title(g, font, getTitle().getString(), left(), 8, panel());
        if (type.equals("raids")) {
            raids(g, mouseX, mouseY);
            return;
        }
        if (quests()) {
            if (history) finished(g);
            else active(g, mouseX, mouseY);
            g.centeredText(font, (page + 1) + " / " + pages(), width / 2, height - 22, Ui.TEXT);
            return;
        }
        int y = TOP;
        int textWidth = panel() - 92;
        if (wishes()) {
            if (wished().isEmpty()) g.text(font, Lang.t("Passe sur un item et appuie sur ", "Hover an item and press ") + HideoutGuide.markKey() + Lang.t(" pour l'ajouter ici", " to add it here"), left() + 2, y + 6, Ui.MUTED);
            for (String name : page(wished())) {
                Ui.item(g, font, ItemIcons.find(name), 1, false, left(), y);
                g.text(font, cut(name, panel() - 92), left() + 26, y + 1, HideoutGuide.verdict(name) == null ? Ui.TEXT : HideoutGuide.verdict(name).color);
                g.text(font, cut(HideoutGuide.source(name), panel() - 92), left() + 26, y + 12, Ui.MUTED);
                y += ROW;
            }
        }
        for (Progress.Track t : visible()) {
            int level = progress.level(t.name);
            g.text(font, progress.shownModule(t.name), left() + 2, y + 1, 0xFFFFFFFF);
            g.centeredText(font, t.isQuest() ? (level > 0 ? Lang.t("finie", "done") : Lang.t("à faire", "to do")) : Lang.t("niv. ", "lvl ") + level, left() + panel() - 42, y + 7, 0xFFFFFFFF);
            Progress.Level next = progress.next(t);
            Bonus.Page gain = next == null ? null : Bonus.of(t.name, next.number());
            String info = t.isQuest() ? "" : Bonus.summary(t.name, gain == null ? level : next.number());
            int icons = next == null ? 0 : (int) next.items().stream().filter(c -> progress.left(t, next, c) > 0).count() * 22;
            int named = left() + 2 + font.width(progress.shownModule(t.name));
            int wide = left() + textWidth - icons - 6 - named - 8;
            if (!info.isEmpty() && wide > 30) g.text(font, cut(info, wide), named + 8, y + 1, Ui.GREEN);
            if (gain != null && mouseX >= left() && mouseX < named + 8 + Math.max(0, wide) && mouseY >= y - 3 && mouseY < y + 11) {
                List<Component> tip = new java.util.ArrayList<>(List.of(Component.literal(progress.shownModule(t.name) + Lang.t(" niv. ", " lvl ") + next.number())));
                tip.addAll(Bonus.tooltip(gain));
                if (!progress.missing(next).isEmpty()) tip.add(Component.literal(Lang.t("Il faut d'abord : ", "First you need: ") + String.join(", ", progress.missing(next))));
                g.setComponentTooltipForNextFrame(font, tip, mouseX, mouseY);
            }
            String line = "";
            int color = Ui.MUTED;
            if (next == null) {
                line = t.isQuest() ? Lang.t("Terminée", "Done") : Lang.t("Niveaux connus terminés", "Known levels done");
                color = Ui.GREEN;
            } else if (!next.known()) {
                line = t.isQuest() ? Lang.t("Items demandés inconnus", "Required items unknown") : Lang.t("Niv. ", "Lvl ") + next.number() + Lang.t(" : coût inconnu", ": unknown cost");
            } else {
                int room = costs(g, t, next, y + 1, left() + textWidth, mouseX, mouseY);
                if (!progress.missing(next).isEmpty()) {
                    line = String.join(", ", progress.missing(next));
                    color = Verdict.PLUS_TARD.color;
                    if (mouseX >= left() && mouseX < room && mouseY >= y - 3 + (gain == null ? 0 : 14) && mouseY < y + ROW - 3) {
                        g.setTooltipForNextFrame(font, Component.literal(Lang.t("Il faut d'abord : ", "First you need: ") + line), mouseX, mouseY);
                    }
                } else if (next.kopeks() > 0) {
                    String bill = bill(t, next, " + ");
                    line = next.kopeks() + (bill.isEmpty() ? Lang.t(" kopecks", " kopeks") : " kop." + bill);
                    color = Ui.TITLE;
                } else if (!bill(t, next, "").isEmpty()) {
                    line = bill(t, next, "");
                    color = Ui.TITLE;
                } else if (room == left() + textWidth) {
                    line = t.isQuest() ? Lang.t("Aucun item demandé", "No items required") : Lang.t("Tout est déposé", "Everything handed in");
                }
                line = cut(line, room - left() - 6);
            }
            g.text(font, cut(line, textWidth), left() + 2, y + 12, color);
            y += ROW;
        }
        g.centeredText(font, (page + 1) + " / " + pages(), width / 2, height - 22, Ui.TEXT);
    }

    private void active(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int y = TOP, x = left() + 2;
        if (cards().isEmpty()) {
            g.centeredText(font, Lang.t("Aucune quête en cours", "No active quest"), width / 2, TOP + 20, Ui.TEXT);
            g.centeredText(font, Lang.t("Elles s'ajoutent quand le serveur les annonce", "They are added when the server announces them"), width / 2, TOP + 34, Ui.MUTED);
        }
        for (Quests.Quest q : cards()) {
            boolean complete = RaidLog.complete(q);
            g.text(font, cut(q.title(), panel() - 112), x, y + 1, complete ? Ui.GREEN : Ui.TITLE);
            int icons = left() + panel() - q.items.size() * 24;
            String step = q.etapes > 1 ? Lang.t("Étape ", "Step ") + q.etape + " / " + q.etapes : "";
            String who = q.pour.isEmpty() ? "" : Lang.t("pour ", "for ") + q.pour;
            String line = complete ? Lang.t("Prêt à rendre", "Ready to hand in") + (who.isEmpty() ? "" : " · " + q.pour) : step + (step.isEmpty() || who.isEmpty() ? "" : " · ") + who;
            g.text(font, cut(line, panel() - 112), x, y + 12, complete ? Ui.GREEN : Ui.MUTED);
            int room = icons - x - 8, line2 = y + 24;
            var text = font.split(Component.literal(q.but), room);
            for (int i = 0; i < Math.min(2, text.size()); i++) g.text(font, text.get(i), x, line2 + i * 10, Ui.TEXT);
            if (!q.lieux.isEmpty()) {
                boolean placed = q.lieux.stream().anyMatch(l -> GuideMap.atlas.visible().stream().anyMatch(p -> GuideMap.same(l, p.nom)));
                g.text(font, cut(String.join(", ", q.lieux) + (placed ? Lang.t(" · sur la carte (Y)", " · on the map (Y)") : Lang.t(" · à placer sur place avec B", " · place it there with B")), room), x, y + 46, placed ? Ui.GREEN : Ui.MUTED);
            }
            int ix = icons;
            for (Quests.Item i : q.items) {
                int have = HideoutGuide.owned(i.nom);
                Ui.item(g, font, ItemIcons.find(i.nom), 0, have >= i.nombre, ix, y + 21);
                g.centeredText(font, have + "/" + i.nombre, ix + 10, y + 44, have >= i.nombre ? Ui.GREEN : Ui.TEXT);
                if (mouseX >= ix && mouseX < ix + 20 && mouseY >= y + 21 && mouseY < y + 41) {
                    String drops = HideoutGuide.base().drops(ItemIcons.id(i.nom));
                    List<Component> tip = new java.util.ArrayList<>(List.of(Component.literal(i.nom + " ×" + i.nombre), Component.literal(Lang.t("Sur toi : ", "On you: ") + have)));
                    if (i.raid) tip.add(Component.literal(Lang.t("Doit être trouvé en raid", "Must be found in raid")).withStyle(net.minecraft.ChatFormatting.RED));
                    if (drops != null) tip.add(Component.literal(drops));
                    g.setComponentTooltipForNextFrame(font, tip, mouseX, mouseY);
                }
                ix += 24;
            }
            y += CARD;
        }
    }

    private void finished(GuiGraphicsExtractor g) {
        int y = TOP;
        for (Quests.Quest q : cards()) {
            g.text(font, cut(q.title(), panel() - 80), left() + 2, y + 1, Ui.GREEN);
            String day = date(q.fin);
            g.text(font, day, left() + panel() - 2 - font.width(day), y + 1, Ui.MUTED);
            g.text(font, cut(q.recompenses.isEmpty() ? Lang.t("Récompense inconnue", "Unknown reward") : String.join(", ", q.recompenses), panel() - 8), left() + 2, y + 12, Ui.TITLE);
            y += ROW;
        }
        String sum = Lang.t("Gagné : ", "Earned: ") + ItemBase.format(HideoutGuide.quests().earned()) + " kop.";
        g.text(font, sum, left() + panel() - font.width(sum), height - 22, Ui.TITLE);
    }

    private static final int BLOCK = 42, LOOT = 26;

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean twice) {
        if (open != null) {
            boolean inside = e.x() >= left() - 4 && e.x() < left() + panel() + 4 && e.y() >= unfolded[0] && e.y() < unfolded[0] + unfolded[1];
            if (!inside) open = null;
            return true;
        }
        if (super.mouseClicked(e, twice)) return true;
        int i = moduleAt(e.x(), e.y());
        if (i >= 0) {
            open = visible().get(i);
            from = 1;
            return true;
        }
        Quests.Raid r = raidAt(e.x(), e.y());
        if (r == null) return false;
        minecraft.gui.setScreen(new RunScreen(this, r));
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (open != null) {
            if (sy < 0 && unfolded[2] < unfolded[3]) from++;
            else if (sy > 0 && from > 1) from--;
            return true;
        }
        if (!type.equals("raids")) return super.mouseScrolled(mx, my, sx, sy);
        raidScroll = Math.clamp(raidScroll - (int) Math.signum(sy), 0, Math.max(0, HideoutGuide.quests().raids().size() - raidRows));
        return true;
    }

    private Quests.Raid raidAt(double mx, double my) {
        if (!type.equals("raids") || raidsTop == 0 || mx < left() || mx >= left() + panel() || my < raidsTop) return null;
        int i = (int) (my - raidsTop) / BLOCK;
        List<Quests.Raid> l = HideoutGuide.quests().raids();
        return i < raidRows && raidScroll + i < l.size() && (my - raidsTop) % BLOCK < BLOCK - 4 ? l.get(raidScroll + i) : null;
    }

    private void tile(GuiGraphicsExtractor g, int x, int y, int w, String label, String value, int color) {
        g.fill(x, y, x + w, y + 32, 0xFF090B08);
        g.fill(x + 1, y + 1, x + w - 1, y + 31, 0xFF2D3027);
        g.text(font, cut(label, w - 10), x + 6, y + 6, Ui.MUTED);
        g.text(font, cut(value, w - 10), x + 6, y + 18, color);
    }

    private void raids(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int x = left(), y = TOP, w = panel(), right = x + w;
        List<Quests.Raid> all = HideoutGuide.quests().raids();
        long out = all.stream().filter(r -> r.sorti).count(), kills = all.stream().mapToLong(r -> r.count(Run.KILL)).sum();
        long sum = all.stream().mapToLong(r -> r.sorti ? r.valeur : -r.perdu).sum();
        int tw = (w + 4) / 4;
        tile(g, x, y, tw - 4, Lang.t("Raids", "Raids"), "" + all.size(), Ui.TEXT);
        tile(g, x + tw, y, tw - 4, Lang.t("Extractions", "Extractions"), all.isEmpty() ? "-" : out + " (" + Math.round(100f * out / all.size()) + "%)", Ui.TEXT);
        tile(g, x + 2 * tw, y, tw - 4, Lang.t("Mobs tués", "Mobs killed"), "" + kills, Ui.TEXT);
        tile(g, x + 3 * tw, y, w - 3 * tw, Lang.t("Bilan", "Balance"), RaidLog.signed(sum) + " kop.", sum < 0 ? Ui.RED : Ui.GREEN);
        y += 42;
        List<RaidLog.Ready> ready = RaidLog.ready();
        if (!ready.isEmpty()) {
            g.text(font, Lang.t("Prêt à rendre", "Ready to hand in"), x, y, Ui.TITLE);
            y += 13;
            for (RaidLog.Ready r : ready.stream().limit(5).toList()) {
                g.text(font, cut(r.title(), w / 2 - 8), x, y, r.complete() ? Ui.GREEN : Ui.TEXT);
                g.text(font, cut(r.text(), w / 2 - 8), x + w / 2, y, Ui.MUTED);
                y += 11;
            }
            y += 8;
        }
        g.text(font, Lang.t("Derniers raids", "Latest raids"), x, y, Ui.TITLE);
        if (!all.isEmpty()) {
            String hint = Lang.t("clique pour le récap", "click for the recap");
            g.text(font, hint, right - font.width(hint), y, Ui.MUTED);
        }
        y += 14;
        raidsTop = y;
        int bottom = height - 36;
        List<Containers.Kind> kinds = Containers.kinds();
        // Le loot prend la place laissée libre par les raids, sans jamais les réduire à moins de trois.
        int spare = bottom - y - Math.max(3, Math.min(all.size(), 6)) * BLOCK - 24;
        int loot = Math.clamp(spare / LOOT, 0, Math.min(6, kinds.size()));
        raidRows = Math.max(1, (bottom - y - (loot > 0 ? loot * LOOT + 24 : 0)) / BLOCK);
        if (all.isEmpty()) g.text(font, Lang.t("Le bilan s'ajoute à la fin de chaque raid", "A report is added after each raid"), x, y, Ui.MUTED);
        raidScroll = Math.clamp(raidScroll, 0, Math.max(0, all.size() - raidRows));
        Quests.Raid hovered = raidAt(mouseX, mouseY);
        for (Quests.Raid r : all.stream().skip(raidScroll).limit(raidRows).toList()) {
            card(g, r, x, y, w, r == hovered, mouseX, mouseY);
            y += BLOCK;
        }
        if (all.isEmpty()) y += 14;
        if (all.size() > raidRows) {
            String at = raidScroll + 1 + "-" + Math.min(all.size(), raidScroll + raidRows) + " / " + all.size();
            g.text(font, at, right - font.width(at), height - 22, Ui.MUTED);
        }
        if (loot == 0) return;
        y += 6;
        g.text(font, Lang.t("Ce que contiennent les coffres", "What containers hold"), x, y, Ui.TITLE);
        y += 14;
        for (Containers.Kind k : kinds.subList(0, loot)) {
            StatsScreen.loot(g, font, k, x, y, w, 130, mouseX, mouseY);
            y += LOOT;
        }
    }

    /** Un raid : résultat et valeur en haut, durée et actions dessous, butin utile à droite. */
    private void card(GuiGraphicsExtractor g, Quests.Raid r, int x, int y, int w, boolean hovered, int mouseX, int mouseY) {
        int tone = r.sorti ? Ui.GREEN : Ui.RED, h = BLOCK - 4;
        g.fill(x, y, x + w, y + h, hovered ? Ui.TITLE : 0xFF090B08);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, hovered ? 0xFF36382E : 0xFF2D3027);
        g.fill(x + 1, y + 1, x + 4, y + h - 1, tone);
        String result = r.sorti ? Lang.t("Extrait", "Extracted") : Lang.t("Raid perdu", "Raid lost");
        g.text(font, result, x + 11, y + 7, tone);
        // Un raid perdu coûte ce qui était porté à la fin.
        String worth = r.sorti ? RaidLog.signed(r.valeur) + " kop." : r.perdu > 0 ? "-" + ItemBase.format(r.perdu) + " kop." : "";
        g.text(font, worth, x + 11 + font.width(result) + 10, y + 7, Ui.TEXT);
        double walked = r.distance();
        String when = date(r.fin) + " · " + r.minutes + " min" + (walked > 0 ? " · " + Math.round(walked) + " m" : ""), with = Allies.label(r.groupe);
        g.text(font, when, x + 11, y + 22, Ui.MUTED);
        int tx = x + 11 + font.width(result) + 10 + font.width(worth) + 10;
        with = cut(with, 110);
        g.text(font, with, tx, y + 7, Allies.tone(r.groupe));
        int texts = Math.max(tx + font.width(with), x + 11 + font.width(when)) + 8;
        // Rien à montrer pour un compteur à zéro.
        int ix = x + w - 8;
        Object[][] counts = {{Run.CHEST, net.minecraft.world.item.Items.CHEST, Lang.t("Conteneurs fouillés", "Containers searched")}, {Run.BODY, net.minecraft.world.item.Items.SKELETON_SKULL, Lang.t("Corps fouillés", "Bodies searched")},
                {Run.KILL, net.minecraft.world.item.Items.IRON_SWORD, Lang.t("Mobs tués", "Mobs killed")}};
        for (Object[] c : counts) {
            long n = r.count((String) c[0]);
            if (n == 0) continue;
            ItemStack icon = new ItemStack((net.minecraft.world.item.Item) c[1]);
            if (c[0].equals(Run.KILL)) icon = r.moments.stream().filter(m -> m.type.equals(Run.KILL) && m.mob != null).map(m -> Mobs.icon(m.mob)).filter(i -> !i.isEmpty()).findFirst().orElse(icon);
            String s = "" + n;
            ix -= font.width(s);
            g.text(font, s, ix, y + 15, Ui.TEXT);
            ix -= 19;
            g.item(icon, ix, y + 11);
            if (mouseX >= ix && mouseX < ix + 26 && mouseY >= y + 9 && mouseY < y + 29) g.setComponentTooltipForNextFrame(font, List.of(Component.literal(c[2] + " : " + n)), mouseX, mouseY);
            ix -= 9;
        }
        int room = Math.min(r.utiles.size(), Math.max(0, (ix - texts) / 22));
        for (var e : r.utiles.entrySet().stream().limit(room).toList()) {
            ix -= 22;
            Ui.item(g, font, ItemIcons.find(e.getKey()), e.getValue(), false, ix, y + 9);
        }
    }

    private static String date(long when) {
        return java.time.format.DateTimeFormatter.ofPattern(Lang.t("dd/MM HH:mm", "MM/dd HH:mm")).format(java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(when), java.time.ZoneId.systemDefault()));
    }

    /** Ce que coûteraient les items qui manquent, et combien sont introuvables chez les marchands. */
    private String bill(Progress.Track t, Progress.Level level, String before) {
        long price = 0;
        int loot = 0;
        for (Progress.Cost c : level.items()) {
            String name = progress.shown(c.item());
            int missing = progress.left(t, level, c) - HideoutGuide.owned(name);
            if (missing <= 0) continue;
            var offer = buyable(c, name);
            if (offer == null) loot++;
            else price += (long) offer.getValue().achat * missing;
        }
        String out = price == 0 ? "" : ItemBase.format(price) + Lang.t(" kop. d'items", " kop. of items");
        if (loot > 0 && price > 0) out += " · " + loot + Lang.t(" à looter", " to loot");
        return out.isEmpty() ? "" : before + out;
    }

    /** Un item exigé « trouvé en raid » ne s'achète pas. */
    private static java.util.Map.Entry<String, ItemBase.Offer> buyable(Progress.Cost c, String name) {
        if (c.detail() != null && c.detail().contains("trouvé en raid")) return null;
        return HideoutGuide.base().cheapest(ItemIcons.id(name));
    }

    private String cut(String s, int width) {
        return font.width(s) <= width ? s : font.plainSubstrByWidth(s, Math.max(0, width - font.width("…"))) + "…";
    }

    /** Logos et quantités restantes, alignés à droite. Renvoie le bord gauche de la zone occupée. */
    private int costs(GuiGraphicsExtractor g, Progress.Track t, Progress.Level level, int y, int right, int mouseX, int mouseY) {
        List<Progress.Cost> items = level.items().stream().filter(c -> progress.left(t, level, c) > 0).toList();
        int x = right - items.size() * 22, start = x;
        for (Progress.Cost c : items) {
            String name = progress.shown(c.item());
            int left = progress.left(t, level, c), owned = HideoutGuide.owned(name);
            Ui.item(g, font, ItemIcons.find(name), left, owned >= left, x, y);
            if (mouseX >= x && mouseX < x + 20 && mouseY >= y && mouseY < y + 20) {
                var offer = buyable(c, name);
                String drops = HideoutGuide.base().drops(ItemIcons.id(name));
                List<Component> tip = new java.util.ArrayList<>(List.of(Component.literal(name + " ×" + left + Lang.detail(c.detail())),
                        Component.literal(Lang.t("Sur toi : ", "On you: ") + owned),
                        Component.literal(offer == null ? Lang.t("À looter", "Loot it") : Lang.t("Acheter : ", "Buy: ") + ItemBase.format(offer.getValue().achat) + " · " + offer.getKey())));
                if (drops != null) tip.add(Component.literal(drops));
                g.setComponentTooltipForNextFrame(font, tip, mouseX, mouseY);
            }
            x += 22;
        }
        return items.isEmpty() ? right : start;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
