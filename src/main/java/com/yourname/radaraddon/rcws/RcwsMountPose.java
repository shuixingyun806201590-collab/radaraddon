package com.yourname.radaraddon.rcws;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * 武器站转轴和炮口。俯仰绕炮管轴线，不绕底座底边，避免炮管插进转台。
 * 炮弹从炮口前方生成，和模型用同一套转角。
 */
public final class RcwsMountPose {

    private static final double AHEAD = 0.35;

    private RcwsMountPose() {}

    public static float faceYaw(Direction facing) {
        if (facing == Direction.EAST) return 90.0F;
        if (facing == Direction.SOUTH) return 180.0F;
        if (facing == Direction.WEST) return 270.0F;
        return 0.0F;
    }

    public static float restYaw(Direction facing) {
        if (facing == Direction.SOUTH) return 0.0F;
        if (facing == Direction.EAST) return -90.0F;
        if (facing == Direction.WEST) return 90.0F;
        return 180.0F;
    }

    public static float[] yawPivot(boolean heavy) {
        return new float[]{0.5F, 0.5F, 0.5F};
    }

    /** 重机炮耳轴在炮身中线 y=23、z=11。机枪在 y=21.5、z=11。 */
    public static float[] pitchPivot(boolean heavy) {
        if (heavy) return new float[]{0.5F, 23.0F / 16.0F, 11.0F / 16.0F};
        return new float[]{0.5F, 21.5F / 16.0F, 11.0F / 16.0F};
    }

    /** The unchanged type-1 green model's gun group pivots at (8,20,8). */
    public static float[] legacyPitchPivot() {
        return new float[]{0.5F, 20.0F / 16.0F, 0.5F};
    }

    /** 吊舱转台中心。立方体都绕这一点摆，偏航必须绕它。组原点 (0,-1.5,2) 不是转轴。 */
    public static float[] podYawPivot() {
        return new float[]{8.0F / 16.0F, 8.47929F / 16.0F, 8.05F / 16.0F};
    }

    /** 吊舱耳轴，取炮管组原点。炮身和炮管一起绕它俯仰。 */
    public static float[] podPitchPivot() {
        return new float[]{8.0F / 16.0F, 4.9F / 16.0F, 8.25F / 16.0F};
    }

    public static Vec3 look(float yaw, float pitch) {
        float yr = yaw * Mth.DEG_TO_RAD;
        float pr = pitch * Mth.DEG_TO_RAD;
        double xz = Math.cos(pr);
        return new Vec3(-Math.sin(yr) * xz, -Math.sin(pr), Math.cos(yr) * xz);
    }

    public static Vec3 muzzle(BlockPos pos, BlockState state, float yaw, float pitch) {
        if (state.getBlock() instanceof CannonTurretBlock) {
            Vec3 tip = gimbal(pos, state, yaw, pitch, new Vec3(0.5, 5.10 / 16.0, -1.0));
            return tip.add(look(yaw, pitch).scale(AHEAD));
        }
        boolean heavy = state.getBlock() instanceof HeavyRcwsBlock;
        boolean legacy = state.getBlock() instanceof LegacyMgRcwsBlock;
        Vec3 local = heavy
                ? new Vec3(0.5, 23.0 / 16.0, -37.0 / 16.0)
                : new Vec3(0.5, (legacy ? 21.0 : 21.5) / 16.0, -1.0);
        Direction facing = Direction.NORTH;
        if (state.hasProperty(MgRcwsBlock.FACING)) {
            facing = state.getValue(MgRcwsBlock.FACING);
        }
        float[] yawPivot = yawPivot(heavy);
        float[] pitchPivot = legacy ? legacyPitchPivot() : pitchPivot(heavy);
        Vec3 point = spinX(local, pitchPivot[0], pitchPivot[1], pitchPivot[2], -pitch);
        point = spinY(point, yawPivot[0], yawPivot[1], yawPivot[2], -(yaw - restYaw(facing)));
        point = spinY(point, 0.5, 0.5, 0.5, -faceYaw(facing));
        Vec3 tip = new Vec3(pos.getX() + point.x, pos.getY() + point.y, pos.getZ() + point.z);
        return tip.add(look(yaw, pitch).scale(AHEAD));
    }

