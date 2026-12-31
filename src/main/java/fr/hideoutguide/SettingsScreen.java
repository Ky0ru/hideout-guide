package fr.hideoutguide;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Paramètres du mod, ouverts depuis l'écran de progression. */
public final class SettingsScreen extends Screen {
    private final Screen parent;
    private final GuideData data;
    private int age;

    public SettingsScreen(Screen parent, GuideData data) {
        super(Component.literal(Lang.t("Paramètres de Hideout Guide", "Hideout Guide settings")));
        this.parent = parent;
        this.data = data;
    }

    @Override
    protected void init() {
        int x = width / 2 - 120;
        addOption(x, 30, 118, Lang.t("Détail : ", "Details: ") + data.detail().label(), data::nextDetail);
        addOption(x + 122, 30, 118, Lang.t("Bruits : ", "Sounds: ") + switch (data.soundMode()) {
            case 1 -> Lang.t("carte", "map");
            case 2 -> Lang.t("écran", "screen");
            default -> Lang.t("non", "off");
        }, data::nextSounds);
        addOption(x, 64, 118, Lang.t("Panneau : ", "Panel: ") + (data.panel() ? Lang.t("affiché", "shown") : Lang.t("masqué", "hidden")), data::togglePanel);
        addOption(x + 122, 64, 118, Lang.t("Prix : ", "Prices: ") + (data.prices() ? Lang.t("affiché", "shown") : Lang.t("masqué", "hidden")), data::togglePrices);
        addOption(x, 98, 118, Lang.t("Sac : ", "Bag: ") + (data.bag() ? Lang.t("affiché", "shown") : Lang.t("masqué", "hidden")), data::toggleBag);
        addOption(x + 122, 98, 118, Lang.t("Hitbox : ", "Hitboxes: ") + Hitboxes.label(), data::toggleHitboxes);
        addRenderableWidget(Ui.button(Component.literal(Lang.t("Placer l'affichage", "Place the HUD")), b -> minecraft.gui.setScreen(new HudScreen(this))).bounds(x, 132, 118, 20).build());
        addOption(x + 122, 132, 118, Lang.t("Taille : ", "Size: ") + (data.sizes().containsKey(Hud.MAP) || data.sizes().containsKey(Hud.SHELTER) ? Lang.t("perso", "custom") : GuideMap.atlas.sizeName()), () -> {
            // La taille commune remplace celles réglées dans l'éditeur.
            data.sizes().remove(Hud.MAP);
            data.sizes().remove(Hud.SHELTER);
            PointScreen.attempt(GuideMap.atlas::nextSize);
        });
        addRenderableWidget(Ui.button(Component.literal(Lang.t("Retour", "Back")), b -> onClose()).bounds(x + 72, 212, 96, 20).build());
        addRenderableWidget(Ui.button(Component.literal(Lang.t("Clé API : ", "API key: ") + HideoutGuide.apiLabel()), b -> {
            HideoutGuide.apiButton();
            rebuildWidgets();
        }).bounds(x, 168, 240, 20).build());
        addRenderableWidget(Ui.button(Component.literal(Lang.t("Découvertes partagées : ", "Share discoveries: ") + Online.label()), b -> {
            Online.toggle();
            rebuildWidgets();
        }).bounds(x, 190, 240, 20).build());
    }

    private void addOption(int x, int y, String label, Runnable change) {
        addOption(x, y, 240, label, change);
    }

    private void addOption(int x, int y, int w, String label, Runnable change) {
        addRenderableWidget(Ui.button(Component.literal(label), b -> {
            change.run();
            HideoutGuide.save();
            rebuildWidgets();
        }).bounds(x, y, w, 20).build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        Ui.title(g, font, getTitle().getString(), width / 2 - 120, 12, 240);
        g.centeredText(font, Lang.t("Valeur du sac et zone touchable des mobs, en raid", "Bag value and mob hitboxes, in raids"), width / 2, 119, Ui.MUTED);
        g.centeredText(font, Lang.t("Style, place et taille de l'affichage en jeu", "Style, position and size of the HUD"), width / 2, 153, Ui.MUTED);
        g.centeredText(font, Lang.t("Quêtes et améliorations qui demandent l'item", "Quests and upgrades that need the item"), width / 2, 51, Ui.MUTED);
        g.centeredText(font, Lang.t("Items à garder à droite, et prix avec Maj", "Items to keep on the side, prices with Shift"), width / 2, 85, Ui.MUTED);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractBackground(g, mouseX, mouseY, delta);
        Ui.panel(g, width / 2 - 134, 4, 268, 232);
    }

    @Override
    public void tick() {
        if (++age % 20 == 0) rebuildWidgets();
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
