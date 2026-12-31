package fr.hideoutguide.mixin;

import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** En-tête de la page TAB : le serveur y écrit l'attente exacte de la radio. */
@Mixin(PlayerTabOverlay.class)
public interface TabAccessor {
    @Accessor("header")
    Component hideoutguide$header();
}
