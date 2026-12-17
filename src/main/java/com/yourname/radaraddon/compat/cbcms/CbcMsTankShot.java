package com.yourname.radaraddon.compat.cbcms;

import com.cainiao1053.cbcmoreshells.munitions.dual_cannon.AbstractDualCannonProjectile;
import com.cainiao1053.cbcmoreshells.munitions.dual_cannon.DualCannonProjectileBlock;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

/**
 * The campaign T-72's round (user 10-23): a real CBCMS standard AP shot ({@code cbcmoreshells:normal_ap_shot}), flown and
 * resolved by CBCMS itself. Only touch this class after {@code ModList.isLoaded("cbcmoreshells")} (compile-only dependency).
 * Top-level class (tick path).
 */
public final class CbcMsTankShot {
    public static final ResourceLocation SHOT = new ResourceLocation(CbcMsApSpawn.CBCMS, "normal_ap_shot");

    private CbcMsTankShot() {}

    @Nullable
    private static DualCannonProjectileBlock<?> block() {
        Item item = ForgeRegistries.ITEMS.getValue(SHOT);
        return item instanceof BlockItem bi && bi.getBlock() instanceof DualCannonProjectileBlock<?> pb ? pb : null;
    }

    /** Ballistics from the installed CBCMS data (initial_vel, gravity, drag, lifetime); null without the shot. */
    @Nullable
    public static CbcMsDualProps props() {
        DualCannonProjectileBlock<?> pb = block();
        if (pb == null) return null;
        CbcMsDualProps p = CbcMsDualCannonProbe.propsOf(pb);
        return p != null ? p : new CbcMsDualProps(CbcMsDualCannonProbe.DEFAULT_INIT_VEL, CbcMsDualCannonProbe.DEFAULT_GRAVITY,
                CbcMsDualCannonProbe.DEFAULT_DRAG, false, 40);
    }

    /**
     * Fires one shot from muzzle along dir the way a dual cannon does (Projectile.shoot at initial_vel). lifetime keeps it
     * flying to the target: the JSON default (40 ticks) dies short of the T-72's reach.
     */
    public static boolean fire(ServerLevel level, Vec3 muzzle, Vec3 dir, CbcMsDualProps p, int lifetime) {
        return fire(level, muzzle, dir, p, lifetime, 0);
    }

    public static boolean fire(ServerLevel level, Vec3 muzzle, Vec3 dir, CbcMsDualProps p, int lifetime, long source) {
        DualCannonProjectileBlock<?> pb = block();
        if (pb == null || dir.lengthSqr() < 1e-9) return false;
        try {
            EntityType<?> type = pb.getAssociatedEntityType();
            Entity e = type == null ? null : type.create(level);
            if (!(e instanceof AbstractDualCannonProjectile proj)) return false;
            proj.setPos(muzzle.x, muzzle.y, muzzle.z);
            proj.xo = muzzle.x;
            proj.yo = muzzle.y;
            proj.zo = muzzle.z;
            proj.shoot(dir.x, dir.y, dir.z, (float) p.vel(), 0f);
            proj.setLifetime(Math.max(proj.getLifetime(), lifetime));
            if (source != 0) proj.getPersistentData().putLong("CampaignSource", source);
            return level.addFreshEntity(proj);
        } catch (Throwable t) {
            return false;
        }
    }
}
