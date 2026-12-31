package fr.hideoutguide;

import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Journal du raid en cours : fouilles, loot, dégâts, kills et trajet, avec l'heure et l'endroit. */
public final class Run {
    private static final Logger LOG = LoggerFactory.getLogger("hideoutguide");
    static final String CHEST = "fouille", BODY = "corps", LOOT = "loot", HURT = "subi", HIT = "inflige", KILL = "kill", EXIT = "sortie", LOST = "perdu";

    public static final class Moment {
        /** Secondes depuis le début du raid. */
        public int s;
        public String type = "", texte = "";
        /** Points de vie, pour les dégâts. */
        public float n;
        public int x, y, z;
        /** Contenu vu dans un coffre, puis ce que le joueur a pris. */
        public Map<String, Integer> contenu, pris;
        /** Créature concernée et décor fouillé, pour leur image. */
        public String mob, modele;
        /** Entité du corps, pour ne pas compter deux fois le même. */
        transient int corps;
    }

    /** Créature attaquée. Le serveur n'envoie ni sa vie ni sa mort : elle est tuée quand son modèle disparaît juste après une attaque. */
    private static final class Prey {
        Mobs.Seen seen;
        long at, gone;
        int s;
        Moment kill;
    }

    private static final Map<Integer, Prey> preys = new HashMap<>();

    /** Créature touchée par le joueur, suivie jusqu'à sa mort ou 3 secondes après le dernier coup. */
    private static final class Target {
        LivingEntity entity;
        float health;
        long at;
        Moment moment;
    }

    private static final Map<Integer, Target> targets = new HashMap<>();
    private static List<Moment> moments = new ArrayList<>();
    private static StringBuilder trail = new StringBuilder();
    private static long start, causeAt;
    private static String cause = "";
    private static float health = -1;
    private static int ticks, logged, lastX, lastZ;

    private Run() {}

    static void begin(long at) {
        start = at;
        moments = new ArrayList<>();
        trail = new StringBuilder();
        targets.clear();
        preys.clear();
        health = -1;
        ticks = logged = 0;
    }

    /** Dernière ligne du journal ; le joueur est peut-être déjà dans un autre monde. */
    static void end(String type, String text) {
        Moment m = new Moment();
        m.s = (int) ((System.currentTimeMillis() - start) / 1000);
        m.type = type;
        m.texte = text;
        m.x = lastX;
        m.z = lastZ;
        moments.add(m);
    }

    static Moment add(Minecraft mc, String type, String text) {
        Moment m = new Moment();
        m.s = (int) ((System.currentTimeMillis() - start) / 1000);
        m.type = type;
        m.texte = text;
        m.x = mc.player.getBlockX();
        m.y = mc.player.getBlockY();
        m.z = mc.player.getBlockZ();
        moments.add(m);
        return m;
    }

    /** Écrit le journal dans le bilan. */
    static void finish(Quests.Raid r) {
        r.moments = moments;
        r.trajet = trail.toString();
        r.sorties = new java.util.TreeMap<>(Exits.found());
    }

