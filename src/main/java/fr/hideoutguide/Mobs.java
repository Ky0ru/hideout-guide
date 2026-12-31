package fr.hideoutguide;

import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Créatures de Hideout : le serveur les dessine avec des items affichés (« qore:mob_infected_rager_2/arm_l ») et n'envoie pas leur nom. */
public final class Mobs {
    private static final Pattern MODEL = Pattern.compile("[a-z_]+:(?:mob_([a-z0-9_]+?)(?:_\\d+)?|fpv_(host)_face|fpv_(kleshch))/.*");

    private Mobs() {}

    private static final Pattern KEY = Pattern.compile("qore\\.bestiary\\.(?:hideout_)?([a-z0-9_]+?)(?=qore\\.|[^a-z0-9_]|$)");

    /** Créature vue : son identifiant, l'entité qui porte ses morceaux et sa position. */
    record Seen(String id, int root, Vec3 at) {}

    /** Identifiant de la créature à qui appartient ce modèle ; vide si ce n'en est pas une. */
    public static String id(String model) {
        Matcher m = MODEL.matcher(model);
        if (!m.matches()) return "";
        for (int i = 1; i <= 3; i++) if (m.group(i) != null) return base(m.group(i));
        return "";
    }

    private static String base(String id) {
        return id.replaceFirst("^(infected|cult)_", "").replaceFirst("_sleeper$", "");
    }

    /** Clé du bestiaire que le serveur laisse dans le titre d'un corps (« qore.bestiary.hideout_host ») ; vide si le nom est traduit. */
    public static String key(String text) {
        Matcher m = KEY.matcher(text);
        return m.find() ? base(m.group(1)) : "";
    }

    /** Identifiant d'après le nom des taux de drop : « Rager (asleep) », « Gribnik (old woman) ». */
    public static String named(String creature) {
        String s = creature.toLowerCase(java.util.Locale.ROOT).replaceAll(" \\((?:asleep|hanging)\\)", "").replace("(old woman)", "baba").replaceAll("[()]", "").strip().replace(' ', '_');
        return s.equals("puffball") ? "puffball_corpse" : s;
    }

    /** Nom de la créature à qui appartient ce modèle, comme dans le bestiaire du jeu ; vide si ce n'en est pas une. */
    public static String name(String model) {
        String id = id(model);
        return id.isEmpty() ? "" : title(id);
    }

    public static String title(String id) {
        return switch (id) {
            case "gribnik_baba" -> "Gribnik (old woman)";
            case "gribnik_hunter" -> "Gribnik (hunter)";
            case "gribnik_survivor" -> "Gribnik (survivor)";
            case "cultist_censer" -> "Cultist (censer)";
            case "dog_stray" -> Lang.t("Chien errant", "Stray dog");
            case "dog_stray_leader" -> Lang.t("Chef de meute", "Pack leader");
            case "rat_sewer" -> Lang.t("Rat d'égout", "Sewer rat");
            case "bat_cave" -> Lang.t("Chauve-souris", "Bat");
            case "elk_grey" -> Lang.t("Élan", "Elk");
            case "crow_hooded" -> Lang.t("Corneille", "Crow");
            default -> {
                String s = id.replace('_', ' ');
                yield Character.toUpperCase(s.charAt(0)) + s.substring(1);
            }
        };
    }

    private static final java.util.Map<String, net.minecraft.world.item.ItemStack> ICONS = new java.util.HashMap<>();

