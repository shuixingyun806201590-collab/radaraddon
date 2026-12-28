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
 * 同舰仍有搜索/火控辐射、且在当前视线 {@link #HOJ_SWITCH_DEG} 内，则重新截获 {@link #REACQ_TICKS} 后换源
 * （期间飞向冻结的最后测得点）；全舰关机记忆 {@link #MEMORY_TICKS} 后失锁；
 * 距源 ≤ {@link ArmSeeker#COMMIT_RANGE} 末端硬锁，关机也不脱离，但瞄点是冻结的最后测得点（见 {@link ArmSeeker#perceivedAim}）。
 */
public final class EmitterWatch {

    private static final Map<String, EmitterWatchState> CACHE = new ConcurrentHashMap<>();
    private static final int POLL_INTERVAL = 10;
    /** HOJ：全舰寂静后记忆飞行 tick（末端硬锁不走此路径） */
    public static final int MEMORY_TICKS = 100;
    public static final int MODERN_MEMORY_TICKS = 400;
    static final String MEMORY_AT = "radaraddon_arm_memory_at";
    public static int memoryLimit(net.minecraft.world.entity.Entity missile) {
        return ArmSeeker.modern(missile) ? MODERN_MEMORY_TICKS : MEMORY_TICKS;
    }

    // Off and unknown both freeze the fix. Only a positive, observable shutdown can sound an alert.
    public static boolean known(ServerLevel level, BlockPos emitter) {
        if (!level.isLoaded(emitter))
            return com.yourname.radaraddon.campaign.CampaignBases.emitter(level, emitter) != null;
        var entry = RadiatingEmitterIndex.all(level).get(emitter);
        return entry == null || level.isLoaded(entry.rf());
    }

    public static boolean receiving(ServerLevel level, BlockPos emitter) {
        return known(level, emitter) && isRadiating(level, emitter);
    }
    /** 同舰换源：新源须在导弹当前视线这个角度内，且要重新截获这么多 tick */
    public static final double HOJ_SWITCH_DEG = 15.0;
    public static final int REACQ_TICKS = 20;
    static final String NBT_REACQ_DUE = "radaraddon_arm_reacq_due";
    static final String NBT_REACQ_POS = "radaraddon_arm_reacq_pos";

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
            if (TrackingRadarBlockEntity.of(be) instanceof TrackingRadarBlockEntity tr) {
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

    /**
     * 同舰另一个仍在辐射、且离导弹当前视线（指向冻结的最后测得点）不超过 {@link #HOJ_SWITCH_DEG} 的源；取夹角最小者。
     */
    @Nullable
    static BlockPos alternateNearLos(ServerLevel level, net.minecraft.world.entity.Entity missile, long shipId,
                                     BlockPos exclude) {
        if (shipId == 0L) return null;
        net.minecraft.world.phys.Vec3 from = missile.position();
        net.minecraft.world.phys.Vec3 ref = ArmSeeker.lastFix(missile);
        if (ref == null) return null;
        net.minecraft.world.phys.Vec3 los = ref.subtract(from);
        if (los.lengthSqr() < 1e-6) return null;
        los = los.normalize();
        double cosMin = Math.cos(Math.toRadians(HOJ_SWITCH_DEG));
        BlockPos best = null;
        double bestCos = cosMin;
        java.util.List<BlockPos> candidates = new java.util.ArrayList<>();
        for (RadiatingEmitterEntry e : RadiatingEmitterIndex.all(level).values()) {
            if (e.shipId() == shipId && !e.pos().equals(exclude)) candidates.add(e.pos());
        }
        BlockPos registryAlt = findAlternateOnShip(level, shipId, exclude);
        if (registryAlt != null && !candidates.contains(registryAlt)) candidates.add(registryAlt);
        for (BlockPos c : candidates) {
            if (!known(level, c)) continue;
            if (!isRadiating(level, c)) continue;
            net.minecraft.world.phys.Vec3 to = RadiatingEmitterIndex.worldPos(level, c).subtract(from);
            if (to.lengthSqr() < 1e-6) continue;
            double cos = to.normalize().dot(los);
            if (cos >= bestCos) {
                bestCos = cos;
                best = c.immutable();
            }
        }
        return best;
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

        var nbt = missile.getPersistentData();
        boolean active = receiving(level, emitter);
        long observedAt = level.getGameTime();
        boolean modern = ArmSeeker.modern(missile);
        var fix = active ? RadiatingEmitterIndex.worldPos(level, emitter) : ArmSeeker.lastFix(missile);
        double range = modern ? ArmSeeker.MODERN_COMMIT_RANGE : ArmSeeker.COMMIT_RANGE;
        if (fix != null && missile.position().distanceToSqr(fix) <= range * range)
            nbt.putBoolean("radaraddon_arm_commit", true);
        if (active) {
            nbt.putBoolean(ArmSeeker.NBT_FROZEN, false);
            nbt.putBoolean(AntiRadiationHelper.NBT_ARM_LOST, false);
            nbt.putInt("radaraddon_arm_memory", 0);
            nbt.putLong(MEMORY_AT, observedAt);
            nbt.remove(NBT_REACQ_DUE);
            nbt.remove(NBT_REACQ_POS);
            if (shipId != 0L && nbt.getBoolean("radaraddon_arm_commit"))
                VirtualTargetRegistry.updatePos(level, shipId, fix);
            return EmitterArmCheck.ok(contract);
        }
        if (fix == null) {
            AntiRadiationHelper.loseLock(missile);
            return EmitterArmCheck.lost();
        }
        nbt.putBoolean(ArmSeeker.NBT_FROZEN, true);
        int mem = advanceMemory(nbt, observedAt);
        if (nbt.getBoolean("radaraddon_arm_commit")) {
            nbt.putBoolean(AntiRadiationHelper.NBT_ARM_LOST, false);
            return EmitterArmCheck.memory(contract);
        }

        // 同舰仍有搜索或火控在辐射、且就在当前视线附近 → 重新截获后换源（期间按冻结点飞），不脱离
        BlockPos alt = alternateNearLos(level, missile, shipId, emitter);
        if (alt != null) {
            long now = level.getGameTime();
            boolean samePending = nbt.contains(NBT_REACQ_POS) && nbt.getLong(NBT_REACQ_POS) == alt.asLong();
            if (!samePending) {
                nbt.putLong(NBT_REACQ_POS, alt.asLong());
                nbt.putLong(NBT_REACQ_DUE, now + REACQ_TICKS);
                return EmitterArmCheck.memory(contract);
            }
            if (now < nbt.getLong(NBT_REACQ_DUE)) return EmitterArmCheck.memory(contract);
            nbt.remove(NBT_REACQ_DUE);
            nbt.remove(NBT_REACQ_POS);
            nbt.putInt("radaraddon_arm_memory", 0);
            AntiRadiationHelper.tagMissile(missile, alt);
            GuidanceContractSpec next = contract != null ? contract.withEmitter(alt) : null;
            if (next != null) GuidanceContract.applyToEntity(missile, next);
            return EmitterArmCheck.ok(next != null ? next : contract);
        }
        nbt.remove(NBT_REACQ_DUE);
        nbt.remove(NBT_REACQ_POS);

        if (mem <= (modern ? MODERN_MEMORY_TICKS : MEMORY_TICKS)) return EmitterArmCheck.memory(contract);
        AntiRadiationHelper.loseLock(missile);
        return EmitterArmCheck.lost();
    }

    /** Multiple guidance consumers in the same game tick cannot run down the timer twice. */
    static int advanceMemory(net.minecraft.nbt.CompoundTag data, long now) {
        long elapsed = data.contains(MEMORY_AT) ? Math.max(0, now - data.getLong(MEMORY_AT)) : 1;
        int age = (int)Math.min(MODERN_MEMORY_TICKS + 1L,
                Math.max(0, data.getInt("radaraddon_arm_memory")) + Math.min(MODERN_MEMORY_TICKS + 1, elapsed));
        data.putInt("radaraddon_arm_memory", age);
        data.putLong(MEMORY_AT, now);
        return age;
    }
}
