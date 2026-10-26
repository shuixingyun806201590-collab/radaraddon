package com.yourname.radaraddon.munition;

import com.yourname.radaraddon.bread.entity.BombtansheEntity;
import com.yourname.radaraddon.bread.entity.ClusterbombtansheEntity;
import com.yourname.radaraddon.bread.entity.EarthpenetratorbombtansheEntity;
import com.yourname.radaraddon.bread.entity.FireBombtansheEntity;
import com.yourname.radaraddon.bread.entity.GasbombtansheEntity;
import com.yourname.radaraddon.bread.entity.HighresistancebombtansheEntity;
import com.yourname.radaraddon.bread.entity.Jdam1tansheEntity;
import com.yourname.radaraddon.bread.entity.Jdam2TansheEntity;
import com.yourname.radaraddon.bread.entity.Littlebomb2Entity;
import com.yourname.radaraddon.bread.entity.LittlebombEntity;
import com.yourname.radaraddon.bread.entity.MediumBombtansheEntity;
import com.yourname.radaraddon.bread.entity.NuclearbombtansheEntity;
import com.yourname.radaraddon.minefield.MineDispenserTansheEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.Vec3;

/**
 * Bomb flight on {@link BombBallistics} instead of the vanilla arrow's (user 10-23: all bombs, by drag class). Each bomb
 * entity calls {@link #before} first in its tick and {@link #after} right after super.tick(). Server only; the client
 * draws the server track (MunitionSmoothing). Bombs adopted by the munition runtime keep its flight model (their tick
 * returns before these calls). The glide bomb (wings, own glide) and the PBK bomb (own flight) are not on this.
 * Top-level class (tick path).
 */
public final class BombAero {
    static final String ON = "radaraddon_aero_on", VX = "radaraddon_aero_vx", VY = "radaraddon_aero_vy", VZ = "radaraddon_aero_vz",
            SX = "radaraddon_aero_sx", SY = "radaraddon_aero_sy", SZ = "radaraddon_aero_sz";
    /** Vanilla AbstractArrow air factor and gravity, as the floats it uses. */
    static final double VANILLA_INERTIA = 0.99F, VANILLA_GRAVITY = 0.05F;
    private static final double[] A = new double[3], B = new double[3], C = new double[3];

    private BombAero() {}

    /** Drag class of a bomb on this flight model; null for anything else. */
    public static BombDrag drag(Entity e) {
        if (e instanceof Jdam1tansheEntity || e instanceof Jdam2TansheEntity || e instanceof EarthpenetratorbombtansheEntity
                || e instanceof NuclearbombtansheEntity
                || e instanceof com.yourname.radaraddon.munitions.heavy.HeavyBombEntity) return BombDrag.LOW; // HB-2: was missing (no drag at all)
        if (e instanceof HighresistancebombtansheEntity) return BombDrag.HIGH;
        if (e instanceof BombtansheEntity || e instanceof MediumBombtansheEntity || e instanceof LittlebombEntity
                || e instanceof Littlebomb2Entity || e instanceof ClusterbombtansheEntity || e instanceof FireBombtansheEntity
                || e instanceof GasbombtansheEntity || e instanceof MineDispenserTansheEntity) return BombDrag.NORMAL;
        return null;
    }

    /** Tail-kit guided: their guidance writes a velocity, which becomes a fin-limited turn. */
    public static boolean guided(Entity e) {
        return e instanceof Jdam1tansheEntity || e instanceof Jdam2TansheEntity || e instanceof EarthpenetratorbombtansheEntity
                || e instanceof com.yourname.radaraddon.munitions.heavy.HeavyBombEntity h && h.kind().guided; // GBU-57
    }

    /**
     * First thing in the bomb's tick. A guided bomb's guidance ran after last tick's flight step and wrote the velocity
     * it wants: turn the flown velocity toward it as far as the fins allow, at the flown speed. Remembers the velocity this
     * tick moves by.
     */
    public static void before(AbstractArrow a) {
        if (a.level().isClientSide()) return;
        BombDrag k = drag(a);
        if (k == null) return;
        CompoundTag n = a.getPersistentData();
        Vec3 v = a.getDeltaMovement();
        if (n.getBoolean(ON) && guided(a)) {
            A[0] = n.getDouble(VX); A[1] = n.getDouble(VY); A[2] = n.getDouble(VZ);
            B[0] = v.x; B[1] = v.y; B[2] = v.z;
            if (Math.abs(A[0] - B[0]) + Math.abs(A[1] - B[1]) + Math.abs(A[2] - B[2]) > 1e-9) {
                BombBallistics.steer(A, B, a.getY(), k.k0, C);
                v = new Vec3(C[0], C[1], C[2]);
                a.setDeltaMovement(v);
            }
        }
        n.putDouble(SX, v.x); n.putDouble(SY, v.y); n.putDouble(SZ, v.z);
    }

    /**
     * Right after super.tick(). When the arrow tick only applied its air factor and gravity (free flight: no hit, not in
     * water, not stuck), the velocity is replaced by one {@link BombBallistics#step} from the velocity it moved by.
     * Anything else (a hit, water, a penetrator slowing in rock, launch no-clip gravity) is left as the tick made it.
     */
    public static void after(AbstractArrow a, boolean inGround) {
        if (a.level().isClientSide()) return;
        BombDrag k = drag(a);
        if (k == null) return;
        CompoundTag n = a.getPersistentData();
        if (!n.contains(SX) || inGround || a.isRemoved() || a.isInWater()) { n.putBoolean(ON, false); return; }
        double sx = n.getDouble(SX), sy = n.getDouble(SY), sz = n.getDouble(SZ);
        Vec3 v = a.getDeltaMovement();
        double ex = sx * VANILLA_INERTIA, ey = sy * VANILLA_INERTIA, ez = sz * VANILLA_INERTIA;
        boolean plain = near(v.x, ex) && near(v.z, ez) && (near(v.y, ey - VANILLA_GRAVITY) || near(v.y, ey));
        if (!plain) { n.putBoolean(ON, false); return; }
        A[0] = sx; A[1] = sy; A[2] = sz;
        BombBallistics.step(A, a.getY(), k.k0);
        a.setDeltaMovement(A[0], A[1], A[2]);
        n.putBoolean(ON, true);
        n.putDouble(VX, A[0]); n.putDouble(VY, A[1]); n.putDouble(VZ, A[2]);
    }

    private static boolean near(double a, double b) { return Math.abs(a - b) < 1e-7; }
}
