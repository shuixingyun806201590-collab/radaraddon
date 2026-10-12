package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.ActiveMissileSnap;
import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.combat.IncomingMunitionFilter;
import com.yourname.radaraddon.firecontrol.FireControlShellTrace;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.aps.ApsEngagementCoordinator;
import com.yourname.radaraddon.aps.ApsFireControl;
import com.yourname.radaraddon.aps.ApsInterceptorGuidance;
import com.yourname.radaraddon.aps.ApsMode;
import com.yourname.radaraddon.aps.CiwsGunControl;
import com.yourname.radaraddon.guidance.aam.MissDistance;
import com.yourname.radaraddon.menu.MissileWarningMenu;
import com.yourname.radaraddon.network.MissileWarningDataPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.radar.SensorIdlePower;
import com.yourname.radaraddon.radar.SensorTickGate;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import com.yourname.radaraddon.aps.ApsThreatHint;
import com.yourname.radaraddon.aps.ApsEngStatus;

/**
 * 舰载反导交战站（ECS）— 由远古导弹告警机重构：威胁态势 + AUTO/SEMI 分配反导。
 */
public class MissileWarningBlockEntity extends BlockEntity implements MenuProvider {
    private boolean powered = true;
    private int searchRadius = 1000;
    private ApsMode apsMode = ApsMode.AUTO;
    /** ECS 台开关：近防炮是否打非本队 TAOV AI 舰体（飞机始终打）。 */
    private boolean engageHostileVs;
    private int tickCounter = 0;
    private List<MissileWarningTrack> missileTracks = new ArrayList<>();
    private int readyRounds;
    private int readyCells;

