package fr.hideoutguide;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.HashMap;
import java.util.Map;

/** En raid, remplace le toit des bâtiments proches par leur intérieur, à l'étage du joueur. */
final class Inside {
    private static final int RADIUS = 4, WALL = 0xFF12130F;
    private static final Map<Long, int[]> tiles = new HashMap<>();
    private static final Map<Long, Block[]> blocks = new HashMap<>();
    private static ClientLevel level;
    private static int ref, next;

    private Inside() {}

    private static long key(int cx, int cz) {
        return (long) cx << 32 | cz & 0xFFFFFFFFL;
    }

    static int[] tile(int cx, int cz) {
        return GuideMap.active() ? tiles.get(key(cx, cz)) : null;
    }

    static Block[] blocks(int cx, int cz) {
        return GuideMap.active() ? blocks.get(key(cx, cz)) : null;
    }

    static void tick(Minecraft mc) {
        if (mc.level != level) {
            level = mc.level;
            tiles.clear();
            blocks.clear();
            next = 0;
            ref = Floors.NONE;
        }
        if (level == null || mc.player == null || !GuideMap.active()) return;
        if (mc.player.onGround() || ref == Floors.NONE) ref = mc.player.getBlockY();
        // Un chunk par tick, en tournant autour du joueur.
        int side = 2 * RADIUS + 1, i = next++ % (side * side);
        int cx = (mc.player.getBlockX() >> 4) + i % side - RADIUS, cz = (mc.player.getBlockZ() >> 4) + i / side - RADIUS;
        LevelChunk chunk = level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
        int[] roof = GuideMap.atlas.tile(cx, cz);
        if (chunk != null && !chunk.isEmpty() && roof != null) look(chunk, cx, cz, roof);
    }

    private static void look(LevelChunk chunk, int cx, int cz, int[] roof) {
        int x0 = cx << 4, z0 = cz << 4, w = 18;
        int[] feet = new int[w * w];
        boolean[] tall = new boolean[w * w];
        boolean any = false;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < w * w; i++) {
            int x = x0 + i % w - 1, z = z0 + i / w - 1, top = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
            // Un arbre n'est pas un toit.
            for (; top > ref; top--) {
                BlockState s = level.getBlockState(pos.set(x, top - 1, z));
                if (!s.is(BlockTags.LEAVES) && !Floors.open(level, pos, s)) break;
            }
            int f = top - ref < 3 ? Floors.NONE : Floors.nearest(level, pos, x, z, ref, 3, 3);
            tall[i] = top - ref >= 2;
            feet[i] = f != Floors.NONE && top - f >= 3 ? f : Floors.NONE;
            any |= feet[i] != Floors.NONE;
        }
        if (!any) {
            tiles.remove(key(cx, cz));
            blocks.remove(key(cx, cz));
            return;
        }
        int[] out = roof.clone();
        Block[] known = Details.get(cx, cz), tops = known == null ? new Block[256] : known.clone();
        for (int i = 0; i < 256; i++) {
            int at = ((i >> 4) + 1) * w + (i & 15) + 1;
            if (feet[at] != Floors.NONE) {
                int x = x0 + (i & 15), z = z0 + (i >> 4);
                out[i] = Floors.color(level, pos, x, z, feet[at], feet[at - w], ref, 0.75f);
                BlockState s = level.getBlockState(pos.set(x, feet[at] - 1, z));
                tops[i] = Skin.covers(s) ? s.getBlock() : null;
            } else if (tall[at] && beside(feet, at, w)) {
                out[i] = WALL;
                tops[i] = null;
            }
        }
        blocks.put(key(cx, cz), tops);
        tiles.put(key(cx, cz), out);
    }

    private static boolean beside(int[] feet, int at, int w) {
        for (int dz = -w; dz <= w; dz += w) for (int dx = -1; dx <= 1; dx++) if (feet[at + dz + dx] != Floors.NONE) return true;
        return false;
    }
}
