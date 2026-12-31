package fr.hideoutguide;

/** Vue d'une petite carte dans une page : clic enfoncé pour la déplacer, molette pour zoomer vers la souris. */
final class Pan {
    private double x, z, scale = 1, widest = 1;
    private boolean held;

    void look(double atX, double atZ, double at) {
        x = atX;
        z = atZ;
        scale = widest = at;
    }

    void apply(MapTexture map, int w, int h) {
        int[] b = GuideMap.atlas.bounds();
        if (b != null) {
            x = Math.clamp(x, b[0], b[2]);
            z = Math.clamp(z, b[1], b[3]);
            widest = Math.max(widest, Math.max((b[2] - b[0]) / (double) Math.max(1, w), (b[3] - b[1]) / (double) Math.max(1, h)));
        }
        map.update(GuideMap.atlas, w, h, x, z, scale);
    }

    boolean press(int button, boolean inside) {
        held = button == Ui.LEFT && inside;
        return held;
    }

    void release() {
        held = false;
    }

    boolean drag(double dx, double dy) {
        if (!held) return false;
        x -= dx * scale;
        z -= dy * scale;
        return true;
    }

    /** px et py : souris par rapport au coin de la carte. */
    void zoom(MapTexture map, double px, double py, double wheel) {
        double next = Math.clamp(scale * Math.pow(1.35, -Math.signum(wheel)), 0.05, widest), atX = map.blockX(px), atZ = map.blockZ(py);
        x = atX + (x - atX) * next / scale;
        z = atZ + (z - atZ) * next / scale;
        scale = next;
    }
}
