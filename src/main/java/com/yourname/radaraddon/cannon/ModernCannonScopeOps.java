package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.guidance.LaserIlluminationIndex;
import com.yourname.radaraddon.guidance.LaserIlluminationSnap;
import com.yourname.radaraddon.network.EnterModernCannonScopePacket;
import com.yourname.radaraddon.network.ModernCannonScopeRangePacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 现代炮镜：绑定、进镜、激光测距。顶层类，无内部类型。
 */
public final class ModernCannonScopeOps {

    public static final double ENTER_RANGE = 24.0;
    public static final double LASE_RANGE = 384.0;
    private static final long ENTER_GUARD_TICKS = 12L;
    private static final Map<UUID, Long> ENTER_GUARD = new ConcurrentHashMap<>();

    private ModernCannonScopeOps() {}

    public static void markExit(UUID player, ServerLevel level) {
        if (player == null || level == null) return;
        ENTER_GUARD.put(player, level.getGameTime());
        CannonScopeGps.clear(player);
    }

    public static boolean enterBlocked(UUID player, ServerLevel level) {
        if (player == null || level == null) return false;
        Long t = ENTER_GUARD.get(player);
        return t != null && level.getGameTime() - t < ENTER_GUARD_TICKS;
    }

    public static boolean bind(ServerPlayer player, ServerLevel level, BlockPos mount, ItemStack stack) {
        if (player == null || level == null || mount == null || stack == null || stack.isEmpty()) return false;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return false;
        var master = com.yourname.radaraddon.turret.TurretRingBlock.resolveMaster(level, mount);
        if (master != null) mount = master.getBlockPos();
        BlockEntity be = ExistingBlockEntities.sensorAt(level, mount);
        if (!CannonScopeAim.isScopeMount(be)) {                                // user 11-18: a turret trunnion binds too
            player.displayClientMessage(Component.literal("§c请对准火炮底座绑定"), true);
            return false;
        }
        byte side = CannonScopeAttachments.sideFromPlayer(level, mount, player);
        int camFwd = ModernCannonScopeBind.camFwd(stack);
        ModernCannonScopeBind.writeBind(stack, level, mount, side, camFwd);
        String sideTxt = side < 0 ? "左" : "右";
        player.displayClientMessage(Component.literal("§a已绑定现代炮镜（镜头" + sideTxt + "侧）· 短按进镜 / 空手右键已放的炮镜"), true);
        return true;
    }

    public static void tryEnter(ServerPlayer player, ServerLevel level, ItemStack stack) {
        if (player == null || level == null || stack == null) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
        if (ModernCannonScopeBind.isRcws(stack)) {
            player.displayClientMessage(Component.literal("§e把炮镜放在地上，再右键那块炮镜"), true);
            return;
        }
        if (enterBlocked(player.getUUID(), level)) return;
        if (!ModernCannonScopeBind.isBound(stack) || !ModernCannonScopeBind.dimMatches(stack, level)) {
            player.displayClientMessage(Component.literal("§e先用炮镜右键火炮底座绑定"), true);
            return;
        }
        BlockPos mount = ModernCannonScopeBind.mountOf(stack);
        if (mount == null) return;
        enterAt(player, level, mount, stack);
    }

    public static void enterAt(ServerPlayer player, ServerLevel level, BlockPos mount, ItemStack stack) {
        int camSide = stack == null ? 1 : ModernCannonScopeBind.camSide(stack);
        int camFwd = stack == null ? 0 : ModernCannonScopeBind.camFwd(stack);
        enterAt(player, level, mount, stack, camFwd, camSide);
    }

    public static void enterFromBlock(ServerPlayer player, ServerLevel level, BlockPos scopePos,
                                      com.yourname.radaraddon.block.entity.ModernCannonScopeBlockEntity be) {
        if (player == null || level == null || scopePos == null || be == null) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
        if (enterBlocked(player.getUUID(), level)) return;
        BlockPos mount = be.mountPos();
        if (mount == null) {
            if (!be.tryAutoBind()) {
                player.displayClientMessage(Component.literal("§e附近没有火炮底座，先用炮镜右键炮座绑定"), true);
                return;
            }
            mount = be.mountPos();
        }
        if (mount == null) return;
        Vec3 console = com.yourname.radaraddon.block.entity.CannonScopeBlockEntity.worldPos(level, scopePos);
        if (player.distanceToSqr(console) > ENTER_RANGE * ENTER_RANGE) {
            player.displayClientMessage(Component.literal("§e离炮镜太远"), true);
            return;
        }
        enterAt(player, level, mount, null, be.camFwd(), be.camSide(), false, scopePos);   // SCOPE-M1 H1: the block is the anchor
    }

