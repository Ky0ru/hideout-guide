package fr.hideoutguide;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

/** Relève le terrain chargé par le jeu, dessine la mini-carte et les waypoints. Aucun joueur ni créature n'y figure. */
public final class GuideMap {
    private static final Logger LOG = LoggerFactory.getLogger("hideoutguide");
    /** Côté de la minimap, au plus la moitié de la hauteur de l'écran. */
    static int size() {
        Integer own = HideoutGuide.data().sizes().get(Shelter.active() ? Hud.SHELTER : Hud.MAP);
        return own != null ? Math.clamp(own, SMALLEST, largest()) : Math.max(96, Math.min(atlas.size(), largest()));
    }

    static final int SMALLEST = 64;

    static int largest() {
        return Math.max(96, Minecraft.getInstance().getWindow().getGuiScaledHeight() / 2);
    }

    static final int POINT = Ui.TITLE;
    private static final int RADIUS = 32;
    private static final int SPAWN = 0xFF5AB4FF;
    static Atlas atlas;
    private static ClientLevel level;
    private static MapTexture mini;
    private static int[] edges;
    private static int ticks;
    private static boolean known;
    private static ClientLevel raid;
    /** Endroit où le joueur est apparu dans ce monde, tant qu'il n'est pas enregistré. */
    private static Vec3 arrival, previous;

    private GuideMap() {}

    static void init(Path config) {
        atlas = new Atlas(config);
        Details.init(config.resolve("cartes"));
        Containers.init(config);
        Locks.init(config);
        try {
            atlas.load();
            bundled();
        } catch (IOException e) {
            LOG.error("Cartes ou waypoints illisibles", e);
        }
    }

    /** Minecraft assombrit ses couleurs selon la pente : les trois variantes sont traduites. */
    static void tint(Atlas atlas, int base, int color) {
        float[] from = {1f, 0.86f, 0.71f}, to = {1.1f, 1f, 0.82f};
        for (int i = 0; i < 3; i++) atlas.tint(Skin.light(base, from[i]), Skin.light(color, to[i]));
    }

    private static void bundled() throws IOException {
        new String(GuideMap.class.getResourceAsStream("/cartes/teintes.txt").readAllBytes(), StandardCharsets.UTF_8).lines()
                .filter(l -> !l.isBlank() && !l.startsWith("#")).map(l -> l.strip().split(" +"))
                .forEach(t -> tint(atlas, Integer.parseInt(t[0], 16), Integer.parseInt(t[1], 16)));
        var exits = new String(GuideMap.class.getResourceAsStream("/cartes/sorties.txt").readAllBytes(), StandardCharsets.UTF_8).lines()
                .filter(l -> !l.isBlank() && !l.startsWith("#")).map(l -> l.strip().split(" +")).toList();
        try (var index = GuideMap.class.getResourceAsStream("/cartes/index.txt")) {
            for (String name : new String(index.readAllBytes(), StandardCharsets.UTF_8).split("\\R")) {
                if (name.isBlank() || name.startsWith("#")) continue;
                try (var in = GuideMap.class.getResourceAsStream("/cartes/" + name.strip())) {
                    Atlas.Area area = atlas.addBundled(in);
                    for (String[] e : exits) if (e[0].equals(name.strip())) atlas.addExit(area, Integer.parseInt(e[1]), Integer.parseInt(e[2]));
                    if (!name.strip().equals("raid.map")) continue;
                    for (int[] s : Links.spawns()) atlas.addSpawn(area, s[0], s[1]);
                    Details.bundled = area.id;
                    try (var doors = GuideMap.class.getResourceAsStream("/cartes/portes.json")) {
                        Locks.bundle(new String(doors.readAllBytes(), StandardCharsets.UTF_8), area.id);
                    }
                    try (var boxes = GuideMap.class.getResourceAsStream("/cartes/conteneurs.json")) {
                        Containers.bundle(new String(boxes.readAllBytes(), StandardCharsets.UTF_8), area.id);
                    }
                }
            }
        }
    }

    /** Au lobby et dans la planque : ni minimap, ni waypoints, ni valeur du sac. */
    static boolean active() {
        return level != null && !Shelter.inBunker() && (raid == level || atlas.inRaid());
    }

    /** Le serveur vient d'annoncer le début du raid. */
    static void raidStarted(Minecraft mc) {
        raid = mc.level;
    }

    /** Un lieu cité par une quête en cours ressort en vert. */
    static int color(Atlas.Point p) {
        return HideoutGuide.quests().places().stream().anyMatch(l -> same(l, p.nom)) ? Ui.GREEN : POINT;
    }

