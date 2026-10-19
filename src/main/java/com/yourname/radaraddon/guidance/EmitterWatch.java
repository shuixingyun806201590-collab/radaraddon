package com.yourname.radaraddon.guidance;

import com.yourname.radaraddon.AntiRadiationHelper;
import com.yourname.radaraddon.RadarRegistry;
import com.yourname.radaraddon.VirtualTargetRegistry;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 辐射源状态：事件/抽样更新；ARM 失锁策略：
 * 同舰仍有搜索/火控辐射则 HOJ 换源；全舰关机才失锁；
 * 距源 ≤ {@link ArmSeeker#COMMIT_RANGE} 末端硬锁，关机也不脱离。
 */
public final class EmitterWatch {

    private static final Map<String, EmitterWatchState> CACHE = new ConcurrentHashMap<>();
    private static final int POLL_INTERVAL = 10;
    /** HOJ：全舰寂静后记忆飞行 tick（末端硬锁不走此路径） */
    public static final int MEMORY_TICKS = 100;

    private EmitterWatch() {}

    private static String key(ResourceKey<Level> dim, BlockPos pos) {
        return dim.location() + "|" + pos.asLong();
    }

    public static boolean isRadiating(ServerLevel level, BlockPos emitter) {
        if (level == null || emitter == null) return false;
        var campaign = com.yourname.radaraddon.campaign.CampaignBases.emitter(level,emitter);
        if(campaign!=null)return campaign.alive()&&campaign.radiating&&!com.yourname.radaraddon.campaign.CampaignSavedData.get(level).paused;
        if (!level.isLoaded(emitter)) return true;
        String k = key(level.dimension(), emitter);
        EmitterWatchState st = CACHE.get(k);
        long now = level.getGameTime();
        if (st != null && now - st.checkedAt() < POLL_INTERVAL) {
            return st.radiating();
        }
        boolean rad = AntiRadiationHelper.isEmitterRadiating(level, emitter);
        CACHE.put(k, new EmitterWatchState(rad, now));
        return rad;
    }

    public static void invalidate(ServerLevel level, BlockPos emitter) {
        if (level == null || emitter == null) return;
        CACHE.remove(key(level.dimension(), emitter));
    }

    public static void clearDimension(ResourceKey<Level> dim) {
        String prefix = dim.location().toString() + "|";
        CACHE.keySet().removeIf(s -> s.startsWith(prefix));
        RadiatingEmitterIndex.clearDimension(dim);
    }

    /**
     * HOJ：同舰另找仍辐射的搜索/火控/机载雷达。
     */
    @Nullable
    public static BlockPos findAlternateOnShip(ServerLevel level, long shipId, @Nullable BlockPos exclude) {
        BlockPos fromIndex = RadiatingEmitterIndex.findAlternateOnShip(level, shipId, exclude);
        if (fromIndex != null) return fromIndex;

        if (level == null || shipId == 0L) return null;
        for (var entry : RadarRegistry.getTrackingRadars(level).entrySet()) {
            BlockPos pos = entry.getKey();
            if (exclude != null && exclude.equals(pos)) continue;
            if (!level.isLoaded(pos)) continue;
            Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
            if (ship == null) continue;
            if (VS2ReflectionHelper.getShipId(ship) != shipId) continue;
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof TrackingRadarBlockEntity tr) {
                if (tr.isPowered() || tr.isWarmingUp()) return pos.immutable();
            } else if (be instanceof AirborneRadarBlockEntity ar) {
                if (ar.isPowered()) return pos.immutable();
            }
        }
        var vt = com.yourname.radaraddon.VirtualTargetRegistry.get(level, shipId);
        if (vt.isPresent()) {
            BlockPos rp = vt.get().radarPos();
            if (rp != null && (exclude == null || !exclude.equals(rp)) && isRadiating(level, rp)) {
                return rp.immutable();
            }
        }
        return null;
    }

    /** 确保 ARM 弹仍可制导；支持记忆段 + HOJ 换源 + 末端硬锁。 */
    public static EmitterArmCheck ensureArm(ServerLevel level, net.minecraft.world.entity.Entity missile,
                                     GuidanceContractSpec contract) {
        if (missile == null || !AntiRadiationHelper.isArm(missile)) {
            return EmitterArmCheck.ok(contract);
        }
        if (AntiRadiationHelper.hasLostLock(missile) && contract != null
                && contract.lostPolicy() != GuidanceLostPolicy.MEMORY_THEN_HOJ) {
            return EmitterArmCheck.lost();
        }

        BlockPos emitter = contract != null && contract.armEmitter() != null
                ? contract.armEmitter()
                : AntiRadiationHelper.getEmitterBlockPos(missile);
        if (emitter == null) {
            return EmitterArmCheck.lost();
        }

        long shipId = contract != null ? contract.shipId()
                : missile.getPersistentData().getLong("target_ship");

        // 末端硬锁：≤50 格无论关机都继续飞向最后辐射源位置
        double dist = ArmSeeker.distanceToEmitter(level, missile);
        if (dist <= ArmSeeker.COMMIT_RANGE) {
            missile.getPersistentData().putBoolean("radaraddon_arm_commit", true);
            missile.getPersistentData().putBoolean(AntiRadiationHelper.NBT_ARM_LOST, false);
            // 刷新虚拟目标坐标（陆地雷达）
            if (shipId != 0L) {
                VirtualTargetRegistry.updatePos(level, shipId,
                        RadiatingEmitterIndex.worldPos(level, emitter));
            }
            return EmitterArmCheck.memory(contract);
        }

        if (isRadiating(level, emitter)) {
            missile.getPersistentData().putBoolean(AntiRadiationHelper.NBT_ARM_LOST, false);
            missile.getPersistentData().putInt("radaraddon_arm_memory", 0);
            return EmitterArmCheck.ok(contract);
        }

        // 同舰仍有搜索或火控在辐射 → HOJ 换源，不脱离
        BlockPos alt = findAlternateOnShip(level, shipId, emitter);
        if (alt == null && RadiatingEmitterIndex.shipHasRadiating(level, shipId)) {
            alt = RadiatingEmitterIndex.findAlternateOnShip(level, shipId, emitter);
        }
        if (alt != null) {
            AntiRadiationHelper.tagMissile(missile, alt);
            GuidanceContractSpec next = contract != null ? contract.withEmitter(alt) : null;
            if (next != null) GuidanceContract.applyToEntity(missile, next);
            return EmitterArmCheck.ok(next != null ? next : contract);
        }

        // 全舰（搜索+火控）均已关机 → 短暂记忆后失锁
        int mem = missile.getPersistentData().getInt("radaraddon_arm_memory");
        if (mem < MEMORY_TICKS) {
            missile.getPersistentData().putInt("radaraddon_arm_memory", mem + 1);
            return EmitterArmCheck.memory(contract);
        }

        AntiRadiationHelper.loseLock(missile);
        return EmitterArmCheck.lost();
    }
}
