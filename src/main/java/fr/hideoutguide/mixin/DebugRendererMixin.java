package fr.hideoutguide.mixin;

import fr.hideoutguide.Hitboxes;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.debug.DebugRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Même passage que les hitbox du jeu (F3+B) : le décor cache les traits. */
@Mixin(DebugRenderer.class)
public abstract class DebugRendererMixin {
    @Inject(method = "emitGizmos", at = @At("TAIL"))
    private void hideoutguide$hitboxes(Frustum frustum, double x, double y, double z, float partial, CallbackInfo ci) {
        Hitboxes.draw(frustum, partial);
    }
}
