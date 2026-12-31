package hgtest.mixin;
import hgtest.Scenario;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(Minecraft.class)
public class TickMixin {
    @Inject(method = "hasShiftDown", at = @At("HEAD"), cancellable = true)
    private void hgtest$shift(org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean> cir) { if (Scenario.shift) cir.setReturnValue(true); }
    @Inject(method = "tick", at = @At("TAIL"))
    private void hgtest$tick(CallbackInfo ci) { Scenario.tick((Minecraft) (Object) this); }
}
