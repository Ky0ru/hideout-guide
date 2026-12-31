package fr.hideoutguide;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.TextAlignment;
import net.minecraft.client.gui.components.AbstractStringWidget;
import net.minecraft.client.gui.font.ActiveArea;
import net.minecraft.client.gui.font.EmptyArea;
import net.minecraft.client.gui.font.TextRenderable;
import net.minecraft.client.renderer.state.gui.GuiTextRenderState;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix3x2f;

import java.util.ArrayList;
import java.util.List;

/**
 * Tags « à garder » sur les icônes des menus du serveur. Ces icônes sont du texte :
 * on reprend les zones que Minecraft utilise lui-même pour afficher leur infobulle.
 */
public final class MenuTags {
    /** Une icône ; name est le nom affiché de l'item. */
    public static final class Spot {
        public final String name;
        public float left, top, right, bottom;
        /** Son infobulle donne un prix d'achat ou un échange. */
        public boolean sold;
        /** Coin du dessin de l'icône, posé à part par le serveur, plus bas que la zone de survol. */
        float[] art;

        Spot(String name, ActiveArea a) {
            this.name = name;
            left = a.activeLeft();
            top = a.activeTop();
            right = a.activeRight();
            bottom = a.activeBottom();
        }

        /** Accroche le cadre au dessin le plus proche. */
        void snap(List<float[]> drawn) {
            double best = 9;
            for (float[] d : drawn) {
                double far = Math.hypot(d[0] + ICON / 2f - (left + right) / 2, d[1] + ICON / 2f - (top + bottom) / 2);
                if (far >= best) continue;
                best = far;
                art = d;
            }
        }

        int[] frame() {
            if (art == null) return new int[]{Math.round(left), Math.round(top), Math.round(right), Math.round(bottom)};
            int x = Math.round(art[0]), y = Math.round(art[1]);
            return new int[]{x - 1, y - 1, x + ICON + 1, y + ICON + 1};
        }

        /** Une icône occupe deux lignes de texte, chacune avec sa propre copie de l'infobulle. */
        boolean join(String other, ActiveArea a) {
            if (!other.equals(name) || Math.max(right, a.activeRight()) - Math.min(left, a.activeLeft()) > SIZE
                    || Math.max(bottom, a.activeBottom()) - Math.min(top, a.activeTop()) > SIZE || a.activeLeft() > right + 1 || a.activeRight() < left - 1 || a.activeTop() > bottom + 1 || a.activeBottom() < top - 1) return false;
            left = Math.min(left, a.activeLeft());
            top = Math.min(top, a.activeTop());
            right = Math.max(right, a.activeRight());
            bottom = Math.max(bottom, a.activeBottom());
            return true;
        }

        /** Les noms d'items écrits en toutes lettres ont aussi une infobulle : on ne marque que les icônes. */
        boolean icon() {
            float w = right - left, h = bottom - top;
            return w >= 10 && w <= SIZE && h >= 14 && h <= SIZE;
        }
    }

    /** Côté maximal d'une icône. */
    private static final int SIZE = 20;
    private static final int ICON = 16;
    /** Couleur qui dit au pack du serveur « ceci est une icône » ; ses 4 derniers bits la descendent d'autant de pixels, plus un. */
    private static final int MARKER = 0x166;

    private static AbstractStringWidget widget;
    private static Component message;
    private static int x, y;
    private static List<Spot> spots = List.of();

    private MenuTags() {}

    private static String over;
    private static long overAt;

    /** Item dont l'icône est sous la souris dans le menu du serveur, null sinon. */
    static String hovered() {
        return System.currentTimeMillis() - overAt < 200 ? over : null;
    }

    /** Vrai si cette ligne d'infobulle dit que le marchand vend ou échange l'item. */
    public static boolean offer(String line) {
        return line.replaceAll("[\\p{Co}\\p{Cn}\\p{Cs}\\s\\u00a0\\u202f]+", " ").strip().matches("(Achat|Buy) ?:.*|(En échange|In exchange|Trade)\\b.*");
    }

    public static void draw(GuiGraphicsExtractor g, AbstractStringWidget w, int mouseX, int mouseY) {
        ShopTips.draw(g, w, mouseX, mouseY);
        // Seule la page « Offres » donne des prix d'achat : « Tes objets » n'est donc jamais grisée.
        boolean offers = HideoutGuide.trading() && spots(w).stream().anyMatch(s -> s.sold);
        for (Spot s : spots(w)) {
            if (mouseX >= s.left && mouseX < s.right && mouseY >= s.top && mouseY < s.bottom) {
                over = s.name;
                overAt = System.currentTimeMillis();
            }
            if (offers && !s.sold) {
                int[] f = s.frame();
                g.fill(f[0], f[1], f[2], f[3], 0xC81E1F1B);
                continue;
            }
            Verdict v = HideoutGuide.verdict(s.name);
            if (v == null || v == Verdict.VENDRE) continue;
            int[] f = s.frame();
            int left = f[0], top = f[1], right = f[2], bottom = f[3];
            g.outline(left, top, right - left, bottom - top, v.color);
            if (v == Verdict.INUTILE) Ui.cross(g, left, top, v.color);
            else g.fill(left, top, left + 5, top + 5, v.color);
        }
    }

