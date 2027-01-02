package com.yourname.radaraddon.rcws;

import java.util.UUID;

/** One in-flight round. Position and velocity use the ballistics vector type. */
public final class RcwsRound {
    public static final byte CANNON = 0;
    public static final byte MG = 1;

    public static final byte DUAL_MG = 2, DUAL_GL = 3;

    // Four contiguous codes carry the fired barrel even if the observer joined mid-cycle.
    public static final byte QUAD_FIRST = 4;
    public static boolean quad(byte weapon) { return weapon >= QUAD_FIRST && weapon < QUAD_FIRST + 4; }
    public static boolean grenade(byte weapon) { return weapon == DUAL_GL || quad(weapon); }

    public static boolean dual(byte weapon) {
        return weapon == DUAL_MG || grenade(weapon);
    }

    public final int id;
    public final UUID receiptId = UUID.randomUUID();
    public long learnShot;
    public final byte weapon;
    public final String dim;
    public RcwsBallistics.Vec3d pos;
    public RcwsBallistics.Vec3d velMps;
    public int age;
    public final boolean prox;
    public final long ownShip;
    public final UUID owner;
    public final long stationKey;
    public final RcwsStationKey sourceKey;
    public double traveled;
    public boolean inBand;
    public double best = 99.0;

    public RcwsRound(int id, byte weapon, String dim, RcwsBallistics.Vec3d pos, RcwsBallistics.Vec3d velMps,
                     boolean prox, long ownShip, UUID owner) {
        this(id, weapon, dim, pos, velMps, prox, ownShip, owner, 0L);
    }

    public RcwsRound(int id, byte weapon, String dim, RcwsBallistics.Vec3d pos, RcwsBallistics.Vec3d velMps,
                     boolean prox, long ownShip, UUID owner, long stationKey) {
        this(id,weapon,dim,pos,velMps,prox,ownShip,owner,new RcwsStationKey(null,stationKey));
    }

    public RcwsRound(int id, byte weapon, String dim, RcwsBallistics.Vec3d pos, RcwsBallistics.Vec3d velMps,
                     boolean prox, long ownShip, UUID owner, RcwsStationKey sourceKey) {
        this.id = id;
        this.weapon = weapon;
        this.dim = dim;
        this.pos = pos;
        this.velMps = velMps;
        this.prox = prox;
        this.ownShip = ownShip;
        this.owner = owner;
        this.sourceKey = java.util.Objects.requireNonNull(sourceKey);
        this.stationKey = sourceKey.position(); // Preserve the legacy long field for existing readers.
    }

    public RcwsBallistics.Spec spec() {
        return spec(weapon);
    }

    public static RcwsBallistics.Spec spec(byte weapon) {
        if (quad(weapon)) return RcwsBallistics.QUAD_GL;
        if (weapon == DUAL_MG) return RcwsBallistics.DUAL_MG;
        if (weapon == DUAL_GL) return RcwsBallistics.DUAL_GL;
        return weapon == MG ? RcwsBallistics.MG : RcwsBallistics.CANNON;
    }
}
