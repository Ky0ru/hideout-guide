package fr.hideoutguide.mixin;

import net.minecraft.client.renderer.item.ItemStackRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Couches d'un item prêt à dessiner : une créature entière est un seul item fait de tous ses morceaux. */
@Mixin(ItemStackRenderState.class)
public interface LayersAccessor {
    @Accessor("layers")
    ItemStackRenderState.LayerRenderState[] hideoutguide$layers();

    @Accessor("activeLayerCount")
    int hideoutguide$count();
}
