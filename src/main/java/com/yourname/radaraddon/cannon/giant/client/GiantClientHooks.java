package com.yourname.radaraddon.cannon.giant.client;

import com.yourname.radaraddon.cannon.giant.GiantCasingBlockEntity;
import com.yourname.radaraddon.cannon.giant.GiantColumn;
import com.yourname.radaraddon.cannon.giant.GiantFrame;
import com.yourname.radaraddon.cannon.giant.GiantLayout;
import com.yourname.radaraddon.cannon.giant.GiantMaster;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import rbasamoyai.createbigcannons.effects.particles.explosions.CannonBlastWaveEffectParticleData;
import rbasamoyai.createbigcannons.effects.particles.smoke.CannonSmokeParticleData;
import rbasamoyai.createbigcannons.effects.particles.smoke.DebrisSmokeParticleData;
import rbasamoyai.createbigcannons.index.CBCSoundEvents;

import java.util.Iterator;

/**
 * ROT-2b client effects per round, CBC particle types only (user 11-17: no vanilla particles; CBC's BigCannonPlumeParticle and
 * QuickFiringBreechSmokeParticle spawn vanilla ones, so their emission is copied instead, as in the approved showcase):
 * the blast wave (screen shake + CBC's big-cannon firing sound), a plume of CBC cannon smoke out of the muzzle along the bore
 * for 0.3 s, CBC debris smoke on the ground under the muzzle, a breech puff out of the loader's bottom every other round.
 * The flying round is CBCMS's own entity (its own trail). Top-level class (client tick).
 */
public final class GiantClientHooks {
    static final int PLUME_TICKS = 6;

    private GiantClientHooks() {}

    public static void tick(Level level, BlockPos pos, GiantCasingBlockEntity be) {
        GiantLayout lay = be.layout();
        if (lay == null || be.recentShots.isEmpty()) return;
        GiantFrame f = lay.frame(pos);
        Vec3 fwd = f.forwardVec(), right = new Vec3(f.right().getStepX(), 0, f.right().getStepZ());
        long now = level.getGameTime();
        int fire = lay.feedDeg() + 180;
        for (Iterator<long[]> it = be.recentShots.iterator(); it.hasNext(); ) {
            long[] s = it.next();
            long age = now - s[0];
            GiantColumn col = column(lay, (int) s[1]);
            if (age > PLUME_TICKS || col == null) {
                it.remove();
                continue;
            }
            Vec3 m = GiantMaster.muzzle(f, col, fire);
            long seed = s[0] * 31 + s[1];
            if (age == 0) {
                level.addParticle(new CannonBlastWaveEffectParticleData(10.0, BuiltInRegistries.SOUND_EVENT.wrapAsHolder(CBCSoundEvents.FIRE_BIG_CANNON.getMainEvent()),
                        SoundSource.BLOCKS, 12f, 1f, 2f, 5f), true, m.x, m.y, m.z, 0, 0, 0);
                Double ground = ground(level, m);
                if (ground != null)
                    for (int i = 0; i < 3; i++) {
                        double h1 = hash(seed + i), h2 = hash(seed + i + 7);
                        Vec3 p = m.add(right.scale((h1 - .5) * 2.0)).add(fwd.scale(0.8 + h2 * 2.5));
                        level.addParticle(new DebrisSmokeParticleData(1.6f), true, p.x, ground, p.z,
                                (h1 - .5) * .08 * right.x + fwd.x * .06 * h2, .06 + .05 * h2, (h1 - .5) * .08 * right.z + fwd.z * .06 * h2);
                    }
                if (be.recentShots.size() % 2 == 0) {
                    Vec3 b = f.point(0, -1.4, 1.0);
                    level.addParticle(new CannonSmokeParticleData(1.0f, 0.35f, 30, 0.9f), true, b.x, b.y, b.z,
                            (hash(seed) - .5) * .06, -.04, (hash(seed + 3) - .5) * .06);
                }
            }
            double prog = age / (double) PLUME_TICKS;
            for (int i = 0; i < 3; i++) {
                long k = seed * 101 + age * 7 + i;
                double sp = 0.8 + 0.3 * prog + 0.25 * hash(k), side = 0.16;
                double dx = (hash(k + 1) - hash(k + 2)) * side, dy = (hash(k + 3) - hash(k + 4)) * side;
                int life = 30 + (int) (hash(k + 5) * 10) + (int) Math.ceil(10 * prog);
                Vec3 v = fwd.scale(sp).add(right.scale(dx)).add(0, dy, 0);
                Vec3 p = m.add(fwd.scale(0.3));
                level.addParticle(new CannonSmokeParticleData(3.5f, 0.55f, life, 0.95f), true, p.x, p.y, p.z, v.x, v.y, v.z);
            }
        }
    }

    static GiantColumn column(GiantLayout lay, int slot) {
        for (GiantColumn c : lay.columns) if (c.slot() == slot) return c;
        return null;
    }

    /** Top of the first solid block within 6 below the muzzle, or null (no debris over water / a drop). */
    static Double ground(Level level, Vec3 m) {
        BlockPos p = BlockPos.containing(m);
        for (int i = 1; i <= 6; i++) {
            BlockPos q = p.below(i);
            if (!level.getBlockState(q).getCollisionShape(level, q).isEmpty()) return q.getY() + 1.05;
        }
        return null;
    }

    static double hash(long n) {
        long x = n * 0x9E3779B97F4A7C15L;
        x ^= x >>> 31;
        x *= 0xBF58476D1CE4E5B9L;
        x ^= x >>> 27;
        return (x >>> 11) / (double) (1L << 53);
    }
}
