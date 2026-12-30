package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.sfx.hit.*;
import net.minecraft.world.phys.Vec3;
import static com.yourname.radaraddon.cannon.seat.CannonAudioPacket.*;

/** Only a charged payload can schedule blast feedback. Surface feedback is independent. */
public final class CannonImpact {
    private CannonImpact() {}

    public enum Burst {
        NONE, CONTACT, INTERNAL, AIR;

        public boolean explosionFlash() { return this != NONE; }
        public boolean explosionSfx() { return this != NONE; }
    }

    public static Burst burst(CannonAmmo ammo, boolean delayed, boolean proximity) {
        return switch (ammo) {
            case APDS, API -> Burst.NONE;
            case APHE -> delayed ? Burst.INTERNAL : Burst.NONE;
            case VT -> proximity ? Burst.AIR : Burst.CONTACT;
            case HEI -> Burst.CONTACT;
        };
    }

    public static HitSfxCaliber caliber(int mm) {
        return mm < 20 ? HitSfxCaliber.SMALL : mm <= 40 ? HitSfxCaliber.MEDIUM : HitSfxCaliber.LARGE;
    }

    /** A shallow angle alone never authorizes ricochet feedback. */
    public static HitSfxKind contact(CannonAmmo ammo, HitSfxMaterial material, boolean opened, double incidence) {
        return HitSfxRules.kind(opened ? HitSfxOutcome.PENETRATE : HitSfxOutcome.STOP, material);
    }

    static final int MAX_BOUNCES = 2;
    static final int MAX_PENETRATIONS = 3;
    private static final double BASE_BOUNCE = .33, MIN_SPEED = 1;

    static double deflection(CannonAmmo ammo) {
        return switch (ammo) {
            case API, APDS, APHE -> .70;
            case HEI, VT -> 0;
        };
    }

    /** Mirrors the armor preview's normal momentum, overmatch and deflection rules. */
    static double bounceChance(AircraftCannonProfile gun, CannonAmmo ammo, double speed,
                               double incidence, double hardness, double toughness) {
        double threshold = deflection(ammo);
        if (threshold == 0 || !(incidence >= 0 && incidence <= threshold) || !(speed > MIN_SPEED)
                || !Double.isFinite(hardness) || !Double.isFinite(toughness) || hardness < 0) return 0;
        double mass = gun.caliberMm < 20 ? .5 : 2;
        double penetration = gun.penetration(ammo);
        double momentum = mass * speed * incidence * (1 + .1 * Math.max(0, speed - 1));
        if (mass * penetration > toughness || toughness - momentum < .01) return 0;
        double bonus = Math.min(1.6, Math.max(0, 1 - (hardness - penetration)));
        return Math.min(1, Math.max(BASE_BOUNCE, 1 - incidence / threshold) * bonus);
    }

    /** Normal points out of the plate. Lateral scatter cannot rotate the new ray back into it. */
    static Vec3 rebound(Vec3 incoming, Vec3 normal, double chance, double roll, double retain, double jitter) {
        if (!(roll < chance)) return null;
        double speed = incoming.length() * retain;
        if (!(speed >= MIN_SPEED)) return null;
        Vec3 mirror = incoming.subtract(normal.scale(2 * incoming.dot(normal)));
        return mirror.add(normal.cross(incoming).scale(jitter * .004)).normalize().scale(speed);
    }

    public static int cue(HitSfxKind kind, HitSfxMaterial material) {
        return switch (kind) {
            case RICOCHET -> SKIP;
            case NONPEN -> STOPPED;
            case PENETRATE -> IMPACT;
            case SURFACE -> IMPACT + material.ordinal();
            case FLYBY_SUB -> PASS_SUB;
            case FLYBY_SUPER -> PASS_SUPER;
        };
    }

    public static HitSfxKind kind(int cue) {
        return switch (cue) {
            case PASS_SUB -> HitSfxKind.FLYBY_SUB;
            case PASS_SUPER -> HitSfxKind.FLYBY_SUPER;
            case SKIP -> HitSfxKind.RICOCHET;
            case STOPPED -> HitSfxKind.NONPEN;
            case IMPACT -> HitSfxKind.PENETRATE;
            default -> HitSfxKind.SURFACE;
        };
    }

    public static String event(int cue, int mm, HitSfxLayer layer) {
        if (layer == HitSfxLayer.NONE) return null;
        return switch (cue) {
            case BLAST -> BlastProfile.of(mm).event;
            case INTERNAL -> "cannon_mix.internal." + layer.id();
            case AIRBURST -> "cannon_mix.airburst." + layer.id();
            case IGNITE -> mm == 12 ? "cannon_mix.kinetic.127" : "cannon_mix.ignite";
            default -> HitSfxRules.eventName(kind(cue), caliber(mm),
                    cue >= IMPACT && cue < STOPPED ? HitSfxMaterial.byId(cue-IMPACT) : HitSfxMaterial.STEEL, layer);
        };
    }
}