    public MissileWarningBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.MISSILE_WARNING_ENTITY.get(), pos, state);
    }

    public static void tick(Level level, BlockPos pos, BlockState state, MissileWarningBlockEntity entity) {
        if (level.isClientSide || !entity.powered) return;
        if (!(level instanceof ServerLevel sl)) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
        if (SensorIdlePower.tickIdle(sl, pos, entity,
                SensorIdlePower.isGuiOrWatch(sl, pos) || !entity.missileTracks.isEmpty())) return;
        if (!SensorTickGate.shouldRun(level, pos)) return;
        // 进档前几秒世界未稳，跳过重扫描，避免卡死载入
        if (level.getServer() != null && level.getServer().getTickCount() < 100) return;
        entity.tickCounter++;
        // 有来袭时 10tick；空闲 40tick，减轻 VLS/日志开销
        int interval = ActiveMissileIndex.anyWithin((ServerLevel) level,
                VsShipCache.getRadarWorldPos((ServerLevel) level, pos), entity.searchRadius) ? 10 : 40;
        if (SensorIdlePower.isGuiOrWatch(sl, pos)) {
            interval = Math.min(interval, 5);
        }
        if (entity.tickCounter % interval == 0) {
            entity.performScan((ServerLevel) level, pos);
        }
    }

    private void performScan(ServerLevel level, BlockPos pos) {
        if (!powered) return;
        Vec3 radarPos = VsShipCache.getRadarWorldPos(level, pos);
        Vec3 ownVel = Vec3.ZERO;
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
        long ownShipId = ship != null ? VS2ReflectionHelper.getShipId(ship) : 0L;
        if (ship != null) {
            Vec3 v = VS2ReflectionHelper.getShipVelocity(ship);
            if (v != null) ownVel = v;
        }
        net.minecraft.world.phys.AABB ownAabb = ship != null ? VS2ReflectionHelper.getShipAABB(ship) : null;
        double ownHalf = 40;
        if (ownAabb != null) {
            ownHalf = Math.max(ownAabb.getXsize(), ownAabb.getZsize()) * 0.55 + 16;
        }

        List<MissileWarningTrack> tracks = new ArrayList<>();
        List<ApsThreatHint> hints = new ArrayList<>();

        var indexHits = ActiveMissileIndex.query(level, radarPos, searchRadius);
        if (indexHits.size() > 64) {
            indexHits = new ArrayList<>(indexHits);
            Vec3 rp = radarPos;
            indexHits.sort(Comparator.comparingDouble(s -> s.pos().distanceToSqr(rp)));
            indexHits = indexHits.subList(0, 64);
        }
        int idxN = 0;
        int skipNull = 0;
        int skipInvalid = 0;
        int skipRange = 0;
        int skipBelow = 0;
        int skipNear = 0;
        int skipIff = 0;
        // 采样无效实体类型，便于确认是否缺 missile tag
        java.util.LinkedHashMap<String, Integer> invalidSamples = new java.util.LinkedHashMap<>();

        for (var entry : indexHits) {
            idxN++;
            Entity e = com.yourname.radaraddon.ActiveMissileIndex.resolve(level, entry.id());
            if (e == null) { skipNull++; continue; }
            if (IncomingMunitionFilter.ignoreForWarnAndAps(level, ownShipId, radarPos, e)) {
                skipIff++;
                continue;
            }
            boolean ciwsShell = FireControlShellTrace.isCiwsCannonShell(e);
            if (!ciwsShell && !ApsInterceptorGuidance.isValidThreat(e)) {
                skipInvalid++;
                ResourceLocation bad = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
                String key = bad != null ? bad.toString() : e.getClass().getSimpleName();
                if (invalidSamples.size() < 8) {
                    invalidSamples.merge(key, 1, Integer::sum);
                }
                continue;
            }

            ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
            String entityId = id != null ? id.toString().toLowerCase() : "";
            String cls = e.getClass().getName().toLowerCase();

            Vec3 ep = e.position();
            Vec3 ev = e.getDeltaMovement();
            double relY = ep.y - radarPos.y;
            double dist = ep.distanceTo(radarPos);
            if (dist > searchRadius) { skipRange++; continue; }
            if (!ciwsShell) {
                if (relY < -25) { skipBelow++; continue; }
                if (dist < 16.0 && relY < 4.0) { skipNear++; continue; }
            }

            MissDistance.Cpa cpa = MissDistance.compute(ep, ev, radarPos, ownVel);
            double tti = cpa.timeToCpaSec();
            boolean closing = cpa.closing();
            double cpaM = cpa.missMeters();

            long tid = e.getPersistentData().getLong("target_ship");
            if (tid == 0) tid = e.getPersistentData().getLong("ai_target_ship");
            boolean taggedUs = ownShipId != 0 && tid == ownShipId;
            boolean geometryInbound = closing && Double.isFinite(cpaM) && cpaM <= ownHalf;
            Vec3 toOwn = radarPos.subtract(ep);
            double closingSpd = 0;
            if (toOwn.lengthSqr() > 1) {
                closingSpd = -ev.dot(toOwn.normalize());
            }
            boolean fastAtUs = closingSpd > 0.55 && dist < searchRadius;
            boolean inboundToSelf = taggedUs || geometryInbound || (fastAtUs && cpaM < ownHalf * 1.4);

            String type = ciwsShell ? "SHELL" : classifyMissile(entityId, cls);
            byte eng = encodeEng(ApsEngagementCoordinator.statusOf(pos, e.getUUID()));

            tracks.add(new MissileWarningTrack(e.getUUID(), ep, ev, dist, type,
                    tti, closing, (float) cpaM, eng));
            hints.add(new ApsThreatHint(
                    e.getUUID(), dist, tti, closing, ep, inboundToSelf, closingSpd, cpaM));
        }

        tracks.sort(Comparator
                .comparingDouble((MissileWarningTrack t) -> t.ttiSec() < 0 ? 999 : t.ttiSec())
                .thenComparingDouble(MissileWarningTrack::distance));
        appendOwnInterceptors(level, radarPos, ownShipId, searchRadius, tracks, indexHits);

        missileTracks = tracks;
        readyRounds = ApsFireControl.countReadyRounds(level, pos);
        readyCells = ApsFireControl.countCells(level, pos);

        boolean forceLog = !tracks.isEmpty() || idxN > 0;
        if (com.yourname.radaraddon.aps.ApsDiagLog.shouldWriteSummary(pos, forceLog)) {
            StringBuilder sb = new StringBuilder();
            sb.append("mode=").append(apsMode)
                    .append(" powered=").append(powered)
                    .append(" shipId=").append(ownShipId)
                    .append(" r=").append(searchRadius)
                    .append(" ownHalf=").append(String.format("%.0f", ownHalf))
                    .append(" idx=").append(idxN)
                    .append(" tracks=").append(tracks.size())
                    .append(" skipNull=").append(skipNull)
                    .append(" skipInvalid=").append(skipInvalid)
                    .append(" skipRange=").append(skipRange)
                    .append(" skipBelow=").append(skipBelow)
                    .append(" skipNear=").append(skipNear)
                    .append(" skipIff=").append(skipIff)
                    .append(" cells=").append(readyCells)
                    .append(" rounds=").append(readyRounds)
                    .append(" radar=").append(String.format("%.0f,%.0f,%.0f", radarPos.x, radarPos.y, radarPos.z));
            if (!invalidSamples.isEmpty()) {
                sb.append(" invalidTypes=").append(invalidSamples);
            }
            com.yourname.radaraddon.aps.ApsDiagLog.event(level, pos, "SCAN", sb.toString());
            int logged = 0;
            for (ApsThreatHint h : hints) {
                if (logged >= 4) break;
                com.yourname.radaraddon.aps.ApsDiagLog.event(level, pos, "SCAN",
                        "THREAT id=" + shortUuid(h.threatId())
                                + " dist=" + String.format("%.0f", h.distance())
                                + " tti=" + String.format("%.1f", h.ttiSec())
                                + " close=" + h.closing()
                                + " inbound=" + h.inboundToSelf()
                                + " cSpd=" + String.format("%.2f", h.closingSpeed())
                                + " cpa=" + String.format("%.0f", h.cpaM())
                                + " eng=" + ApsEngagementCoordinator.statusOf(pos, h.threatId()));
                logged++;
            }
        }

        // 无弹药的 ECS（如岸上测试机）不要反复 TRY/刷日志
        if (readyRounds > 0 || readyCells > 0 || apsMode != ApsMode.AUTO) {
            ApsEngagementCoordinator.tickAuto(level, pos, apsMode, hints);
        } else if (!hints.isEmpty() && com.yourname.radaraddon.aps.ApsDiagLog.shouldWriteSummary(pos, false)) {
            com.yourname.radaraddon.aps.ApsDiagLog.event(level, pos, "AUTO",
                    "SKIP noAmmo threats=" + hints.size());
        }
        // 末层近防炮：无 VLS 弹药时仍分配
        CiwsGunControl.dispatch(level, pos, apsMode, hints, engageHostileVs);
        for (int i = 0; i < missileTracks.size(); i++) {
            MissileWarningTrack t = missileTracks.get(i);
            byte eng = encodeEng(ApsEngagementCoordinator.statusOf(pos, t.id()));
            if (eng != t.engStatus()) {
                missileTracks.set(i, new MissileWarningTrack(t.id(), t.pos(), t.vel(), t.distance(), t.type(),
                        t.ttiSec(), t.closing(), t.cpaM(), eng));
            }
        }

        setChanged();
        syncToClients(level);
    }

    private static void appendOwnInterceptors(ServerLevel level, Vec3 radarPos, long ownShipId, int radius,
                                              List<MissileWarningTrack> tracks, List<ActiveMissileSnap> indexHits) {
        if (level == null || radarPos == null || tracks == null || indexHits == null) {
            return;
        }
        java.util.HashSet<UUID> have = new java.util.HashSet<>();
        for (MissileWarningTrack t : tracks) {
            if (t != null && t.id() != null) {
                have.add(t.id());
            }
        }
        for (ActiveMissileSnap entry : indexHits) {
            if (entry == null) {
                continue;
            }
            Entity e = com.yourname.radaraddon.ActiveMissileIndex.resolve(level, entry.id());
            if (e == null || !e.isAlive() || have.contains(e.getUUID())) {
                continue;
            }
            if (!ApsInterceptorGuidance.isInterceptor(e)) {
                continue;
            }
            long sid = BreadMissileVsSafety.launchShipId(e);
            if (ownShipId != 0L && sid != ownShipId) {
                continue;
            }
            if (ownShipId == 0L && sid != 0L) {
                continue;
            }
            Vec3 ep = e.position();
            double dist = ep.distanceTo(radarPos);
            if (dist > radius) {
                continue;
            }
            tracks.add(new MissileWarningTrack(e.getUUID(), ep, e.getDeltaMovement(), dist, "ICPT",
                    interceptorTti(level, e), false, 0f, (byte) 2));
            have.add(e.getUUID());
        }
    }

    private static double interceptorTti(ServerLevel level, Entity interceptor) {
        if (level == null || interceptor == null
                || !interceptor.getPersistentData().hasUUID(ApsInterceptorGuidance.NBT_TARGET)) {
            return -1;
        }
        Entity tgt = level.getEntity(interceptor.getPersistentData().getUUID(ApsInterceptorGuidance.NBT_TARGET));
        if (tgt == null || !tgt.isAlive()) {
            return -1;
        }
        double sp = interceptor.getDeltaMovement().length();
        if (sp < 0.05) {
            return -1;
        }
        return interceptor.distanceTo(tgt) / (sp * 20.0);
    }

    private static String shortUuid(UUID id) {
        if (id == null) return "?";
        String s = id.toString();
        return s.length() > 8 ? s.substring(0, 8) : s;
    }

    private static byte encodeEng(ApsEngStatus s) {
        return switch (s) {
            case TRACK -> 0;
            case ASSIGNED -> 1;
            case LAUNCHED -> 2;
            case KILL -> 3;
            case LOST -> 4;
        };
    }

    private static String classifyMissile(String entityId, String className) {
        String combined = entityId + " " + className;
        if (combined.contains("nuke") || combined.contains("nuclear")) return "TBM/NUKE";
        if (combined.contains("cruise")) return "CM";
        if (combined.contains("agm")) return "AGM";
        if (combined.contains("jdam") || combined.contains("bomb")) return "PGM";
        if (combined.contains("torpedo")) return "TORP";
        if (combined.contains("close") || combined.contains("far") || combined.contains("aam")) return "AAM";
        return "ASM";
    }

    private void syncToClients(ServerLevel level) {
        Vec3 radarWorldPos = VsShipCache.getRadarWorldPos(level, this.worldPosition);
        MissileWarningDataPacket pkt = new MissileWarningDataPacket(
                worldPosition, radarWorldPos, new ArrayList<>(missileTracks), searchRadius,
                apsMode.ordinal() | (engageHostileVs ? 0x40 : 0), readyRounds, readyCells, powered);
        RadarAddonNetwork.sendToNearbyPlayers(level, worldPosition, pkt);
    }

    public void setPowered(boolean powered) {
        this.powered = powered;
        if (!powered) {
            missileTracks.clear();
            readyRounds = 0;
            readyCells = 0;
        }
        setChanged();
        if (level instanceof ServerLevel sl && powered) {
            performScan(sl, worldPosition);
        } else if (level instanceof ServerLevel sl) {
            syncToClients(sl);
        }
    }

    public boolean isPowered() { return powered; }
    public int getSearchRadius() { return searchRadius; }
    public ApsMode getApsMode() { return apsMode; }
    public boolean engageHostileVs() { return engageHostileVs; }

    public void setEngageHostileVs(boolean on) {
        this.engageHostileVs = on;
        setChanged();
        if (level instanceof ServerLevel sl) {
            syncToClients(sl);
            if (powered) performScan(sl, worldPosition);
        }
    }

    public void setApsMode(ApsMode mode) {
        this.apsMode = mode != null ? mode : ApsMode.OFF;
        setChanged();
        if (level instanceof ServerLevel sl && powered) {
            syncToClients(sl);
        }
    }

    public void cycleApsMode() {
        setApsMode(apsMode.next());
    }

    public boolean engageThreat(UUID threatId) {
        if (!(level instanceof ServerLevel sl) || !powered) return false;
        if (apsMode == ApsMode.OFF) return false;
        return ApsEngagementCoordinator.tryEngage(sl, worldPosition, threatId, true);
    }

    public void setSearchRadius(int radius) {
        this.searchRadius = Math.max(500, Math.min(3000, radius));
        setChanged();
        if (level instanceof ServerLevel sl && powered) {
            performScan(sl, worldPosition);
        }
    }

    public List<MissileWarningTrack> getMissileTracks() { return new ArrayList<>(missileTracks); }

    @Override
    public Component getDisplayName() {
        return Component.literal("ECS 反导交战站");
    }

    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        return new MissileWarningMenu(containerId, this.worldPosition);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putBoolean("powered", powered);
        tag.putInt("radius", searchRadius);
        tag.putInt("apsMode", apsMode.ordinal());
        tag.putBoolean("EngageVs", engageHostileVs);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("powered")) this.powered = tag.getBoolean("powered");
        if (tag.contains("radius")) this.searchRadius = tag.getInt("radius");
        if (tag.contains("apsMode")) this.apsMode = ApsMode.fromOrdinal(tag.getInt("apsMode"));
        engageHostileVs = tag.contains("EngageVs") && tag.getBoolean("EngageVs");
    }

    public void forceSync() {
        if (this.level instanceof ServerLevel sl) {
            syncToClients(sl);
        }
    }

    /**
     * @param engStatus 0 TRACK 1 ASSIGNED 2 LAUNCHED 3 KILL 4 LOST
     */

}
