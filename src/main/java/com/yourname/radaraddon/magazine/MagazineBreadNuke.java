package com.yourname.radaraddon.magazine;

import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

/**
 * 弹药库殉爆外观（面包军火库软桥）。
 * <ul>
 *   <li>大库：对齐巡航核弹粒子贴图（nukeexplosion + nukesmoke 环/蘑菇云）+ 音效闪光震动破片；无额外灰白冲天柱</li>
 *   <li>中库（≥2×2×2）：炸弹粒子 + 震动 + 破片</li>
 *   <li>迷你（&lt;2×2×2）：紧凑爆炸</li>
 * </ul>
 */
public final class MagazineBreadNuke {

    public static final String BREAD_MOD = "radaraddon";

    private static volatile Method shrapnelExecute;
    private static volatile boolean shrapnelFailed;

    private MagazineBreadNuke() {}

    public static boolean isPresent() {
        return ModList.get().isLoaded(BREAD_MOD);
    }

    /** 大库：核弹级演出（无核弹破块/千伤） */
    public static boolean playSpectacle(ServerLevel level, Vec3 center) {
        if (level == null || center == null) return false;
        double x = center.x, y = center.y, z = center.z;

        applyFlashAndShake(level, x, y, z, true);
        spawnNukeParticles(level, x, y, z);
        playSound(level, x, y, z, "nuke_explode", 22f, 0.75f);
        playSound(level, x, y, z, "explode_far_sound4", 28f, 0.8f);
        spawnShrapnel(level, x, y, z);
        // 屏幕闪光兜底：多颗 FLASH，面包 flashed 同步可能偶发失败
        level.sendParticles(ParticleTypes.FLASH, x, y + 1.0, z, 8, 1.5, 1.0, 1.5, 0);
        level.sendParticles(ParticleTypes.END_ROD, x, y + 2.0, z, 24, 2.0, 1.5, 2.0, 0.15);
        level.sendParticles(ParticleTypes.FIREWORK, x, y + 1.5, z, 16, 1.2, 1.0, 1.2, 0.08);

        MagazineDiagLog.ok("COOKOFF", "spectacle LARGE @ "
                + String.format("%.1f,%.1f,%.1f", x, y, z));
        return true;
    }

    /**
     * 导弹命中等非弹药库路径：炸弹粒子 + 震动 + 破片。
     * 弹药库中/小库殉爆请走 {@link ShellRackSpectacle}，不要从这里叠药架连爆。
     */
    public static boolean playSmallSpectacle(ServerLevel level, Vec3 center) {
        if (level == null || center == null) return false;
        double x = center.x, y = center.y, z = center.z;
        applyFlashAndShake(level, x, y, z, false);
        playSound(level, x, y, z, "missile_explode", 10f, 0.9f);
        spawnShrapnel(level, x, y, z);
        MagazineDiagLog.ok("COOKOFF", "spectacle SMALL @ "
                + String.format("%.1f,%.1f,%.1f", x, y, z));
        return true;
    }

    /** 紧凑爆炸。弹药库迷你殉爆请走 {@link ShellRackSpectacle}。 */
    public static boolean playTinySpectacle(ServerLevel level, Vec3 center) {
        if (level == null || center == null) return false;
        double x = center.x, y = center.y, z = center.z;
        applyCameraShake(level, x, y, z, 24, 40);
        playSound(level, x, y, z, "missile_explode", 6f, 1.05f);
        return true;
    }

    public static boolean tryExplode(ServerLevel level, Vec3 center) {
        return playSpectacle(level, center);
    }

