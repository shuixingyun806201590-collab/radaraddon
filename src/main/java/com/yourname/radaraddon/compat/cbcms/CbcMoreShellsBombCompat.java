package com.yourname.radaraddon.compat.cbcms;

import net.minecraft.nbt.CompoundTag;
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
 * CBC More Shells 航弹投放（软依赖）。
 * HE / APHE 均走物品→getProjectile；失败再按 EntityType 直刷，避免穿甲回退成 TNT。
 */
public final class CbcMoreShellsBombCompat {

    public static final String MOD_ID = "cbcmoreshells";
    public static final String HE_BOMB = "he_bomb";
    public static final String APHE_BOMB = "aphe_bomb";
    /** CBCMS 航空鱼雷（挂架投放） */
    public static final String RACKED_TORPEDO = "racked_torpedo";
    /** CBCMS 空投鱼雷（备选） */
    public static final String AIRDROPPED_TORPEDO = "airdropped_torpedo";

    public static final int FUZE_IMPACT = 0;
    public static final int FUZE_TIMED = 1;

    private static Method mSetOrientation;
    private static Method mSetChargePower;
    private static Method mSetFuze;
    private static boolean reflectEntityTried;

    private CbcMoreShellsBombCompat() {}

    public static boolean isPresent() {
        return ModList.get().isLoaded(MOD_ID) && ModList.get().isLoaded("createbigcannons");
    }

    public static boolean dropBomb(ServerLevel level, String kind, int fuzeMode, int timedTicks,
                                   double x, double y, double z,
                                   double vx, double vy, double vz) {
        if (!isPresent() || level == null || level.isClientSide) return false;
        if (isTorpedoKind(kind)) {
            return dropTorpedo(level, kind, fuzeMode, timedTicks, x, y, z, vx, vy, vz);
        }
        String path = normalizeKind(kind);
        ItemStack fuzeStack = buildFuzeStack(fuzeMode, timedTicks);
        if (fuzeStack.isEmpty()) return false;

        // 1) 优先：方块 getProjectile（与挂架一致，含引信）
        if (tryDropViaBlock(level, path, fuzeStack, x, y, z, vx, vy, vz)) return true;
        // 2) 直刷 EntityType + setFuze
        if (tryDropViaEntityType(level, path, fuzeStack, x, y, z, vx, vy, vz)) return true;
        System.err.println("[Carrier] CBCMS bomb drop failed for kind=" + path
                + " (item/entity missing or reflect fail)");
        return false;
    }

    /** 航空鱼雷：优先 racked_torpedo，失败再试 airdropped_torpedo */
    public static boolean dropTorpedo(ServerLevel level, String kind, int fuzeMode, int timedTicks,
                                      double x, double y, double z,
                                      double vx, double vy, double vz) {
        if (!isPresent() || level == null || level.isClientSide) return false;
        ItemStack fuzeStack = buildFuzeStack(fuzeMode == FUZE_TIMED ? FUZE_TIMED : FUZE_IMPACT, timedTicks);
        if (fuzeStack.isEmpty()) {
            // 鱼雷偶发无引信物品时仍尝试无引信投放
            fuzeStack = ItemStack.EMPTY;
        }
        String[] paths = torpedoPaths(kind);
        for (String path : paths) {
            if (!fuzeStack.isEmpty() && tryDropViaBlock(level, path, fuzeStack, x, y, z, vx, vy, vz)) {
                return true;
            }
            if (tryDropViaBlockNoFuze(level, path, x, y, z, vx, vy, vz)) return true;
            if (!fuzeStack.isEmpty() && tryDropViaEntityType(level, path, fuzeStack, x, y, z, vx, vy, vz)) {
                return true;
            }
            if (tryDropViaEntityTypeNoFuze(level, path, x, y, z, vx, vy, vz)) return true;
        }
        System.err.println("[Carrier] CBCMS torpedo drop failed for kind=" + kind);
        return false;
    }

