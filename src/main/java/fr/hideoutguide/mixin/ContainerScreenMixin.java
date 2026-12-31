package fr.hideoutguide.mixin;

import fr.hideoutguide.Bag;
import fr.hideoutguide.HideoutGuide;
import fr.hideoutguide.KeepPanel;
import fr.hideoutguide.Verdict;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(AbstractContainerScreen.class)
public abstract class ContainerScreenMixin extends Screen {
    @Shadow @Final protected AbstractContainerMenu menu;
    @Shadow protected Slot hoveredSlot;
    @Shadow @Final protected int imageWidth;
    @Shadow @Final protected int imageHeight;
    @Shadow protected int leftPos;
    @Shadow protected int topPos;

    private ContainerScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void hideoutguide$reload(CallbackInfo ci) {
        HideoutGuide.reloadIfChanged();
        if ((Object) this instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen)
            fr.hideoutguide.SellScreen.buttons(leftPos, leftPos + imageWidth, topPos + imageHeight + 6, this).forEach(this::addRenderableWidget);
    }

    /** Fond coloré, dessiné sous l'item pour qu'il reste lisible. */
    @Inject(method = "extractSlot", at = @At("HEAD"))
    private void hideoutguide$highlight(GuiGraphicsExtractor g, Slot slot, int mouseX, int mouseY, CallbackInfo ci) {
        Verdict v = HideoutGuide.verdict(slot);
        if (v != null && v != Verdict.VENDRE) g.fill(slot.x, slot.y, slot.x + 16, slot.y + 16, 0x90000000 | (v.color & 0xFFFFFF));
    }

    /** Commun au coffre et à l'inventaire ; l'item tenu et l'infobulle restent au-dessus. */
    @Inject(method = "extractCarriedItem", at = @At("HEAD"))
    private void hideoutguide$panel(GuiGraphicsExtractor g, int mouseX, int mouseY, CallbackInfo ci) {
        Bag.draw(g, font, leftPos, topPos, imageWidth, width, height);
        if (HideoutGuide.panelVisible()) KeepPanel.draw(g, font, menu.slots, leftPos, leftPos + imageWidth, width, height);
    }

    @Inject(method = "extractSlot", at = @At("TAIL"))
    private void hideoutguide$mark(GuiGraphicsExtractor g, Slot slot, int mouseX, int mouseY, CallbackInfo ci) {
        Verdict v = HideoutGuide.verdict(slot);
        if (v == null) return;
        g.outline(slot.x, slot.y, 16, 16, v.color);
        HideoutGuide.corner(g, slot.x, slot.y, v);
    }

    /** Les boutons du serveur ne sont pas des items : pas de conseil dans leur infobulle. */
    @Inject(method = "getTooltipFromContainerItem", at = @At("HEAD"))
    private void hideoutguide$beforeTooltip(ItemStack stack, CallbackInfoReturnable<List<Component>> cir) {
        HideoutGuide.onButton = HideoutGuide.isButton(hoveredSlot);
    }

    @Inject(method = "getTooltipFromContainerItem", at = @At("RETURN"))
    private void hideoutguide$afterTooltip(ItemStack stack, CallbackInfoReturnable<List<Component>> cir) {
        HideoutGuide.onButton = false;
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void hideoutguide$keys(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (getFocused() instanceof EditBox) return;
        if (HideoutGuide.keyPressed(event, hoveredSlot, getTitle(), menu.slots)) cir.setReturnValue(true);
    }
}