    static boolean same(String a, String b) {
        return GuideData.normalize(a).equals(GuideData.normalize(b));
    }

    /** Lieux des quêtes en cours qui ne sont pas encore sur la carte. */
    static java.util.List<String> unplaced() {
        return HideoutGuide.quests().places().stream().filter(l -> atlas.visible().stream().noneMatch(p -> same(l, p.nom))).toList();
    }

    static void tick(Minecraft mc) {
        if (mc.level != level) {
            if (level != null) save();
            level = mc.level;
            if (raid != level) raid = null;
            Exits.reset();
            Details.reset();
            Containers.reset();
            Locks.reset();
            arrival = previous = null;
            near = java.util.List.of();
            edges = null;
            atlas.begin();
            known = idle = false;
            ticks = 0;
            if (level != null) LOG.info("Monde : {}", level.dimension());
        }
        if (mc.player == null) return;
        ticks++;
        scan(mc);
        arrive(mc.player.position());
        if (!active()) return;
        if (arrival != null && atlas.current() != null) {
            BlockPos at = BlockPos.containing(arrival);
            arrival = null;
            landed(at.getX(), at.getZ());
            PointScreen.attempt(() -> {
                if (atlas.addSpawn(at.getX(), at.getY(), at.getZ())) LOG.info("Départ retenu : {} {} {}", at.getX(), at.getY(), at.getZ());
            });
        }
        if (!known) {
            known = true;
            LOG.info("Raid reconnu après {} ticks : {}, {}", ticks, level.dimension(), mc.gameMode.getPlayerMode());
        }
        Exits.tick(mc);
        Containers.tick(mc);
        Locks.tick(mc);
        if (ticks % 40 == 0 && atlas.identify()) LOG.info("Carte reconnue : {}", atlas.current().name);
        if (ticks % 1200 == 0) save();
        Inside.tick(mc);
        if (ticks % 20 == 0 || edges == null) edges = atlas.bounds();
    }

    /** Les autres départs autour du joueur sont montrés au début du raid, puis s'effacent. */
    private static final int NEAR_MS = 30_000, FADE_MS = 4000;
    /** Transparence de ce qui n'est pas prioritaire. */
    private static final int LOW = 130;
    private static java.util.List<Atlas.Point> near = java.util.List.of();
    private static long nearUntil;

    static void landed(int x, int z) {
        near = Atlas.near(atlas.visible(), x, z);
        nearUntil = System.currentTimeMillis() + NEAR_MS;
        LOG.info("Autres départs autour : {}", near.size());
    }

    /** Opacité d'un point : 255 pour la sortie du raid et les lieux de quête, moins pour le reste, 0 s'il est caché. */
    private static int alpha(Atlas.Point p) {
        if (p.spawn()) return near.contains(p) ? (int) (LOW * Math.clamp((nearUntil - System.currentTimeMillis()) / (double) FADE_MS, 0, 1)) : 0;
        if (p.exit()) return Exits.mine(p) ? 255 : 60;
        return color(p) == Ui.GREEN ? 255 : LOW;
    }

    /** Du moins important au plus important : le prioritaire est dessiné par-dessus. */
    private static java.util.List<Atlas.Point> ranked() {
        return atlas.visible().stream().filter(p -> alpha(p) > 8).sorted(java.util.Comparator.comparingInt(GuideMap::alpha)).toList();
    }

    /** Suit le joueur à chaque image. */
    private static void follow(Minecraft mc) {
            if (mini == null) mini = new MapTexture("minicarte");
            Vec3 at = mc.player.getPosition(mc.getDeltaTracker().getGameTimeDeltaPartialTick(false));
            double x = at.x, z = at.z, scale = atlas.minimap().equals("proche") ? 1 : 2.5;
            int[] b = edges;
            if (b != null) {
                // La carte remplit tout le cadre ; au bord, c'est le joueur qui se décale.
                if (atlas.minimap().equals("entière")) scale = Math.max(1, Math.min(b[2] - b[0], b[3] - b[1]) / (double) size());
                x = Atlas.center(x, b[0], b[2], size() * scale);
                z = Atlas.center(z, b[1], b[3], size() * scale);
            }
            mini.update(atlas, size(), size(), x, z, scale);
    }

