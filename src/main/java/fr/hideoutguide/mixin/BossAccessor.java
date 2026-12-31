package fr.hideoutguide.mixin;

import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.client.gui.components.LerpingBossEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;
import java.util.UUID;

/** Barres affichées en haut de l'écran : le serveur y écrit « Extraction… 5 s » dans une zone de sortie. */
@Mixin(BossHealthOverlay.class)
public interface BossAccessor {
    @Accessor("events")
    Map<UUID, LerpingBossEvent> hideoutguide$events();
}
