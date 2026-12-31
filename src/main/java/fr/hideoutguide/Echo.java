package fr.hideoutguide;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEventListener;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Direction des bruits, en option. Même information que les sous-titres de Minecraft : d'où vient un son que le jeu joue,
 * jamais sa distance ni sa place exacte, pour ne pas en faire un radar à joueurs.
 */
public final class Echo implements SoundEventListener {
    private static final long LIFE = 1200;
    private static final int STEP = 4;

    private record Heard(float angle, long at, boolean loud) {}

    private static final List<Heard> heard = new ArrayList<>();
    private static Echo ears;

    private Echo() {}

    static void tick(Minecraft mc) {
        boolean on = HideoutGuide.data().sounds();
        if (on && ears == null) mc.getSoundManager().addListener(ears = new Echo());
        if (!on && ears != null) {
            mc.getSoundManager().removeListener(ears);
            ears = null;
            heard.clear();
        }
    }

    /** Ambiance, musique et interface : aucun intérêt à en montrer la direction. */
    public static boolean useful(String id, SoundSource source) {
        return switch (source) {
            case MUSIC, RECORDS, WEATHER, AMBIENT, UI -> false;
            default -> !id.matches(".*[:.](amb|ambient|music|ui|menu|weather|prop|pointed_dripstone|water|lava|fire|dread|note_block|elytra|bubble_column|selector|holds|self|inspect)([._].*|$)");
        };
    }

    public static boolean loud(String id) {
        return id.matches(".*(gun|shot|shoot|fire_|explo|blast|grenade|weapon).*");
    }

    @Override
    public void onPlaySound(SoundInstance s, WeighedSoundEvents events, float range) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !GuideMap.active() || s.isRelative()) return;
        String id = s.getIdentifier().toString();
        Vec3 to = new Vec3(s.getX(), s.getY(), s.getZ()).subtract(mc.player.position());
        double far = Math.hypot(to.x, to.z);
        // Trop près : ses propres pas et son arme. Trop loin : le son est inaudible.
        if (far < 3 || far > range || !useful(id, s.getSource())) return;
        float angle = (float) Math.toDegrees(Math.atan2(to.x, -to.z));
        long now = System.currentTimeMillis();
        heard.removeIf(h -> now - h.at > LIFE || Math.abs(net.minecraft.util.Mth.wrapDegrees(h.angle - angle)) < 15 && h.loud == loud(id));
        if (heard.size() < 12) heard.add(new Heard(angle, now, loud(id)));
    }

    /** Arcs au bord de la minimap, le nord en haut. */
    static void map(GuiGraphicsExtractor g, float cx, float cy, float radius) {
        arcs(g, cx, cy, radius, 0);
    }

    /** Arcs autour du centre de l'écran, selon le regard. */
    static void screen(GuiGraphicsExtractor g) {
        var p = Minecraft.getInstance().player;
        if (p != null) arcs(g, g.guiWidth() / 2f, g.guiHeight() / 2f, 58, p.getYRot() + 180);
    }

    private static void arcs(GuiGraphicsExtractor g, float cx, float cy, float radius, float turn) {
        long now = System.currentTimeMillis();
        for (Heard h : heard) {
            float age = (now - h.at) / (float) LIFE;
            if (age >= 1) continue;
            int color = h.loud ? Ui.RED : Ui.TITLE, half = h.loud ? 20 : 12;
            for (int a = -half; a <= half; a += STEP) {
                // Plus fin et plus pâle vers les pointes.
                float edge = 1 - Math.abs(a) / (half + 6f);
                int alpha = (int) (230 * (1 - age * age) * edge);
                g.pose().pushMatrix();
                g.pose().translate(cx, cy);
                g.pose().rotate((float) Math.toRadians(h.angle - turn + a));
                g.pose().translate(0, -radius);
                g.fill(-3, -1, 3, edge > 0.5f ? 2 : 1, color & 0xFFFFFF | alpha << 24);
                g.pose().popMatrix();
            }
        }
    }
}
