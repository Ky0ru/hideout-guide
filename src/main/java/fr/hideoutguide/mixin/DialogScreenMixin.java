package fr.hideoutguide.mixin;

import fr.hideoutguide.LastRaid;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.dialog.DialogScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;

/** La molette fait défiler le récap affiché sous l'écran « Dernier raid ». */
@Mixin(DialogScreen.class)
public abstract class DialogScreenMixin extends Screen {
    protected DialogScreenMixin(Component title) {
        super(title);
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent e, boolean twice) {
        return fr.hideoutguide.SellScreen.clicked(this, e) || super.mouseClicked(e, twice) || LastRaid.clicked(e) || fr.hideoutguide.ItemSheet.clicked(e);
    }

    @Override
    public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent e) {
        LastRaid.released();
        return super.mouseReleased(e);
    }

    @Override
    public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent e, double dx, double dy) {
        return LastRaid.dragged(dx, dy) || super.mouseDragged(e, dx, dy);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double sx, double sy) {
        return LastRaid.scrolled(x, y, sy) || super.mouseScrolled(x, y, sx, sy);
    }
}
