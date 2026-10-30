package com.yourname.radaraddon;

import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.SearchRadarBlockEntity;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 反辐射：专用 ARM 弹可自寻辐射源；同舰搜索/火控全关才失锁；近距硬锁。
 */
public final class AntiRadiationHelper {

    public static final String NBT_ARM = "radaraddon_arm";
    public static final String NBT_ARM_LOST = "radaraddon_arm_lost";
    public static final String NBT_ARM_X = "radaraddon_arm_x";
    public static final String NBT_ARM_Y = "radaraddon_arm_y";
    public static final String NBT_ARM_Z = "radaraddon_arm_z";

    private AntiRadiationHelper() {}

    public static void tagMissile(Entity missile, BlockPos emitterRadarPos) {
        if (missile == null || emitterRadarPos == null) return;
        if (!isArmCapable(missile)) return;
        CompoundTag nbt = missile.getPersistentData();
        nbt.putBoolean(NBT_ARM, true);
        nbt.putBoolean(NBT_ARM_LOST, false);
        nbt.putInt(NBT_ARM_X, emitterRadarPos.getX());
        nbt.putInt(NBT_ARM_Y, emitterRadarPos.getY());
        nbt.putInt(NBT_ARM_Z, emitterRadarPos.getZ());
    }

    /** 仅专用反辐射弹可启用反辐射制导。 */
    public static boolean isArmCapable(Entity missile) {
        if (missile == null) return false;
        if(missile instanceof com.yourname.radaraddon.fleet.FleetCruisemissileEntity f&&f.round().antiRadiation())return true;
        if (missile instanceof com.yourname.radaraddon.bread.entity.ArmmissiletansheEntity) return true;
        String n = missile.getType().toShortString().toLowerCase();
        String cn = missile.getClass().getSimpleName().toLowerCase();
        return n.contains("arm_missile") || cn.contains("armmissile");
    }

    public static boolean isArm(Entity missile) {
        return missile != null && missile.getPersistentData().getBoolean(NBT_ARM);
    }

    public static boolean hasLostLock(Entity missile) {
        return missile != null && missile.getPersistentData().getBoolean(NBT_ARM_LOST);
    }

    /**
     * @return true 仍可制导；false 已失锁（并写入 NBT）
     * 新路径请用 {@link com.yourname.radaraddon.guidance.EmitterWatch#ensureArm}（含 HOJ/记忆段）。
     */
    public static boolean ensureEmitterStillRadiating(ServerLevel level, Entity missile) {
        CompoundTag nbt = missile.getPersistentData();
        if (!nbt.getBoolean(NBT_ARM)) return true;
        if (nbt.getBoolean(NBT_ARM_LOST)) return false;

        var check = com.yourname.radaraddon.guidance.EmitterWatch.ensureArm(
                level, missile, com.yourname.radaraddon.guidance.GuidanceContract.fromEntity(missile));
        return check.guiding();
    }

    public static boolean isEmitterRadiating(ServerLevel level, BlockPos emitterPos) {
        if (level == null || emitterPos == null) return false;
        var campaign = com.yourname.radaraddon.campaign.CampaignBases.emitter(level,emitterPos);
        if(campaign!=null)return campaign.alive()&&campaign.radiating&&!com.yourname.radaraddon.campaign.CampaignSavedData.get(level).paused;
        // 索引由雷达自身每 10 tick 写入：船上方块 getBlockEntity 偶发失败时仍可信
        if (com.yourname.radaraddon.guidance.RadiatingEmitterIndex.all(level)
                .containsKey(emitterPos.immutable())) {
            return true;
        }
        if (!level.isLoaded(emitterPos)) return true; // 未知 ≠ 关机
        BlockEntity be = level.getBlockEntity(emitterPos);
        if (TrackingRadarBlockEntity.of(be) instanceof TrackingRadarBlockEntity tr) {
            return tr.isPowered() || tr.isWarmingUp();
        }
        if (be instanceof AirborneRadarBlockEntity ar) {
            return ar.isPowered();
        }
        if (be instanceof SearchRadarBlockEntity sr) {
            return sr.isPowered() || sr.isWarmingUp();
        }
        return false;
    }

    public static void loseLock(Entity missile) {
        CompoundTag nbt = missile.getPersistentData();
        nbt.putBoolean(NBT_ARM_LOST, true);
        nbt.remove("target_ship");
        nbt.remove("ai_target_ship");
        nbt.remove("radaraddon_guidance");
        nbt.remove("target_x");
        nbt.remove("target_y");
        nbt.remove("target_z");
        nbt.remove("x_target");
        nbt.remove("y_target");
        nbt.remove("z_target");
        nbt.remove("TargetX");
        nbt.remove("TargetY");
        nbt.remove("TargetZ");
        nbt.remove("homing");
        nbt.remove("guided");
    }

    @Nullable
    public static BlockPos getEmitterBlockPos(Entity missile) {
        if (missile == null || !isArm(missile)) return null;
        CompoundTag nbt = missile.getPersistentData();
        if (!nbt.contains(NBT_ARM_X)) return null;
        return new BlockPos(nbt.getInt(NBT_ARM_X), nbt.getInt(NBT_ARM_Y), nbt.getInt(NBT_ARM_Z));
    }

    /** 导弹失锁后一次偏航，不每 tick 正弦扭头（否则 FOV/模型抽搐）。 */
    public static void applyLostBallistics(Entity missile) {
        if (missile == null) return;
        missile.setNoGravity(false);
        if (missile.getPersistentData().getBoolean("radar_lost_nudge")) return;
        missile.getPersistentData().putBoolean("radar_lost_nudge", true);
        Vec3 vel = missile.getDeltaMovement();
        if (vel.lengthSqr() < 1e-6) return;
        Vec3 n = vel.normalize();
        Vec3 up = Math.abs(n.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        Vec3 side = n.cross(up);
        if (side.lengthSqr() < 1e-8) return;
        side = side.normalize();
        double yaw = 0.06;
        Vec3 next = n.add(side.scale(yaw)).normalize().scale(vel.length());
        missile.setDeltaMovement(next);
    }

    public static BlockPos resolveEmitterPos(ServerLevel level, long targetId,
                                             BlockPos fromTrackingRadar) {
        var vt = VirtualTargetRegistry.get(level, targetId);
        if (vt.isPresent()) {
            return vt.get().radarPos();
        }
        if (fromTrackingRadar != null) {
            BlockEntity be = level.getBlockEntity(fromTrackingRadar);
            if (TrackingRadarBlockEntity.of(be) instanceof TrackingRadarBlockEntity tr) {
                BlockPos bound = tr.getRadarSourceEmitter(targetId);
                if (bound != null) return bound;
            }
            if (be instanceof AirborneRadarBlockEntity ar) {
                BlockPos bound = ar.getRadarSourceEmitter(targetId);
                if (bound != null) return bound;
            }
        }
        return null;
    }
}
