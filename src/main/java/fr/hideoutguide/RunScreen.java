package fr.hideoutguide;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;
import java.util.Map;

/** Récap d'un raid : chiffres en haut, carte à gauche, chronologie à droite. */
public final class RunScreen extends Screen {
    private static final int TOP = 64, SIDE = 12, ROW = 33, BOX = 29, CELL = 26, GEAR = 26;
    private final Screen parent;
    private final Quests.Raid raid;
    private final List<Run.Moment> list;
    private final MapTexture map = new MapTexture("recap");
    private final Pan pan = new Pan();
    private int scroll;
    private boolean drawn;

    /** Vrai sous l'écran « Dernier raid » : ni bouton, ni fond, et décalé dans l'écran du serveur. */
    private final boolean embedded;
    private int ox, oy;

    public RunScreen(Screen parent, Quests.Raid raid) {
        this(parent, raid, false);
    }

    void resized(int w, int h) {
        width = w;
        height = h;
        drawn = false;
        scroll = 0;
    }

    void embed(GuiGraphicsExtractor g, int mouseX, int mouseY, int x, int y) {
        ox = x;
        oy = y;
        Ui.panel(g, 0, 0, width, height);
        content(g, mouseX, mouseY);
    }

    RunScreen(Screen parent, Quests.Raid raid, boolean embedded) {
        super(Component.literal(Lang.t("Récap du raid", "Raid recap")));
        this.parent = parent;
        this.raid = raid;
        this.embedded = embedded;
        list = raid.moments.stream().filter(m -> !m.type.equals(Run.LOOT) || m.pris != null && m.pris.keySet().stream().anyMatch(n -> !n.isBlank())).toList();
    }

    private int mapW() {
        return (width - 3 * SIDE) * 45 / 100;
    }

    private int h() {
        return room() - (gear() ? gearRows() * GEAR + 4 : 0);
    }

    private int room() {
        return height - TOP - (embedded ? 20 : 38);
    }

    /** Vrai s'il y a un équipement à montrer et la place de le faire sans écraser la carte. */
    private boolean gear() {
        return raid.depart != null && raid.fini != null && room() - gearRows() * GEAR >= 90;
    }

    private int gearRows() {
        return raid.securise == null && kept().isEmpty() ? 2 : 3;
    }

    /** Ce qui n'est jamais perdu : le conteneur sécurisé, et après une mort ce qui est resté sur le joueur. */
    private Map<String, Integer> kept() {
        Map<String, Integer> out = new java.util.TreeMap<>();
        if (raid.securise != null) out.putAll(raid.securise);
        if (!raid.extracted() && raid.garde != null) raid.garde.forEach((k, n) -> out.merge(k, n, Integer::sum));
        return out;
    }

    /** Équipement de départ, puis d'arrivée ou perdu : les deux rangées sous la carte. */
    private void gear(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int y = TOP + h() + 5;
        boolean out = raid.extracted();
        String first = Lang.t("Départ", "Start"), second = out ? Lang.t("Arrivée", "End") : Lang.t("Perdu", "Lost");
        String third = out ? Lang.t("Sécurisé", "Secured") : Lang.t("Conservé", "Kept");
        int label = Math.max(font.width(third), Math.max(font.width(first), font.width(second))) + 8;
        // Rouge : parti avec, pas ramené. Vert : trouvé pendant le raid.
        row(g, mouseX, mouseY, y, label, first, raid.depart, out ? RaidLog.minus(raid.depart, raid.fini) : Map.of(), Ui.RED, Lang.t("pas ramené", "not brought back"));
        if (out) row(g, mouseX, mouseY, y + GEAR, label, second, raid.fini, RaidLog.minus(raid.fini, raid.depart), Ui.GREEN, Lang.t("trouvé en raid", "found in raid"));
        else row(g, mouseX, mouseY, y + GEAR, label, second, raid.fini, raid.fini, Ui.RED, Lang.t("perdu", "lost"));
        if (gearRows() == 3) row(g, mouseX, mouseY, y + 2 * GEAR, label, third, kept(), raid.mis == null ? Map.of() : raid.mis, Ui.GREEN, Lang.t("mis à l'abri pendant le raid", "stored during the raid"));
    }