    private static void spawnNukeParticles(ServerLevel level, double x, double y, double z) {
        if (!isPresent()) {
            level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, x, y + 0.5, z, 2, 0.8, 0.5, 0.8, 0);
            level.sendParticles(ParticleTypes.LARGE_SMOKE, x, y + 1, z, 20, 1.2, 0.6, 1.2, 0.04);
            return;
        }
        var random = level.random;
        // 对齐 Nuke_dynamite_explodeProcedure 粒子（贴图齐全），不做额外灰白冲天柱
        for (int i = 0; i < 80; i++) {
            double px = x + (random.nextDouble() * 2 - 1) * 24;
            double py = y - 5 + (random.nextDouble() * 1.3 - 0.5) * 22;
            double pz = z + (random.nextDouble() * 2 - 1) * 24;
            runCmd(level, px, py, pz, "particle radaraddon:nukeexplosion_1 ~ ~ ~ 0 15 0 0.1 0 force");
            double px2 = x + (random.nextDouble() * 2 - 1) * 16;
            double py2 = y - 5 + (random.nextDouble() * 1.2 - 0.5) * 15;
            double pz2 = z + (random.nextDouble() * 2 - 1) * 16;
            runCmd(level, px2, py2, pz2, "particle radaraddon:nukeexplosion_3 ~ ~ ~ 0 13 0 0.1 0 force");
            runCmd(level, x + (random.nextDouble() * 2 - 1) * 20, y + random.nextDouble() * 8,
                    z + (random.nextDouble() * 2 - 1) * 20,
                    "particle radaraddon:nukeexplosion_2 ~ ~ ~ 0 8 0 0.12 0 force");
        }
        for (int t = 0; t < 12; t++) {
            runCmd(level, x + (random.nextDouble() * 4 - 2), y, z + (random.nextDouble() * 4 - 2),
                    "particle radaraddon:nukeexplosion_3 ~ ~ ~ 0 " + t + " 0 0.1 0 force");
        }
        double t2 = 0, t3 = 0;
        for (int i = 0; i < 50; i++) {
            runCmd(level,
                    x + (random.nextDouble() * 2 - 1) * t3,
                    (y + 20) - t2,
                    z + (random.nextDouble() * 2 - 1) * t3,
                    "particle radaraddon:nukeexplosion_1 ~ ~ ~ 0 -1 0 0.1 0 force");
            t2 += 0.5;
            t3 += 0.6;
        }
        
        
        
        
        
