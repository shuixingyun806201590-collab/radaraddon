package com.yourname.radaraddon.munitions;

import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Soft-dep FX against {@code radaraddon} bread particles.
 * Falls back to vanilla smoke/explosion when bread is absent.
 */
public final class BreadMunitionFx {

    public static final String BREAD_MOD = "radaraddon";

    private BreadMunitionFx() {}

    public static boolean loaded() {
        return ModList.get().isLoaded(BREAD_MOD);
    }

    public static void shellTrail(ServerLevel level, double x, double y, double z) {
        if (send(level, "mortartrail", x, y, z, 1, 0.02, 0.02, 0.02, 0.01)) return;
        if (send(level, "autocannontrailsmoke", x, y, z, 1, 0.05, 0.05, 0.05, 0.01)) return;
        level.sendParticles(ParticleTypes.SMOKE, x, y, z, 1, 0.05, 0.05, 0.05, 0.01);
    }

    public static void missileTrail(ServerLevel level, double x, double y, double z) {
        if (send(level, "rocketmissiletrail", x, y, z, 1, 0.05, 0.05, 0.05, 0.02)) return;
        if (send(level, "rockettrail", x, y, z, 1, 0.05, 0.05, 0.05, 0.02)) return;
        level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, x, y, z, 1, 0.05, 0.05, 0.05, 0.01);
    }

    public static void cruiseBoostTrail(ServerLevel level, double x, double y, double z) {
        // 巡航导弹二次点火尾烟（面包）
        if (send(level, "rocketmissiletrail", x, y, z, 2, 0.08, 0.08, 0.08, 0.04)) {
            send(level, "rocketmissiletrail_2", x, y, z, 1, 0.05, 0.05, 0.05, 0.03);
            send(level, "rocket_trailsecond_1", x, y, z, 1, 0.06, 0.06, 0.06, 0.02);
            send(level, "newtrailsmokeorange", x, y, z, 1, 0.1, 0.1, 0.1, 0.02);
            return;
        }
        if (send(level, "rocketmissiletrail_3", x, y, z, 2, 0.08, 0.08, 0.08, 0.03)) return;
        level.sendParticles(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, x, y, z, 3, 0.15, 0.1, 0.15, 0.02);
        level.sendParticles(ParticleTypes.FLAME, x, y, z, 2, 0.08, 0.08, 0.08, 0.01);
    }

    public static void flareBurst(ServerLevel level, double x, double y, double z) {
        if (loaded()) {
            send(level, "countermeasuretrail_1", x, y, z, 6, 0.6, 0.6, 0.6, 0.05);
            send(level, "spark", x, y, z, 8, 0.8, 0.8, 0.8, 0.08);
            send(level, "countermeasure_trail", x, y, z, 4, 0.5, 0.5, 0.5, 0.04);
        }
        level.sendParticles(ParticleTypes.END_ROD, x, y, z, 12, 0.8, 0.8, 0.8, 0.05);
        level.sendParticles(ParticleTypes.FLAME, x, y, z, 8, 0.5, 0.5, 0.5, 0.02);
        level.sendParticles(ParticleTypes.FIREWORK, x, y, z, 6, 0.4, 0.4, 0.4, 0.05);
        level.sendParticles(ParticleTypes.FLASH, x, y, z, 2, 0.2, 0.2, 0.2, 0);
    }

    public static void rapTrail(ServerLevel level, double x, double y, double z) {
        cruiseBoostTrail(level, x, y, z);
    }

    public static void explosionHit(ServerLevel level, Vec3 pos) {
        explosionHit(level, pos.x, pos.y, pos.z);
    }

    public static void explosionHit(ServerLevel level, double x, double y, double z) {
        if (loaded()) {
            send(level, "explosionsmall", x, y, z, 3, 0.35, 0.5, 0.35, 0.2);
            send(level, "explosionlarge", x, y + 0.4, z, 1, 0.1, 0.4, 0.1, 0.25);
            level.sendParticles(ParticleTypes.FLASH, x, y + 0.5, z, 1, 0, 0, 0, 0);
            return;
        }
        level.sendParticles(ParticleTypes.EXPLOSION, x, y, z, 4, 0.4, 0.4, 0.4, 0.05);
        level.sendParticles(ParticleTypes.FLASH, x, y + 0.5, z, 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, x, y + 0.5, z, 8, 0.6, 0.4, 0.6, 0.02);
    }

    public static void empBlast(ServerLevel level, Vec3 pos) {
        empBlast(level, pos.x, pos.y, pos.z);
    }

    public static void empBlast(ServerLevel level, double x, double y, double z) {
        if (loaded()) {
            send(level, "explosionblast", x, y, z, 2, 1.5, 0.8, 1.5, 0.15);
            send(level, "explosionsmall", x, y, z, 4, 1.0, 0.6, 1.0, 0.2);
            level.sendParticles(ParticleTypes.END_ROD, x, y, z, 20, 1.5, 1.0, 1.5, 0.08);
            level.sendParticles(ParticleTypes.FLASH, x, y + 0.5, z, 2, 0.2, 0.2, 0.2, 0);
            return;
        }
        level.sendParticles(ParticleTypes.END_ROD, x, y, z, 25, 1.5, 1.0, 1.5, 0.1);
        level.sendParticles(ParticleTypes.WITCH, x, y, z, 15, 1.5, 1.0, 1.5, 0.05);
        level.sendParticles(ParticleTypes.FLASH, x, y + 0.5, z, 2, 0, 0, 0, 0);
    }

    public static void clusterBurst(ServerLevel level, Vec3 pos) {
        clusterBurst(level, pos.x, pos.y, pos.z);
    }

    public static void clusterBurst(ServerLevel level, double x, double y, double z) {
        if (loaded()) {
            for (int i = 0; i < 6; i++) {
                double ox = (level.random.nextDouble() - 0.5) * 2.0;
                double oy = level.random.nextDouble() * 1.2;
                double oz = (level.random.nextDouble() - 0.5) * 2.0;
                send(level, "explosionsmall", x + ox, y + oy, z + oz, 1, 0.2, 0.3, 0.2, 0.15);
            }
            level.sendParticles(ParticleTypes.FLASH, x, y, z, 1, 0, 0, 0, 0);
            return;
        }
        level.sendParticles(ParticleTypes.EXPLOSION, x, y, z, 6, 0.8, 0.5, 0.8, 0.1);
        level.sendParticles(ParticleTypes.FIREWORK, x, y, z, 10, 0.5, 0.5, 0.5, 0.15);
    }

    public static void flare(ServerLevel level, double x, double y, double z) {
        flareBurst(level, x, y, z);
    }

    /**
     * @return true if a bread particle was sent
     */
    public static boolean send(ServerLevel level, String name, double x, double y, double z,
                               int count, double dx, double dy, double dz, double speed) {
        if (!loaded()) return false;
        ParticleType<?> type = ForgeRegistries.PARTICLE_TYPES.getValue(new ResourceLocation(BREAD_MOD, name));
        if (type instanceof SimpleParticleType simple) {
            level.sendParticles(simple, x, y, z, count, dx, dy, dz, speed);
            return true;
        }
        if (type instanceof ParticleOptions options) {
            level.sendParticles(options, x, y, z, count, dx, dy, dz, speed);
            return true;
        }
        // Custom particle types: command path (same as MagazineBreadNuke)
        runCmd(level, x, y, z,
                "particle " + BREAD_MOD + ":" + name + " ~ ~ ~ " + dx + " " + dy + " " + dz + " " + speed + " " + count + " force");
        return true;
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