    private void row(GuiGraphicsExtractor g, int mouseX, int mouseY, int y, int label, String title, Map<String, Integer> all, Map<String, Integer> marked, int tone, String why) {
        Map<String, Integer> items = new java.util.TreeMap<>(all);
        items.keySet().removeIf(k -> k.matches("Verrouillé|Locked"));
        boolean lost = !raid.extracted() && all == raid.fini;
        String total = (lost && !items.isEmpty() ? "−" : "") + ItemBase.format(worth(items)) + " kop.";
        int right = width - SIDE, x = SIDE + label;
        g.fill(SIDE, y, right, y + 25, lost ? 0xFF3A1714 : 0xFF22241D);
        if (lost) g.fill(SIDE, y, SIDE + 2, y + 25, Ui.RED);
        g.text(font, title, SIDE + 4, y + 9, lost ? Ui.RED : Ui.MUTED);
        g.text(font, total, right - 4 - font.width(total), y + 9, lost ? Ui.RED : Ui.TEXT);
        if (items.isEmpty()) g.text(font, Lang.t("Rien", "Nothing"), x, y + 9, Ui.MUTED);
        List<Map.Entry<String, Integer>> l = items.entrySet().stream().sorted((a, b) -> Long.compare(worth(Map.of(b.getKey(), b.getValue())), worth(Map.of(a.getKey(), a.getValue())))).toList();
        int fit = Math.min(l.size(), Math.max(1, (right - 10 - font.width(total) - x) / 24));
        for (int i = 0; i < fit; i++, x += 24) {
            boolean more = i == fit - 1 && l.size() > fit;
            if (more) {
                g.fill(x, y + 1, x + 23, y + 24, 0xFF12140F);
                g.centeredText(font, "+" + (l.size() - i), x + 12, y + 9, Ui.MUTED);
            } else {
                Ui.item(g, font, ItemIcons.find(l.get(i).getKey()), l.get(i).getValue(), x, y + 1, 23);
                if (lost) g.fill(x + 1, y + 2, x + 22, y + 23, 0x66701008);
                if (marked.containsKey(l.get(i).getKey())) g.outline(x, y + 1, 23, 23, tone);
            }
            if (mouseX < x || mouseX >= x + 23 || mouseY < y + 1 || mouseY >= y + 24) continue;
            List<Component> tip = new java.util.ArrayList<>();
            for (var e : l.subList(i, more ? Math.min(l.size(), i + 20) : i + 1)) {
                long v = worth(Map.of(e.getKey(), e.getValue()));
                Integer n = marked.get(e.getKey());
                tip.add(Component.literal(e.getKey() + (e.getValue() > 1 ? " ×" + e.getValue() : "") + (v > 0 ? " · " + ItemBase.format(v) + " kop." : "")));
                if (n != null) tip.add(Component.literal(n + " " + why).withColor(tone & 0xFFFFFF));
            }
            g.setComponentTooltipForNextFrame(font, tip, mouseX + ox, mouseY + oy);
        }
    }

    private int listX() {
        return 2 * SIDE + mapW();
    }

    private int rows() {
        return Math.max(1, h() / ROW);
    }

    @Override
    protected void init() {
        drawn = false;
        addRenderableWidget(Ui.button(Component.literal(Lang.t("Retour", "Back")), b -> onClose()).bounds(width - SIDE - 80, height - 30, 80, 20).build());
    }

    private boolean over(double mx, double my) {
        return mx >= SIDE && mx < SIDE + mapW() && my >= TOP && my < TOP + h();
    }

    boolean press(int button, double mx, double my) {
        return pan.press(button, over(mx, my));
    }

    void release() {
        pan.release();
    }

    boolean drag(double dx, double dy) {
        return pan.drag(dx, dy);
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent e, boolean twice) {
        return super.mouseClicked(e, twice) || press(e.button(), e.x(), e.y());
    }

