package com.yourname.radaraddon.rcws;

import com.yourname.radaraddon.bread.entity.Antitankmissile5tansheEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.procedures.Antitankmissile1explodeProcedure;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * 重机炮 HEAT。激光照射时每刻跟当前落点。锁定打在船体上的那一点，并跟着船走，
 * 不打船盒中心，避免在上层建筑的空盒子顶上绕圈。
 */
public final class RcwsHeatGuide {

    public static final String NBT = "radaraddon_rcws_heat";
    private static final String POINT = "rcws_point";
    private static final String AGE = "rcws_age";
    private static final double DIVE = 70.0;

    private RcwsHeatGuide() {}

    public static boolean launch(ServerLevel level, @Nullable ServerPlayer owner, Vec3 from, Vec3 look,
                              long lockShip, boolean laser, double lx, double ly, double lz,
                              boolean shipLocal, double shipX, double shipY, double shipZ, BlockPos station) {
        // GV-15: owner null = the ground AI's IFV (no player behind the station); the missile is then made without an owner
        if (level == null || from == null || look == null) return false;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return false;
        if (Math.abs(from.x) > 8.0E6 || Math.abs(from.z) > 8.0E6) return false;
        if (look.lengthSqr() < 1.0E-6) return false;
        Vec3 dir = look.normalize();
        Antitankmissile5tansheEntity missile = owner != null
                ? new Antitankmissile5tansheEntity(MianbaosModernwarfareModEntities.ANTITANKMISSILE_5TANSHE.get(), owner, level)
                : new Antitankmissile5tansheEntity(MianbaosModernwarfareModEntities.ANTITANKMISSILE_5TANSHE.get(), level);
        missile.setPos(from.x, from.y, from.z);
        missile.shoot(dir.x, dir.y, dir.z, 1.6F, 0.0F);
        missile.setSilent(true);
        missile.setBaseDamage(20.0);
        missile.setNoGravity(true);
        CompoundTag tag = missile.getPersistentData();
        tag.putBoolean(NBT, true);
        if (station != null) {
            tag.putLong("rcws_own", RcwsMountPose.ownShip(level, station));
        }
        if (laser) {
            tag.putBoolean(POINT, true);
            tag.putBoolean("rcws_live", true);
            if (station != null) {
                tag.putInt("rcws_sx", station.getX());
                tag.putInt("rcws_sy", station.getY());
                tag.putInt("rcws_sz", station.getZ());
            }
            tag.putDouble("rcws_ax", lx);
            tag.putDouble("rcws_ay", ly);
            tag.putDouble("rcws_az", lz);
        } else if (lockShip > 0L) {
            tag.putLong("target_ship", lockShip);
            tag.putLong("ai_target_ship", lockShip);
            tag.putBoolean("rcws_hold", true);
            tag.putDouble("rcws_ax", lx);
            tag.putDouble("rcws_ay", ly);
            tag.putDouble("rcws_az", lz);
            if (shipLocal) {
                tag.putBoolean("rcws_local", true);
                tag.putDouble("rcws_lx", shipX);
                tag.putDouble("rcws_ly", shipY);
                tag.putDouble("rcws_lz", shipZ);
            }
        }
        if (!level.addFreshEntity(missile)) return false;
        level.playSound(null, from.x, from.y, from.z, SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.BLOCKS, 1.0F, 0.85F);
        return true;
    }

