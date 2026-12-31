package fr.hideoutguide.mixin;

import fr.hideoutguide.MenuTags;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractStringWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractStringWidget.class)
public abstract class StringWidgetMixin {
    /** Uniquement dans les menus du serveur, par-dessus leurs icônes. */
    @Inject(method = "extractWidgetRenderState", at = @At("TAIL"))
    private void hideoutguide$tags(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        if (Minecraft.getInstance().gui.screen() instanceof DialogAccessor) MenuTags.draw(g, (AbstractStringWidget) (Object) this, mouseX, mouseY);
    }
}
