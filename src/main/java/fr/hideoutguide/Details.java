package fr.hideoutguide;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** Bloc du dessus de chaque colonne d'une carte de raid, pour dessiner sa vraie texture quand on zoome. */
final class Details {
    private static final Logger LOG = LoggerFactory.getLogger("hideoutguide");
    private static final Map<Long, Block[]> chunks = new HashMap<>();
    private static Path dir;
    /** Carte dont le mod livre aussi les textures. */
    static int bundled = -1;
    private static int area = -1;
    private static boolean changed;

    private Details() {}

    static void init(Path cartes) {
        dir = cartes;
    }

    static Block[] get(int cx, int cz) {
        Atlas.Area a = GuideMap.atlas.current();
        if (a != null && a.id != area) load(a.id);
        return chunks.get(key(cx, cz));
    }

    private static long key(int cx, int cz) {
        return (long) cx << 32 | cz & 0xFFFFFFFFL;
    }

    static void put(ClientLevel level, LevelChunk chunk) {
        Block[] out = new Block[256];
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
        for (int i = 0; i < 256; i++) {
            int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, i & 15, i >> 4);
            for (int n = 0; n < 12 && y >= chunk.getMinY(); n++, y--) {
                BlockState s = chunk.getBlockState(pos.set(x0 + (i & 15), y, z0 + (i >> 4)));
                if (!s.getFluidState().isEmpty()) break;
                if (Skin.covers(s)) {
                    out[i] = s.getBlock();
                    break;
                }
            }
        }
        chunks.put(key(chunk.getPos().x(), chunk.getPos().z()), out);
        changed = true;
    }

    /** Nouveau monde : ce qui n'a pas été rattaché à une carte est oublié. */
    static void reset() {
        chunks.clear();
        area = -1;
        changed = false;
    }

    /** Ce qui a été vu pendant ce raid passe avant l'ancien relevé de la même carte. */
    private static void load(int id) {
        if (area != -1) chunks.clear();
        area = id;
        Disk.flush();
        Path file = dir.resolve("details-" + id + ".bin");
        try {
            if (Files.exists(file)) read(Files.newInputStream(file));
            if (id == bundled) read(Details.class.getResourceAsStream("/cartes/raid.details"));
        } catch (IOException | RuntimeException e) {
            LOG.error("Détails de la carte illisibles", e);
        }
    }

    private static void read(java.io.InputStream file) throws IOException {
        try (var in = new DataInputStream(new GZIPInputStream(file, 1 << 16))) {
            Block[] palette = new Block[in.readInt()];
            for (int i = 0; i < palette.length; i++) palette[i] = BuiltInRegistries.BLOCK.getOptional(Identifier.parse(in.readUTF())).orElse(null);
            for (int n = in.readInt(); n > 0; n--) {
                long k = in.readLong();
                Block[] c = new Block[256];
                for (int i = 0; i < 256; i++) {
                    int p = in.readShort();
                    c[i] = p < 0 ? null : palette[p];
                }
                chunks.putIfAbsent(k, c);
            }
        }
    }

    static void save() throws IOException {
        Atlas.Area a = GuideMap.atlas.current();
        if (!changed || a == null || !GuideMap.active()) return;
        if (a.id != area) load(a.id);
        Map<Long, Block[]> seen = new HashMap<>(chunks);
        Path file = dir.resolve("details-" + a.id + ".bin");
        changed = false;
        Disk.later(() -> write(file, seen));
    }

    private static void write(Path file, Map<Long, Block[]> chunks) throws IOException {
        List<Block> palette = new ArrayList<>();
        Map<Block, Integer> index = new HashMap<>();
        for (Block[] c : chunks.values()) for (Block b : c) if (b != null && index.putIfAbsent(b, palette.size()) == null) palette.add(b);
        Path tmp = dir.resolve("details.tmp");
        try (var out = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(tmp), 1 << 16))) {
            out.writeInt(palette.size());
            for (Block b : palette) out.writeUTF(BuiltInRegistries.BLOCK.getKey(b).toString());
            out.writeInt(chunks.size());
            for (var e : chunks.entrySet()) {
                out.writeLong(e.getKey());
                for (Block b : e.getValue()) out.writeShort(b == null ? -1 : index.get(b));
            }
        }
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
    }
}
