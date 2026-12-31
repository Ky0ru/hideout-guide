package fr.hideoutguide;

import com.google.gson.JsonElement;
import com.mojang.serialization.DynamicOps;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Relève les textes et icônes des panneaux affichés dans le monde, devant le joueur. */
public final class PanelCapture {
    private static final double REACH = 8;

    private PanelCapture() {}

    public static List<Map<String, Object>> read(Minecraft mc, DynamicOps<JsonElement> ops) {
        List<Map<String, Object>> out = new ArrayList<>();
        Vec3 eye = mc.player.getEyePosition();
        Vec3 look = mc.player.getViewVector(1f);
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof Display)) continue;
            Vec3 to = e.position().subtract(eye);
            // Le panneau est devant le joueur, à moins de 60° de son regard.
            if (to.length() > REACH || to.normalize().dot(look) < 0.5) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            if (e instanceof Display.TextDisplay t && t.textRenderState() != null) {
                m.put("texte", text(t.textRenderState().text(), ops));
            } else if (e instanceof Display.ItemDisplay i && i.itemRenderState() != null) {
                ItemStack stack = i.itemRenderState().itemStack();
                if (stack.isEmpty()) continue;
                m.put("item", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
                m.put("nom", GuideData.clean(stack.getHoverName().getString()));
                var model = stack.getComponents().get(DataComponents.ITEM_MODEL);
                if (model != null) m.put("modele", model.toString());
            } else {
                continue;
            }
            m.put("position", List.of(e.getX(), e.getY(), e.getZ()));
            if (((Display) e).renderState() != null) {
                m.put("transformation", ((Display) e).renderState().transformation().get(1f).getMatrix().get(new float[16]));
            }
            out.add(m);
        }
        return out;
    }

    static JsonElement text(Component c, DynamicOps<JsonElement> ops) {
        return ComponentSerialization.CODEC.encodeStart(ops, c).getOrThrow();
    }
}
