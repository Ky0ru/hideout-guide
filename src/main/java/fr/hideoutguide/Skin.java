package fr.hideoutguide;

import com.mojang.blaze3d.platform.NativeImage;
import fr.hideoutguide.mixin.SpriteAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Couleur des blocs vus du dessus, d'après les textures du pack en cours. */
public final class Skin {
    /** rgb moyen, part opaque de 0 à 1, teinte de biome (-1 : aucune), vrai si c'est une face vue du dessus. */
    private record Top(int rgb, float cover, int tint, boolean flat) {}

    private static final Top NONE = new Top(0, 0, -1, false);
    private static final Map<BlockState, Top> TOPS = new IdentityHashMap<>();
    private static Object models;

    private Skin() {}

    /** Le pack a changé : tout est à relire. */
    private static void fresh() {
        Object now = Minecraft.getInstance().getModelManager().getBlockStateModelSet();
        if (now == models) return;
        TOPS.clear();
        TEXELS.clear();
        models = now;
    }

    /** Couleurs du chunk ; 0 là où rien n'est visible. */
    static int[] of(ClientLevel level, LevelChunk chunk) {
        fresh();
        int[] out = new int[256], heights = new int[256];
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
        for (int i = 0; i < 256; i++) {
            float r = 0, g = 0, b = 0, left = 1;
            int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, i & 15, i >> 4);
            heights[i] = y;
            for (int seen = 0; y >= chunk.getMinY() && left > 0.05f && seen < 24; y--) {
                pos.set(x0 + (i & 15), y, z0 + (i >> 4));
                BlockState s = chunk.getBlockState(pos);
                if (s.isAir()) continue;
                seen++;
                int rgb;
                float cover;
                if (!s.getFluidState().isEmpty()) {
                    rgb = mul(BiomeColors.getAverageWaterColor(level, pos), 0xB4B4B4);
                    cover = 0.8f;
                    heights[i] = y;
                } else {
                    Top top = TOPS.computeIfAbsent(s, Skin::top);
                    if (top.cover < 0.02f) continue;
                    rgb = top.rgb;
                    if (top.tint >= 0) {
                        var source = Minecraft.getInstance().getBlockColors().getTintSource(s, top.tint);
                        if (source != null) rgb = mul(rgb, source.colorInWorld(s, level, pos));
                    }
                    // Une herbe ou une fleur ne cache qu'une partie du sol.
                    cover = top.flat ? top.cover : top.cover * 0.6f;
                    if (cover > 0.9f) cover = 1;
                    if (top.flat && left > 0.9f) heights[i] = y;
                }
                r += (rgb >> 16 & 255) * cover * left;
                g += (rgb >> 8 & 255) * cover * left;
                b += (rgb & 255) * cover * left;
                left *= 1 - cover;
            }
            if (left > 0.9f) continue;
            float k = 1 / (1 - left);
            out[i] = 0xFF000000 | (int) (r * k) << 16 | (int) (g * k) << 8 | (int) (b * k);
        }
        for (int i = 0; i < 256; i++) {
            if (out[i] == 0) continue;
            int slope = i >= 16 ? heights[i] - heights[i - 16] : 0;
            out[i] = light(out[i], slope > 0 ? 1.1f : slope < 0 ? 0.82f : 1f);
        }
        return out;
    }

    /** Dessus d'un bloc en 16 × 16, et sa couleur moyenne dans la dernière case. */
    private static final Map<Block, int[]> TEXELS = new IdentityHashMap<>();

    static boolean covers(BlockState s) {
        if (s.isAir()) return false;
        Top t = TOPS.computeIfAbsent(s, Skin::top);
        return t.flat && t.cover > 0.5f;
    }

    /** Couleur connue du bloc, avec le dessin de sa texture : u et v de 0 à 15. */
    static int paint(int color, Block block, int u, int v) {
        int[] t = TEXELS.computeIfAbsent(block, Skin::texels);
        int p = t[v << 4 | u], mean = t[256];
        if (p == 0 || mean == 0) return color;
        return 0xFF000000 | channel(color, p, mean, 16) << 16 | channel(color, p, mean, 8) << 8 | channel(color, p, mean, 0);
    }

    private static int channel(int color, int p, int mean, int shift) {
        return Math.min(255, (color >> shift & 255) * ((p >> shift & 255) + 8) / ((mean >> shift & 255) + 8));
    }

    private static int[] texels(Block block) {
        int[] out = new int[257];
        BakedQuad q = quad(block.defaultBlockState());
        if (q == null || q.direction() != Direction.UP) return out;
        var contents = q.materialInfo().sprite().contents();
        NativeImage image = ((SpriteAccessor) contents).hideoutguide$image();
        long r = 0, g = 0, b = 0;
        int n = 0;
        for (int i = 0; i < 256; i++) {
            int c = image.getPixel((i & 15) * contents.width() / 16, (i >> 4) * contents.height() / 16);
            if (c >>> 24 < 128) continue;
            out[i] = c | 0xFF000000;
            r += c >> 16 & 255;
            g += c >> 8 & 255;
            b += c & 255;
            n++;
        }
        if (n > 0) out[256] = 0xFF000000 | (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
        return out;
    }

    /** Couleur du dessus d'un bloc posé là, eau comprise. */
    static int color(ClientLevel level, BlockPos pos, BlockState s) {
        fresh();
        if (!s.getFluidState().isEmpty()) return mul(BiomeColors.getAverageWaterColor(level, pos), 0x969696);
        Top t = TOPS.computeIfAbsent(s, Skin::top);
        var source = t.tint < 0 ? null : Minecraft.getInstance().getBlockColors().getTintSource(s, t.tint);
        int rgb = source == null ? t.rgb : mul(t.rgb, source.colorInWorld(s, level, pos));
        return rgb == 0 ? s.getMapColor(level, pos).col : rgb;
    }

    static int light(int c, float k) {
        return 0xFF000000 | Math.min(255, (int) ((c >> 16 & 255) * k)) << 16 | Math.min(255, (int) ((c >> 8 & 255) * k)) << 8 | Math.min(255, (int) ((c & 255) * k));
    }

    private static int mul(int a, int b) {
        return (a >> 16 & 255) * (b >> 16 & 255) / 255 << 16 | (a >> 8 & 255) * (b >> 8 & 255) / 255 << 8 | (a & 255) * (b & 255) / 255;
    }

    private static Top top(BlockState s) {
        BakedQuad q = quad(s);
        return q == null ? NONE : average(q, q.direction() == Direction.UP);
    }

    /** Face du dessus, sinon un côté ; null si le bloc n'a pas de modèle. */
    private static BakedQuad quad(BlockState s) {
        List<BlockStateModelPart> parts = new ArrayList<>();
        Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(s).collectParts(RandomSource.create(42), parts);
        BakedQuad best = null;
        float high = Float.NEGATIVE_INFINITY;
        BakedQuad side = null;
        for (BlockStateModelPart p : parts) {
            for (Direction d : new Direction[]{Direction.UP, null}) {
                for (BakedQuad q : p.getQuads(d)) {
                    if (q.direction() != Direction.UP) {
                        if (side == null) side = q;
                        continue;
                    }
                    float h = q.position0().y() + area(q);
                    if (h > high) {
                        high = h;
                        best = q;
                    }
                }
            }
        }
        return best == null ? side : best;
    }

    private static float area(BakedQuad q) {
        var a = q.position0();
        var c = q.position2();
        return Math.abs((a.x() - c.x()) * (a.z() - c.z()));
    }

    /** Moyenne de la partie de la texture que la face utilise. */
    private static Top average(BakedQuad q, boolean flat) {
        TextureAtlasSprite sprite = q.materialInfo().sprite();
        NativeImage image = ((SpriteAccessor) sprite.contents()).hideoutguide$image();
        int w = sprite.contents().width(), h = sprite.contents().height();
        float u0 = 1, u1 = 0, v0 = 1, v1 = 0;
        for (int i = 0; i < 4; i++) {
            float u = (UVPair.unpackU(q.packedUV(i)) - sprite.getU0()) / (sprite.getU1() - sprite.getU0());
            float v = (UVPair.unpackV(q.packedUV(i)) - sprite.getV0()) / (sprite.getV1() - sprite.getV0());
            u0 = Math.min(u0, u);
            u1 = Math.max(u1, u);
            v0 = Math.min(v0, v);
            v1 = Math.max(v1, v);
        }
        int x0 = Math.clamp((int) Math.floor(u0 * w + 0.01), 0, w - 1), x1 = Math.clamp((int) Math.ceil(u1 * w - 0.01), x0 + 1, w);
        int y0 = Math.clamp((int) Math.floor(v0 * h + 0.01), 0, h - 1), y1 = Math.clamp((int) Math.ceil(v1 * h - 0.01), y0 + 1, h);
        long r = 0, g = 0, b = 0, a = 0;
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                int c = image.getPixel(x, y), alpha = c >>> 24;
                r += (long) (c >> 16 & 255) * alpha;
                g += (long) (c >> 8 & 255) * alpha;
                b += (long) (c & 255) * alpha;
                a += alpha;
            }
        }
        if (a == 0) return NONE;
        float cover = a / (255f * (x1 - x0) * (y1 - y0)) * (flat ? Math.min(1, area(q)) : 1);
        return new Top((int) (r / a) << 16 | (int) (g / a) << 8 | (int) (b / a), cover, q.materialInfo().tintIndex(), flat);
    }

    /** Couleur du dessus d'un bloc dans un biome tempéré, pour fabriquer la table livrée avec le mod. */
    public static int sample(ClientLevel level, BlockPos pos, BlockState s) {
        Top t = top(s);
        var source = t.tint < 0 ? null : Minecraft.getInstance().getBlockColors().getTintSource(s, t.tint);
        return source == null ? t.rgb : mul(t.rgb, source.colorInWorld(s, level, pos));
    }
}
