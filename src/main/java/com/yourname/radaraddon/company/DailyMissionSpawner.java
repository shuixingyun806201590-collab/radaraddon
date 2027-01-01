package com.yourname.radaraddon.company;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.CampaignIntel;
import com.yourname.radaraddon.campaign.DailyMissionActors;
import com.yourname.radaraddon.company.strike.StrikeContractData;
import com.yourname.radaraddon.company.strike.StrikePhotoService;
import com.yourname.radaraddon.company.strike.StrikeTarget;
import com.yourname.radaraddon.network.CompanyHallActionPacket;
import com.yourname.radaraddon.network.ExtNetwork;
import com.yourname.radaraddon.network.MissionContactPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import java.util.List;
import java.util.UUID;

public final class DailyMissionSpawner {
    private DailyMissionSpawner() {}

    static void start(ServerLevel l, DailyMission m) {
        var data = CompanySavedData.get(l);
        var b = new MissionSpawnLedger(m.id,m.acceptedBy,m.x,m.z,l.getGameTime());
        DailyScript.of(m.kind).plan(b);
        m.total=MissionTickets.total(b);
        data.ledgers.put(m.id,b);
        if (!m.kind.fighter()) {
            int x=m.x, z=m.z, reach=MissionTickets.reach(b), r=reach==48?40:reach;
            var target = m.strike == null ? new StrikeTarget(-1,m.region,m.kind.title(),"D-1",x,z,reach+8,
                    new int[]{x-r,x+r,x+r,x-r},new int[]{z-r,z-r,z+r,z+r},
                    x-reach,z-reach,reach*2,reach*1.5,m.id.getLeastSignificantBits()) : m.strike.target;
            m.strike = new StrikeContractData(target,b.start,m.deadline);
            m.strike.acceptedBy = b.owner;
        }
        MissionTickets.set(l,b,true,false);
        data.setDirty();
    }

    static boolean failed(CompanySavedData data, DailyMission m) {
        var b = data.ledgers.get(m.id);
        return b != null && b.failed;
    }

    static void retire(ServerLevel l, UUID id) {
        var data = CompanySavedData.get(l);
        var b = data.ledgers.get(id);
        if (b == null || b.retired >= 0) return;
        b.retired = l.getGameTime();
        com.yourname.radaraddon.campaign.DailyDefense.stop(l,b);
        MissionTickets.set(l,b,false,false);
        var sp = l.getServer().getPlayerList().getPlayer(b.owner);
        if (sp != null) ExtNetwork.sendToClient(sp, new MissionContactPacket(List.of(),false));
        data.setDirty();
    }

    static void tick(ServerLevel l) {
        if (l == null) return;
        var data = CompanySavedData.get(l);
        if (data.ledgers.isEmpty()) return;
        long now = l.getGameTime();
        for (var it=data.ledgers.values().iterator();it.hasNext();) {
            var b = it.next();
            boolean slice=now%5!=0;
            if (slice && (b.cleaned || b.failed || b.retired>=0 || !(b.warming || b.approach))) continue;
            if (b.cleaned) {
                if (now - b.retired >= 12000) { it.remove(); data.setDirty(); }
                continue;
            }
            try {
                var p = data.byPlayer(b.owner);
                if (slice) {
                    // Extra ticks only advance an already admitted site. Actors and audits stay on the old cadence.
                    if (p!=null && b.missionId.equals(p.activeMissionId)) {
                        var m=DailyBoard.active(p);
                        if (m!=null && !m.ready && m.loaded==m.total && m.total>0) prepare(l,b);
                    }
                    continue;
                }
                var sp = l.getServer().getPlayerList().getPlayer(b.owner);
                double distance = Double.POSITIVE_INFINITY;
                if (sp != null && sp.serverLevel() == l) {
                    var eye = CampaignIntel.playerPos(sp);
                    distance = Math.hypot(eye.x - b.x,eye.z - b.z);
                }
                if (p == null || !b.missionId.equals(p.activeMissionId)) retire(l,b.missionId);
                if (b.retired >= 0) {
                    if (distance > 800 || now - b.retired >= 1200) clean(l,b);
                } else {
                    var m = DailyBoard.active(p);
                    if (m == null) { retire(l,b.missionId); continue; }
                    run(l,sp,p,m,b,distance);
                }
                if (now % 40 == 0 || b.cleaned) data.setDirty();
            } catch (RuntimeException e) {
                if (!b.failed || now%600==0) RadarAddonMod.LOGGER.error("Daily operation {} at {},{} failed",b.missionId,b.x,b.z,e);
                b.failed = true;
                com.yourname.radaraddon.campaign.DailyDefense.stop(l,b);
                MissionTickets.set(l,b,false,false);
            }
        }
    }

