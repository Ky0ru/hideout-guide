package fr.hideoutguide;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Zone touchable des créatures, en option. Le serveur la pose dans une entité « interaction » à côté du dessin.
 * Mêmes règles que F3+B : rien à travers les murs, et rien si le serveur limite les infos de débogage. Jamais sur un joueur.
 */
public final class Hitboxes {
    private static final double RANGE = 48;
    private static List<Entity> boxes = List.of();
    private static long at;

    private Hitboxes() {}

    static boolean allowed() {
        return !Minecraft.getInstance().showOnlyReducedInfo();
    }

    static String label() {
        return !HideoutGuide.data().hitboxes() ? Lang.t("non", "off") : allowed() ? Lang.t("oui", "on") : Lang.t("bloquées", "blocked");
    }

    public static void draw(Frustum frustum, float partial) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || !HideoutGuide.data().hitboxes() || !GuideMap.active() || !allowed()) return;
        long now = System.currentTimeMillis();
        if (now - at > 200) {
            at = now;
            boxes = find(mc);
        }
        for (Entity e : boxes) {
            if (e.isRemoved() || e.level() != mc.level) continue;
            Vec3 shift = e.getPosition(partial).subtract(e.position());
            var box = e.getBoundingBox().move(shift);
            if (frustum.isVisible(box)) Gizmos.cuboid(box, GizmoStyle.stroke(Ui.TITLE));
        }
    }

    /** Pour chaque créature dessinée, la zone touchable la plus proche de ses pieds. */
    static List<Entity> find(Minecraft mc) {
        List<Entity> zones = new ArrayList<>(), out = new ArrayList<>();
        Entity own = mc.player.getVehicle();
        for (Entity e : mc.level.entitiesForRendering()) {
            // La zone du joueur lui-même le suit partout.
            if (e instanceof Interaction && e.getBbHeight() > 0.2 && (own == null || e.getVehicle() != own)
                    && mc.level.players().stream().noneMatch(p -> p.position().distanceTo(e.position()) < 0.4)) zones.add(e);
        }
        for (Mobs.Seen s : Mobs.around(mc, mc.player.position(), RANGE).values()) {
            Entity best = null;
            double near = 1.3;
            for (Entity e : zones) {
                double far = Math.hypot(e.getX() - s.at().x, e.getZ() - s.at().z);
                if (far >= near || Math.abs(e.getY() - s.at().y) > 2.5) continue;
                near = far;
                best = e;
            }
            if (best != null && !out.contains(best)) out.add(best);
        }
        return out;
    }
}
