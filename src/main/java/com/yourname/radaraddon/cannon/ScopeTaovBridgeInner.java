package com.yourname.radaraddon.cannon;

import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.blocks.cannon_control.CannonControllerBlockEntity;
import com.verr1.taov.blocks.cannon_control.auto_player_cannon.AutoPlayerCannonControllerBlockEntity;
import com.verr1.taov.blocks.cannon_control.big_cannon.AIBigCannonControllerBlockEntity;
import com.verr1.taov.blocks.cannon_control.player_cannon_control.PlayerCannonControllerBlockEntity;
import com.verr1.taov.mixinduck.ICannonAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.Direction.AxisDirection;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jetbrains.annotations.Nullable;

/**
 * 仅在 taov_core 已装载时由 {@link ScopeTaovBridge} 触达。
 */
final class ScopeTaovBridgeInner {

    private static final int SEARCH_CHUNK_RADIUS = 4;
    private static final double MIN_ROTATION_SPEED = 24.0;

    private ScopeTaovBridgeInner() {}

    static boolean tryClaim(ServerPlayer player, ServerLevel level, BlockPos mount) {
        ScopeTaovBridge.releasePlayer(player.getUUID());
        BatteryTelescopeBridge.releasePlayer(player.getUUID());

        PlayerCannonControllerBlockEntity ctrl = findEligibleController(player, level, mount);
        if (ctrl == null) return false;

        BlockPos ctrlPos = ctrl.getBlockPos().immutable();
        if (BatteryTelescopeBridge.isControllerClaimed(level, ctrlPos)) return false;
        if (ScopeTaovBridge.isControllerClaimed(level, ctrlPos)) return false;

        String dim = CannonScopeAttachments.dimKey(level);
        ScopeTaovBridge.Claim claim = new ScopeTaovBridge.Claim(
                player.getUUID(), ctrlPos, mount.immutable(), dim);
        ScopeTaovBridge.BY_PLAYER.put(player.getUUID(), claim);
        ScopeTaovBridge.BY_CONTROLLER.put(ScopeTaovBridge.controllerKey(dim, ctrlPos), claim);
        return true;
    }

    static boolean shouldSkipScheduleAim(Object ctrlBe) {
        if (!(ctrlBe instanceof PlayerCannonControllerBlockEntity ctrl)) return false;
        if (ctrl.getLevel() == null) return false;
        return ScopeTaovBridge.isControllerClaimed(ctrl.getLevel(), ctrl.getBlockPos());
    }

    static boolean applySteer(ServerPlayer player, ServerLevel level, BlockPos mount,
                              double targetYaw, double targetPitch) {
        ScopeTaovBridge.Claim claim = ScopeTaovBridge.BY_PLAYER.get(player.getUUID());
        if (claim == null || !claim.mount().equals(mount)) return false;
        if (!CannonScopeOccupancy.isOccupiedBy(level, mount, player.getUUID())) return false;

        BlockEntity ctrlBe = level.getBlockEntity(claim.controller());
        if (!(ctrlBe instanceof PlayerCannonControllerBlockEntity ctrl) || !ctrl.running()) {
            ScopeTaovBridge.releasePlayer(player.getUUID());
            return false;
        }
        ServerPlayer host = ctrl.playerHost();
        if (host == null || !host.getUUID().equals(player.getUUID())) {
            ScopeTaovBridge.releasePlayer(player.getUUID());
            return false;
        }

        BlockEntity mountBe = level.getBlockEntity(mount);
        if (!(mountBe instanceof ICannonAccess access) || access.taov$isRemoved()) return false;

        double yaw = ctrl.keepYawInRange(wrapYaw360(targetYaw));
        double pitch = clampPitch(targetPitch);
        if (ctrl.horizontalMode()) pitch = 0.0;

        double speed = Math.max(ctrl.rotationSpeed(), MIN_ROTATION_SPEED);
        double smooth = Math.max(1.0, ctrl.smoothAngle());

        float curYaw = access.taov$getYaw();
        float curPitch = access.taov$getPitch();
        float yawSpeed = (float) computeRotation(yaw, curYaw, smooth, speed);
        float pitchSpeed = (float) computeRotation(pitch, curPitch, smooth, speed);

        Direction dir = access.taov$getInitialDirection();
        boolean flag = dir.getAxisDirection() == AxisDirection.POSITIVE == (dir.getAxis() == Axis.X);
        float sgn = flag ? -1.0F : 1.0F;

        if (access.taov$getYawInterface() != null) {
            access.taov$getYawInterface().setSpeed(yawSpeed);
        }
        if (access.taov$getPitchInterface() != null) {
            access.taov$getPitchInterface().setSpeed(sgn * pitchSpeed);
        }
        return true;
    }

    /**
     * 对单座炮发红石开火脉冲（与 TAOV 面板 triggerFire 同款 15→0）。
     * 需占用炮镜；认领存在时必须打认领座，否则允许打占用座（仅光学进镜也能开火）。
     */
    static boolean tryFire(ServerPlayer player, ServerLevel level, BlockPos mount) {
        if (!CannonScopeOccupancy.isOccupiedBy(level, mount, player.getUUID())) return false;

        ScopeTaovBridge.Claim claim = ScopeTaovBridge.BY_PLAYER.get(player.getUUID());
        if (claim != null && !claim.mount().equals(mount)) return false;

        BlockEntity mountBe = level.getBlockEntity(mount);
        if (!(mountBe instanceof ICannonAccess access) || access.taov$isRemoved()) return false;
        if (!access.taov$isAssembled()) return false;

        var entity=access.taov$getContraption();
        if(entity!=null && entity.getContraption() instanceof MountedAircraftCannonContraption aircraft
                && com.yourname.radaraddon.tank.TankSeatSessions.token(player)!=0){
            if(!aircraft.triggerPowered()) aircraft.onRedstoneUpdate(level,entity,true,15,entity.getController());
            return true;
        }
        access.taov$fire(15, true);
        access.taov$fire(0, true);
        return true;
    }