        double angle = 0;
        for (int i = 0; i < 96; i++) {
            double radius = 40 + random.nextInt(31);
            double fromX = x + Math.cos(angle) * radius;
            double fromZ = z + Math.sin(angle) * radius;
            double vy = (random.nextDouble() * 0.5 - 0.25);
            
            
            
            
            angle += 0.06544985;
        }
    }

    private static void spawnShrapnel(ServerLevel level, double x, double y, double z) {
        if (!isPresent() || shrapnelFailed) return;
        try {
            Method m = shrapnelExecute;
            if (m == null) {
                Class<?> cls = Class.forName(
                        "net.mcreator.myfirstmod.procedures.Explosionshrapnel1Procedure");
                m = cls.getMethod("execute", LevelAccessor.class, double.class, double.class, double.class);
                m.setAccessible(true);
                shrapnelExecute = m;
            }
            m.invoke(null, level, x, y, z);
            MagazineDiagLog.info("COOKOFF", "shrapnel spawned");
        } catch (Throwable t) {
            shrapnelFailed = true;
            MagazineDiagLog.fail("COOKOFF", "shrapnel failed: " + t.getMessage());
        }
    }

    private static void playSound(ServerLevel level, double x, double y, double z,
                                  String path, float volume, float pitchBase) {
        SoundEvent snd = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation(BREAD_MOD, path));
        if (snd == null) return;
        float pitch = pitchBase + level.random.nextFloat() * 0.2f;
        level.playSound(null, BlockPos.containing(x, y, z), snd, SoundSource.BLOCKS, volume, pitch);
    }

    /** 中近距镜头震动（药架殉爆 / COOKING），不写核闪 */
    static void applyCameraShake(ServerLevel level, double x, double y, double z,
                                 double radius, double time) {
        if (level == null) return;
        double r2 = radius * radius;
        Vec3 at = new Vec3(x, y, z);
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(at) > r2) continue;
            setBreadPlayerVar(p, "camera_shake", true);
            setBreadPlayerVar(p, "camera_shake_time", time);
        }
    }

    private static void applyFlashAndShake(ServerLevel level, double x, double y, double z, boolean large) {
        double r = large ? 2000 : 36;
        double r2 = r * r;
        Vec3 at = new Vec3(x, y, z);
        int applied = 0;
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(at) > r2) continue;
            if (large) {
                if (applyNukeFlashBundle(p)) applied++;
            } else {
                if (setBreadPlayerVar(p, "camera_shake", true)) applied++;
                setBreadPlayerVar(p, "camera_shake_time", 70.0);
                setBreadPlayerVar(p, "flashed", true);
                setBreadPlayerVar(p, "flash_time", 40.0);
            }
        }
        MagazineDiagLog.info("COOKOFF", "flash/shake players=" + applied + " large=" + large + " r=" + r);
    }

    /** 一次写入并 sync，避免多次 orElse 丢状态 */
    private static boolean applyNukeFlashBundle(Entity player) {
        try {
            Class<?> vars = Class.forName("net.mcreator.myfirstmod.network.MianbaosModernwarfareModVariables");
            @SuppressWarnings("unchecked")
            Capability<Object> capToken = (Capability<Object>) vars.getField("PLAYER_VARIABLES_CAPABILITY").get(null);
            Method getCap = Entity.class.getMethod("getCapability", Capability.class, Direction.class);
            Object lazy = getCap.invoke(player, capToken, null);
            if (lazy == null) return false;
            Method ifPresent = lazy.getClass().getMethod("ifPresent", java.util.function.Consumer.class);
            final boolean[] ok = {false};
            ifPresent.invoke(lazy, (java.util.function.Consumer<Object>) capability -> {
                try {
                    capability.getClass().getField("flash_time").set(capability, 255.0);
                    capability.getClass().getField("flashed").set(capability, true);
                    capability.getClass().getField("camera_shake_time").set(capability, 400.0);
                    capability.getClass().getField("camera_shake").set(capability, true);
                    capability.getClass().getField("nuclear_camera_shake").set(capability, true);
                    // 轻雾增强「核闪」观感（时长短于原文 60）
                    try {
                        capability.getClass().getField("nuke_fog").set(capability, true);
                        capability.getClass().getField("nuke_fog_time").set(capability, 40.0);
                    } catch (NoSuchFieldException ignored) {}
                    Method sync = capability.getClass().getMethod("syncPlayerVariables", Entity.class);
                    sync.invoke(capability, player);
                    ok[0] = true;
                } catch (Throwable t) {
                    MagazineDiagLog.fail("COOKOFF", "nuke flash bundle: " + t.getMessage());
                }
            });
            return ok[0];
        } catch (Throwable t) {
            MagazineDiagLog.fail("COOKOFF", "applyNukeFlashBundle: " + t.getClass().getSimpleName()
                    + " " + t.getMessage());
            return false;
        }
    }

    /** @return true 成功写入并 sync */
    private static boolean setBreadPlayerVar(Entity player, String field, Object value) {
        try {
            Class<?> vars = Class.forName("net.mcreator.myfirstmod.network.MianbaosModernwarfareModVariables");
            @SuppressWarnings("unchecked")
            Capability<Object> capToken = (Capability<Object>) vars.getField("PLAYER_VARIABLES_CAPABILITY").get(null);
            Method getCap = Entity.class.getMethod("getCapability", Capability.class, Direction.class);
            Object lazy = getCap.invoke(player, capToken, null);
            if (lazy == null) return false;
            Method orElse = lazy.getClass().getMethod("orElse", Object.class);
            // 新建空 PlayerVariables 作默认，避免 null
            Class<?> pvCls = Class.forName(
                    "net.mcreator.myfirstmod.network.MianbaosModernwarfareModVariables$PlayerVariables");
            Object def = pvCls.getDeclaredConstructor().newInstance();
            Object capability = orElse.invoke(lazy, def);
            if (capability == null) return false;
            Field f = capability.getClass().getField(field);
            Class<?> ft = f.getType();
            if (ft == double.class || ft == Double.class) {
                f.set(capability, value instanceof Number n ? n.doubleValue() : value);
            } else if (ft == boolean.class || ft == Boolean.class) {
                f.set(capability, value instanceof Boolean b ? b : Boolean.TRUE.equals(value));
            } else {
                f.set(capability, value);
            }
            Method sync = capability.getClass().getMethod("syncPlayerVariables", Entity.class);
            sync.invoke(capability, player);
            return true;
        } catch (Throwable t) {
            MagazineDiagLog.fail("COOKOFF", "setVar " + field + ": " + t.getClass().getSimpleName()
                    + " " + t.getMessage());
            return false;
        }
    }

    private static void runCmd(ServerLevel level, double x, double y, double z, String cmd) {
        try {
            level.getServer().getCommands().performPrefixedCommand(
                    new CommandSourceStack(CommandSource.NULL, new Vec3(x, y, z), Vec2.ZERO, level, 4,
                            "", Component.literal(""), level.getServer(), null).withSuppressedOutput(),
                    cmd);
        } catch (Throwable ignored) {}
    }
}
