package fr.hideoutguide.mixin;

import fr.hideoutguide.KeepPanel;
import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner;
import org.joml.Vector2i;
import org.joml.Vector2ic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** L'infobulle passe à gauche de la souris quand elle cacherait le panneau « Items à garder ». */
@Mixin(DefaultTooltipPositioner.class)
public abstract class TooltipMixin {
    @Inject(method = "positionTooltip(IIIIII)Lorg/joml/Vector2ic;", at = @At("RETURN"), cancellable = true)
    private void hideoutguide$besidePanel(int screenWidth, int screenHeight, int x, int y, int w, int h, CallbackInfoReturnable<Vector2ic> cir) {
        Vector2ic at = cir.getReturnValue();
        int left = KeepPanel.avoid(at.x(), at.y(), w, h, x);
        if (left != at.x()) cir.setReturnValue(new Vector2i(left, at.y()));
    }
}