    public static void enterAt(ServerPlayer player, ServerLevel level, BlockPos mount, @Nullable ItemStack stack,
                               int camFwd, int camSide) {
        enterAt(player, level, mount, stack, camFwd, camSide, true);
    }

    public static void enterAt(ServerPlayer player, ServerLevel level, BlockPos mount, @Nullable ItemStack stack,
                               int camFwd, int camSide, boolean checkMountDist) {
        enterAt(player, level, mount, stack, camFwd, camSide, checkMountDist, mount);
    }

    /**
     * SCOPE-M1 (card 3.1.2 / 3.1.3): {@code anchor} = where the lone packets are judged from afterwards (the scope block for a
     * block entry, else the mount); refused while the crew lays this gun (user 11-18 Q1: the two paths never share a gun).
     */
    public static void enterAt(ServerPlayer player, ServerLevel level, BlockPos mount, @Nullable ItemStack stack,
                               int camFwd, int camSide, boolean checkMountDist, BlockPos anchor) {
        if (player == null || level == null || mount == null) return;
        if (com.yourname.radaraddon.crew.CrewGun.crewHolds(level, mount)) {
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable("radaraddon.scope_m1.crew_busy"), true);
            return;
        }
        BlockEntity be = ExistingBlockEntities.sensorAt(level, mount);
        if (checkMountDist && stack!=null && (com.yourname.radaraddon.tank.TankTopology.groupedOptic(level,be)
                || be instanceof com.yourname.radaraddon.rcws.RcwsStationBlockEntity
                || be instanceof com.yourname.radaraddon.rcws.DualTurretEntity
                || be instanceof com.yourname.radaraddon.ordnance.OrdinanceTelBlockEntity
                || be instanceof com.yourname.radaraddon.turret.TurretRingBlockEntity r && !r.groups().isEmpty())) {
            Vec3 point=VsShipCache.getBlockWorldPos(level,mount);
            if(point==null || player.distanceToSqr(point)>ENTER_RANGE*ENTER_RANGE){
                player.displayClientMessage(Component.literal("离炮座太远"),true);return;
            }
            com.yourname.radaraddon.tank.TankSeatSessions.openOptic(player,be);
            return;
        }
        if (be instanceof com.yourname.radaraddon.rcws.RcwsStationBlockEntity) {
            player.displayClientMessage(Component.literal("§e把炮镜放在地上，再右键那块炮镜"), true);
            return;
        }
        if (be instanceof com.yourname.radaraddon.turret.TurretTrunnionBlockEntity) {
            // user 11-18: the lone scope path steers / fires CBC mounts only; on a turret the modern scope is the crew's sight
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable("radaraddon.scope_m1.turret_crew_only"), true);
            return;
        }
        com.yourname.radaraddon.turret.TurretRingBlockEntity ring =
                com.yourname.radaraddon.turret.TurretRingBlock.resolveMaster(level, mount);
        if (ring != null) {
            mount = ring.getBlockPos();
            be = ring;
            if (!ring.active()) {
                ring.assemble();
                player.displayClientMessage(Component.literal("§e炮塔座圈正在组装，请稍候再进镜"), true);
                return;
            }
        }
        boolean tank = be instanceof com.yourname.radaraddon.tank.ITankMainGun || ring != null;
        if (be instanceof com.yourname.radaraddon.tank.ITankMainGun && (com.yourname.radaraddon.tank.TankSeatSessions.controls(level, mount)
                || be instanceof com.yourname.radaraddon.tank.TankCannonBlockEntity gun && !gun.mayOperate(player))) {
            player.displayClientMessage(Component.translatable("radaraddon.scope_m1.crew_busy"), true);
            return;
        }
        if (!tank && !CannonScopeAim.isMount(be)) {
            player.displayClientMessage(Component.literal("§c绑定的炮座已失效"), true);
            return;
        }
        if (!tank && !CannonScopeAim.isAssembled(be)) {
            player.displayClientMessage(Component.literal("§e炮架未组装，请先组装再进镜"), true);
            return;
        }
        Vec3 world;
        try {
            world = VsShipCache.getBlockWorldPos(level, mount);
        } catch (Throwable t) {
            world = new Vec3(mount.getX() + 0.5, mount.getY() + 0.5, mount.getZ() + 0.5);
        }
        if (checkMountDist && player.distanceToSqr(world) > ENTER_RANGE * ENTER_RANGE) {
            player.displayClientMessage(Component.literal("§e离炮座太远"), true);
            return;
        }
        if (!CannonScopeOccupancy.tryOccupy(level, mount, player.getUUID())) {
            CannonScopeOccupancy.busy(player,mount);
            return;
        }
        ScopeAloneGuard.anchor(player.getUUID(), mount, anchor);
        CannonScopeSettings.Data mag = ModernCannonScopeBind.magOrDefault(stack);
        int rangeZero = CannonScopeSettings.readRangeZero(stack);
        if (tank) CannonScopeGps.clear(player.getUUID());
        boolean taovSteer = tank || ScopeTaovBridge.tryClaim(player, level, mount);
        RadarAddonNetwork.sendToClient(player, new EnterModernCannonScopePacket(
                mount, mag.defaultMag(), mag.maxMag(), rangeZero, taovSteer,
                (byte) camFwd, (byte) camSide));
        CannonScopeOccupancy.sendLoadout(player, level, mount);
    }

    public static void lase(ServerPlayer player, ServerLevel level, ItemStack stack) {
        int camSide = stack == null ? 1 : ModernCannonScopeBind.camSide(stack);
        int camFwd = stack == null ? 0 : ModernCannonScopeBind.camFwd(stack);
        laseOccupied(player, level, camFwd, camSide);
    }

    public static void laseOccupied(ServerPlayer player, ServerLevel level, int camFwd, int camSide) {
        if (player == null || level == null) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
        BlockPos mount = CannonScopeOccupancy.mountHeldBy(level, player.getUUID());
        if (mount == null) return;
        CannonScopeGpsHold gps = CannonScopeGps.get(player.getUUID());
        // SCOPE-M1 (card 3.1.5, review M1): the M1 rangefinder (CrewLaser: the spot's rays, multi-return, MC-scale gates);
        // laseMount / laseSight stay as they were (CC turrets use laseMount)
        var nativeGun = TankCannonScope.gun(level, mount);
        var nativeRing = nativeGun == null ? TankCannonScope.ring(level, mount) : null;
        boolean tankScope = nativeGun != null || nativeRing != null;
        ModernCannonScopeLase hit = !tankScope ? laseM1(level, mount, camSide, camFwd, gps)
                : gps != null && gps.hasSight ? laseSight(level, mount, camSide, camFwd, gps.sightYaw, gps.sightPitch)
                : laseMount(level, mount, camSide, camFwd);
        // SCOPE-M1 (review 8.1.1 / R1): only an OK lase lays the gun (the single gun-write path: the GPS hold's superelevation)
        if (nativeGun != null) {
            if (gps == null) {
                float[] angles = TankCannonScope.angles(nativeGun, 1);
                CannonScopeGps.noteSight(player.getUUID(), mount, angles[0], angles[1]);
                gps = CannonScopeGps.get(player.getUUID());
            }
            gps.tankRange = hit.ok ? hit.range : 0;
            TankCannonScope.steer(player, level, nativeGun, gps.sightYaw, gps.sightPitch);
        } else if (nativeRing != null) {
            if (gps == null) {
                float[] angles = TankCannonScope.ringAngles(nativeRing, 1);
                CannonScopeGps.noteSight(player.getUUID(), mount, angles[0], angles[1]);
                gps = CannonScopeGps.get(player.getUUID());
            }
            gps.tankRange = hit.ok ? hit.range : 0;
            TankCannonScope.steerRing(player, level, nativeRing, gps.sightYaw, gps.sightPitch);
        } else if (hit.ok) {
            CannonScopeAimSample samp = gps != null && gps.hasSight
                    ? CannonScopeAim.sampleModernSight(level, mount, 1f, camSide, camFwd, gps.sightYaw, gps.sightPitch)
                    : CannonScopeAim.sampleModern(level, mount, 1f, camSide, camFwd);
            Vec3 gun = samp != null ? samp.tip() : new Vec3(hit.x, hit.y, hit.z);
            CannonScopeGps.layFromHit(level, player.getUUID(), mount, gun, new Vec3(hit.x, hit.y, hit.z));
            if (gps != null && gps.hasSight) {
                ScopeTaovBridge.applySteer(player, level, mount, gps.sightYaw,
                        CannonScopeGps.gunPitch(player.getUUID(), gps.sightPitch));
            }
        }
        RadarAddonNetwork.sendToClient(player, new ModernCannonScopeRangePacket(
                mount, hit.range, hit.x, hit.y, hit.z, hit.ok));
        publishIllumination(level, mount, hit, player.getUUID());
    }

    public static UUID turretLaseKey(BlockPos mount) {
        long k = mount == null ? 0L : mount.asLong();
        return UUID.nameUUIDFromBytes(("radaraddon:turret-lase:" + k).getBytes(StandardCharsets.UTF_8));
    }

    public static void publishIllumination(ServerLevel level, BlockPos mount, ModernCannonScopeLase hit, UUID key) {
        if (level == null || mount == null || hit == null || !hit.ok || key == null) return;
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, mount);
        long shipId = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
        int iff = shipId != 0L ? IffRegistry.get(level, shipId) : 0;
        Vec3 aim = new Vec3(hit.x, hit.y, hit.z);
        Vec3 op = VsShipCache.getBlockWorldPos(level, mount);
        LaserIlluminationIndex.putHandheld(level, key, new LaserIlluminationSnap(
                LaserIlluminationSnap.HANDHELD, 2, iff, aim, op, key, null, shipId));
    }

    public static ModernCannonScopeLase laseMount(ServerLevel level, BlockPos mount, int camSide, int camFwd) {
        if (level == null || mount == null) return ModernCannonScopeLase.MISS;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return ModernCannonScopeLase.MISS;
        CannonScopeAimSample samp = CannonScopeAim.sampleModern(level, mount, 1f, camSide, camFwd);
        if (samp == null || samp.look() == null) return ModernCannonScopeLase.MISS;
        Vec3 from = samp.tip();
        Vec3 look = samp.look().normalize();
        Vec3 to = from.add(look.scale(LASE_RANGE));
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, mount);
        long skip = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
        WorldShipRayHit clip = WorldShipRayClip.clip(level, from, to, skip);
        if (clip == null || clip.miss()) return ModernCannonScopeLase.MISS;
        Vec3 loc = clip.location();
        int range = (int) Math.round(from.distanceTo(loc));
        if (range < 1) range = 1;
        return new ModernCannonScopeLase(true, range, loc.x, loc.y, loc.z);
    }

    /**
     * SCOPE-M1 (card 3.1.5): a lone M1 scope's lase - from the sight point along the sight line (the GPS hold's when it has
     * one, else the gun's), {@link com.yourname.radaraddon.crew.CrewLaser#RAYS} rays to its LASE_MAX (own ship skipped), judged by
     * {@link com.yourname.radaraddon.crew.CrewLaser#evaluate} against the scope's zero range limit. Only OK is a hit (the point on
     * the sight line at the range read); INVALID / FAR are a miss (nothing laid).
     */
    public static ModernCannonScopeLase laseM1(ServerLevel level, BlockPos mount, int camSide, int camFwd, @Nullable CannonScopeGpsHold gps) {
        if (level == null || mount == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return ModernCannonScopeLase.MISS;
        CannonScopeAimSample samp = gps != null && gps.hasSight
                ? CannonScopeAim.sampleModernSight(level, mount, 1f, camSide, camFwd, gps.sightYaw, gps.sightPitch)
                : CannonScopeAim.sampleModern(level, mount, 1f, camSide, camFwd);
        if (samp == null || samp.look() == null) return ModernCannonScopeLase.MISS;
        Vec3 from = samp.tip();
        Vec3 look = samp.look().normalize();
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, mount);
        long skip = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
        double[] d = new double[com.yourname.radaraddon.crew.CrewLaser.RAYS];
        for (int i = 0; i < d.length; i++) {
            double[] sd = com.yourname.radaraddon.crew.CrewLaser.spotDir(new double[]{look.x, look.y, look.z}, i);
            double far = com.yourname.radaraddon.crew.CrewLaser.LASE_MAX;
            WorldShipRayHit clip = WorldShipRayClip.clip(level, from, from.add(sd[0] * far, sd[1] * far, sd[2] * far), skip);
            d[i] = clip == null || clip.miss() ? Double.NaN : from.distanceTo(clip.location());
        }
        com.yourname.radaraddon.crew.CrewLaseResult r = com.yourname.radaraddon.crew.CrewLaser.evaluate(d, CannonScopeBallistics.RANGE_MAX, false);
        if (!r.ok()) return new ModernCannonScopeLase(false, r.range(), 0, 0, 0);
        Vec3 at = from.add(look.scale(r.range()));
        return new ModernCannonScopeLase(true, r.range(), at.x, at.y, at.z);
    }

    public static ModernCannonScopeLase laseSight(ServerLevel level, BlockPos mount, int camSide, int camFwd,
                                                  float sightYaw, float sightPitch) {
        if (level == null || mount == null) return ModernCannonScopeLase.MISS;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return ModernCannonScopeLase.MISS;
        CannonScopeAimSample samp = CannonScopeAim.sampleModernSight(
                level, mount, 1f, camSide, camFwd, sightYaw, sightPitch);
        if (samp == null || samp.look() == null) return ModernCannonScopeLase.MISS;
        Vec3 from = samp.tip();
        Vec3 look = samp.look().normalize();
        Vec3 to = from.add(look.scale(LASE_RANGE));
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, mount);
        long skip = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
        WorldShipRayHit clip = WorldShipRayClip.clip(level, from, to, skip);
        if (clip == null || clip.miss()) return ModernCannonScopeLase.MISS;
        Vec3 loc = clip.location();
        int range = (int) Math.round(from.distanceTo(loc));
        if (range < 1) range = 1;
        return new ModernCannonScopeLase(true, range, loc.x, loc.y, loc.z);
    }
}