    private static boolean isTorpedoKind(String kind) {
        if (kind == null) return false;
        String k = kind.toLowerCase();
        return k.contains("torpedo") || k.contains("torp");
    }

    private static String[] torpedoPaths(String kind) {
        String k = kind == null ? "" : kind.trim().toLowerCase();
        if (k.contains("airdrop")) {
            return new String[]{AIRDROPPED_TORPEDO, RACKED_TORPEDO};
        }
        return new String[]{RACKED_TORPEDO, AIRDROPPED_TORPEDO};
    }

    private static boolean tryDropViaBlockNoFuze(ServerLevel level, String path,
                                                 double x, double y, double z,
                                                 double vx, double vy, double vz) {
        try {
            Item bombItem = ForgeRegistries.ITEMS.getValue(new ResourceLocation(MOD_ID, path));
            if (!(bombItem instanceof BlockItem blockItem)) return false;
            Block block = blockItem.getBlock();
            ItemStack bombStack = new ItemStack(bombItem);
            Method getProjectile = findGetProjectile(block.getClass());
            if (getProjectile == null) return false;
            Object projectile = getProjectile.invoke(block, level, bombStack);
            if (!(projectile instanceof Entity entity)) return false;
            applyMotionAndSpawn(level, entity, x, y, z, vx, vy, vz);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean tryDropViaEntityTypeNoFuze(ServerLevel level, String path,
                                                      double x, double y, double z,
                                                      double vx, double vy, double vz) {
        try {
            EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(new ResourceLocation(MOD_ID, path));
            if (type == null) return false;
            Entity entity = type.create(level);
            if (entity == null) return false;
            applyMotionAndSpawn(level, entity, x, y, z, vx, vy, vz);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean tryDropViaBlock(ServerLevel level, String path, ItemStack fuzeStack,
                                           double x, double y, double z,
                                           double vx, double vy, double vz) {
        try {
            Item bombItem = ForgeRegistries.ITEMS.getValue(new ResourceLocation(MOD_ID, path));
            if (!(bombItem instanceof BlockItem blockItem)) return false;
            Block block = blockItem.getBlock();
            ItemStack bombStack = new ItemStack(bombItem);
            writeFuzeIntoBombItem(bombStack, fuzeStack);

            Method getProjectile = findGetProjectile(block.getClass());
            if (getProjectile == null) return false;
            Object projectile = getProjectile.invoke(block, level, bombStack);
            if (!(projectile instanceof Entity entity)) return false;
            applyMotionAndSpawn(level, entity, x, y, z, vx, vy, vz);
            return true;
        } catch (Throwable t) {
            System.err.println("[Carrier] CBCMS block drop (" + path + "): " + t.getMessage());
            return false;
        }
    }

    @SuppressWarnings("unchecked")
    private static boolean tryDropViaEntityType(ServerLevel level, String path, ItemStack fuzeStack,
                                                double x, double y, double z,
                                                double vx, double vy, double vz) {
        try {
            EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(new ResourceLocation(MOD_ID, path));
            if (type == null) return false;
            Entity entity = type.create(level);
            if (entity == null) return false;
            ensureEntityReflect(entity.getClass());
            if (mSetFuze != null) {
                try {
                    mSetFuze.invoke(entity, fuzeStack);
                } catch (Throwable ignored) {}
            }
            applyMotionAndSpawn(level, entity, x, y, z, vx, vy, vz);
            return true;
        } catch (Throwable t) {
            System.err.println("[Carrier] CBCMS entity drop (" + path + "): " + t.getMessage());
            return false;
        }
    }

    private static void applyMotionAndSpawn(ServerLevel level, Entity entity,
                                            double x, double y, double z,
                                            double vx, double vy, double vz) throws Exception {
        entity.setPos(x, y, z);
        Vec3 vel = new Vec3(vx, vy, vz);
        entity.setDeltaMovement(vel);
        entity.setYRot((float) Math.toDegrees(Math.atan2(-vx, vz)));
        entity.setXRot((float) Math.toDegrees(-Math.atan2(vy, Math.sqrt(vx * vx + vz * vz))));
        ensureEntityReflect(entity.getClass());
        if (mSetOrientation != null) {
            Vec3 orient = vel.lengthSqr() > 1e-8 ? vel.normalize() : new Vec3(0, -1, 0);
            mSetOrientation.invoke(entity, orient);
        }
        if (mSetChargePower != null) {
            mSetChargePower.invoke(entity, 1.0f);
        }
        level.addFreshEntity(entity);
    }

    private static String normalizeKind(String kind) {
        if (kind == null) return HE_BOMB;
        String k = kind.trim().toLowerCase();
        if (k.contains("torpedo") || k.contains("torp")) return RACKED_TORPEDO;
        if (k.contains("aphe") || k.equals("ap") || k.equals("ap_bomb")) return APHE_BOMB;
        return HE_BOMB;
    }

    public static void writeFuzeIntoBombItem(ItemStack bombStack, ItemStack fuzeStack) {
        CompoundTag beTag = bombStack.getOrCreateTagElement("BlockEntityTag");
        CompoundTag fuzeTag = new CompoundTag();
        fuzeStack.save(fuzeTag);
        beTag.put("Fuze", fuzeTag);
    }

    public static ItemStack buildFuzeStack(int fuzeMode, int timedTicks) {
        if (fuzeMode == FUZE_TIMED) {
            Item timed = ForgeRegistries.ITEMS.getValue(new ResourceLocation("createbigcannons", "timed_fuze"));
            if (timed == null) return ItemStack.EMPTY;
            ItemStack stack = new ItemStack(timed);
            stack.getOrCreateTag().putInt("FuzeTimer", Math.max(1, timedTicks));
            return stack;
        }
        Item impact = ForgeRegistries.ITEMS.getValue(new ResourceLocation("createbigcannons", "impact_fuze"));
        if (impact == null) {
            impact = ForgeRegistries.ITEMS.getValue(new ResourceLocation("createbigcannons", "delayed_impact_fuze"));
            if (impact == null) return ItemStack.EMPTY;
            ItemStack delayed = new ItemStack(impact);
            delayed.getOrCreateTag().putInt("FuzeTimer", Math.max(0, timedTicks));
            return delayed;
        }
        return new ItemStack(impact);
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

    private static void ensureEntityReflect(Class<?> entityClass) {
        if (reflectEntityTried && mSetOrientation != null) {
            // 仍尝试为本类补 setFuze
        }
        reflectEntityTried = true;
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
            if (mSetFuze == null) {
                try {
                    mSetFuze = walk.getMethod("setFuze", ItemStack.class);
                } catch (NoSuchMethodException ignored) {}
            }
            walk = walk.getSuperclass();
        }
        // 再试固定类名（APHE / HE）
        for (String cn : new String[]{
                "com.cainiao1053.cbcmoreshells.munitions.racked_projectile.aphe_bomb.APHEBombProjectile",
                "com.cainiao1053.cbcmoreshells.munitions.racked_projectile.he_bomb.HEBombProjectile"
        }) {
            try {
                Class<?> c = Class.forName(cn);
                if (mSetOrientation == null) {
                    try {
                        mSetOrientation = c.getMethod("setOrientation", Vec3.class);
                    } catch (NoSuchMethodException ignored) {}
                }
                if (mSetChargePower == null) {
                    try {
                        mSetChargePower = c.getMethod("setChargePower", float.class);
                    } catch (NoSuchMethodException ignored) {}
                }
                if (mSetFuze == null) {
                    try {
                        mSetFuze = c.getMethod("setFuze", ItemStack.class);
                    } catch (NoSuchMethodException ignored) {}
                }
            } catch (Throwable ignored) {}
        }
    }
}