    public static void damaged(ClientboundDamageEventPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || !RaidLog.running()) return;
        Entity hurt = mc.level.getEntity(packet.entityId());
        DamageSource source = packet.getSource(mc.level);
        Entity by = source.getEntity();
        // Le serveur a ses propres armes : ces lignes permettent de vérifier ce qu'il envoie.
        if (logged++ < 30) LOG.info("Coup : {} <- {} ({})", hurt == null ? null : name(hurt), by == null ? null : name(by), source.type().msgId());
        if (hurt == mc.player) {
            cause = by == null || by == mc.player ? kind(source.type().msgId()) : name(by);
            // Le serveur annonce « mob » sans dire lequel : c'est la créature la plus proche.
            causeMob = "";
            if (by == null && source.type().msgId().startsWith("mob")) {
                Mobs.Seen mob = Mobs.seen(mc, mc.player.position(), 8);
                if (mob != null) {
                    cause = Mobs.title(mob.id());
                    causeMob = mob.id();
                }
            }
            causeAt = System.currentTimeMillis();
        } else if (by == mc.player && hurt instanceof LivingEntity e) {
            Target t = targets.computeIfAbsent(e.getId(), k -> {
                Target n = new Target();
                n.entity = e;
                n.health = e.getHealth();
                return n;
            });
            t.at = System.currentTimeMillis();
        }
    }

    private static String causeMob = "";

    /** Le joueur attaque ou tire : retient la créature visée. */
    public static void attacked(Minecraft mc, boolean melee) {
        if (mc.player == null || mc.level == null || !RaidLog.running()) return;
        Mobs.Seen s = Mobs.aimed(mc, melee);
        if (s == null) return;
        Prey p = preys.computeIfAbsent(s.root(), k -> new Prey());
        p.seen = s;
        p.at = System.currentTimeMillis();
        p.s = (int) ((p.at - start) / 1000);
    }

    private static void hunt(Minecraft mc) {
        if (ticks % 3 == 0 && mc.gui.screen() == null && (mc.options.keyAttack.isDown() || mc.options.keyUse.isDown())) attacked(mc, mc.options.keyAttack.isDown());
        if (preys.isEmpty()) return;
        long now = System.currentTimeMillis();
        for (Prey p : List.copyOf(preys.values())) {
            Entity e = mc.level.getEntity(p.seen.root());
            if (e != null && !e.isRemoved()) {
                // Un hôte qui agrippe le joueur est caché un moment, puis revient : il n'était pas mort.
                if (p.gone > 0 && p.kill != null) {
                    Moment wrong = p.kill;
                    moments.remove(wrong);
                    preys.values().forEach(o -> { if (o.kill == wrong) o.kill = null; });
                }
                p.gone = 0;
                p.seen = new Mobs.Seen(p.seen.id(), p.seen.root(), e.position());
            } else if (p.gone == 0) {
                p.gone = now;
            } else if (p.kill == null && now - p.gone > 1500 && now - p.gone < 3000 && p.gone - p.at < 4000 && p.seen.at().distanceTo(mc.player.position()) < 80) {
                kill(mc, p);
            }
        }
    }

    private static void kill(Minecraft mc, Prey p) {
        Moment m = add(mc, KILL, Mobs.title(p.seen.id()));
        m.s = p.s;
        m.mob = p.seen.id();
        m.x = (int) Math.floor(p.seen.at().x);
        m.y = (int) Math.floor(p.seen.at().y);
        m.z = (int) Math.floor(p.seen.at().z);
        p.kill = m;
        // Le corps est dessiné avec de nouveaux morceaux : les frapper ne compte pas un deuxième mort.
        for (Mobs.Seen s : Mobs.around(mc, p.seen.at(), 3).values()) {
            if (!s.id().equals(p.seen.id()) || preys.containsKey(s.root())) continue;
            Prey body = new Prey();
            body.seen = s;
            body.kill = m;
            preys.put(s.root(), body);
        }
        LOG.info("Tué : {} {} {} {}", m.texte, m.x, m.y, m.z);
    }

    /** Corps ouvert : renvoie sa ligne, la même s'il est rouvert. Un corps près d'une créature attaquée depuis peu est un mort du joueur. */
    static Moment body(Minecraft mc, String id, String name) {
        Mobs.Seen s = null;
        for (Mobs.Seen o : Mobs.around(mc, mc.player.position(), 5).values()) {
            if (o.id().equals(id) && (s == null || o.at().distanceTo(mc.player.position()) < s.at().distanceTo(mc.player.position()))) s = o;
        }
        var at = s == null ? mc.player.position() : s.at();
        for (Moment m : moments) {
            if (!m.type.equals(BODY) || !m.texte.equals(name)) continue;
            if (s != null && m.corps != 0 ? m.corps == s.root() : Math.hypot(m.x + 0.5 - at.x, m.z + 0.5 - at.z) < 2.5) return m;
        }
        long now = System.currentTimeMillis();
        boolean counted = moments.stream().anyMatch(m -> m.type.equals(KILL) && id.equals(m.mob) && Math.hypot(m.x + 0.5 - at.x, m.z + 0.5 - at.z) < 8);
        if (!counted && !id.isEmpty()) {
            for (Prey p : preys.values()) {
                Entity alive = mc.level.getEntity(p.seen.root());
                if (p.kill != null || p.at == 0 || !p.seen.id().equals(id) || now - p.at > 180_000 || p.seen.at().distanceTo(at) > 8 || alive != null && (s == null || p.seen.root() != s.root())) continue;
                kill(mc, p);
                break;
            }
        }
        Moment m = add(mc, BODY, name);
        m.mob = id.isEmpty() ? null : id;
        m.corps = s == null ? 0 : s.root();
        m.x = (int) Math.floor(at.x);
        m.y = (int) Math.floor(at.y);
        m.z = (int) Math.floor(at.z);
        return m;
    }

    /** Coffre rouvert pendant le même raid : la même ligne. */
    static Moment chest(Minecraft mc, String name, String model, int x, int y, int z) {
        for (Moment m : moments) if (m.type.equals(CHEST) && m.x == x && m.y == y && m.z == z && m.texte.equals(name)) return m;
        Moment m = add(mc, CHEST, name);
        m.modele = model;
        m.x = x;
        m.y = y;
        m.z = z;
        return m;
    }

    static void tick(Minecraft mc) {
        hunt(mc);
        if (ticks++ % 100 == 0) trail.append(trail.isEmpty() ? "" : ";").append(mc.player.getBlockX()).append(',').append(mc.player.getBlockZ());
        lastX = mc.player.getBlockX();
        lastZ = mc.player.getBlockZ();
        long now = System.currentTimeMillis();
        float h = Math.max(0, mc.player.getHealth()) + mc.player.getAbsorptionAmount();
        if (health >= 0 && health - h > 0.01f) hurt(mc, now - causeAt < 1000 ? cause : Lang.t("Effet (saignement…)", "Effect (bleeding…)"), health - h);
        health = h;
        targets.values().removeIf(t -> {
            float left = Math.max(0, t.entity.getHealth());
            boolean dead = t.entity.isDeadOrDying();
            // Une créature qui disparaît juste après un coup, tout près, est morte sans animation.
            boolean gone = t.entity.isRemoved() && now - t.at < 1000 && t.entity.distanceTo(mc.player) < 48;
            float lost = gone || dead ? t.health : t.health - left;
            if (lost > 0.01f || dead || gone) {
                if (t.moment == null) {
                    t.moment = add(mc, HIT, name(t.entity));
                    t.moment.x = t.entity.getBlockX();
                    t.moment.y = t.entity.getBlockY();
                    t.moment.z = t.entity.getBlockZ();
                }
                t.moment.n += Math.max(0, lost);
            }
            t.health = left;
            if (dead || gone) t.moment.type = KILL;
            return dead || t.entity.isRemoved() || now - t.at > 60_000;
        });
    }

    /** Les coups rapprochés d'un même adversaire ne font qu'une ligne. */
    private static void hurt(Minecraft mc, String by, float n) {
        for (int i = moments.size() - 1; i >= 0; i--) {
            Moment m = moments.get(i);
            if ((System.currentTimeMillis() - start) / 1000 - m.s > 10) break;
            if (m.type.equals(HURT) && m.texte.equals(by)) {
                m.n += n;
                return;
            }
        }
        Moment m = add(mc, HURT, by);
        m.n = n;
        if (by.equals(cause) && !causeMob.isEmpty()) m.mob = causeMob;
    }

    /** Items ramassés : rattachés à la fouille en cours si le joueur vient d'y prendre quelque chose. */
    static void looted(Minecraft mc, Map<String, Integer> items, Moment chest) {
        if (items.isEmpty()) return;
        Moment m = chest;
        if (m == null && !moments.isEmpty()) {
            Moment last = moments.getLast();
            if (last.type.equals(LOOT) && (System.currentTimeMillis() - start) / 1000 - last.s < 10) m = last;
        }
        if (m == null) m = add(mc, LOOT, Lang.t("Ramassé au sol", "Picked up"));
        if (m.pris == null) m.pris = new TreeMap<>();
        for (var e : items.entrySet()) m.pris.merge(e.getKey(), e.getValue(), Integer::sum);
    }

    /** Nom de la dernière créature tuée à moins de 5 blocs ; vide si aucune. */
    static String killedNear(int x, int y, int z) {
        for (Moment m : moments.reversed()) {
            if (m.type.equals(KILL) && Math.abs(m.x - x) <= 5 && Math.abs(m.y - y) <= 5 && Math.abs(m.z - z) <= 5) return m.texte;
        }
        return "";
    }

    static String name(Entity e) {
        // La créature visible est posée sur une entité invisible (« Slime ») : on prend le nom de la première.
        if (!(e instanceof net.minecraft.world.entity.player.Player) && !e.hasCustomName()) {
            String mob = Mobs.near(Minecraft.getInstance(), e.position(), 2.5);
            if (!mob.isEmpty()) return mob;
        }
        String s = e.getDisplayName().getString().replaceAll("§.|[\\p{Co}\\p{Cn}\\p{Cs}]", "").strip();
        return s.isEmpty() ? e.getType().getDescription().getString() : s;
    }

    private static String kind(String id) {
        return switch (id) {
            case "fall" -> Lang.t("Chute", "Fall");
            case "drown" -> Lang.t("Noyade", "Drowning");
            case "inFire", "onFire", "lava", "hotFloor", "campfire" -> Lang.t("Feu", "Fire");
            case "explosion", "explosion.player" -> "Explosion";
            case "starve" -> Lang.t("Faim", "Hunger");
            case "arrow", "thrown", "mobProjectile" -> Lang.t("Tir", "Shot");
            case "mob", "mob_attack" -> Lang.t("Un mob", "A mob");
            default -> Lang.t("Dégâts", "Damage");
        };
    }
}
