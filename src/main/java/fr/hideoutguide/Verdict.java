package fr.hideoutguide;

public enum Verdict {
    /** Il en faut et aucun marchand ne le vend. */
    IMPORTANT("IMPORTANT À RÉCUPÉRER", "IMPORTANT, GRAB IT", 0xFFFF4FD8),
    GARDER("À GARDER", "KEEP", 0xFF3DDC5A),
    PLUS_TARD("GARDER POUR PLUS TARD", "KEEP FOR LATER", 0xFFFFB52E),
    /** Demandé en échange par un marchand, et introuvable à l'achat. */
    ECHANGE("IMPORTANT, UTILE POUR TRADE", "IMPORTANT, USEFUL FOR TRADES", 0xFF35C9FF),
    /** Choisi par le joueur. */
    SOUHAIT("DANS TA WISHLIST", "ON YOUR WISHLIST", 0xFFB48CFF),
    VENDRE("À VENDRE", "SELL", 0xFFE5484D),
    /** Ni vendable, ni échangeable, ni demandé par quoi que ce soit de connu. */
    INUTILE("ITEM INUTILE", "USELESS ITEM", 0xFF9A9A9A);

    /** À signaler comme utile au joueur. */
    boolean wanted() {
        return this != VENDRE && this != INUTILE;
    }

    private final String fr, en;
    public final int color;

    Verdict(String fr, String en, int color) {
        this.fr = fr;
        this.en = en;
        this.color = color;
    }

    public String label() {
        return Lang.t(fr, en);
    }

    /** Ordre de la touche de classement : rien, wishlist, garder, plus tard, vendre, rien. */
    public static Verdict next(Verdict v) {
        return switch (v) {
            case null -> SOUHAIT;
            case SOUHAIT -> GARDER;
            case GARDER -> PLUS_TARD;
            case VENDRE -> null;
            default -> VENDRE;
        };
    }
}
