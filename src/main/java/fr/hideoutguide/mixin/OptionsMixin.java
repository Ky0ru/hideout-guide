package fr.hideoutguide.mixin;

import fr.hideoutguide.HideoutGuide;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Arrays;
import java.util.stream.Stream;

/** Ajoute les touches du mod aux Contrôles de Minecraft, qui les enregistre avec les siennes. */
@Mixin(Options.class)
public abstract class OptionsMixin {
    @Shadow @Final @Mutable public KeyMapping[] keyMappings;

    @Inject(method = "load", at = @At("HEAD"))
    private void hideoutguide$keys(CallbackInfo ci) {
        keyMappings = Stream.concat(Arrays.stream(keyMappings), HideoutGuide.keys().stream()).distinct().toArray(KeyMapping[]::new);
    }
}