    /** Tête de la créature, prise dans le pack du serveur ; vide si le pack n'est pas là. */
    static net.minecraft.world.item.ItemStack icon(String id) {
        var known = ICONS.get(id);
        if (known != null) return known;
        var resources = Minecraft.getInstance().getResourceManager();
        for (String family : new String[]{"", "infected_", "cult_"}) for (String part : new String[]{"head", "body", "keel"}) {
            String path = "mob_" + family + id + "/" + part;
            if (resources.getResource(net.minecraft.resources.Identifier.fromNamespaceAndPath("qore", "items/" + path + ".json")).isEmpty()) continue;
            var icon = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.PAPER);
            icon.set(DataComponents.ITEM_MODEL, net.minecraft.resources.Identifier.fromNamespaceAndPath("qore", path));
            ICONS.put(id, icon);
            return icon;
        }
        return net.minecraft.world.item.ItemStack.EMPTY;
    }

    /** Place qu'occupe chaque modèle dans sa case : centre, puis agrandissement pour la remplir. */
    private static final java.util.Map<String, float[]> FIT = new java.util.HashMap<>();

    /** Créature dans une case ; sa tête seule tant que sa forme entière n'est pas connue. */
    static void draw(net.minecraft.client.gui.GuiGraphicsExtractor g, String id, int x, int y, int size) {
        // En entier dès que la case le permet ; dans une toute petite case, la tête reste plus lisible.
        if (size >= 18 && Bodies.draw(g, id, x, y, size)) return;
        var icon = icon(id);
        if (icon.isEmpty()) return;
        float[] f = FIT.computeIfAbsent(id, k -> {
            var mc = Minecraft.getInstance();
            var state = new net.minecraft.client.renderer.item.ItemStackRenderState();
            mc.getItemModelResolver().updateForTopItem(state, icon, net.minecraft.world.item.ItemDisplayContext.GUI, mc.level, null, 0);
            var b = state.getModelBoundingBox();
            double side = Math.max(b.getXsize(), b.getYsize());
            if (!(side > 0.05 && side < 4)) return new float[]{0, 0, 1};
            return new float[]{(float) (b.minX + b.maxX) * 8, (float) -(b.minY + b.maxY) * 8, (float) Math.clamp(1 / side, 1, 5)};
        });
        float scale = size / 16f * f[2];
        g.pose().pushMatrix();
        g.pose().translate(x + size / 2f, y + size / 2f);
        g.pose().scale(scale, scale);
        g.pose().translate(-8 - f[0], -8 - f[1]);
        g.item(icon, 0, 0);
        g.pose().popMatrix();
    }

    private static int root(Entity e) {
        return e.getVehicle() == null ? e.getId() : e.getVehicle().getId();
    }

    /** Créature la plus proche, à moins de tant de blocs ; null si aucune. */
    static Seen seen(Minecraft mc, Vec3 at, double radius) {
        Seen best = null;
        double near = radius;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof Display.ItemDisplay)) continue;
            double d = e.position().distanceTo(at);
            if (d >= near) continue;
            String id = id(model(e));
            if (id.isEmpty()) continue;
            near = d;
            best = new Seen(id, root(e), e.position());
        }
        return best;
    }

    /** Toutes les créatures à moins de tant de blocs, une fois chacune. */
    static java.util.Map<Integer, Seen> around(Minecraft mc, Vec3 at, double radius) {
        java.util.Map<Integer, Seen> out = new java.util.HashMap<>();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof Display.ItemDisplay) || e.position().distanceTo(at) > radius || out.containsKey(root(e))) continue;
            String id = id(model(e));
            if (!id.isEmpty()) out.put(root(e), new Seen(id, root(e), e.position()));
        }
        return out;
    }

    /** Créature que vise le joueur : de près à l'arme blanche, de loin s'il tient une arme à distance. */
    static Seen aimed(Minecraft mc, boolean melee) {
        boolean gun = false;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e.distanceTo(mc.player) < 4 && model(e).matches("qore:fpv_(gun_)?(ak|aks|bow|crossbow|xbow|pistol|smg|pump|breakopen|bolt|izh|kedr|mosin|nail|pm|saiga|spsh|svd).*")) {
                gun = true;
                break;
            }
        }
        if (!gun && !melee) return null;
        double reach = gun ? 70 : 5;
        Vec3 eye = mc.player.getEyePosition(), look = mc.player.getViewVector(1);
        Seen best = null;
        double near = Double.MAX_VALUE;
        for (Seen s : around(mc, eye, reach).values()) {
            for (double up : new double[]{0.2, 1, 1.7}) {
                Vec3 to = s.at.add(0, up, 0).subtract(eye);
                double along = to.dot(look), off = to.subtract(look.scale(along)).length();
                if (along < -0.5 || off > 1.1 + along * 0.02 || along + off * 4 >= near) continue;
                near = along + off * 4;
                best = s;
            }
        }
        return best;
    }

    static String model(Entity e) {
        if (!(e instanceof Display.ItemDisplay i) || i.itemRenderState() == null) return "";
        var model = i.itemRenderState().itemStack().get(DataComponents.ITEM_MODEL);
        return model == null ? "" : model.toString();
    }

    /** Créature la plus proche d'un endroit, à moins de tant de blocs ; vide si aucune. */
    static String near(Minecraft mc, Vec3 at, double radius) {
        String best = "";
        double near = radius;
        for (Entity e : mc.level.entitiesForRendering()) {
            double d = e.position().distanceTo(at);
            if (d >= near || e instanceof Player) continue;
            String name = name(model(e));
            if (name.isEmpty()) continue;
            near = d;
            best = name;
        }
        return best;
    }
}