    @Nullable
    static float[] readMountAngles(Level level, BlockPos mount) {
        BlockEntity be = level.getBlockEntity(mount);
        if (be instanceof ICannonAccess access && !access.taov$isRemoved()) {
            return new float[]{access.taov$getYaw(), access.taov$getPitch()};
        }
        return null;
    }

    private static double computeRotation(double target, double current, double smoothAngle, double rotationSpeed) {
        double err = MathUtils.angleReset(target - current);
        return MathUtils.clamp(-rotationSpeed * err / smoothAngle, rotationSpeed);
    }

    private static double wrapYaw360(double y) {
        y %= 360.0;
        if (y < 0.0) y += 360.0;
        return y;
    }

    private static double clampPitch(double pitch) {
        double p = Math.IEEEremainder(pitch, 360.0);
        return Math.max(-85.0, Math.min(60.0, p));
    }

    @Nullable
    private static PlayerCannonControllerBlockEntity findEligibleController(
            ServerPlayer player, ServerLevel level, BlockPos mount) {
        int cx0 = (mount.getX() >> 4) - SEARCH_CHUNK_RADIUS;
        int cx1 = (mount.getX() >> 4) + SEARCH_CHUNK_RADIUS;
        int cz0 = (mount.getZ() >> 4) - SEARCH_CHUNK_RADIUS;
        int cz1 = (mount.getZ() >> 4) + SEARCH_CHUNK_RADIUS;

        for (int cx = cx0; cx <= cx1; cx++) {
            for (int cz = cz0; cz <= cz1; cz++) {
                LevelChunk chunk = com.yourname.radaraddon.world.LoadedBlocks.chunk(level, cx, cz);
                if (chunk == null) continue;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (!(be instanceof PlayerCannonControllerBlockEntity ctrl)) continue;
                    if (!ctrl.running()) continue;
                    ServerPlayer host = ctrl.playerHost();
                    if (host == null || !host.getUUID().equals(player.getUUID())) continue;
                    if (!linksMount(ctrl, mount)) continue;
                    return ctrl;
                }
            }
        }
        return null;
    }

    /** CREW-P3 (card review 8.2 H3): see {@link ScopeTaovBridge#taovHold}. */
    static int taovHold(ServerLevel yard, BlockPos mount) {
        int cx0 = (mount.getX() >> 4) - SEARCH_CHUNK_RADIUS, cx1 = (mount.getX() >> 4) + SEARCH_CHUNK_RADIUS;
        int cz0 = (mount.getZ() >> 4) - SEARCH_CHUNK_RADIUS, cz1 = (mount.getZ() >> 4) + SEARCH_CHUNK_RADIUS;
        int hold = ScopeTaovBridge.TAOV_FREE;
        for (int cx = cx0; cx <= cx1; cx++) {
            for (int cz = cz0; cz <= cz1; cz++) {
                LevelChunk chunk = com.yourname.radaraddon.world.LoadedBlocks.chunk(yard, cx, cz);
                if (chunk == null) continue;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (!(be instanceof CannonControllerBlockEntity ctrl) || !linksAny(ctrl, mount)) continue;
                    if (be instanceof AIBigCannonControllerBlockEntity || be instanceof AutoPlayerCannonControllerBlockEntity) {
                        hold = Math.max(hold, ScopeTaovBridge.TAOV_AI);
                    } else if (be instanceof PlayerCannonControllerBlockEntity p) {
                        if (p.running()) return ScopeTaovBridge.TAOV_HELD;
                    } else {
                        return ScopeTaovBridge.TAOV_HELD;
                    }
                }
            }
        }
        return hold;
    }

    /** LOADER-OPEN-1: every TAOV cannon controller (any kind) linked to {@code mount}, loaded chunks only (as taovHold). */
    static java.util.List<BlockPos> linkedControllers(ServerLevel yard, BlockPos mount) {
        java.util.List<BlockPos> out = new java.util.ArrayList<>();
        int cx0 = (mount.getX() >> 4) - SEARCH_CHUNK_RADIUS, cx1 = (mount.getX() >> 4) + SEARCH_CHUNK_RADIUS;
        int cz0 = (mount.getZ() >> 4) - SEARCH_CHUNK_RADIUS, cz1 = (mount.getZ() >> 4) + SEARCH_CHUNK_RADIUS;
        for (int cx = cx0; cx <= cx1; cx++) {
            for (int cz = cz0; cz <= cz1; cz++) {
                LevelChunk chunk = com.yourname.radaraddon.world.LoadedBlocks.chunk(yard, cx, cz);
                if (chunk == null) continue;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (be instanceof CannonControllerBlockEntity ctrl && linksAny(ctrl, mount)) out.add(be.getBlockPos().immutable());
                }
            }
        }
        return out;
    }

    private static boolean linksAny(CannonControllerBlockEntity ctrl, BlockPos mount) {
        for (ICannonAccess c : ctrl.all()) {
            if (c != null && mount.equals(c.taov$getBlockPos())) return true;
        }
        return false;
    }

    private static boolean linksMount(PlayerCannonControllerBlockEntity ctrl, BlockPos mount) {
        try {
            for (ICannonAccess c : ctrl.all()) {
                if (c != null && mount.equals(c.taov$getBlockPos())) return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }
}
