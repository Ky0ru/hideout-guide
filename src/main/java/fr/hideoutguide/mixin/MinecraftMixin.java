package fr.hideoutguide.mixin;

import fr.hideoutguide.Containers;
import fr.hideoutguide.HideoutGuide;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void hideoutguide$tick(CallbackInfo ci) {
        HideoutGuide.tick((Minecraft) (Object) this);
    }

    @Inject(method = "startAttack", at = @At("HEAD"))
    private void hideoutguide$attack(CallbackInfoReturnable<Boolean> cir) {
        fr.hideoutguide.Run.attacked((Minecraft) (Object) this, true);
    }

    @Inject(method = "startUseItem", at = @At("HEAD"))
    private void hideoutguide$use(CallbackInfo ci) {
        Containers.used((Minecraft) (Object) this);
    }
}