    public static void tick(LevelAccessor world, Entity missile) {
        if (!(world instanceof ServerLevel level) || missile == null || missile.isRemoved()) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
        if (Math.abs(missile.getX()) > 8.0E6 || Math.abs(missile.getZ()) > 8.0E6) {
            missile.discard();
            return;
        }
        CompoundTag tag = missile.getPersistentData();
        int age = tag.getInt(AGE) + 1;
        tag.putInt(AGE, age);
        missile.setNoGravity(true);
        if (age > 12 && fuse(level, missile, tag)) return;
        if (age % 2 == 0) {
            level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, missile.getX(), missile.getY(), missile.getZ(),
                    1, 0.0, 0.0, 0.0, 0.01);
        }
        Vec3 aim = aimOf(level, missile, tag);
        Vec3 vel = missile.getDeltaMovement();
        if (age < 8) {
            missile.setDeltaMovement(vel.scale(1.06));
            return;
        }
        Vec3 dir;
        double gain = 0.3;
        if (aim == null) {
            dir = vel.lengthSqr() > 1.0E-6 ? vel.normalize() : new Vec3(0.0, 0.0, 1.0);
        } else {
            double dx = aim.x - missile.getX();
            double dy = aim.y - missile.getY();
            double dz = aim.z - missile.getZ();
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (dist < 1.0E-4) return;
            Vec3 straight = new Vec3(dx / dist, dy / dist, dz / dist);
            double horiz = Math.sqrt(dx * dx + dz * dz);
            boolean laser = tag.getBoolean("rcws_live");
            if (!laser && horiz > DIVE && dist > 40.0 && missile.getY() < aim.y + 12.0) {
                double h = Math.max(horiz, 0.01);
                dir = new Vec3(dx / h, 0.4, dz / h).normalize();
                gain = 0.28;
            } else {
                dir = straight;
                gain = dist < 12.0 ? 0.9 : (dist < 40.0 ? 0.62 : (laser ? 0.55 : 0.34));
            }
            if (dist < 8.0) {
                missile.setDeltaMovement(straight.scale(Math.max(2.2, Math.min(3.2, vel.length()))));
                return;
            }
        }
        double spd = Math.min(3.2, Math.max(1.4, vel.length()));
        Vec3 cur = vel.lengthSqr() > 1.0E-6 ? vel.normalize() : dir;
        Vec3 mixed = new Vec3(
                cur.x + (dir.x - cur.x) * gain,
                cur.y + (dir.y - cur.y) * gain,
                cur.z + (dir.z - cur.z) * gain);
        if (mixed.lengthSqr() < 1.0E-6) return;
        missile.setDeltaMovement(mixed.normalize().scale(spd));
    }

    /** 船上的方块不在世界格子里，箭的方块碰撞打不中。沿飞行方向碰到船体就引爆。 */
    private static boolean fuse(ServerLevel level, Entity missile, CompoundTag tag) {
        Vec3 vel = missile.getDeltaMovement();
        if (vel.lengthSqr() < 1.0E-6) return false;
        Vec3 pos = missile.position();
        Vec3 ahead = pos.add(vel.normalize().scale(Math.max(2.5, vel.length() + 1.2)));
        WorldShipRayHit hit = WorldShipRayClip.clip(level, pos, ahead, tag.getLong("rcws_own"));
        if (hit == null || hit.miss()) return false;
        Antitankmissile1explodeProcedure.execute(level, hit.location().x, hit.location().y, hit.location().z, missile);
        return true;
    }

    @Nullable
    private static Vec3 aimOf(ServerLevel level, Entity missile, CompoundTag tag) {
        if (tag.getBoolean("rcws_live")) {
            BlockPos station = new BlockPos(tag.getInt("rcws_sx"), tag.getInt("rcws_sy"), tag.getInt("rcws_sz"));
            if (ExistingBlockEntities.get(level, station) instanceof RcwsStationBlockEntity mount && mount.lasing()) {
                Vec3 live = mount.laserSpot(level);
                if (live != null) {
                    tag.putDouble("rcws_ax", live.x);
                    tag.putDouble("rcws_ay", live.y);
                    tag.putDouble("rcws_az", live.z);
                    return live;
                }
            }
        }
        if (tag.getBoolean("rcws_local")) {
            long shipId = tag.getLong("target_ship");
            if (shipId == 0L) shipId = tag.getLong("ai_target_ship");
            Object ship = VS2ReflectionHelper.getLoadedShipById(level, shipId);
            if (ship == null) ship = VS2ReflectionHelper.getShipById(level, shipId);
            if (ship != null) {
                Vec3 world = VS2ReflectionHelper.shipyardPosToWorld(ship,
                        tag.getDouble("rcws_lx"), tag.getDouble("rcws_ly"), tag.getDouble("rcws_lz"));
                if (world != null) {
                    tag.putDouble("rcws_ax", world.x);
                    tag.putDouble("rcws_ay", world.y);
                    tag.putDouble("rcws_az", world.z);
                    return world;
                }
            }
        }
        if (tag.getBoolean(POINT) || tag.getBoolean("rcws_hold")) {
            return new Vec3(tag.getDouble("rcws_ax"), tag.getDouble("rcws_ay"), tag.getDouble("rcws_az"));
        }
        return null;
    }
}
