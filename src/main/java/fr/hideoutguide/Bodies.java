package fr.hideoutguide;

import com.mojang.blaze3d.vertex.PoseStack;
import fr.hideoutguide.mixin.GraphicsAccessor;
import fr.hideoutguide.mixin.LayerAccessor;
import fr.hideoutguide.mixin.LayersAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.item.TrackingItemStackRenderState;
import net.minecraft.client.renderer.state.gui.GuiItemRenderState;
import net.minecraft.client.resources.model.cuboid.ItemTransform;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Matrix4f;
import org.joml.Matrix3x2f;
import org.joml.Vector3f;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/** Dessine une créature en entier dans une case, et garde sur le disque les formes apprises en jeu. */
final class Bodies {
    private static final Logger LOG = LoggerFactory.getLogger("hideoutguide");
    private static Path file;
    private static int ticks;

    private record Ready(TrackingItemStackRenderState state, long at) {}

    private static final Map<String, Ready> READY = new HashMap<>();
    /** Un pack de ressources rechargé change les images : on refait le dessin de temps en temps. */
    private static final long FRESH = 5000;

    private Bodies() {}

    static void load(Path dir, String bundled) {
        file = dir.resolve("silhouettes.json");
        Silhouette.load(bundled);
        try {
            if (Files.exists(file)) Silhouette.load(Files.readString(file));
        } catch (IOException e) {
            LOG.error("silhouettes.json illisible", e);
        }
    }

    static void tick(Minecraft mc) {
        if (++ticks % 10 != 0 || !GuideMap.active()) return;
        Silhouette.scan(mc);
        if (ticks % 200 != 0 || !Silhouette.changed) return;
        Silhouette.changed = false;
        READY.clear();
        try {
            Path tmp = file.resolveSibling("silhouettes.tmp");
            Files.writeString(tmp, Silhouette.json());
            Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            LOG.error("Silhouettes non enregistrées", e);
        }
    }

    /** Vrai si la créature a été dessinée ; faux si sa forme est encore inconnue. */
    static boolean draw(GuiGraphicsExtractor g, String id, int x, int y, int size) {
        Silhouette.Body body = Silhouette.known.get(id);
        if (body == null) return false;
        long now = System.currentTimeMillis();
        Ready r = READY.get(id + size);
        if (r == null || now - r.at > FRESH) READY.put(id + size, r = new Ready(build(id, body, size), now));
        if (r.state == null) return false;
        ((GraphicsAccessor) g).hideoutguide$state().addItem(new GuiItemRenderState(new Matrix3x2f(g.pose()), r.state, x + size / 2 - 8, y + size / 2 - 8, null));
        return true;
    }

    private static TrackingItemStackRenderState build(String id, Silhouette.Body body, int size) {
        Minecraft mc = Minecraft.getInstance();
        var state = new TrackingItemStackRenderState();
        var layers = (LayersAccessor) state;
        Matrix4f back = matrix(ItemTransform.NO_TRANSFORM).invert();
        // De trois quarts et un peu d'en haut, comme les icônes du jeu.
        Matrix4f view = new Matrix4f().rotateX(0.2f).rotateY(-0.5f);
        boolean first = true;
        for (var p : body.parts.entrySet()) {
            Identifier model = Identifier.tryParse(p.getKey());
            if (model == null || mc.getResourceManager().getResource(model.withPath("items/" + model.getPath() + ".json")).isEmpty()) return null;
            var item = new ItemStack(Items.PAPER);
            item.set(DataComponents.ITEM_MODEL, model);
            int from = first ? 0 : layers.hideoutguide$count();
            if (first) mc.getItemModelResolver().updateForTopItem(state, item, ItemDisplayContext.NONE, mc.level, null, 0);
            else mc.getItemModelResolver().appendItemLayers(state, item, ItemDisplayContext.NONE, mc.level, null, 0);
            first = false;
            // L'affichage du monde retourne l'item d'un demi-tour avant de le dessiner.
            Matrix4f place = new Matrix4f(view).mul(Silhouette.matrix(p.getValue())).rotateY((float) Math.PI);
            for (int i = from; i < layers.hideoutguide$count(); i++) {
                var layer = layers.hideoutguide$layers()[i];
                var own = (LayerAccessor) layer;
                Matrix4f local = new Matrix4f(back).mul(place).mul(matrix(own.hideoutguide$transform())).mul(own.hideoutguide$local());
                layer.setItemTransform(ItemTransform.NO_TRANSFORM);
                layer.setLocalTransform(local);
            }
        }
        Vector3f low = new Vector3f(Float.MAX_VALUE), high = new Vector3f(-Float.MAX_VALUE);
        state.visitExtents(v -> {
            low.min(v);
            high.max(v);
        });
        float side = Math.max(high.x - low.x, high.y - low.y);
        if (!(side > 0.05f && side < 40)) return null;
        Matrix4f fit = new Matrix4f(back).scale(size / 16f / side).translate(-(low.x + high.x) / 2, -(low.y + high.y) / 2, -(low.z + high.z) / 2).mul(matrix(ItemTransform.NO_TRANSFORM));
        for (int i = 0; i < layers.hideoutguide$count(); i++) {
            var layer = layers.hideoutguide$layers()[i];
            layer.setLocalTransform(new Matrix4f(fit).mul(((LayerAccessor) layer).hideoutguide$local()));
        }
        state.setOversizedInGui(true);
        state.appendModelIdentityElement("hideoutguide " + id + " " + size + " " + body.score);
        return state;
    }

    private static Matrix4f matrix(ItemTransform t) {
        PoseStack.Pose pose = new PoseStack.Pose();
        t.apply(false, pose);
        return new Matrix4f(pose.pose());
    }
}
