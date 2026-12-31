package fr.hideoutguide;

import net.minecraft.client.Minecraft;

/** Textes du mod : français si le jeu est en français, anglais sinon. */
public final class Lang {
    public static boolean french = true;

    private Lang() {}

    /** Renvoie true si la langue vient de changer. */
    static boolean update(Minecraft mc) {
        boolean now = mc.getLanguageManager().getSelected().startsWith("fr");
        if (now == french) return false;
        french = now;
        return true;
    }

    public static String t(String fr, String en) {
        return french ? fr : en;
    }

    /** Précisions du guide, écrites en français dans les fichiers. */
    static String detail(String s) {
        return french ? s : s.replace("trouvé en raid", "found in raid").replace("plein", "full");
    }
}
