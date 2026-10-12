package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.block.PeriscopeBlock;
import com.yourname.radaraddon.block.entity.PeriscopeBlockEntity;
import com.yourname.radaraddon.client.PeriscopeClientController;
import com.yourname.radaraddon.client.PeriscopeFeedPoseCache;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VSCompat;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 潜望镜头位姿：墙屏抓帧与进镜共用。
 * <p>
 * 墙屏只保存相对 FACING 的偏移；tip / 绝对朝向每帧用船体变换重算，船动就跟着动。
 */
public final class PeriscopePoseHelper {

    public static final float TIP_BASE = 0.85f;

    private PeriscopePoseHelper() {}

    /**
     * 解析墙屏/抓帧用位姿：操作中用直播；否则用相对偏移 + 当前船体 tip/朝向。
     */
    @Nullable
    public static PeriscopeViewPose resolve(Level level, BlockPos periPos) {
        if (level == null || periPos == null) return null;
        BlockEntity existing = ExistingBlockEntities.get(level, periPos);

        if (com.yourname.radaraddon.client.LaserPodClientController.isActive()
                && periPos.equals(com.yourname.radaraddon.client.LaserPodClientController.getActivePos())) {
            Vec3 tip = com.yourname.radaraddon.client.LaserPodClientController.getTipPos();
            if (tip == null) tip = computeLaserPodTip(level, periPos);
            if (tip == null) return null;
            return new PeriscopeViewPose(tip,
                    com.yourname.radaraddon.client.LaserPodClientController.getLookYaw(),
                    com.yourname.radaraddon.client.LaserPodClientController.getLookPitch(),
                    0f, true);
        }

        if (existing instanceof com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity pod) {
            Vec3 tip = computeLaserPodTip(level, periPos);
            if (tip == null) return null;
            BlockState st = pod.getBlockState();
            Vec3 look = pod.computeLookDir(st);
            float yaw = wrapYaw(baseYaw(look));
            float pitch = clampPitch(pitchFromDir(look));
            // 相对偏移还原世界朝向（computeLookDir 已是世界向）
            return new PeriscopeViewPose(tip, yaw, pitch, 0f, pod.getUser() != null);
        }

        if (PeriscopeClientController.isActive
                && periPos.equals(PeriscopeClientController.activePeriscopePos)) {
            Vec3 tip = PeriscopeClientController.getTipPos();
            if (tip == null) tip = computeTip(level, periPos, PeriscopeClientController.getMastHeight());
            if (tip == null) return null;
            return new PeriscopeViewPose(tip,
                    PeriscopeClientController.getLookYaw(),
                    PeriscopeClientController.getLookPitch(),
                    PeriscopeClientController.getMastHeight(),
                    true);
        }

        float mast;
        float yawOff;
        float pitchOff;
        boolean fromOp = false;

        PeriscopeFeedPoseCache cache = PeriscopeClientController.getFeedPoseCache(periPos);
        if (cache != null) {
            mast = cache.mast;
            yawOff = cache.yawOffset;
            pitchOff = cache.pitchOffset;
        } else if (existing instanceof PeriscopeBlockEntity be) {
            mast = be.getMastHeight();
            yawOff = be.getLensYaw();
            pitchOff = be.getLensPitch();
            fromOp = be.getUser() != null;

            Vec3 tipDirProbe = computeTipDir(level, periPos);
            if (tipDirProbe != null && !be.isLensLookRelative()) {
                // 旧存档：BE 里是绝对世界朝向，转成相对偏移
                yawOff = wrapYaw(yawOff - baseYaw(tipDirProbe));
                pitchOff = clampPitch(pitchOff - pitchFromDir(tipDirProbe));
            }
        } else {
            return null;
        }

        Vec3 tip = computeTip(level, periPos, mast);
        Vec3 tipDir = computeTipDir(level, periPos);
        if (tip == null || tipDir == null) return null;
        float yaw = wrapYaw(baseYaw(tipDir) + yawOff);
        float pitch = clampPitch(pitchFromDir(tipDir) + pitchOff);
        return new PeriscopeViewPose(tip, yaw, pitch, mast, fromOp);
    }

