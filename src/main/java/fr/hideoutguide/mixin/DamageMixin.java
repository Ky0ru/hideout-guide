package fr.hideoutguide.mixin;

import fr.hideoutguide.Run;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public abstract class DamageMixin {
    @Inject(method = "handleDamageEvent", at = @At("TAIL"))
    private void hideoutguide$damage(ClientboundDamageEventPacket packet, CallbackInfo ci) {
        Run.damaged(packet);
    }
}
