package fr.hideoutguide;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/** Grande carte du bunker ou du hub. */
public final class ShelterScreen extends MapView {
    private int[] bounds;
    private int age;

    public ShelterScreen() {
        super(Component.literal(Shelter.title()), "grand_abri");
        bounds = Shelter.bounds();
    }

    @Override
    MapTexture.Tiles tiles() {
        return Shelter.GROUND;
    }

    @Override
    int[] bounds() {
        return bounds;
    }

    @Override
    public void tick() {
        if (++age % 20 == 0) bounds = Shelter.bounds();
    }

    @Override
    protected void init() {
        super.init();
        addRenderableWidget(Ui.button(Component.literal(Lang.t("Carte du raid", "Raid map")), b -> minecraft.gui.setScreen(new MapScreen())).bounds(SIDE, height - 28, 100, 20).build());
        addRenderableWidget(Ui.button(Component.literal(Lang.t("Tout voir", "Show all")), b -> whole()).bounds(width - SIDE - 168, height - 28, 80, 20).build());
        addRenderableWidget(Ui.button(Component.literal(Lang.t("Ma position", "My position")), b -> look(minecraft.player.getX(), minecraft.player.getZ(), 0.12))
                .bounds(width - SIDE - 84, height - 28, 84, 20).build());
    }

    @Override
    void marks(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        for (int pass = 0; pass < 2; pass++) for (Shelter.Mark m : Shelter.visible()) {
            int px = (int) map.screenX(m.x()), py = (int) map.screenY(m.z());
            boolean hovered = Math.hypot(px - mouseX, py - mouseY) < 7;
            // Le repère survolé passe au-dessus des autres.
            if (hovered != (pass == 1)) continue;
            Shelter.pin(g, px, py, m);
            label(g, m.name(), scale < 0.16 || hovered ? m.detail() : "", m.ready() ? Ui.GREEN : Ui.MUTED, px, py, hovered);
        }
        GuideMap.player(minecraft, g, map, 0, 0);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        g.text(font, title, SIDE, 10, Ui.TITLE);
    }
}