    private static void run(ServerLevel l, ServerPlayer sp, CompanyProfile p, DailyMission m,
                            MissionSpawnLedger b, double distance) {
        long now=l.getGameTime();
        boolean close = distance <= (m.kind.fighter()?2200:2000);
        int timeout=MissionTickets.TIMEOUT;
        if (!m.ready && m.loaded>0 && m.loaded==m.total) timeout*=2;
        boolean warming = !b.failed && now-b.start < timeout &&
                (!m.ready || m.strike!=null && m.strike.photoState==StrikeContractData.PHOTO_PENDING);
        MissionTickets.set(l,b,warming,close && !b.failed);
        boolean audit = now-b.lastAudit >= 40;
        if (audit) b.lastAudit=now;
        boolean urgent=false;
        if (!m.ready && !b.failed && (warming || close)) {
            m.total=MissionTickets.total(b);
            m.loaded=MissionTickets.count(l,b);
            if (m.loaded == m.total && prepare(l,b)) {
                m.ready=true;
                urgent=true;
                if (m.strike == null) MissionTickets.set(l,b,false,close);
            }
        }
        if (!b.failed && m.strike != null && m.ready && m.strike.photoState == StrikeContractData.PHOTO_PENDING
                && !StrikePhotoService.busy(m.id)) {
            StrikePhotoService.request(l,p.id,m.id,m.strike.target,now);
            b.photo=true;
        }
        if (!m.ready && !warming && !close) m.progress="接近目标后继续校验场地";
        if (m.ready && !m.complete && !b.failed) {
            boolean canSpawn = close && (m.kind!=DailyMissionKind.CAS_FRONTLINE || distance<=1200);
            if (audit || urgent) for (var r : b.records) MissionWorks.inspect(l,r);
            if (m.kind==DailyMissionKind.SEAD || m.kind==DailyMissionKind.BASE_DESTROY) {
                if (close && sp!=null) com.yourname.radaraddon.campaign.DailyDefense.tick(l,b,sp);
                else if (audit) com.yourname.radaraddon.campaign.DailyDefense.stop(l,b);
            }
            for (var r : b.records) if (r.mobile() && !r.dead()) {
                if (r.lost) {
                    if (audit && DailyMissionActors.remove(l,b.missionId,r.recordId,r.role,r.memory)) r.retry();
                    continue;
                }
                if (r.state==MissionEntityState.PENDING && !canSpawn && !r.memory.getBoolean("started")) continue;
                Vec3 goal = m.kind==DailyMissionKind.CAP ? new Vec3(b.x,240,b.z) : new Vec3(m.endX, r.pos.y, m.endZ);
                var v=DailyMissionActors.tick(l,b.missionId,r.recordId,b.owner,r.role,r.targetPos,goal,r.memory,canSpawn);
                r.pos=v.pos();
                r.shipId=v.shipId();
                if (r.memory.hasUUID("entityUuid")) r.entityUuid=r.memory.getUUID("entityUuid");
                switch (v.state()) {
                    case "LOST" -> r.lost=true;
                    case "ARRIVED" -> b.failed=true;
                    default -> r.observe(MissionEntityState.valueOf(v.state()),v.hp());
                }
            }
            if (!b.failed && DailyScript.of(m.kind).assess(b,m)) {
                m.complete=true;
                urgent=true;
                CompanySavedData.get(l).setDirty();
                com.yourname.radaraddon.campaign.DailyDefense.stop(l,b);
                if (sp!=null) sp.displayClientMessage(net.minecraft.network.chat.Component.literal("行动达标 · 请返回呼叫电台结算"),false);
            }
        }
        if (sp != null && (urgent || now - b.lastSync >= 10 || b.lastSync == 0)) {
            boolean salvo=b.lastSalvo>b.lastSync;
            b.lastSync=now;
            ExtNetwork.sendToClient(sp,new MissionContactPacket(MissionContact.forPlayer(sp),salvo));
        }
        if (sp != null && (urgent || now%100==0)) CompanyHallActionPacket.sync(sp,false);
    }

    private static boolean prepare(ServerLevel level, MissionSpawnLedger b) {
        for (var r : b.records) if (!r.mobile() && !MissionWorks.deploy(level,b,r)) return false;
        return true;
    }

    private static void clean(ServerLevel l, MissionSpawnLedger b) {
        // Move all actors out first, so a defender in a trench cannot block its own withdrawal.
        boolean occupied=false;
        for (var it=b.records.iterator();it.hasNext();) {
            var r=it.next();
            if (!r.mobile()) continue;
            if (r.memory.getBoolean("started") && !DailyMissionActors.remove(l,b.missionId,r.recordId,r.role,r.memory))
                occupied=true;
            else it.remove();
        }
        if (!b.records.isEmpty()) MissionTickets.set(l,b,true,false);
        if (occupied) return;
        while (!b.records.isEmpty()) {
            int i=b.records.size()-1;
            if (!MissionWorks.remove(l,b.records.get(i))) return;
            b.records.remove(i);
        }
        MissionTickets.set(l,b,false,false);
        b.cleaned=true;
    }

    static void stop(ServerLevel l) {
        if (l == null) return;
        for (var b : CompanySavedData.get(l).ledgers.values()) {
            com.yourname.radaraddon.campaign.DailyDefense.stop(l,b);
            MissionTickets.set(l,b,false,false);
        }
    }
}