    @Nullable
    public static Vec3 computeLaserPodTip(Level level, BlockPos pos) {
        double sx = pos.getX() + 0.5;
        double sy = pos.getY() + 0.5;
        double sz = pos.getZ() + 0.5;
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
        if (ship == null) ship = VSCompat.getShipAt(level, pos);
        if (ship != null) {
            Vec3 worldBlock = VS2ReflectionHelper.shipyardPosToWorld(ship, sx, sy, sz);
            if (worldBlock != null) return worldBlock.add(0, 0.25, 0);
        }
        return new Vec3(sx, sy + 0.25, sz);
    }

    /** 与进镜 refreshTip 相同的世界 tip（无稳定器）。 */
    @Nullable
    public static Vec3 computeTip(Level level, BlockPos periPos, float mast) {
        BlockState state = ExistingBlockEntities.blockState(level, periPos);
        if (!(state.getBlock() instanceof PeriscopeBlock)) return null;
        Direction facing = state.getValue(PeriscopeBlock.FACING);
        if (facing.getAxis().isVertical()) facing = Direction.NORTH;

        Vec3 localUp = new Vec3(0, 1, 0);
        double sx = periPos.getX() + 0.5;
        double sy = periPos.getY() + 0.5;
        double sz = periPos.getZ() + 0.5;

        Object ship = VS2ReflectionHelper.getShipManagingPos(level, periPos);
        if (ship == null) ship = VSCompat.getShipAt(level, periPos);
        if (ship != null) {
            Vec3 worldBlock = VS2ReflectionHelper.shipyardPosToWorld(ship, sx, sy, sz);
            Vec3 worldUp = VS2ReflectionHelper.transformDirectionToWorld(ship, localUp);
            if (worldBlock != null && worldUp != null) {
                return worldBlock.add(worldUp.normalize().scale(TIP_BASE + mast));
            }
        }
        return new Vec3(sx, sy, sz).add(localUp.scale(TIP_BASE + mast));
    }

    /** 默认视线方向（方块 FACING → 世界），与进镜 tipDir 基准一致。 */
    @Nullable
    public static Vec3 computeTipDir(Level level, BlockPos periPos) {
        BlockState state = ExistingBlockEntities.blockState(level, periPos);
        if (!(state.getBlock() instanceof PeriscopeBlock)) return null;
        Direction facing = state.getValue(PeriscopeBlock.FACING);
        if (facing.getAxis().isVertical()) facing = Direction.NORTH;
        Vec3 localLook = Vec3.atLowerCornerOf(facing.getNormal()).normalize();

        Object ship = VS2ReflectionHelper.getShipManagingPos(level, periPos);
        if (ship == null) ship = VSCompat.getShipAt(level, periPos);
        if (ship != null) {
            Vec3 worldLook = VS2ReflectionHelper.transformDirectionToWorld(ship, localLook);
            if (worldLook != null) return worldLook.normalize();
        }
        return localLook;
    }

    public static float baseYaw(Vec3 dir) {
        if (dir == null) return 0f;
        if (Math.abs(dir.y) > 0.99f) return 0f;
        return (float) Math.toDegrees(Math.atan2(-dir.x, dir.z));
    }

    public static float pitchFromDir(Vec3 dir) {
        if (dir == null) return 0f;
        double h = Math.sqrt(dir.x * dir.x + dir.z * dir.z);
        return (float) Math.toDegrees(Math.atan2(-dir.y, h));
    }

    public static float wrapYaw(float yaw) {
        while (yaw > 180f) yaw -= 360f;
        while (yaw < -180f) yaw += 360f;
        return yaw;
    }

    public static float clampPitch(float pitch) {
        return Mth.clamp(pitch, -89.5f, 89.5f);
    }
}
