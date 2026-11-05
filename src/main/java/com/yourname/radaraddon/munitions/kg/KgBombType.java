package com.yourname.radaraddon.munitions.kg;

/**
 * ART-INT-1 (docs/ai/tasks/2026-11-04-art-int1.md): original free-fall bombs labelled by their TNT equivalent.
 *
 * <p>User 11-04 ("以航空炸弹 18 为锚"): 110KG is the bread general bomb (kind 23, {@code TaovHeBlast.HEAVY_BOMB_POWER} 18).
 * Heavier marks scale by the cube root of the equivalent from that anchor, {@code power = 18 * cbrt(kg / 110)}:
 * 240 -> 23.4, 540 -> 30.6, 870 -> 35.9 (below the single-event cap 40).
 * ART-INT-2 (docs/ai/tasks/2026-11-05-art-int2.md) appends the three heavier marks with their art (heavy_1/2/3). They are
 * full-size rounds (4.05 / 4.70 / 5.20 blocks). The original kg110 bay ID now represents a large universal six-round bay.
 * Append only: ordinals and ids are registry names.
 */
public enum KgBombType implements net.minecraft.util.StringRepresentable {
    KG110("kg110", 110, true),
    KG240("kg240", 240, false),
    KG540("kg540", 540, false),
    KG870("kg870", 870, false);

    public static final int ANCHOR_KG = 110;

    public final String id;
    /** TNT equivalent shown on the casing (kg). */
    public final int tntKg;
    /** Owns the legacy bay/item and compact entity registry IDs; not an ammo compatibility gate. */
    public final boolean bay;

    KgBombType(String id, int tntKg, boolean bay) {
        this.id = id; this.tntKg = tntKg; this.bay = bay;
    }

    /** Blast power for BombexplodeProcedure: the general bomb's 18 at 110KG, cube root of the equivalent above it. */
    @Override public String getSerializedName() { return id; }

    public float power() {
        return (float) (com.yourname.radaraddon.munitions.TaovHeBlast.HEAVY_BOMB_POWER * Math.cbrt(tntKg / (double) ANCHOR_KG));
    }
}
