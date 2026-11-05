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
    KG870("kg870", 870, false),
    FIRE250("fire250", 250, false, 25),
    FIRE500("fire500", 500, false, 25),
    FIRE1000("fire1000", 1000, false, 25),
    CLUSTER250("cluster250", 250, false, 24),
    CLUSTER500("cluster500", 500, false, 24),
    CLUSTER1000("cluster1000", 1000, false, 24);

    public static final int ANCHOR_KG = 110;

    public final String id;
    /** TNT equivalent shown on the casing (kg). */
    public final int tntKg;
    /** Owns the legacy bay/item and compact entity registry IDs; not an ammo compatibility gate. */
    public final boolean bay;
    /** Special bombs are mass classes; they do not inherit the HE equivalent or HE blast scaling. */
    public final int massClassKg;
    public final byte rackKind;

    KgBombType(String id, int tntKg, boolean bay) {
        this(id, tntKg, bay, 23);
    }

    KgBombType(String id, int kg, boolean bay, int rackKind) {
        this.id = id; this.tntKg = rackKind == 23 ? kg : 0; this.bay = bay;
        this.massClassKg = kg; this.rackKind = (byte) rackKind;
    }

    public boolean fire() { return rackKind == 25; }
    public boolean cluster() { return rackKind == 24; }
    public double effectScale() { return Math.cbrt(massClassKg / 500.0); }
    /** Clearance for the 1000-class canister's 0.67-block tail radius in the full-size bay. */
    public double bayLift() { return this == CLUSTER1000 ? .04 : 0; }

    /** Blast power for BombexplodeProcedure: the general bomb's 18 at 110KG, cube root of the equivalent above it. */
    @Override public String getSerializedName() { return id; }

    public float power() {
        if (fire()) return (float) (6.0 * effectScale());
        if (cluster()) return com.yourname.radaraddon.munitions.TaovHeBlast.CLUSTER_POWER;
        return (float) (com.yourname.radaraddon.munitions.TaovHeBlast.HEAVY_BOMB_POWER * Math.cbrt(tntKg / (double) ANCHOR_KG));
    }
}