    /**
     * 取景位置。重机炮在观瞄前缘，观瞄只跟水平转，不跟炮管俯仰。
     * 机枪没有观瞄，镜头放在机匣上方，跟枪一起俯仰。
     */
    public static Vec3 optic(BlockPos pos, BlockState state, float yaw, float pitch) {
        if (state.getBlock() instanceof CannonTurretBlock) {
            return gimbal(pos, state, yaw, pitch, new Vec3(0.5, 7.2 / 16.0, 8.25 / 16.0));
        }
        boolean heavy = state.getBlock() instanceof HeavyRcwsBlock;
        Direction facing = Direction.NORTH;
        if (state.hasProperty(MgRcwsBlock.FACING)) {
            facing = state.getValue(MgRcwsBlock.FACING);
        }
        float[] yawPivot = yawPivot(heavy);
        Vec3 point;
        if (heavy) {
            Vec3 local = new Vec3(19.5 / 16.0, 14.5 / 16.0, -4.5 / 16.0);
            point = spinY(local, yawPivot[0], yawPivot[1], yawPivot[2], -(yaw - restYaw(facing)));
        } else {
            boolean legacy = state.getBlock() instanceof LegacyMgRcwsBlock;
            Vec3 local = legacy ? new Vec3(0.5, 24.0 / 16.0, 4.0 / 16.0)
                    : new Vec3(0.5, 23.5 / 16.0, 2.0 / 16.0);
            float[] pitchPivot = legacy ? legacyPitchPivot() : pitchPivot(false);
            point = spinX(local, pitchPivot[0], pitchPivot[1], pitchPivot[2], -pitch);
            point = spinY(point, yawPivot[0], yawPivot[1], yawPivot[2], -(yaw - restYaw(facing)));
        }
        point = spinY(point, 0.5, 0.5, 0.5, -faceYaw(facing));
        return new Vec3(pos.getX() + point.x, pos.getY() + point.y, pos.getZ() + point.z);
    }

    /** 和 {@link #look} 互逆。正俯仰朝下。 */
    public static float[] yawPitch(Vec3 dir) {
        if (dir == null || dir.lengthSqr() < 1.0E-8) return new float[]{0.0F, 0.0F};
        double x = dir.x;
        double y = dir.y;
        double z = dir.z;
        double horiz = Math.sqrt(x * x + z * z);
        float yaw = (float) Math.toDegrees(Math.atan2(-x, z));
        float pitch = (float) Math.toDegrees(Math.atan2(-y, horiz));
        return new float[]{Mth.wrapDegrees(yaw), pitch};
    }

    /** 方块坐标换成世界坐标。不在船上就原样返回。 */
    public static Vec3 worldPoint(Level level, BlockPos pos, Vec3 blockPoint) {
        if (blockPoint == null) return null;
        // PL-023 P1b: a station on an active turret is carried round with it first (unchanged otherwise)
        blockPoint = com.yourname.radaraddon.turret.TurretFrames.point(level, pos, blockPoint, 1.0F);
        Object ship = shipOf(level, pos);
        if (ship == null) return blockPoint;
        Vec3 world = VS2ReflectionHelper.shipyardPosToWorld(ship, blockPoint.x, blockPoint.y, blockPoint.z);
        return world == null ? blockPoint : world;
    }

    public static Vec3 worldLook(Level level, BlockPos pos, float yaw, float pitch) {
        Vec3 local = com.yourname.radaraddon.turret.TurretFrames.direction(level, pos, look(yaw, pitch), 1.0F);
        Object ship = shipOf(level, pos);
        if (ship == null) return local;
        Vec3 world = VS2ReflectionHelper.transformDirectionToWorld(ship, local);
        if (world == null || world.lengthSqr() < 1.0E-8) return local;
        return world.normalize();
    }

