package fr.hideoutguide;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.net.URI;

/** Une version plus récente existe : proposée une fois par lancement, jamais pendant un raid. Rien n'est téléchargé sans le joueur. */
public final class UpdateScreen extends Screen {
    /** Adresse fixe : le fichier de version ne peut pas envoyer le joueur ailleurs. */
    static final URI PAGE = URI.create("https://github.com/Ky0ru/hideout-guide/releases/latest");
    private static final int W = 260, H = 104;
    private final Screen parent;
    private final String version, here;

    public UpdateScreen(Screen parent, String version, String here) {
        super(Component.literal(Lang.t("Mise à jour de Hideout Guide", "Hideout Guide update")));
        this.parent = parent;
        this.version = version;
        this.here = here;
    }

    @Override
    protected void init() {
        int x = (width - W) / 2 + 12, y = (height - H) / 2 + H - 30;
        addRenderableWidget(Ui.button(Component.literal(Lang.t("Télécharger", "Download")), b -> ConfirmLinkScreen.confirmLinkNow(parent, PAGE)).bounds(x, y, 116, 20).build());
        addRenderableWidget(Ui.button(Component.literal(Lang.t("Plus tard", "Later")), b -> onClose()).bounds(x + 120, y, 116, 20).build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        int x = (width - W) / 2 + 12, y = (height - H) / 2;
        Ui.title(g, font, getTitle().getString(), x, y + 9, W - 24);
        g.text(font, Lang.t("La version ", "Version ") + version + Lang.t(" est disponible, tu as la ", " is available, you have ") + here + ".", x, y + 32, Ui.TEXT);
        g.text(font, Lang.t("À installer jeu fermé, dans le dossier mods.", "Install with the game closed, in the mods folder."), x, y + 46, Ui.MUTED);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractBackground(g, mouseX, mouseY, delta);
        Ui.panel(g, (width - W) / 2, (height - H) / 2, W, H);
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
