package fr.hideoutguide;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractStringWidget;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Notre récap, sous l'écran « Dernier raid » du serveur. */
public final class LastRaid {
    private static final Logger LOG = LoggerFactory.getLogger("hideoutguide");
    private static final Pattern TITLE = Pattern.compile("(?i)(?:dernier raid|last raid|previous raid)\\b.*?\\b(\\d+):(\\d\\d)\\b", Pattern.DOTALL);
    /** En dessous, le récap serait illisible : on ne l'affiche pas. */
    private static final int MIN_W = 300, MIN_H = 170, FOOTER = 36;

    private static Screen host;
    private static RunScreen recap;
    private static int x, y, w, h, hostW, hostH;

    private LastRaid() {}

    /** Durée du raid montré par cet écran, en secondes ; -1 si c'en est un autre. */
    public static int seconds(String text) {
        Matcher m = TITLE.matcher(text);
        return m.find() ? Integer.parseInt(m.group(1)) * 60 + Integer.parseInt(m.group(2)) : -1;
    }

    static void opened(Screen screen, String text) {
        close();
        int s = seconds(text);
        if (s < 0 || HideoutGuide.quests().raids().isEmpty()) return;
        Quests.Raid raid = HideoutGuide.quests().raids().getFirst();
        // Le mod peut avoir manqué ce raid : mieux vaut rien qu'un autre récap.
        if (Math.abs(raid.minutes - s / 60) > 1) {
            LOG.info("Dernier raid : {} s annoncées, {} min notées, récap non affiché", s, raid.minutes);
            return;
        }
        host = screen;
        recap = new RunScreen(null, raid, true);
        hostW = 0;
    }

    static void close() {
        if (recap != null) recap.removed();
        host = null;
        recap = null;
    }

    public static void draw(Screen screen, GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        if (recap == null || screen != host) return;
        if (hostW != screen.width || hostH != screen.height) {
            hostW = screen.width;
            hostH = screen.height;
            int top = bottom(screen, screen.height);
            w = Math.min(760, screen.width - 24);
            y = top + 8;
            h = Math.min(440, screen.height - FOOTER - y);
            x = (screen.width - w) / 2;
            LOG.info("Récap sous « Dernier raid » : haut {}, {}x{} dans {}x{}", y, w, h, screen.width, screen.height);
            if (fits()) recap.resized(w, h);
        }
        if (!fits()) return;
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        recap.embed(g, mouseX - x, mouseY - y, x, y);
        g.pose().popMatrix();
    }

    private static boolean fits() {
        return w >= MIN_W && h >= MIN_H;
    }

    /** Bas de ce que le serveur dessine, sans compter le bouton du pied de page. */
    static int bottom(ContainerEventHandler from, int height) {
        int low = 0;
        for (GuiEventListener c : from.children()) {
            if (c instanceof ContainerEventHandler in) low = Math.max(low, bottom(in, height));
            else if (c instanceof AbstractStringWidget t) low = Math.max(low, (int) Math.ceil(MenuTags.bottom(t, height - FOOTER)));
        }
        return low;
    }

    private static boolean inside(double mx, double my) {
        return recap != null && fits() && mx >= x && mx < x + w && my >= y && my < y + h;
    }

    public static boolean clicked(net.minecraft.client.input.MouseButtonEvent e) {
        return inside(e.x(), e.y()) && recap.press(e.button(), e.x() - x, e.y() - y);
    }

    public static void released() {
        if (recap != null) recap.release();
    }

    public static boolean dragged(double dx, double dy) {
        return recap != null && recap.drag(dx, dy);
    }

    public static boolean scrolled(double mx, double my, double by) {
        if (recap == null || !fits() || mx < x || mx >= x + w || my < y || my >= y + h) return false;
        return recap.mouseScrolled(mx - x, my - y, 0, by);
    }
}