    public static List<Spot> spots(AbstractStringWidget w) {
        if (w == widget && w.getMessage() == message && w.getX() == x && w.getY() == y) return spots;
        widget = w;
        message = w.getMessage();
        x = w.getX();
        y = w.getY();
        Finder finder = new Finder(Minecraft.getInstance().font);
        w.visitLines(finder);
        finder.found.removeIf(s -> !s.icon());
        for (Spot s : finder.found) s.snap(finder.drawn);
        return spots = finder.found;
    }

    static Finder glyphs(AbstractStringWidget w) {
        Finder finder = new Finder(Minecraft.getInstance().font);
        finder.styled = new ArrayList<>();
        w.visitLines(finder);
        return finder;
    }

    /** Bas du dernier signe dessiné au-dessus de limit. */
    static float bottom(AbstractStringWidget w, int limit) {
        Finder finder = new Finder(Minecraft.getInstance().font);
        finder.limit = limit;
        w.visitLines(finder);
        return finder.low;
    }

    static final class Finder implements ActiveTextCollector, Font.GlyphVisitor {
        final List<Spot> found = new ArrayList<>();
        private final Font font;
        private Parameters parameters = new Parameters(new Matrix3x2f());

        Finder(Font font) {
            this.font = font;
        }

        @Override
        public Parameters defaultParameters() {
            return parameters;
        }

        @Override
        public void defaultParameters(Parameters p) {
            parameters = p;
        }

        @Override
        public void accept(TextAlignment alignment, int x, int y, Parameters p, FormattedCharSequence text) {
            new GuiTextRenderState(font, text, p.pose(), alignment.calculateLeft(x, font, text), y, -1, 0, true, true, p.scissor())
                    .ensurePrepared().visit(this);
        }

        @Override
        public void acceptScrolling(Component text, int center, int left, int right, int top, int bottom, Parameters p) {}

        @Override
        public void acceptGlyph(TextRenderable.Styled glyph) {
            if (styled != null) styled.add(glyph);
            add(glyph);
        }

        @Override
        public void acceptEmptyArea(EmptyArea area) {
            add(area);
        }

        List<TextRenderable.Styled> styled;

        /** {droite, haut, bas} des signes de ce style ; null s'il n'y en a pas. Chaque ligne d'un menu a sa propre police. */
        float[] zone(net.minecraft.network.chat.Style style) {
            float[] out = null;
            for (TextRenderable.Styled t : styled) {
                if (!java.util.Objects.equals(t.style().getColor(), style.getColor()) || !java.util.Objects.equals(t.style().getFont(), style.getFont())) continue;
                if (out == null) out = new float[]{t.right(), t.top(), t.bottom()};
                out[0] = Math.max(out[0], t.right());
                // Une lettre accentuée monte plus haut que les autres : la ligne se cale sur les lettres simples.
                out[1] = Math.max(out[1], t.top());
                out[2] = Math.max(out[2], t.bottom());
            }
            return out;
        }

        final List<float[]> drawn = new ArrayList<>();
        float low;
        int limit = Integer.MAX_VALUE;

        private void add(ActiveArea a) {
            if (a instanceof net.minecraft.client.gui.font.PlainTextRenderable t && (t.color() & 0xFFFFFF) >> 15 == MARKER && (t.color() & 15) <= 8) {
                drawn.add(new float[]{t.left(), t.top() + 1 + (t.color() & 15)});
            }
            if (a instanceof TextRenderable t && t.bottom() <= limit && t.bottom() - t.top() < 64) low = Math.max(low, t.bottom());
            if (!(a.style().getHoverEvent() instanceof HoverEvent.ShowItem show)) return;
            var custom = show.item().components().get(DataComponentMap.EMPTY, DataComponents.CUSTOM_DATA);
            var name = show.item().components().get(DataComponentMap.EMPTY, DataComponents.CUSTOM_NAME);
            if (name == null || custom == null || custom.copyTag().getStringOr("qitems:id", "").isEmpty()) return;
            String shown = GuideData.clean(name.getString());
            for (Spot s : found) if (s.join(shown, a)) return;
            Spot spot = new Spot(shown, a);
            var lore = show.item().components().get(DataComponentMap.EMPTY, DataComponents.LORE);
            spot.sold = lore != null && lore.lines().stream().anyMatch(l -> offer(l.getString()));
            found.add(spot);
        }
    }
}
