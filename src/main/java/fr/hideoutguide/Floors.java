package fr.hideoutguide;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;

/** Cherche les sols où l'on peut se tenir, même sous un toit ou à un autre niveau. */
final class Floors {
    static final int NONE = Integer.MIN_VALUE;

    private Floors() {}

    static boolean open(ClientLevel level, BlockPos pos, BlockState s) {
        if (s.isAir()) return true;
        if (!s.getFluidState().isEmpty()) return false;
        return s.getMapColor(level, pos) == MapColor.NONE && !s.canOcclude() || s.getCollisionShape(level, pos).isEmpty();
    }

    /** Hauteur des pieds sur le sol le plus proche de ref, avec 2 blocs libres au-dessus ; NONE s'il n'y en a pas. */
    static int nearest(ClientLevel level, BlockPos.MutableBlockPos pos, int x, int z, int ref, int up, int down) {
        int best = NONE, free = 0;
        for (int y = ref + up + 1; y >= ref - down - 1; y--) {
            BlockState s = level.getBlockState(pos.set(x, y, z));
            if (open(level, pos, s)) {
                free++;
                continue;
            }
            int feet = y + 1;
            if (free >= 2 && (best == NONE || Math.abs(feet - ref) <= Math.abs(best - ref))) best = feet;
            free = 0;
        }
        return best;
    }

    /** Couleur du sol : plus sombre dans les coins peu éclairés et aux niveaux inférieurs. */
    static int color(ClientLevel level, BlockPos.MutableBlockPos pos, int x, int z, int feet, int north, int ref, float dark) {
        BlockState s = level.getBlockState(pos.set(x, feet - 1, z));
        int color = Skin.color(level, pos, s) & 0xFFFFFF;
        pos.set(x, feet, z);
        int light = Math.max(level.getBrightness(LightLayer.BLOCK, pos), level.getBrightness(LightLayer.SKY, pos));
        float k = dark + (1.05f - dark) * light / 15f;
        if (north != NONE && north != feet) k *= feet > north ? 1.1f : 0.82f;
        return Skin.light(color, k * Math.clamp(1f - Math.max(0, ref - feet) * 0.03f, 0.6f, 1f));
    }
}
