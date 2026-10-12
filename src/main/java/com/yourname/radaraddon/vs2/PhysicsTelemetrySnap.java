package com.yourname.radaraddon.vs2;

import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.List;

/**
 * 维度物理遥测快照。顶层 record：禁止写成 {@code PhysicsTelemetry$Snapshot}
 *（Forge 进服包解码会 CNF，jar 里有 {@code $Snapshot} 也没用）。
 */
public record PhysicsTelemetrySnap(
        int shipCount,
        int stalledCount,
        int nanCount,
        boolean pipelineStall,
        int pipelineStallTicks,
        PhysicsTelemetrySeverity severity,
        String verdict,
        List<String> advice,
        List<PhysicsTelemetryShipSample> topSuspects,
        List<String> physThreads,
        List<String> knowledge,
        int activeCount,
        int parkedCount,
        boolean autoSleep,
        double physTps,
        int voxelChunks,
        boolean physRunning,
        int physEntityCount,
        double physThreadCpuPct,
        boolean extremeMode,
        String loadLevel,
        double forceScale,
        int emergencyFrozen,
        String attribPhase,
        long attribShipId,
        double attribTpsBefore,
        double attribTpsAfter,
        String attribConclusion,
        int islandCount,
        long worldPreNs,
        long islandStepNsTotal,
        long islandStepNsMax,
        int hottestIslandId,
        long hottestIslandShipId,
        int islandBodyCountMax,
        int forceFlushHits,
        String benchLine,
        int boostOptPercent,
        String boostStatus,
        String softDetail,
        boolean autoRemediation,
        String remediationStatus,
        boolean autoReclaim24h,
        boolean autoReclaimOwner7d,
        boolean autoMarketExpire,
        boolean autoExpireUnclaimed,
        boolean softTuner,
        boolean boostPriority,
        boolean boostAffinity,
        boolean syncPhys,
        boolean voxelLod
) {
    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(shipCount);
        buf.writeVarInt(stalledCount);
        buf.writeVarInt(nanCount);
        buf.writeBoolean(pipelineStall);
        buf.writeVarInt(pipelineStallTicks);
        buf.writeEnum(severity);
        buf.writeUtf(PhysicsTelemetry.clipUtf(verdict, 200), 200);
        int adviceN = Math.min(32, advice == null ? 0 : advice.size());
        buf.writeVarInt(adviceN);
        for (int i = 0; i < adviceN; i++) buf.writeUtf(PhysicsTelemetry.clipUtf(advice.get(i), 200), 200);
        int shipN = Math.min(32, topSuspects == null ? 0 : topSuspects.size());
        buf.writeVarInt(shipN);
        for (int i = 0; i < shipN; i++) {
            topSuspects.get(i).write(buf);
        }
        int thrN = Math.min(8, physThreads == null ? 0 : physThreads.size());
        buf.writeVarInt(thrN);
        for (int i = 0; i < thrN; i++) {
            buf.writeUtf(PhysicsTelemetry.clipUtf(physThreads.get(i), 120), 120);
        }
        int kn = Math.min(16, knowledge == null ? 0 : knowledge.size());
        buf.writeVarInt(kn);
        for (int i = 0; i < kn; i++) {
            buf.writeUtf(PhysicsTelemetry.clipUtf(knowledge.get(i), 220), 220);
        }
        buf.writeVarInt(activeCount);
        buf.writeVarInt(parkedCount);
        buf.writeBoolean(autoSleep);
        buf.writeFloat(PhysicsTelemetry.finiteF(physTps));
        buf.writeVarInt(voxelChunks);
        buf.writeBoolean(physRunning);
        buf.writeVarInt(physEntityCount);
        buf.writeFloat(PhysicsTelemetry.finiteF(physThreadCpuPct));
        buf.writeBoolean(extremeMode);
        buf.writeUtf(PhysicsTelemetry.clipUtf(loadLevel == null ? "OK" : loadLevel, 16), 16);
        buf.writeFloat(PhysicsTelemetry.finiteF(forceScale));
        buf.writeVarInt(emergencyFrozen);
        buf.writeUtf(PhysicsTelemetry.clipUtf(attribPhase == null ? "IDLE" : attribPhase, 16), 16);
        buf.writeLong(attribShipId);
        buf.writeFloat(PhysicsTelemetry.finiteF(attribTpsBefore));
        buf.writeFloat(PhysicsTelemetry.finiteF(attribTpsAfter));
        buf.writeUtf(PhysicsTelemetry.clipUtf(attribConclusion, 200), 200);
        buf.writeVarInt(islandCount);
        buf.writeLong(worldPreNs);
        buf.writeLong(islandStepNsTotal);
        buf.writeLong(islandStepNsMax);
        buf.writeVarInt(hottestIslandId);
        buf.writeLong(hottestIslandShipId);
        buf.writeVarInt(islandBodyCountMax);
        buf.writeVarInt(forceFlushHits);
        buf.writeUtf(PhysicsTelemetry.clipUtf(benchLine, 240), 240);
        buf.writeVarInt(Math.max(0, Math.min(100, boostOptPercent)));
        buf.writeUtf(PhysicsTelemetry.clipUtf(boostStatus, 160), 160);
        buf.writeUtf(PhysicsTelemetry.clipUtf(softDetail, 160), 160);
        buf.writeBoolean(autoRemediation);
        buf.writeUtf(PhysicsTelemetry.clipUtf(remediationStatus, 120), 120);
        buf.writeBoolean(autoReclaim24h);
        buf.writeBoolean(autoReclaimOwner7d);
        buf.writeBoolean(autoMarketExpire);
        buf.writeBoolean(autoExpireUnclaimed);
        buf.writeBoolean(softTuner);
        buf.writeBoolean(boostPriority);
        buf.writeBoolean(boostAffinity);
        buf.writeBoolean(syncPhys);
        buf.writeBoolean(voxelLod);
    }

    public static PhysicsTelemetrySnap read(FriendlyByteBuf buf) {
        int shipCount = buf.readVarInt();
        int stalledCount = buf.readVarInt();
        int nanCount = buf.readVarInt();
        boolean pipeline = buf.readBoolean();
        int pst = buf.readVarInt();
        PhysicsTelemetrySeverity sev = buf.readEnum(PhysicsTelemetrySeverity.class);
        String verdict = buf.readUtf(200);
        int ac = buf.readVarInt();
        List<String> advice = new ArrayList<>();
        for (int i = 0; i < ac; i++) advice.add(buf.readUtf(200));
        int sc = buf.readVarInt();
        List<PhysicsTelemetryShipSample> ships = new ArrayList<>();
        for (int i = 0; i < sc; i++) ships.add(PhysicsTelemetryShipSample.read(buf));
        int tc = buf.readVarInt();
        List<String> threads = new ArrayList<>();
        for (int i = 0; i < tc; i++) threads.add(buf.readUtf(120));
        int kc = buf.readVarInt();
        List<String> knowledge = new ArrayList<>();
        for (int i = 0; i < kc; i++) knowledge.add(buf.readUtf(220));
        int activeCount = buf.readVarInt();
        int parkedCount = buf.readVarInt();
        boolean autoSleep = buf.readBoolean();
        double physTps = buf.readFloat();
        int voxelChunks = buf.readVarInt();
        boolean physRunning = buf.readBoolean();
        int physEntityCount = buf.readVarInt();
        double physThreadCpuPct = buf.readFloat();
        boolean extremeMode = buf.readBoolean();
        String loadLevel = buf.readUtf(16);
        double forceScale = buf.readFloat();
        int emergencyFrozen = buf.readVarInt();
        String attribPhase = buf.readUtf(16);
        long attribShipId = buf.readLong();
        double attribTpsBefore = buf.readFloat();
        double attribTpsAfter = buf.readFloat();
        String attribConclusion = buf.readUtf(200);
        int islandCount = buf.readVarInt();
        long worldPreNs = buf.readLong();
        long islandStepNsTotal = buf.readLong();
        long islandStepNsMax = buf.readLong();
        int hottestIslandId = buf.readVarInt();
        long hottestIslandShipId = buf.readLong();
        int islandBodyCountMax = buf.readVarInt();
        int forceFlushHits = buf.readVarInt();
        String benchLine = buf.isReadable() ? buf.readUtf(240) : "";
        int boostOptPercent = buf.isReadable() ? buf.readVarInt() : 0;
        String boostStatus = buf.isReadable() ? buf.readUtf(160) : "";
        String softDetail = buf.isReadable() ? buf.readUtf(160) : "";
        boolean autoRemediation = buf.isReadable() && buf.readBoolean();
        String remediationStatus = buf.isReadable() ? buf.readUtf(120) : "";
        boolean autoReclaim24h = buf.isReadable() && buf.readBoolean();
        boolean autoReclaimOwner7d = buf.isReadable() && buf.readBoolean();
        boolean autoMarketExpire = buf.isReadable() && buf.readBoolean();
        boolean autoExpireUnclaimed = buf.isReadable() && buf.readBoolean();
        boolean softTuner = buf.isReadable() && buf.readBoolean();
        boolean boostPriority = buf.isReadable() && buf.readBoolean();
        boolean boostAffinity = buf.isReadable() && buf.readBoolean();
        boolean syncPhys = buf.isReadable() && buf.readBoolean();
        boolean voxelLod = buf.isReadable() && buf.readBoolean();
        return new PhysicsTelemetrySnap(shipCount, stalledCount, nanCount, pipeline, pst,
                sev, verdict, advice, ships, threads, knowledge, activeCount, parkedCount, autoSleep,
                physTps, voxelChunks, physRunning, physEntityCount, physThreadCpuPct,
                extremeMode, loadLevel, forceScale, emergencyFrozen,
                attribPhase, attribShipId, attribTpsBefore, attribTpsAfter, attribConclusion,
                islandCount, worldPreNs, islandStepNsTotal, islandStepNsMax,
                hottestIslandId, hottestIslandShipId, islandBodyCountMax, forceFlushHits,
                benchLine, boostOptPercent, boostStatus, softDetail,
                autoRemediation, remediationStatus, autoReclaim24h,
                autoReclaimOwner7d, autoMarketExpire, autoExpireUnclaimed,
                softTuner, boostPriority, boostAffinity, syncPhys, voxelLod);
    }
}
