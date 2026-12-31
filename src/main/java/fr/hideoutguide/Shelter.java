package fr.hideoutguide;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Carte de l'étage où se trouve le joueur, dans son bunker et dans le hub : modules, marchands et départ de raid. */
public final class Shelter {
    /** ready : tout ce qu'il faut pour le prochain niveau est déposé. */
    public record Mark(String name, String detail, double x, double y, double z, boolean ready) {}

    /** Une ligne d'un panneau du serveur, avec sa place. */
    public record Line(double x, double y, double z, String text) {}

    private static final Pattern LEVEL = Pattern.compile("(?:Niveau|Level) (\\d+)");
    private static final Pattern COUNT = Pattern.compile("(\\d+) ?/ ?(\\d+)");
    private static final Pattern TRADER = Pattern.compile("[a-z_]+:([a-z]+)_npc/.*");
    static final int DARK = 0xFF0B0C0A;
    private static final int RADIUS = 6, UP = 3, DEEP = 14;
    /** Un panneau est à moins de 5,5 blocs au-dessus du sol de son étage. */
    private static final double FLOOR = 5.5;

    /** Hors raid, le serveur affiche l'escouade en haut à gauche et la quête suivie en haut à droite : la carte passe dessous. */
    private static final int BELOW_SQUAD = 70, BELOW_QUESTS = 90;

    private static ClientLevel level;
    private static boolean bunker, hub;
    private static int ticks, floor = Integer.MIN_VALUE;
    private static final Map<Long, int[]> tiles = new HashMap<>();
    private static final Map<Long, net.minecraft.world.level.block.Block[]> blocks = new HashMap<>();
    /** Terrain de l'étage, avec la texture des sols. */
    static final MapTexture.Tiles GROUND = new MapTexture.Tiles() {
        @Override
        public int[] tile(int cx, int cz) {
            return tiles.get(key(cx, cz));
        }

        @Override
        public net.minecraft.world.level.block.Block[] blocks(int cx, int cz) {
            return blocks.get(key(cx, cz));
        }
    };
    private static final Map<String, Mark> marks = new LinkedHashMap<>();
    private static final java.util.Set<String> traders = new java.util.HashSet<>();
    /** Hauteur du sol dessiné, colonne par colonne. */
    private static final Map<Long, int[]> feet = new HashMap<>();
    private static final List<int[]> order = new java.util.ArrayList<>();
    private static MapTexture mini;

    private Shelter() {}

    static boolean active() {
        return level != null && level == Minecraft.getInstance().level && (bunker || hub) && !GuideMap.active();
    }

    /** Le monde du bunker se reconnaît à son nom : ce n'est jamais un raid. */
    static boolean inBunker() {
        return bunker && level != null && level == Minecraft.getInstance().level;
    }

    /** Au hub, là où sont les marchands : ni planque, ni raid. */
    static boolean inHub() {
        return hub && !bunker && active();
    }

    /** Le marchand juste devant le joueur, null s'il n'y en a pas. */
    static String trader() {
        var p = Minecraft.getInstance().player;
        if (p == null || !inHub()) return null;
        return marks.values().stream().filter(m -> traders.contains(m.name) && Math.hypot(m.x - p.getX(), m.z - p.getZ()) < 7 && Math.abs(m.y - p.getY()) < 4)
                .min(java.util.Comparator.comparingDouble(m -> Math.hypot(m.x - p.getX(), m.z - p.getZ()))).map(Mark::name).orElse(null);
    }

    /** Place d'un marchand d'après le nom de ses prix (« Kulibin (Dépôt) »), null s'il n'a pas encore été vu. */
    static Mark trader(String name) {
        return traders.stream().filter(name::contains).map(marks::get).filter(java.util.Objects::nonNull).findFirst().orElse(null);
    }

    static String title() {
        return bunker ? Lang.t("Mon bunker", "My bunker") : Lang.t("Le hub", "The hub");
    }

    /** Marqueurs de l'étage du joueur. */
    static List<Mark> visible() {
        return marks.values().stream().filter(m -> shown((int) Math.floor(m.x), (int) Math.floor(m.z), m.y)).toList();
    }

