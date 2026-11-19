package com.yourname.radaraddon.compat.cbcms;

import com.cainiao1053.cbcmoreshells.munitions.dual_cannon.AbstractDualCannonProjectile;
import com.cainiao1053.cbcmoreshells.munitions.dual_cannon.DualCannonProjectileBlock;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Method;

/**
 * ROT-2b giant rotary cannon ammunition: CBCMS standard shells ({@code cbcmoreshells:normal_*}, dual-cannon projectile
 * blocks). The round is made the way its block makes it ({@code getProjectile(level, stack)}: keeps the fuze in the item's
 * BlockEntityTag), falling back to the block's entity type (as {@link CbcMsTankShot}), and flown by CBCMS at the shell's own
 * initial velocity. Only touch this class after {@code ModList.isLoaded("cbcmoreshells")}. Top-level class (tick path).
 */
public final class CbcMsGiantShell {
    /** Lifetime floor (ticks): the JSON default (40) plus what a CBCMS cannon adds (50). */
    static final int MIN_LIFE = 90;

    private CbcMsGiantShell() {}

    public static boolean isStandardShell(ItemStack stack) {
        return stack.getItem() instanceof BlockItem bi && bi.getBlock() instanceof DualCannonProjectileBlock<?>;
    }

    public static boolean fire(ServerLevel level, ItemStack stack, Vec3 muzzle, Vec3 dir, float spread) {
        if (!(stack.getItem() instanceof BlockItem bi) || !(bi.getBlock() instanceof DualCannonProjectileBlock<?> pb) || dir.lengthSqr() < 1e-9)
            return false;
        try {
            Projectile round = made(pb, level, stack);
            if (round == null) {
                EntityType<?> type = pb.getAssociatedEntityType();
                Entity e = type == null ? null : type.create(level);
                round = e instanceof Projectile p ? p : null;
            }
            if (round == null) return false;
            CbcMsDualProps props = CbcMsDualCannonProbe.propsOf(pb);
            double vel = props != null ? props.vel() : CbcMsDualCannonProbe.DEFAULT_INIT_VEL;
            round.setPos(muzzle.x, muzzle.y, muzzle.z);
            round.xo = muzzle.x;
            round.yo = muzzle.y;
            round.zo = muzzle.z;
            round.shoot(dir.x, dir.y, dir.z, (float) vel, spread);
            if (round instanceof AbstractDualCannonProjectile proj) proj.setLifetime(Math.max(proj.getLifetime(), MIN_LIFE));
            return level.addFreshEntity(round);
        } catch (Throwable t) {
            return false;
        }
    }

    /** The block's own getProjectile(level, stack), searched up its class chain; null if it has none or it fails. */
    private static Projectile made(DualCannonProjectileBlock<?> pb, ServerLevel level, ItemStack stack) {
        for (Class<?> c = pb.getClass(); c != null && c != Object.class; c = c.getSuperclass())
            for (Method m : c.getDeclaredMethods()) {
                if (!m.getName().equals("getProjectile") || m.getParameterCount() != 2) continue;
                Class<?>[] p = m.getParameterTypes();
                if (!p[0].isAssignableFrom(ServerLevel.class) || !p[1].isAssignableFrom(ItemStack.class)) continue;
                try {
                    m.setAccessible(true);
                    Object o = m.invoke(pb, level, stack);
                    return o instanceof Projectile pr ? pr : null;
                } catch (Throwable t) {
                    return null;
                }
            }
        return null;
    }
}
