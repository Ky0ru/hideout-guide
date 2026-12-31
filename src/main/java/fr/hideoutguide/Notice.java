package fr.hideoutguide;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastManager;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.scores.DisplaySlot;

import java.util.List;

/** Notification du mod : un petit panneau dans le style du serveur, sous le bloc de quête. */
final class Notice implements Toast {
    private static final long STAY = 4500;
    private final String title;
    private String text;
    private boolean renewed;
    private long since;
    private Visibility wanted = Visibility.SHOW;
    private int width;
    private List<FormattedCharSequence> lines = List.of();

    private Notice(String title, String text) {
        this.title = title;
        set(text);
    }

    static void show(String title, String text) {
        ToastManager manager = Minecraft.getInstance().gui.toastManager();
        Notice old = manager.getToast(Notice.class, title);
        if (old == null) manager.addToast(new Notice(title, text));
        else old.set(text);
    }

    private void set(String text) {
        this.text = text;
        renewed = true;
        Font font = Minecraft.getInstance().font;
        width = Math.clamp(Math.max(font.width(title), font.width(text)) + 18, 120, 190);
        lines = font.split(Component.literal(text), width - 18);
        if (lines.size() > 2) lines = lines.subList(0, 2);
    }

    /** Bas du bloc de quête, que le serveur écrit en une fois dans le titre du tableau de droite. */
    static int below(String board) {
        int rows = 0;
        for (String s : board.split("[\\p{Co}\\p{Cn}\\p{Cs}]+")) if (s.strip().length() > 3) rows++;
        return rows == 0 ? 6 : Math.min(26 + 10 * rows, 140);
    }

    private static int top() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return 6;
        var board = mc.level.getScoreboard().getDisplayObjective(DisplaySlot.SIDEBAR);
        return board == null ? 6 : below(board.getDisplayName().getString());
    }

    @Override
    public Object getToken() {
        return title;
    }

    @Override
    public Visibility getWantedVisibility() {
        return wanted;
    }

    @Override
    public void update(ToastManager manager, long visible) {
        if (renewed) {
            since = visible;
            renewed = false;
        }
        wanted = visible - since < STAY * manager.getNotificationDisplayTimeMultiplier() ? Visibility.SHOW : Visibility.HIDE;
    }

    @Override
    public int width() {
        return Hud.scaled(Hud.NOTICES, width);
    }

    @Override
    public int height() {
        return Hud.scaled(Hud.NOTICES, 18 + 9 * lines.size());
    }

    /** Départ rapide, arrivée douce. */
    @Override
    public float xPos(int screen, float portion) {
        float left = 1 - portion;
        int[] at = placed(screen, 0);
        // Une notification placée à gauche entre par la gauche.
        if (at != null) {
            float part = 1 - left * left * left;
            return at[0] + width() / 2 < screen / 2 ? -width() + (at[0] + width()) * part : screen - (screen - at[0]) * part;
        }
        return screen - (width() + 6) * (1 - left * left * left) - GuideMap.rightSpace();
    }

    @Override
    public float yPos(int slot) {
        int[] at = placed(Minecraft.getInstance().getWindow().getGuiScaledWidth(), slot);
        return at != null ? at[1] : top() + slot * 35;
    }

    /** Place choisie par le joueur : les suivantes s'empilent vers le milieu de l'écran. */
    private int[] placed(int screen, int slot) {
        int[] saved = HideoutGuide.data().hud().get(Hud.NOTICES);
        if (saved == null) return null;
        int room = Minecraft.getInstance().getWindow().getGuiScaledHeight();
        int[] at = Hud.at(saved, width(), height(), screen, room);
        at[1] += slot * 35 * (at[1] > room / 2 ? -1 : 1);
        return at;
    }

    /** Exemple montré par l'éditeur. */
    static void sample(GuiGraphicsExtractor g, Font font) {
        Notice n = new Notice(Lang.t("Notification", "Notification"), Lang.t("Un exemple de message du mod", "A sample message from the mod"));
        int w = n.width(), x = g.guiWidth() - w - 6 - GuideMap.rightSpace();
        int[] at = Hud.place(g, Hud.NOTICES, w, n.height(), x, top());
        g.pose().pushMatrix();
        g.pose().translate(at[0], at[1]);
        n.extractRenderState(g, font, 0);
        g.pose().popMatrix();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, Font font, long visible) {
        int h = 18 + 9 * lines.size();
        float size = Hud.ratio(Hud.NOTICES);
        g.pose().pushMatrix();
        g.pose().scale(size, size);
        Hud.panel(g, 0, 0, width, h);
        if (Hud.soft()) g.fill(0, 0, 2, h, Ui.TITLE);
        else g.fill(2, 2, 4, h - 2, Ui.TITLE);
        g.text(font, font.plainSubstrByWidth(title, width - 14), 9, 5, Ui.TITLE);
        for (int i = 0; i < lines.size(); i++) g.text(font, lines.get(i), 9, 15 + 9 * i, Ui.TEXT);
        g.pose().popMatrix();
    }
}
