package com.yourname.radaraddon.compat.cbcat;

import com.yourname.radaraddon.carrier.CarrierConfig;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * CBC Advanced Technology 机炮弹（软依赖）。
 * 弹种：createbigcannons:autocannon_cartridge
 * NBT：{Projectile:{Count:1b,id:"cbc_at:apdsfs_item"}}
 * 无引信实体弹：拉长寿命，避免飞出一小段就消失。
 */
public final class CbcAtAutocannonCompat {

    public static final String CBC_AT = "cbc_at";
    public static final String CBC = "createbigcannons";
    public static final String CARTRIDGE = "autocannon_cartridge";
    public static final String APDSFS_ITEM = "apdsfs_item";

    private static Method mGetProjectile;
    private static boolean reflectTried;

    private CbcAtAutocannonCompat() {}

    public static boolean isPresent() {
        return ModList.get().isLoaded(CBC_AT) && ModList.get().isLoaded(CBC);
    }

    /**
     * 从机头方向发射一发 APDSFS；成功返回 true。
     * speed 约 18–24（与 TAOV 机炮同量级）。
     */
    public static boolean fireApdsfs(ServerLevel level, double x, double y, double z,
                                    double vx, double vy, double vz) {
        return fireApdsfs(level, x, y, z, vx, vy, vz, true);
    }

    public static boolean fireApdsfs(ServerLevel level, double x, double y, double z,
                                    double vx, double vy, double vz, boolean playSound) {
        if (!isPresent() || level == null || level.isClientSide) return false;
        ItemStack cartridge = buildCartridge();
        if (cartridge.isEmpty()) return false;

        Entity proj = createProjectile(cartridge, level);
        if (proj == null) return false;

        proj.setPos(x, y, z);
        Vec3 vel = new Vec3(vx, vy, vz);
        double speed = Math.max(0.5, vel.length());
        // 寿命：约 5 秒；无引信靠撞击
        int life = CarrierConfig.STRAFE_PROJECTILE_LIFE;
        extendLifetime(proj, life);
        if (proj instanceof Projectile p) {
            p.shoot(vx, vy, vz, (float) speed, 0.15f);
        } else {
            proj.setDeltaMovement(vel);
            tryShoot(proj, vx, vy, vz, (float) speed);
        }
        extendLifetime(proj, life);
        proj.setNoGravity(true);
        proj.getPersistentData().putBoolean("radaraddon_sound_played", true);
        proj.getPersistentData().putInt("radaraddon_gun_life", life);
        level.addFreshEntity(proj);
        if (playSound) playFireSound(level, x, y, z);
        return true;
    }

    public static ItemStack buildCartridge() {
        Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(CBC, CARTRIDGE));
        if (item == null) return ItemStack.EMPTY;
        ItemStack stack = new ItemStack(item);
        CompoundTag projectile = new CompoundTag();
        projectile.putByte("Count", (byte) 1);
        projectile.putString("id", CBC_AT + ":" + APDSFS_ITEM);
        stack.getOrCreateTag().put("Projectile", projectile);
        return stack;
    }

    private static Entity createProjectile(ItemStack cartridge, Level level) {
        Item item = cartridge.getItem();
        ensureReflect(item);
        if (mGetProjectile != null) {
            try {
                Object o = mGetProjectile.invoke(item, cartridge, level);
                if (o instanceof Entity e) return e;
            } catch (Throwable t) {
                System.err.println("[Carrier] cbc_at getAutocannonProjectile: " + t.getMessage());
            }
        }
        // 回退：直接找实体类型（常见命名）
        String[] guesses = {"apdsfs", "apdsfs_projectile", "apdsfs_round"};
        for (String path : guesses) {
            var type = ForgeRegistries.ENTITY_TYPES.getValue(new ResourceLocation(CBC_AT, path));
            if (type == null) continue;
            Entity e = type.create(level);
            if (e != null) return e;
        }
        return null;
    }

    private static void ensureReflect(Item item) {
        if (reflectTried) return;
        reflectTried = true;
        try {
            for (Method m : item.getClass().getMethods()) {
                if (!m.getName().equals("getAutocannonProjectile")) continue;
                Class<?>[] p = m.getParameterTypes();
                if (p.length == 2 && ItemStack.class.isAssignableFrom(p[0])
                        && Level.class.isAssignableFrom(p[1])) {
                    m.setAccessible(true);
                    mGetProjectile = m;
                    return;
                }
            }
            for (Class<?> iface : item.getClass().getInterfaces()) {
                for (Method m : iface.getMethods()) {
                    if (!m.getName().equals("getAutocannonProjectile")) continue;
                    Class<?>[] p = m.getParameterTypes();
                    if (p.length == 2) {
                        mGetProjectile = m;
                        return;
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    /** 尽量拉长 CBC/机炮弹寿命（方法名与字段因版本而异） */
    private static void extendLifetime(Entity proj, int ticks) {
        if (proj == null) return;
        String[] methods = {
                "setLifetime", "setMaxAge", "setAge", "setMaxLifetime", "setExpiryTime"
        };
        for (String name : methods) {
            try {
                Method m = proj.getClass().getMethod(name, int.class);
                m.setAccessible(true);
                m.invoke(proj, ticks);
            } catch (Throwable ignored) {}
        }
        // 常见字段：lifetime / maxAge / age / life
        Class<?> c = proj.getClass();
        while (c != null && c != Object.class) {
            for (String fname : new String[]{"lifetime", "maxAge", "maxLife", "life", "age", "expiryTime"}) {
                try {
                    Field f = c.getDeclaredField(fname);
                    f.setAccessible(true);
                    if (f.getType() == int.class || f.getType() == Integer.class) {
                        // age 通常是已存活时间，不写成寿命
                        if ("age".equals(fname)) {
                            f.setInt(proj, 0);
                        } else {
                            f.setInt(proj, ticks);
                        }
                    }
                } catch (Throwable ignored) {}
            }
            c = c.getSuperclass();
        }
        try {
            CompoundTag tag = proj.getPersistentData();
            tag.putInt("Life", ticks);
            tag.putInt("lifetime", ticks);
        } catch (Throwable ignored) {}
    }

    private static void tryShoot(Entity proj, double vx, double vy, double vz, float speed) {
        try {
            Method m = proj.getClass().getMethod("shoot", double.class, double.class, double.class,
                    float.class, float.class);
            m.invoke(proj, vx, vy, vz, speed, 0.2f);
        } catch (Throwable ignored) {}
    }

    private static void playFireSound(ServerLevel level, double x, double y, double z) {
        SoundEvent sound = ForgeRegistries.SOUND_EVENTS.getValue(
                new ResourceLocation(CBC, "fire_autocannon"));
        if (sound == null) {
            sound = ForgeRegistries.SOUND_EVENTS.getValue(
                    new ResourceLocation("radaraddon", "auto_cannon_fire"));
        }
        if (sound == null) return;
        float pitch = 0.85f + level.random.nextFloat() * 0.3f;
        level.playSound(null, x, y, z, sound, SoundSource.BLOCKS, 2.2f, pitch);
    }
}
