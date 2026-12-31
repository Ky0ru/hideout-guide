package fr.hideoutguide.mixin;

import fr.hideoutguide.DialogCapture;
import fr.hideoutguide.HideoutGuide;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(Screen.class)
public abstract class ScreenMixin {
    /** Toutes les infobulles d'items passent ici : inventaire, coffres et menus du serveur. */
    @Inject(method = "getTooltipFromItem", at = @At("RETURN"), cancellable = true)
    private static void hideoutguide$tooltip(Minecraft mc, ItemStack stack, CallbackInfoReturnable<List<Component>> cir) {
        if (HideoutGuide.onButton && String.valueOf(stack.get(net.minecraft.core.component.DataComponents.ITEM_MODEL)).equals("hideout:inventory_button_settings")) cir.setReturnValue(HideoutGuide.gear(cir.getReturnValue()));
        if (!HideoutGuide.onButton) cir.setReturnValue(HideoutGuide.tooltip(stack, cir.getReturnValue()));
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void hideoutguide$recap(net.minecraft.client.gui.GuiGraphicsExtractor g, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        fr.hideoutguide.LastRaid.draw((Screen) (Object) this, g, mouseX, mouseY, delta);
        fr.hideoutguide.Bonus.draw((Screen) (Object) this, g, mouseX, mouseY);
        fr.hideoutguide.SellScreen.draw((Screen) (Object) this, g, mouseX, mouseY);
        fr.hideoutguide.ItemSheet.show((Screen) (Object) this, g, mouseX, mouseY);
    }

    /** Uniquement dans les boîtes de dialogue : les autres écrans gardent leurs touches. */
    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void hideoutguide$captureDialog(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        Screen self = (Screen) (Object) this;
        if (!(self instanceof DialogAccessor dialog) || DialogCapture.isTyping(self)) return;
        if (HideoutGuide.markFromMenu(event)) {
            cir.setReturnValue(true);
            return;
        }
        if (!HideoutGuide.isCaptureKey(event)) return;
        HideoutGuide.captureDialog(dialog.hideoutguide$dialog());
        cir.setReturnValue(true);
    }
}
