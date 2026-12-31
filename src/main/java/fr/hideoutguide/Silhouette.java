package fr.hideoutguide;

import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Forme entière des créatures. Le serveur les dessine en morceaux, un item affiché par membre, et le pack ne dit pas
 * comment les assembler : on retient la place de chaque morceau quand on croise la créature, dans sa pose la plus droite.
 */
public final class Silhouette {
    /** Morceaux d'une créature : modèle, puis les douze nombres de sa place (trois lignes de quatre). */
    public static final class Body {
        public float score;
        public Map<String, float[]> parts = new TreeMap<>();
    }

    public static final Map<String, Body> known = new HashMap<>();
    /** Passe à vrai quand une créature nouvelle ou mieux vue est retenue. */
    public static boolean changed;
    private static final int RANGE = 24;

    private Silhouette() {}

    public static void scan(Minecraft mc) {
        if (mc.level == null || mc.player == null) return;
        Map<Integer, List<Display.ItemDisplay>> mobs = new HashMap<>();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof Display.ItemDisplay d && e.getVehicle() != null && e.distanceTo(mc.player) < RANGE && model(d).contains(":mob_"))
                mobs.computeIfAbsent(e.getVehicle().getId(), k -> new ArrayList<>()).add(d);
        }
        for (List<Display.ItemDisplay> l : mobs.values()) {
            String id = Mobs.id(model(l.getFirst()));
            if (id.isEmpty()) continue;
            Body b = read(l);
            Body old = known.get(id);
            if (b == null || old != null && !better(b, old)) continue;
            known.put(id, b);
            changed = true;
        }
    }

    /** Plus complète d'abord ; à égalité, nettement plus droite et moins étalée. */
    public static boolean better(Body b, Body old) {
        return b.parts.size() != old.parts.size() ? b.parts.size() > old.parts.size() : b.score > old.score + 0.03f;
    }

    private static Body read(List<Display.ItemDisplay> l) {
        Body b = new Body();
        Entity first = l.getFirst();
        float x0 = 9, x1 = -9, y0 = 9, y1 = -9, z0 = 9, z1 = -9;
        for (Display.ItemDisplay d : l) {
            var state = d.renderState();
            if (state == null) return null;
            Matrix4f m = new Matrix4f().rotateY((float) Math.toRadians(first.getYRot()))
                    .translate((float) (d.getX() - first.getX()), (float) (d.getY() - first.getY()), (float) (d.getZ() - first.getZ()))
                    .rotateY((float) Math.toRadians(-d.getYRot())).rotateX((float) Math.toRadians(d.getXRot()))
                    .mul(state.transformation().get(1).getMatrix());
            float[] f = {m.m00(), m.m10(), m.m20(), m.m30(), m.m01(), m.m11(), m.m21(), m.m31(), m.m02(), m.m12(), m.m22(), m.m32()};
            for (int i = 0; i < 12; i++) {
                if (!Float.isFinite(f[i])) return null;
                f[i] = Math.round(f[i] * 10000) / 10000f;
            }
            Vector3f at = m.getTranslation(new Vector3f());
            x0 = Math.min(x0, at.x);
            x1 = Math.max(x1, at.x);
            y0 = Math.min(y0, at.y);
            y1 = Math.max(y1, at.y);
            z0 = Math.min(z0, at.z);
            z1 = Math.max(z1, at.z);
            b.parts.put(model(d), f);
        }
        b.score = y1 - y0 - 0.5f * (x1 - x0 + z1 - z0);
        return b;
    }

    public static Matrix4f matrix(float[] f) {
        return new Matrix4f(f[0], f[4], f[8], 0, f[1], f[5], f[9], 0, f[2], f[6], f[10], 0, f[3], f[7], f[11], 1);
    }

    /** Ajoute les formes d'un fichier ; les mieux vues gagnent, un fichier abîmé est ignoré. */
    public static void load(String json) {
        Map<String, Body> l;
        try {
            l = new GsonBuilder().create().fromJson(json, new TypeToken<Map<String, Body>>() {}.getType());
        } catch (com.google.gson.JsonParseException e) {
            return;
        }
        if (l == null) return;
        l.forEach((id, b) -> {
            if (b == null || b.parts == null || b.parts.isEmpty() || b.parts.values().stream().anyMatch(f -> f == null || f.length != 12)) return;
            Body old = known.get(id);
            if (old == null || better(b, old)) known.put(id, b);
        });
    }

    public static String json() {
        return new GsonBuilder().create().toJson(new TreeMap<>(known));
    }

    private static String model(Display.ItemDisplay d) {
        if (d.itemRenderState() == null) return "";
        var m = d.itemRenderState().itemStack().get(DataComponents.ITEM_MODEL);
        return m == null ? "" : m.toString();
    }
}
