package fr.hideoutguide;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.slf4j.LoggerFactory;

import java.io.IOException;

/** Création ou modification d'un waypoint. */
public final class PointScreen extends Screen {
    interface Action {
        void run() throws IOException;
    }

    private final Screen parent;
    private final Atlas.Point edited;
    private final String[] values;
    private boolean everywhere;
    private EditBox[] boxes;
    private Button ok;
    /** Lieux des quêtes en cours pas encore placés : un clic remplit le nom. */
    private final java.util.List<String> places;

    PointScreen(Screen parent, int x, Integer y, int z) {
        super(Component.literal(Lang.t("Nouveau waypoint", "New waypoint")));
        this.parent = parent;
        this.edited = null;
        values = new String[]{"Loot", "" + x, y == null ? "" : "" + y, "" + z};
        everywhere = GuideMap.atlas.current() == null;
        java.util.List<String> all = GuideMap.unplaced();
        places = all.subList(0, Math.min(2, all.size()));
    }

    PointScreen(Screen parent, Atlas.Point p) {
        super(Component.literal(Lang.t("Modifier le waypoint", "Edit waypoint")));
        this.parent = parent;
        this.edited = p;
        values = new String[]{p.nom, "" + p.x, p.y == null ? "" : "" + p.y, "" + p.z};
        everywhere = p.carte == 0;
        places = java.util.List.of();
    }

    static void attempt(Action a) {
        try {
            a.run();
        } catch (IOException e) {
            LoggerFactory.getLogger("hideoutguide").error("Enregistrement des waypoints impossible", e);
        }
    }

    /** Hauteur ajoutée au cadre par les lieux. */
    private int extra() {
        return places.isEmpty() ? 0 : 18 + 22 * places.size();
    }

    private int top() {
        return height / 2 - 60 - extra() / 2;
    }

    @Override
    protected void init() {
        boxes = new EditBox[4];
        int left = width / 2 - 75, y = top();
        for (int i = 0; i < 4; i++) {
            int n = i;
            EditBox b = Ui.box(font, left + 40, y + i * 20, 110, "champ");
            b.setValue(values[i]);
            b.setResponder(v -> {
                values[n] = v;
                check();
            });
            boxes[i] = addRenderableWidget(b);
        }
        Button where = addRenderableWidget(Ui.button(Component.literal(everywhere ? Lang.t("Visible sur toutes les cartes", "Shown on every map") : Lang.t("Visible sur cette carte", "Shown on this map")), w -> {
            everywhere = !everywhere;
            rebuildWidgets();
        }).bounds(left, y + 82, 150, 20).build());
        where.active = GuideMap.atlas.current() != null;
        ok = addRenderableWidget(Ui.button(Component.literal(Lang.t("Enregistrer", "Save")), w -> save()).bounds(left, y + 106, 73, 20).build());
        addRenderableWidget(Ui.button(Component.literal(edited == null ? Lang.t("Annuler", "Cancel") : Lang.t("Supprimer", "Delete")), w -> {
            if (edited != null) attempt(() -> GuideMap.atlas.remove(edited));
            onClose();
        }).bounds(left + 77, y + 106, 73, 20).build());
        for (int i = 0; i < places.size(); i++) {
            String place = places.get(i);
            addRenderableWidget(Ui.button(Component.literal(RaidLog.cut(font, place, 142)), w -> boxes[0].setValue(place))
                    .bounds(left, y + 148 + i * 22, 150, 20).build());
        }
        check();
    }

    private void check() {
        if (ok != null) ok.active = !values[0].isBlank() && number(values[1]) && number(values[3]) && (values[2].isBlank() || number(values[2]));
    }

    private static boolean number(String s) {
        return s.strip().matches("-?\\d{1,8}");
    }

    private void save() {
        Atlas.Point p = edited == null ? new Atlas.Point() : edited;
        p.nom = values[0].strip();
        p.x = Integer.parseInt(values[1].strip());
        p.y = values[2].isBlank() ? null : Integer.valueOf(values[2].strip());
        p.z = Integer.parseInt(values[3].strip());
        Atlas.Area area = GuideMap.atlas.current();
        // Une carte non reconnue ne doit pas faire perdre son rattachement au waypoint.
        if (everywhere) p.carte = 0;
        else if (p.carte == 0 && area != null) p.carte = area.id;
        attempt(() -> {
            if (edited == null) GuideMap.atlas.add(p);
            else GuideMap.atlas.savePoints();
        });
        onClose();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractBackground(g, mouseX, mouseY, delta);
        int left = width / 2 - 75, y = top();
        Ui.panel(g, left - 14, y - 30, 178, 168 + extra());
        for (int i = 0; i < 4; i++) Ui.field(g, left + 40, y + i * 20, 110);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        int left = width / 2 - 75, y = top();
        Ui.title(g, font, getTitle().getString(), left, y - 18, 150);
        if (!places.isEmpty()) {
            g.fill(left, y + 131, left + 150, y + 132, 0xFF575A4A);
            g.text(font, Lang.t("Lieux de tes quêtes", "Your quest places"), left, y + 136, Ui.MUTED);
        }
        String[] labels = {Lang.t("Nom", "Name"), "X", "Y", "Z"};
        for (int i = 0; i < 4; i++) g.text(font, labels[i], left, y + i * 20 + 4, Ui.MUTED);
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