    @Override
    public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent e) {
        release();
        return super.mouseReleased(e);
    }

    @Override
    public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent e, double dx, double dy) {
        return drag(dx, dy) || super.mouseDragged(e, dx, dy);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (over(mx, my) && sy != 0) {
            pan.zoom(map, mx - SIDE, my - TOP, sy);
            return true;
        }
        scroll = Math.clamp(scroll - (int) Math.signum(sy) * 2, 0, Math.max(0, list.size() - rows()));
        return true;
    }

    /** Cadre la carte sur ce qui s'est passé pendant le raid. */
    private void drawMap() {
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (int[] p : raid.path()) {
            minX = Math.min(minX, p[0]);
            maxX = Math.max(maxX, p[0]);
            minZ = Math.min(minZ, p[1]);
            maxZ = Math.max(maxZ, p[1]);
        }
        for (Run.Moment m : raid.moments) {
            minX = Math.min(minX, m.x);
            maxX = Math.max(maxX, m.x);
            minZ = Math.min(minZ, m.z);
            maxZ = Math.max(maxZ, m.z);
        }
        if (minX > maxX) minX = maxX = minZ = maxZ = 0;
        double scale = Math.max(0.25, Math.max((maxX - minX + 48) / (double) mapW(), (maxZ - minZ + 48) / (double) h()));
        GuideMap.atlas.show(raid.carte);
        double x = (minX + maxX) / 2.0, z = (minZ + maxZ) / 2.0;
        int[] b = GuideMap.atlas.bounds();
        // Au bord de la carte, on décale la vue plutôt que de montrer du noir.
        if (b != null) {
            x = Atlas.center(x, b[0], b[2], mapW() * scale);
            z = Atlas.center(z, b[1], b[3], h() * scale);
        }
        pan.look(x, z, scale);
        drawn = true;
    }

    private static int color(Run.Moment m) {
        return switch (m.type) {
            case Run.HURT, Run.LOST -> Ui.RED;
            case Run.HIT -> 0xFFFF9A5C;
            case Run.KILL -> 0xFFC77DFF;
            case Run.EXIT -> Ui.GREEN;
            case Run.LOOT -> 0xFF5AB4FF;
            default -> Ui.TITLE;
        };
    }

    private static String points(float n) {
        return (Math.round(n * 10) / 10f + "").replaceAll("\\.0$", "") + Lang.t(" PV", " HP");
    }

    private static String text(Run.Moment m) {
        return switch (m.type) {
            case Run.HURT -> m.mob != null ? Lang.t("Touché par : ", "Hit by: ") + m.texte : m.texte.equals(Lang.t("Dégâts", "Damage")) ? m.texte : Lang.t("Dégâts : ", "Damage: ") + m.texte;
            case Run.HIT -> Lang.t("Blessé : ", "Wounded: ") + m.texte;
            case Run.KILL -> Lang.t("Tué : ", "Killed: ") + m.texte;
            case Run.BODY -> Lang.t("Corps fouillé : ", "Body searched: ") + m.texte;
            default -> m.texte;
        };
    }

    private static Map<String, Integer> named(Map<String, Integer> l) {
        Map<String, Integer> out = new java.util.TreeMap<>();
        if (l != null) l.forEach((k, n) -> { if (!k.isBlank()) out.put(k, n); });
        return out;
    }

    static long worth(Map<String, Integer> l) {
        return l.entrySet().stream().mapToLong(e -> (long) unit(e.getKey()) * e.getValue()).sum();
    }

    /** Un nom peut désigner plusieurs items du serveur, comme les balles et leur boîte : celui de l'icône d'abord. */
    private static int unit(String name) {
        int price = HideoutGuide.base().worth(ItemIcons.id(name));
        return price > 0 ? price : ItemIcons.ids(name).stream().mapToInt(HideoutGuide.base()::worth).filter(p -> p > 0).min().orElse(0);
    }

    /** Seconde ligne : l'heure, puis ce que ça a rapporté ou coûté. */
    private String detail(Run.Moment m) {
        String s = String.format("%d:%02d", m.s / 60, m.s % 60);
        if (m.n >= 0.05f) return s + " · −" + points(m.n);
        Map<String, Integer> taken = named(m.pris);
        if (!taken.isEmpty()) {
            long v = worth(taken);
            // Après une mort, ce qui a été ramassé est perdu : pas de « + ».
            if (!raid.extracted()) return s + " · " + (v > 0 ? ItemBase.format(v) + Lang.t(" kop. perdus", " kop. lost") : Lang.t("perdu", "lost"));
            return s + (v > 0 ? " · +" + ItemBase.format(v) + " kop." : Lang.t(" · pris", " · taken"));
        }
        if (m.contenu != null) return s + (named(m.contenu).isEmpty() ? Lang.t(" · vide", " · empty") : Lang.t(" · rien pris", " · nothing taken"));
        return s;
    }

    /** Image de la ligne : tête du mob, décor fouillé ou signe. */
    private void icon(GuiGraphicsExtractor g, Run.Moment m, int x, int y) {
        boolean mob = m.mob != null && !Mobs.icon(m.mob).isEmpty();
        ItemStack icon = ItemStack.EMPTY;
        if (!mob && (m.type.equals(Run.CHEST) || m.type.equals(Run.BODY))) {
            icon = new ItemStack(m.type.equals(Run.BODY) ? Items.SKELETON_SKULL : Items.CHEST);
            if (m.modele != null && m.modele.startsWith("hideout:")) icon.set(DataComponents.ITEM_MODEL, Identifier.parse(m.modele));
        }
        g.fill(x, y, x + BOX, y + BOX, color(m));
        // Fond plus clair sous une créature : beaucoup sont presque noires.
        g.fill(x + 1, y + 1, x + BOX - 1, y + BOX - 1, mob ? 0xFF565B4C : 0xFF12140F);
        if (mob) Mobs.draw(g, m.mob, x + 2, y + 2, BOX - 4);
        else if (!icon.isEmpty()) {
            g.pose().pushMatrix();
            g.pose().translate(x + 2, y + 2);
            g.pose().scale((BOX - 4) / 16f, (BOX - 4) / 16f);
            g.item(icon, 0, 0);
            g.pose().popMatrix();
        } else if (m.type.equals(Run.EXIT)) Exits.icon(g, x + BOX / 2, y + BOX / 2, true);
        else g.centeredText(font, switch (m.type) {
            case Run.HURT, Run.LOST -> "!";
            case Run.LOOT -> "+";
            default -> "×";
        }, x + BOX / 2, y + BOX / 2 - 4, color(m));
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractBackground(g, mouseX, mouseY, delta);
        Ui.panel(g, 3, 3, width - 6, height - 6);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        content(g, mouseX, mouseY);
    }

    private void content(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        if (!drawn) drawMap();
        String outcome = raid.extracted() ? Lang.t("Extrait", "Extracted") : Lang.t("RAID PERDU", "RAID LOST");
        int tone = raid.extracted() ? Ui.GREEN : Ui.RED;
        g.text(font, getTitle(), SIDE, 12, Ui.TITLE);
        int x0 = SIDE + font.width(getTitle()) + 8;
        if (raid.extracted()) g.outline(x0, 9, font.width(outcome) + 8, 13, tone);
        else g.fill(x0, 9, x0 + font.width(outcome) + 8, 22, tone);
        g.text(font, outcome, x0 + 4, 12, raid.extracted() ? tone : Ui.TEXT);
        g.text(font, raid.minutes + " min", x0 + font.width(outcome) + 16, 12, Ui.MUTED);
        g.text(font, Allies.label(raid.groupe), x0 + font.width(outcome) + 16 + font.width(raid.minutes + " min") + 10, 12, Allies.tone(raid.groupe));
        String worth = raid.extracted() ? RaidLog.signed(raid.valeur) + " kop." : (kept().isEmpty() ? Lang.t("Tout perdu : −", "All lost: −") : Lang.t("Perdu : −", "Lost: −")) + ItemBase.format(raid.fini == null ? raid.perdu : worth(raid.fini)) + " kop.";
        g.text(font, worth, width - SIDE - font.width(worth), 12, raid.extracted() && raid.valeur >= 0 ? Ui.GREEN : Ui.RED);
        String[][] stats = {{Lang.t("Mobs tués", "Mobs killed"), "" + raid.count(Run.KILL)}, {Lang.t("Corps", "Bodies"), "" + raid.count(Run.BODY)}, {Lang.t("Conteneurs", "Containers"), "" + raid.count(Run.CHEST)},
                {Lang.t("Vie perdue", "Health lost"), points((float) raid.sum(Run.HURT))}, {Lang.t("Distance", "Distance"), Math.round(raid.distance()) + " m"}};
        int w = (width - 2 * SIDE + 4) / stats.length;
        for (int i = 0; i < stats.length; i++) {
            int x = SIDE + i * w;
            g.fill(x, 28, x + w - 4, 56, 0xFF090B08);
            g.fill(x + 1, 29, x + w - 5, 55, 0xFF2D3027);
            g.text(font, RaidLog.cut(font, stats[i][0], w - 14), x + 5, 32, Ui.MUTED);
            g.text(font, stats[i][1], x + 5, 44, Ui.TEXT);
        }
        if (gear()) gear(g, mouseX, mouseY);
        pan.apply(map, mapW(), h());
        map.draw(g, SIDE, TOP);
        g.outline(SIDE - 1, TOP - 1, mapW() + 2, h() + 2, 0xFF575A4A);
        Run.Moment hovered = null;
        for (int i = scroll; i < Math.min(list.size(), scroll + rows()); i++) {
            int y = TOP + (i - scroll) * ROW;
            if (mouseX >= listX() && mouseX < width - SIDE && mouseY >= y && mouseY < y + ROW) hovered = list.get(i);
        }
        for (Run.Moment m : list) {
            if (hovered == null && Math.hypot(SIDE + map.screenX(m.x) - mouseX, TOP + map.screenY(m.z) - mouseY) < 5) hovered = m;
        }
        g.enableScissor(SIDE, TOP, SIDE + mapW(), TOP + h());
        int[] before = null;
        for (int[] p : raid.path()) {
            int x = SIDE + (int) map.screenX(p[0]), y = TOP + (int) map.screenY(p[1]);
            if (before != null) {
                int steps = Math.max(1, (int) Math.hypot(x - before[0], y - before[1]) / 2);
                for (int k = 0; k < steps; k++) {
                    int px = before[0] + (x - before[0]) * k / steps, py = before[1] + (y - before[1]) * k / steps;
                    g.fill(px, py, px + 1, py + 1, 0xFFFFFFFF);
                }
            }
            before = new int[]{x, y};
        }
        for (Run.Moment m : list) GuideMap.dot(g, SIDE + (int) map.screenX(m.x), TOP + (int) map.screenY(m.z), color(m));
        if (hovered != null) {
            int x = SIDE + (int) map.screenX(hovered.x), y = TOP + (int) map.screenY(hovered.z);
            g.outline(x - 5, y - 5, 11, 11, 0xFFFFFFFF);
        }
        g.disableScissor();
        if (list.isEmpty()) g.text(font, Lang.t("Rien de noté pendant ce raid", "Nothing logged in this raid"), listX(), TOP + 4, Ui.MUTED);
        int right = width - SIDE;
        for (int i = scroll; i < Math.min(list.size(), scroll + rows()); i++) {
            Run.Moment m = list.get(i);
            int y = TOP + (i - scroll) * ROW;
            g.fill(listX(), y, right, y + ROW - 2, m == hovered ? 0xFF36382E : 0xFF22241D);
            icon(g, m, listX() + 2, y + 2);
            // Ce qui a été pris, sinon ce qui est resté dedans, plus sombre.
            Map<String, Integer> taken = named(m.pris), items = taken.isEmpty() ? named(m.contenu) : taken;
            int fit = Math.min(items.size(), Math.max(1, (right - listX() - BOX - 6) / 2 / (CELL + 1))), ix = right - 2 - (CELL + 1) * fit, n = 0;
            int text = listX() + BOX + 7, room = ix - text - 4;
            g.text(font, RaidLog.cut(font, text(m), room), text, y + 6, Ui.TEXT);
            g.text(font, RaidLog.cut(font, detail(m), room), text, y + 18, Ui.MUTED);
            for (var e : items.entrySet()) {
                if (n == fit) break;
                boolean more = n == fit - 1 && items.size() > fit;
                if (more) {
                    g.fill(ix, y + 3, ix + CELL, y + 3 + CELL, 0xFF12140F);
                    g.centeredText(font, "+" + (items.size() - n), ix + CELL / 2, y + 12, Ui.MUTED);
                } else {
                    Ui.item(g, font, ItemIcons.find(e.getKey()), e.getValue(), ix, y + 3, CELL);
                    if (taken.isEmpty()) g.fill(ix, y + 3, ix + CELL, y + 3 + CELL, 0x90000000);
                    else if (!raid.extracted()) {
                        g.fill(ix + 1, y + 4, ix + CELL - 1, y + 2 + CELL, 0x66701008);
                        g.outline(ix, y + 3, CELL, CELL, Ui.RED);
                    }
                }
                if (mouseX >= ix && mouseX < ix + CELL && mouseY >= y + 3 && mouseY < y + 3 + CELL) {
                    List<Component> tip = new java.util.ArrayList<>();
                    if (taken.isEmpty()) tip.add(Component.literal(Lang.t("Laissé sur place", "Left behind")).withStyle(net.minecraft.ChatFormatting.GRAY));
                    items.entrySet().stream().skip(n).limit(more ? 20 : 1).forEach(o -> tip.add(Component.literal(o.getKey() + (o.getValue() > 1 ? " ×" + o.getValue() : ""))));
                    g.setComponentTooltipForNextFrame(font, tip, mouseX + ox, mouseY + oy);
                }
                ix += CELL + 1;
                n++;
            }
        }
        if (list.size() > rows()) g.text(font, (scroll + 1) + "-" + Math.min(list.size(), scroll + rows()) + " / " + list.size() + Lang.t(" · molette", " · scroll"), listX(), height - (embedded ? 14 : 24), Ui.MUTED);
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    @Override
    public void removed() {
        map.close();
        drawn = false;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
