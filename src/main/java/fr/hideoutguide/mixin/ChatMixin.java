package fr.hideoutguide.mixin;

import fr.hideoutguide.HideoutGuide;
import net.minecraft.client.multiplayer.chat.ChatListener;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Lit seulement les messages du serveur, jamais ceux des joueurs. */
@Mixin(ChatListener.class)
public abstract class ChatMixin {
    @Inject(method = "handleSystemMessage", at = @At("HEAD"))
    private void hideoutguide$read(Component message, boolean fromServer, CallbackInfo ci) {
        if (fromServer) HideoutGuide.serverMessage(message.getString());
    }
}