    /** Le serveur peut téléporter le joueur juste après le changement de monde : le dernier saut des 5 premières secondes compte. */
    private static void arrive(Vec3 at) {
        if (ticks == 5 || ticks > 5 && ticks < 100 && previous != null && previous.distanceTo(at) > 10) arrival = at;
        previous = at;
    }

    static void save() {
        try {
            atlas.save();
            Details.save();
        } catch (IOException e) {
            LOG.error("Enregistrement de la carte impossible", e);
        }
    }

    private static boolean idle;
    private static int lastX, lastZ;

    /** Au plus deux chunks par tick, les plus proches d'abord. */
    private static void scan(Minecraft mc) {
        int cx = mc.player.getBlockX() >> 4, cz = mc.player.getBlockZ() >> 4, done = 0;
        // Rien de nouveau au dernier passage : inutile de tout reparcourir avant une demi-seconde, sauf si le joueur change de chunk.
        if (idle && cx == lastX && cz == lastZ && ticks % 10 != 0) return;
        lastX = cx;
        lastZ = cz;
        idle = false;
        int radius = Math.min(RADIUS, mc.options.renderDistance().get());
        for (int r = 0; r <= radius; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz += Math.abs(dx) == r || r == 0 ? 1 : 2 * r) {
                    if (atlas.scanned(cx + dx, cz + dz)) continue;
                    LevelChunk chunk = level.getChunkSource().getChunk(cx + dx, cz + dz, ChunkStatus.FULL, false);
                    if (chunk == null || chunk.isEmpty()) continue;
                    atlas.put(cx + dx, cz + dz, colors(chunk));
                    atlas.skin(cx + dx, cz + dz, Skin.of(level, chunk));
                    Details.put(level, chunk);
                    if (++done == 2) return;
                }
            }
        }
        idle = done == 0;
    }

    private static int[] colors(LevelChunk chunk) {
        int[] heights = new int[256];
        MapColor[] base = new MapColor[256];
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
        for (int i = 0; i < 256; i++) {
            int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, i & 15, i >> 4);
            base[i] = MapColor.NONE;
            for (; y >= chunk.getMinY(); y--) {
                pos.set(x0 + (i & 15), y, z0 + (i >> 4));
                BlockState s = chunk.getBlockState(pos);
                MapColor c = s.getMapColor(level, pos);
                if (c != MapColor.NONE) {
                    base[i] = c;
                    break;
                }
            }
            heights[i] = y;
        }
        int[] out = new int[256];
        for (int i = 0; i < 256; i++) {
            if (base[i] == MapColor.NONE) {
                out[i] = Atlas.VOID;
                continue;
            }
            int slope = i >= 16 ? heights[i] - heights[i - 16] : 0;
            float light = slope > 0 ? 1f : slope < 0 ? 0.71f : 0.86f;
            int c = base[i].col;
            out[i] = 0xFF000000 | (int) ((c >> 16 & 255) * light) << 16 | (int) ((c >> 8 & 255) * light) << 8 | (int) ((c & 255) * light);
        }
        return out;
    }

    /** Place prise par la minimap quand elle est en haut à droite : les notifications passent à sa gauche. */
    static int rightSpace() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null && mc.gui.screen() == null && active() && !atlas.minimap().equals("masquée") && !Hud.placed(Hud.MAP) && !Hud.placed(Hud.NOTICES) && atlas.corner().equals("haut droite") ? size() + 18 : 0;
    }

    public static void hud(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || !Hud.editing && (mc.gui.screen() != null || !active())) return;
        if (!Hud.editing && atlas.showPoints()) markers(mc, g);
        if (!Hud.editing && (HideoutGuide.data().soundMode() == 2 || HideoutGuide.data().sounds() && atlas.minimap().equals("masquée"))) Echo.screen(g);
        if (atlas.minimap().equals("masquée")) {
            int y = 6;
            if (HideoutGuide.bagVisible()) {
                bag(g, mc.font, 5, y);
                if (!Hud.placed(Hud.BAG)) y += Hud.scaled(Hud.BAG, 9 + line()) + 2;
            }
            if (RaidLog.height() > 0) {
                quest(g, mc.font, 5, y);
                if (!Hud.placed(Hud.QUEST)) y += Hud.scaled(Hud.QUEST, 9 + RaidLog.height()) + 2;
            }
            Exits.banner(g, mc.font, 5, y, size() + 12);
            Vitals.hud(g, mc.font, 5, y + Exits.space(), size() + 12, false);
            return;
        }
        String corner = atlas.corner();
        // Le sac et la quête restent dans le cadre de la minimap tant que le joueur ne les a pas détachés.
        boolean bag = HideoutGuide.bagVisible() && !Hud.placed(Hud.BAG), quest = !Hud.placed(Hud.QUEST);
        float bagFont = Math.min(Hud.font(Hud.BAG), Math.max(Hud.crisp(0, Hud.gui()), (float) Math.floor((double) size() / Math.max(1, mc.font.width(Bag.hud())) * Hud.gui()) / Hud.gui())), questFont = Hud.font(Hud.QUEST);
        Hud.inside = bagFont;
        int bagHeight = bag ? line() : 0;
        Hud.inside = questFont;
        int questHeight = quest ? RaidLog.height() : 0;
        Hud.inside = 0;
        int panel = size() + 12 + line() + bagHeight + questHeight;
        int[] at = Hud.place(g, Hud.MAP, size() + 12, panel, corner.endsWith("droite") ? g.guiWidth() - size() - 17 : 5, corner.startsWith("bas") ? g.guiHeight() - 5 - panel : 5);
        int left = at[0] + 6, top = at[1] + 6;
        // Ce qui suit la minimap se met du côté où il reste de la place.
        boolean low = at[1] + panel / 2 > g.guiHeight() / 2;
        if (HideoutGuide.bagVisible() && !bag) bag(g, mc.font, 0, 0);
        if (!quest && RaidLog.height() > 0) quest(g, mc.font, 0, 0);
        Hud.panel(g, left - 6, top - 6, size() + 12, panel);
        Exits.banner(g, mc.font, left - 6, low ? top - 8 - Hud.scaled(Hud.RADIO, Exits.banner()) : top - 4 + panel, size() + 12);
        Vitals.hud(g, mc.font, left - 6, low ? top - 8 - Exits.space() : top - 4 + panel + Exits.space(), size() + 12, low);
        if (bag) {
            int y = top + size() + 4 + line();
            Hud.inside = bagFont;
            text(g, mc.font, Bag.hud(), left, y, Ui.TITLE);
            Hud.inside = 0;
            Hud.boxes.put(Hud.BAG, new int[]{left - 3, y - 2, size() + 6, bagHeight});
        }
        if (questHeight > 0) {
            int y = top + size() + 4 + line() + bagHeight;
            Hud.inside = questFont;
            RaidLog.hud(g, mc.font, left, y);
            Hud.inside = 0;
            Hud.boxes.put(Hud.QUEST, new int[]{left - 3, y - 2, size() + 6, questHeight});
        }
        follow(mc);
        mini.clear(Hud.soft());
        mini.draw(g, left, top);
        if (atlas.showPoints()) {
            for (Atlas.Point p : ranked()) {
                // Un waypoint hors du cadre reste collé au bord, dans sa direction.
                int x = left + (int) Math.clamp(mini.screenX(p.x + 0.5), 3, size() - 3), y = top + (int) Math.clamp(mini.screenY(p.z + 0.5), 3, size() - 3);
                pin(g, x, y, p, p.exit() && !Exits.mine(p) ? 100 : alpha(p));
            }
        }
        if (HideoutGuide.data().soundMode() == 1) Echo.map(g, left + size() / 2f, top + size() / 2f, size() / 2f - 5);
        player(mc, g, mini, left, top);
        text(g, mc.font, mc.player.getBlockX() + " / " + mc.player.getBlockZ(), left, top + size() + 4, Hud.quiet());
    }

    private static void bag(GuiGraphicsExtractor g, Font font, int x, int y) {
        int w = Math.round(font.width(Bag.hud()) * zoom()) + 12;
        int[] at = Hud.begin(g, Hud.BAG, w, line() + 9, x, y);
        Hud.panel(g, at[0], at[1], w, line() + 9);
        text(g, font, Bag.hud(), at[0] + 6, at[1] + 6, Ui.TITLE);
        Hud.end(g);
    }

    private static void quest(GuiGraphicsExtractor g, Font font, int x, int y) {
        int h = RaidLog.height() + 9;
        int[] at = Hud.begin(g, Hud.QUEST, size() + 12, h, x, y);
        Hud.panel(g, at[0], at[1], size() + 12, h);
        RaidLog.hud(g, font, at[0] + 6, at[1] + 6);
        Hud.end(g);
    }

    /** Agrandissement commun à toutes les lignes sous la minimap ; il suit sa taille et reste net à chaque échelle d'interface. */
    static float zoom() {
        if (Hud.inside > 0) return Hud.inside;
        int gui = Math.max(1, (int) Minecraft.getInstance().getWindow().getGuiScale());
        return size() < 160 ? 1 : Math.max(1, (float) Math.floor(1.5 * gui) / gui);
    }

    /** Hauteur d'une ligne sous la minimap. */
    static int line() {
        return Math.round(11 * zoom());
    }

    static void text(GuiGraphicsExtractor g, Font font, String text, int x, int y, int color) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(zoom(), zoom());
        g.text(font, text, 0, 0, color);
        g.pose().popMatrix();
    }

    /** Point d'un waypoint, ou flèche d'une sortie. */
    static void pin(GuiGraphicsExtractor g, int x, int y, Atlas.Point p) {
        pin(g, x, y, p, p.exit() && !Exits.mine(p) && active() ? 100 : 255);
    }

    private static void pin(GuiGraphicsExtractor g, int x, int y, Atlas.Point p, int alpha) {
        if (p.spawn()) {
            g.fill(x - 3, y - 3, x + 4, y + 4, alpha << 24);
            g.outline(x - 2, y - 2, 5, 5, SPAWN & 0xFFFFFF | alpha << 24);
        } else if (p.exit()) Exits.icon(g, x, y, Exits.mine(p), alpha);
        else {
            g.fill(x - 2, y - 2, x + 3, y + 3, alpha << 24);
            g.fill(x - 1, y - 1, x + 2, y + 2, color(p) & 0xFFFFFF | alpha << 24);
        }
    }

    static void dot(GuiGraphicsExtractor g, int x, int y, int color) {
        g.fill(x - 2, y - 2, x + 3, y + 3, 0xFF000000);
        g.fill(x - 1, y - 1, x + 2, y + 2, color);
    }

    static void player(Minecraft mc, GuiGraphicsExtractor g, MapTexture map, int left, int top) {
        Vec3 at = mc.player.getPosition(mc.getDeltaTracker().getGameTimeDeltaPartialTick(false));
        MapTexture.arrow(g, left + map.screenX(at.x), top + map.screenY(at.z), mc.player.getYRot(), map.small() ? 10 : 16);
    }

    private static void markers(Minecraft mc, GuiGraphicsExtractor g) {
        Font font = mc.font;
        var camera = mc.gameRenderer.mainCamera();
        Vec3 look = Vec3.directionFromRotation(camera.xRot(), camera.yRot());
        java.util.List<int[]> written = new java.util.ArrayList<>();
        for (Atlas.Point p : ranked().reversed()) {
            int alpha = alpha(p);
            boolean mine = p.exit() && Exits.mine(p);
            if (mine && Exits.shown(p)) continue;
            Vec3 at = new Vec3(p.x + 0.5, p.y == null ? camera.position().y : p.y + 1.0, p.z + 0.5);
            Vec3 to = at.subtract(camera.position());
            if (to.dot(look) <= 0.1) continue;
            Vec3 s = mc.gameRenderer.projectPointToScreen(at);
            int x = (int) ((s.x + 1) / 2 * g.guiWidth()), y = (int) ((1 - s.y) / 2 * g.guiHeight());
            if (x < 0 || y < 0 || x > g.guiWidth() || y > g.guiHeight()) continue;
            // Une sortie d'un autre raid ne doit pas cacher le décor.
            pin(g, x, y, p, alpha);
            String label = Math.round(Math.hypot(to.x, to.z)) + " m";
            // Le nom n'apparaît que si on regarde vers le waypoint, pour ne pas encombrer l'écran.
            boolean aimed = Math.abs(x - g.guiWidth() / 2) < g.guiWidth() / (p.exit() && !mine ? 24 : 8);
            if (p.exit() && !mine && !aimed) continue;
            // Le nom de la sortie du raid est toujours lisible.
            if (aimed || mine) label = (p.spawn() ? Lang.t("Autre départ", "Other spawn") : p.exit() && !mine ? Lang.t("Sortie d'un autre raid", "Exit from another raid") : Exits.name(p)) + " · " + label;
            // Deux points dans la même direction : le moins important écrit son nom en dessous.
            int half = font.width(label) / 2 + 2, ty = y + 5;
            for (int[] w : written) if (Math.abs(w[0] - x) < w[2] + half && Math.abs(w[1] - ty) < 10) ty = w[1] + 10;
            written.add(new int[]{x, ty, half});
            g.centeredText(font, label, x, ty, Math.min(255, p.exit() && !mine ? 0x90 : alpha + 30) << 24 | 0xFFFFFF);
        }
    }
}
