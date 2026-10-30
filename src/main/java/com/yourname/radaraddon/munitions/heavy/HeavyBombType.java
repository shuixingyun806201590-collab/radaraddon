package com.yourname.radaraddon.munitions.heavy;

/**
 * FAB-3000 / FAB-9000 / GBU-57 (GPT art 2026-10-25, user: "the earth penetrator's flow, scaled up").
 *
 * <p>Scaling: blast effects follow the cube root of the explosive fill against the mod's earth penetrator (GBU-28 class,
 * BLU-113 fill ~306 kg, power 32, 7 iron layers, 140 damage within 28 m). {@code scale = cbrt(fill / 306)}; power,
 * crater radius, entity damage and radius all grow by it. One destruction event is capped at power 40, so the rest of the
 * crater comes from a ring of child blasts: the crater radius is about p/3 on stone (DestructionMath calibration), the
 * ring sits at {@code d = scale*32/3 - ringPower/3} and has enough blasts that neighbours overlap.
 *
 * <p>Masses and fills are the public figures (FAB-3000 M54 3067/1387 kg, FAB-9000 M54 9407/4297 kg, GBU-57A/B
 * 13608/2404 kg). Rack geometry ({@code rackMid}, {@code rackHeight}) is from each model's mount.json.
 */
public enum HeavyBombType {
    FAB3000("fab3000", 3067, 1387, 3.3, -0.1815, 0.457122, 2.0F, 4, 32.0F, false),
    FAB9000("fab9000", 9407, 4297, 5.05, -0.27775, 0.731742, 3.0F, 6, 40.0F, false),
    GBU57("gbu57", 13608, 2404, 6.2484, -0.535, 0.447363, 14.0F, 5, 36.0F, true),
    // Append only: the first three ordinals are existing saved/synced types.
    FAB3000_UMPK("fab3000_umpk", FAB3000, 180),
    FAB9000_UMPK("fab9000_umpk", FAB9000, 400);

    /** BLU-113 (GBU-28) fill, the mod's earth penetrator reference. */
    public static final double PENETRATOR_FILL_KG = 306;
    public static final float PENETRATOR_POWER = 32.0F;
    public static final float PENETRATOR_DAMAGE = 140.0F;
    public static final double PENETRATOR_RADIUS = 28.0;

    public final String id;
    public final int massKg, fillKg;
    public final double lengthM;
    /** Rack geometry from mount.json: art-axis offset of the rack centre and the bomb axis below the rack pivot. */
    public final double rackMid, rackHeight;
    /** Iron-layer budget for EarthPenetratorOps (penetrator 7). FABs are general purpose: they stop early. */
    public final float ironLayers;
    public final int ringCount;
    public final float ringPower;
    /** Laser/MITL guided like the earth penetrator (GBU-57); FABs fall free. */
    public final boolean guided;

    HeavyBombType(String id, int massKg, int fillKg, double lengthM, double rackMid, double rackHeight, float ironLayers,
                  int ringCount, float ringPower, boolean guided) {
        this.id = id; this.massKg = massKg; this.fillKg = fillKg; this.lengthM = lengthM;
        this.rackMid = rackMid; this.rackHeight = rackHeight; this.ironLayers = ironLayers;
        this.ringCount = ringCount; this.ringPower = ringPower; this.guided = guided;
    }

    HeavyBombType(String id, HeavyBombType base, int kitMassKg) {
        this(id, base.massKg + kitMassKg, base.fillKg, base.lengthM, base.rackMid, base.rackHeight,
                base.ironLayers, base.ringCount, base.ringPower, false);
    }

    /** GPS-only wing kit; distinct from the legacy laser/MITL tail guidance flag. */
    public boolean glide() { return this == FAB3000_UMPK || this == FAB9000_UMPK; }

    public double scale() { return Math.cbrt(fillKg / PENETRATOR_FILL_KG); }
    /** Scaled power: AI mass debit and ship impulse use it in full; the central crater is capped at 40. */
    public float power() { return (float) (PENETRATOR_POWER * scale()); }
    public float entityDamage() { return (float) (PENETRATOR_DAMAGE * scale()); }
    public double entityRadius() { return PENETRATOR_RADIUS * scale(); }
    /** Ring radius so the ring craters reach the scaled crater edge (crater ~ p/3 blocks on stone). */
    public double ringDistance() { return Math.max(0, (PENETRATOR_POWER * scale() - ringPower) / 3.0); }

    public static HeavyBombType byOrdinal(int i) {
        HeavyBombType[] v = values();
        return i >= 0 && i < v.length ? v[i] : FAB3000;
    }
}
