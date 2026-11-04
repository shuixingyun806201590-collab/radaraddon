package com.yourname.radaraddon.munitions.kg;

/**
 * ART-INT-1 (docs/ai/tasks/2026-11-04-art-int1.md): original free-fall bombs labelled by their TNT equivalent.
 *
 * <p>User 11-04 ("以航空炸弹 18 为锚"): 110KG is the bread general bomb (kind 23, {@code TaovHeBlast.HEAVY_BOMB_POWER} 18).
 * Heavier marks scale by the cube root of the equivalent from that anchor, {@code power = 18 * cbrt(kg / 110)}:
 * 240 -> 23.4, 540 -> 30.6, 870 -> 35.9 (below the single-event cap 40). They are appended once their art lands.
 * Append only: ordinals and ids are registry names.
 */
public enum KgBombType {
    KG110("kg110", 110, true);

    public static final int ANCHOR_KG = 110;

    public final String id;
    /** TNT equivalent shown on the casing (kg). */
    public final int tntKg;
    /** Has the six-round compact bay (only the 110KG art has one). */
    public final boolean bay;

    KgBombType(String id, int tntKg, boolean bay) {
        this.id = id; this.tntKg = tntKg; this.bay = bay;
    }

    /** Blast power for BombexplodeProcedure: the general bomb's 18 at 110KG, cube root of the equivalent above it. */
    public float power() {
        return (float) (com.yourname.radaraddon.munitions.TaovHeBlast.HEAVY_BOMB_POWER * Math.cbrt(tntKg / (double) ANCHOR_KG));
    }
}
