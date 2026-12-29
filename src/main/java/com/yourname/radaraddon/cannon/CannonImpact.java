package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.sfx.hit.*;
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

    /** A grazing skip is a surface response on an intact plate, never a second damaging projectile. */
    public static HitSfxKind contact(CannonAmmo ammo, HitSfxMaterial material, boolean opened, double incidence) {
        boolean grazed = (ammo == CannonAmmo.APDS || ammo == CannonAmmo.API) && Math.abs(incidence)<.25;
        return HitSfxRules.kind(opened ? HitSfxOutcome.PENETRATE : grazed ? HitSfxOutcome.BOUNCE : HitSfxOutcome.STOP, material);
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
            case BLAST -> "cannon_mix.blast." + (mm < 40 ? "light" : mm == 40 ? "medium" : "heavy") + "." + layer.id();
            case INTERNAL -> "cannon_mix.internal." + layer.id();
            case AIRBURST -> "cannon_mix.airburst." + layer.id();
            case IGNITE -> "cannon_mix.ignite";
            default -> HitSfxRules.eventName(kind(cue), caliber(mm),
                    cue >= IMPACT && cue < STOPPED ? HitSfxMaterial.byId(cue-IMPACT) : HitSfxMaterial.STEEL, layer);
        };
    }
}
