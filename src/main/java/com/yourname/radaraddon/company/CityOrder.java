package com.yourname.radaraddon.company;

import com.yourname.radaraddon.company.strike.DailyStrike;
import com.yourname.radaraddon.company.strike.StrikeContractData;
import net.minecraft.server.level.ServerPlayer;
import java.util.UUID;

final class CityOrder extends DailyScript {
    @Override DailyMission offer(CompanyProfile p, ServerPlayer player, DailyMissionKind kind) {
        var l=player.server.overworld();
        var t=DailyStrike.offer(l,player.getUUID());
        if (t==null || !free(CompanySavedData.get(l),p,(int)t.cx,(int)t.cz)) return null;
        var m=new DailyMission(UUID.randomUUID(),kind,(int)t.cx,(int)t.cz);
        m.strike=new StrikeContractData(t,0,0);
        m.region=t.city;
        m.progress="投量 0/256 · 命中 0%";
        return m;
    }

    @Override void plan(MissionSpawnLedger b) {}

    @Override boolean assess(MissionSpawnLedger b, DailyMission m) {
        if (!m.complete && m.strike.due(b.lastAudit)) b.failed=true;
        return m.complete;
    }
}