    /** 世界方向换回炮塔自己的偏航俯仰所用的方向。 */
    public static Vec3 localDir(Level level, BlockPos pos, Vec3 worldDir) {
        if (worldDir == null) return null;
        Object ship = shipOf(level, pos);
        // PL-023 P1b: after the carrier, back through the turret's turn (unchanged when not on an active turret)
        if (ship == null) return com.yourname.radaraddon.turret.TurretFrames.directionToBuilt(level, pos, worldDir, 1.0F);
        Vec3 origin = worldPoint(level, pos, Vec3.atCenterOf(pos));
        if (origin == null) return worldDir;
        Vec3 a = VS2ReflectionHelper.worldPosToShipyard(ship, origin.x, origin.y, origin.z);
        Vec3 b = VS2ReflectionHelper.worldPosToShipyard(ship,
                origin.x + worldDir.x, origin.y + worldDir.y, origin.z + worldDir.z);
        if (a == null || b == null) return worldDir;
        Vec3 local = b.subtract(a);
        if (local.lengthSqr() < 1.0E-8) return worldDir;
        return com.yourname.radaraddon.turret.TurretFrames.directionToBuilt(level, pos, local.normalize(), 1.0F);
    }

    public static long ownShip(Level level, BlockPos pos) {
        Object ship = shipOf(level, pos);
        if (ship == null) return 0L;
        return VS2ReflectionHelper.getShipId(ship);
    }

    private static Object shipOf(Level level, BlockPos pos) {
        if (level == null || pos == null) return null;
        if (!VS2ReflectionHelper.isVS2Present() || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return null;
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
        if (ship != null) return ship;
        if (Math.abs(pos.getX()) < 100000 && Math.abs(pos.getZ()) < 100000) return null;
        java.util.List<Object> ships = VS2ReflectionHelper.getAllShips(level);
        if (ships == null) return null;
        double x = pos.getX() + 0.5;
        double y = pos.getY() + 0.5;
        double z = pos.getZ() + 0.5;
        for (Object each : ships) {
            if (each == null) continue;
            net.minecraft.world.phys.AABB yard = VS2ReflectionHelper.getShipyardAABB(each);
            if (yard != null && yard.contains(x, y, z)) return each;
        }
        return null;
    }

    /** 吊舱先绕耳轴俯仰，再绕转台偏航，最后跟方块朝向。和模型同一套轴。 */
    private static Vec3 gimbal(BlockPos pos, BlockState state, float yaw, float pitch, Vec3 local) {
        Direction facing = Direction.NORTH;
        if (state.hasProperty(CannonTurretBlock.FACING)) {
            facing = state.getValue(CannonTurretBlock.FACING);
        }
        float[] pitchPivot = podPitchPivot();
        float[] yawPivot = podYawPivot();
        Vec3 point = spinX(local, pitchPivot[0], pitchPivot[1], pitchPivot[2], -pitch);
        point = spinY(point, yawPivot[0], yawPivot[1], yawPivot[2], -(yaw - restYaw(facing)));
        point = spinY(point, 0.5, 0.5, 0.5, -faceYaw(facing));
        return new Vec3(pos.getX() + point.x, pos.getY() + point.y, pos.getZ() + point.z);
    }

    private static Vec3 spinY(Vec3 point, double px, double py, double pz, float deg) {
        double rad = Math.toRadians(deg);
        double c = Math.cos(rad);
        double s = Math.sin(rad);
        double x = point.x - px;
        double z = point.z - pz;
        return new Vec3(px + x * c + z * s, point.y, pz - x * s + z * c);
    }

    private static Vec3 spinX(Vec3 point, double px, double py, double pz, float deg) {
        double rad = Math.toRadians(deg);
        double c = Math.cos(rad);
        double s = Math.sin(rad);
        double y = point.y - py;
        double z = point.z - pz;
        return new Vec3(point.x, py + y * c - z * s, pz + y * s + z * c);
    }
}