    /** Vrai si le sol dessiné autour du panneau est bien celui de son étage. */
    private static boolean shown(int x, int z, double y) {
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            int[] f = feet.get(key(x + dx >> 4, z + dz >> 4));
            int at = f == null ? Floors.NONE : f[(z + dz & 15) << 4 | (x + dx & 15)];
            if (at != Floors.NONE && y - at >= -0.5 && y - at <= FLOOR) return true;
        }
        return false;
    }

    /** Bords de ce qui est dessiné ; null si rien ne l'est encore. */
    static int[] bounds() {
        int[] b = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        feet.forEach((k, f) -> {
            int x0 = (int) (k >> 32) << 4, z0 = (int) (long) k << 4;
            for (int i = 0; i < 256; i++) {
                if (f[i] == Floors.NONE) continue;
                b[0] = Math.min(b[0], x0 + (i & 15));
                b[1] = Math.min(b[1], z0 + (i >> 4));
                b[2] = Math.max(b[2], x0 + (i & 15) + 1);
                b[3] = Math.max(b[3], z0 + (i >> 4) + 1);
            }
        });
        return b[0] > b[2] ? null : b;
    }

    static Collection<Mark> all() {
        return marks.values();
    }

    static void tick(Minecraft mc) {
        if (mc.level != level) {
            level = mc.level;
            bunker = level != null && level.dimension().toString().replaceAll("]$", "").endsWith("/village");
            hub = false;
            ticks = 0;
            floor = Integer.MIN_VALUE;
            tiles.clear();
            blocks.clear();
            feet.clear();
            order.clear();
            marks.clear();
            if (bunker) for (Mark m : bundled()) marks.put(m.name, m);
        }
        if (mc.player == null || level == null || GuideMap.active()) return;
        if (ticks++ % 20 == 0) read(mc);
        if (!active()) return;
        // Un saut ne change pas d'étage.
        int y = mc.player.getBlockY();
        if (y != floor && mc.player.onGround() || floor == Integer.MIN_VALUE) {
            floor = y;
            order.clear();
        }
        scan(mc);
    }

    private static long key(int cx, int cz) {
        return (long) cx << 32 | cz & 0xFFFFFFFFL;
    }

    private static void scan(Minecraft mc) {
        if (order.isEmpty()) {
            int px = mc.player.getBlockX() >> 4, pz = mc.player.getBlockZ() >> 4;
            for (int dx = -RADIUS; dx <= RADIUS; dx++) for (int dz = -RADIUS; dz <= RADIUS; dz++) order.add(new int[]{px + dx, pz + dz, dx * dx + dz * dz});
            order.sort(java.util.Comparator.comparingInt((int[] o) -> o[2]).reversed());
        }
        // Quelques chunks par tick, les plus proches d'abord : aucun à-coup.
        for (int n = 0; n < 3 && !order.isEmpty(); n++) {
            int[] o = order.removeLast();
            LevelChunk chunk = level.getChunkSource().getChunk(o[0], o[1], ChunkStatus.FULL, false);
            if (chunk != null && !chunk.isEmpty()) slice(o[0], o[1]);
        }
    }

    /** Pour chaque colonne, le sol le plus proche du niveau du joueur : les salles plus basses se voient aussi. */
    private static void slice(int cx, int cz) {
        int[] out = new int[256], at = new int[256];
        net.minecraft.world.level.block.Block[] tops = new net.minecraft.world.level.block.Block[256];
        int x0 = cx << 4, z0 = cz << 4;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        boolean any = false;
        for (int i = 0; i < 256; i++) {
            int x = x0 + (i & 15), z = z0 + (i >> 4);
            at[i] = Floors.nearest(level, pos, x, z, floor, UP, DEEP);
            out[i] = DARK;
            if (at[i] == Floors.NONE) continue;
            any = true;
            out[i] = Floors.color(level, pos, x, z, at[i], i < 16 ? Floors.NONE : at[i - 16], floor, 0.6f);
            BlockState s = level.getBlockState(pos.set(x, at[i] - 1, z));
            if (Skin.covers(s)) tops[i] = s.getBlock();
        }
        if (!any) {
            tiles.remove(key(cx, cz));
            feet.remove(key(cx, cz));
            return;
        }
        blocks.put(key(cx, cz), tops);
        feet.put(key(cx, cz), at);
        tiles.put(key(cx, cz), out);
    }

    /** Modules livrés avec le mod, remplacés par les vrais panneaux dès que le joueur s'en approche. */
    public static List<Mark> bundled() {
        List<Mark> out = new java.util.ArrayList<>();
        try (var in = Shelter.class.getResourceAsStream("/cartes/bunker.txt")) {
            for (String l : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).split("\\R")) {
                if (l.isBlank() || l.startsWith("#")) continue;
                String[] side = l.split(" = "), at = side[0].split(" "), names = side[1].split(" ; ");
                out.add(new Mark(Lang.t(names[0], names[1]).strip(), "", Double.parseDouble(at[0]), Double.parseDouble(at[1]), Double.parseDouble(at[2]), false));
            }
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        return out;
    }

    private static void read(Minecraft mc) {
        Map<String, Mark> found = new LinkedHashMap<>();
        List<Line> lines = new java.util.ArrayList<>();
        for (Entity e : level.entitiesForRendering()) {
            if (e instanceof Display.TextDisplay t && t.textRenderState() != null) {
                lines.add(new Line(e.getX(), e.getY(), e.getZ(), clean(t.textRenderState().text().getString())));
                continue;
            }
            String model = Mobs.model(e);
            if (model.startsWith("hideout:hub_") && !bunker) hub = true;
            Matcher m = TRADER.matcher(model);
            if (m.matches()) {
                String name = Character.toUpperCase(m.group(1).charAt(0)) + m.group(1).substring(1);
                traders.add(name);
                found.putIfAbsent(name, new Mark(name, "", e.getX(), e.getY(), e.getZ(), false));
            }
        }
        if (bunker) found.clear();
        for (Mark m : modules(lines)) {
            m = named(m, places);
            found.put(m.name, m);
        }
        // Le serveur n'envoie que les panneaux proches : on garde les autres.
        for (Mark m : found.values()) {
            marks.values().removeIf(old -> Math.hypot(old.x - m.x, old.z - m.z) < 2 && Math.abs(old.y - m.y) < 3);
            marks.put(m.name, m);
        }
    }

    private static final List<Mark> places = bundled();

    /** Le nom connu à cet endroit passe avant celui du panneau, parfois remplacé par une icône. */
    static Mark named(Mark m, List<Mark> known) {
        for (Mark k : known) if (Math.hypot(k.x - m.x, k.z - m.z) < 0.6 && Math.abs(k.y - m.y) < 1) return new Mark(k.name, m.detail, m.x, m.y, m.z, m.ready);
        return m;
    }

    private static String clean(String s) {
        return GuideData.clean(s.replaceAll("[\\p{Co}\\p{Cn}\\p{Cs}]", "")).strip();
    }

    /** Panneaux de modules : un nom, « Niveau N », puis ce qui est déposé (« 1/2 »). Les lignes d'un panneau sont au même endroit. */
    public static List<Mark> modules(List<Line> lines) {
        Map<String, List<Line>> panels = new TreeMap<>();
        for (Line l : lines) {
            String text = clean(l.text);
            if (!text.isEmpty()) panels.computeIfAbsent(String.format(java.util.Locale.ROOT, "%.1f %.1f %.1f", l.x, l.y, l.z), k -> new java.util.ArrayList<>()).add(new Line(l.x, l.y, l.z, text));
        }
        List<Mark> out = new java.util.ArrayList<>();
        for (List<Line> p : panels.values()) {
            Line first = p.getFirst();
            if (first.text.matches("Lancer un raid|Start a raid|Launch a raid")) out.add(new Mark("Raid", "", first.x, first.y, first.z, false));
            for (int i = 1; i < p.size(); i++) {
                Matcher m = LEVEL.matcher(p.get(i).text);
                if (!m.matches()) continue;
                int asked = 0, full = 0;
                for (Line l : p) {
                    Matcher c = COUNT.matcher(l.text);
                    if (!c.matches()) continue;
                    asked++;
                    if (Integer.parseInt(c.group(1)) >= Integer.parseInt(c.group(2))) full++;
                }
                out.add(new Mark(p.get(i - 1).text, p.get(i).text + (asked > 0 ? " · " + full + "/" + asked : ""), first.x, first.y, first.z, asked > 0 && full == asked));
                break;
            }
        }
        return out;
    }

    static void pin(GuiGraphicsExtractor g, int x, int y, Mark m) {
        GuideMap.dot(g, x, y, m.ready ? Ui.GREEN : Ui.TITLE);
    }

    public static void hud(GuiGraphicsExtractor g) {
        SellScreen.hud(g);
        Minecraft mc = Minecraft.getInstance();
        if (!active() || mc.player == null || !Hud.editing && mc.gui.screen() != null || GuideMap.atlas.minimap().equals("masquée")) return;
        String corner = GuideMap.atlas.corner();
        int size = GuideMap.size(), panel = size + 12 + GuideMap.line();
        int left = corner.endsWith("droite") ? g.guiWidth() - size - 11 : 11, top = corner.startsWith("bas") ? g.guiHeight() + 1 - panel : corner.endsWith("droite") ? BELOW_QUESTS : BELOW_SQUAD;
        int[] place = Hud.place(g, Hud.SHELTER, size + 12, panel, left - 6, top - 6);
        left = place[0] + 6;
        top = place[1] + 6;
        Hud.panel(g, left - 6, top - 6, size + 12, panel);
        if (mini == null) mini = new MapTexture("abri");
        var at = mc.player.getPosition(mc.getDeltaTracker().getGameTimeDeltaPartialTick(false));
        mini.update(GROUND, size, size, at.x, at.z, GuideMap.atlas.minimap().equals("proche") ? 0.5 : 1);
        mini.clear(Hud.soft());
        mini.draw(g, left, top);
        Mark near = null;
        double best = 8;
        for (Mark m : visible()) {
            double x = mini.screenX(m.x), y = mini.screenY(m.z), d = Math.hypot(m.x - mc.player.getX(), m.z - mc.player.getZ());
            if (x >= 3 && y >= 3 && x <= size - 3 && y <= size - 3) pin(g, left + (int) x, top + (int) y, m);
            if (d < best) {
                best = d;
                near = m;
            }
        }
        GuideMap.player(mc, g, mini, left, top);
        Font font = mc.font;
        String text = near == null ? title() : near.name;
        GuideMap.text(g, font, font.plainSubstrByWidth(text, (int) (size / GuideMap.zoom())), left, top + size + 4, near != null && near.ready ? Ui.GREEN : Hud.quiet());
    }
}
