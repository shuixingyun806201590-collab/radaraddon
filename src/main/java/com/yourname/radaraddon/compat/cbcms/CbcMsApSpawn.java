package com.yourname.radaraddon.compat.cbcms;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

import java.lang.reflect.Method;

/**
 * Spawn CBC / CBCMS AP shot entities for cluster submunitions (soft-dep).
 * Prefer big-cannon AP (not dual-cannon) so free-flight physics work.
 */
public final class CbcMsApSpawn {

    public static final String CBCMS = "cbcmoreshells";
    public static final String CBC = "createbigcannons";

    private static Method mSetOrientation;
    private static Method mSetChargePower;
    private static Method mSetProjectileMass;
    private static Method mAddUntouchable;
    private static boolean reflectTried;

    private CbcMsApSpawn() {}

    public static boolean spawnApShot(ServerLevel level, double x, double y, double z,
                                      double vx, double vy, double vz, Entity ignore) {
        if (level == null || level.isClientSide) return false;

        // Big-cannon AP first — dual-cannon "normal_ap_shot" often fails free-flight
        if (ModList.get().isLoaded(CBC)) {
            if (trySpawn(level, CBC, "ap_shot", x, y, z, vx, vy, vz, ignore)) return true;
        }
        if (ModList.get().isLoaded(CBCMS)) {
            for (String path : new String[]{"shelless_ap_shot", "apbc_shot", "normal_ap_shot"}) {
                if (trySpawn(level, CBCMS, path, x, y, z, vx, vy, vz, ignore)) return true;
            }
        }
        return false;
    }

    private static boolean trySpawn(ServerLevel level, String mod, String path,
                                    double x, double y, double z,
                                    double vx, double vy, double vz, Entity ignore) {
        if (tryViaEntityType(level, mod, path, x, y, z, vx, vy, vz, ignore)) return true;
        return tryViaBlock(level, mod, path, x, y, z, vx, vy, vz, ignore);
    }

    private static boolean tryViaBlock(ServerLevel level, String mod, String path,
                                       double x, double y, double z,
                                       double vx, double vy, double vz, Entity ignore) {
        try {
            Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(mod, path));
            if (!(item instanceof BlockItem blockItem)) return false;
            Block block = blockItem.getBlock();
            Method getProjectile = findGetProjectile(block.getClass());
            if (getProjectile == null) return false;
            Object projectile = getProjectile.invoke(block, level, new ItemStack(item));
            if (!(projectile instanceof Entity entity)) return false;
            applyAndSpawn(level, entity, x, y, z, vx, vy, vz, ignore);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean tryViaEntityType(ServerLevel level, String mod, String path,
                                            double x, double y, double z,
                                            double vx, double vy, double vz, Entity ignore) {
        try {
            EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(new ResourceLocation(mod, path));
            if (type == null) return false;
            Entity entity = type.create(level);
            if (entity == null) return false;
            applyAndSpawn(level, entity, x, y, z, vx, vy, vz, ignore);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static void applyAndSpawn(ServerLevel level, Entity entity,
                                      double x, double y, double z,
                                      double vx, double vy, double vz, Entity ignore) throws Exception {
        // Offset spawn along velocity so we don't clip into parent / blast center
        Vec3 vel = new Vec3(vx, vy, vz);
        double speed = vel.length();
        Vec3 dir = speed > 1e-4 ? vel.scale(1.0 / speed) : new Vec3(0, -1, 0);
        double ox = x + dir.x * 2.5;
        double oy = y + dir.y * 2.5;
        double oz = z + dir.z * 2.5;

        // Ensure minimum muzzle speed so CBC drag doesn't stall them instantly
        if (speed < 8.0) {
            vel = dir.scale(10.0);
            speed = 10.0;
        }

        entity.setPos(ox, oy, oz);
        entity.xo = ox;
        entity.yo = oy;
        entity.zo = oz;
        entity.setDeltaMovement(vel);
        entity.setYRot((float) Math.toDegrees(Math.atan2(-vel.x, vel.z)));
        entity.setXRot((float) Math.toDegrees(-Math.atan2(vel.y, Math.sqrt(vel.x * vel.x + vel.z * vel.z))));
        ensureReflect(entity.getClass());
        if (mSetOrientation != null) {
            mSetOrientation.invoke(entity, dir);
        }
        if (mSetProjectileMass != null) {
            mSetProjectileMass.invoke(entity, 8.0f);
        }
        if (mSetChargePower != null) {
            try {
                mSetChargePower.invoke(entity, 4.0f);
            } catch (Throwable ignored) {}
        }
        if (ignore != null && mAddUntouchable != null) {
            try {
                mAddUntouchable.invoke(entity, ignore, 40);
            } catch (Throwable ignored) {}
        }
        // Owner for attribution
        if (ignore != null) {
            try {
                Method setOwner = findMethod(entity.getClass(), "setOwner", Entity.class);
                if (setOwner != null) {
                    Entity owner = ignore;
                    if (ignore instanceof net.minecraft.world.entity.projectile.Projectile proj && proj.getOwner() != null) {
                        owner = proj.getOwner();
                    }
                    setOwner.invoke(entity, owner);
                }
            } catch (Throwable ignored) {}
        }
        level.addFreshEntity(entity);
        // Re-assert velocity after add (some CBC paths zero it)
        entity.setDeltaMovement(vel);
    }

    private static Method findMethod(Class<?> c, String name, Class<?>... params) {
        while (c != null && c != Object.class) {
            try {
                return c.getMethod(name, params);
            } catch (NoSuchMethodException ignored) {
                c = c.getSuperclass();
            }
        }
        return null;
    }

    private static Method findGetProjectile(Class<?> c) {
        while (c != null && c != Object.class) {
            try {
                return c.getMethod("getProjectile", Level.class, ItemStack.class);
            } catch (NoSuchMethodException ignored) {
                c = c.getSuperclass();
            }
        }
        return null;
    }

    private static void ensureReflect(Class<?> entityClass) {
        if (reflectTried && mSetOrientation != null && mSetProjectileMass != null) return;
        reflectTried = true;
        Class<?> walk = entityClass;
        while (walk != null && walk != Object.class) {
            if (mSetOrientation == null) {
                try {
                    mSetOrientation = walk.getMethod("setOrientation", Vec3.class);
                } catch (NoSuchMethodException ignored) {}
            }
            if (mSetChargePower == null) {
                try {
                    mSetChargePower = walk.getMethod("setChargePower", float.class);
                } catch (NoSuchMethodException ignored) {}
            }
            if (mSetProjectileMass == null) {
                try {
                    mSetProjectileMass = walk.getMethod("setProjectileMass", float.class);
                } catch (NoSuchMethodException ignored) {}
            }
            if (mAddUntouchable == null) {
                try {
                    mAddUntouchable = walk.getMethod("addUntouchableEntity", Entity.class, int.class);
                } catch (NoSuchMethodException ignored) {}
            }
            walk = walk.getSuperclass();
        }
    }
}
