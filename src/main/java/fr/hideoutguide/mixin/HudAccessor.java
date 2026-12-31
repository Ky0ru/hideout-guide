package fr.hideoutguide.mixin;

import net.minecraft.client.gui.Hud;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Ligne au-dessus de la barre d'objets : le serveur y écrit la consigne du viseur. */
@Mixin(Hud.class)
public interface HudAccessor {
    @Accessor("overlayMessageString")
    Component hideoutguide$overlay();

    @Accessor("overlayMessageTime")
    int hideoutguide$overlayTime();
}
