package com.yourname.radaraddon.company;

import com.yourname.radaraddon.campaign.CampaignIntel;
import com.yourname.radaraddon.campaign.DailySites;
import net.minecraft.server.level.ServerPlayer;
import java.util.UUID;

abstract class DailyScript {
    private static final DailyScript PATROL = new PatrolOrder(), INTERCEPTION = new InterceptOrder(),
            SUPPRESSION = new SuppressionOrder(), SUPPLY = new SupplyOrder(), FRONT = new FrontOrder(),
            CITY = new CityOrder(), CONVOY = new ConvoyOrder();

    static DailyScript of(DailyMissionKind kind) {
        return switch(kind) {
            case CAP -> PATROL;
            case INTERCEPT -> INTERCEPTION;
            case SEAD -> SUPPRESSION;
            case BASE_DESTROY -> SUPPLY;
            case CAS_FRONTLINE -> FRONT;
            case CITY_BOMBING -> CITY;
            case HVT_CONVOY -> CONVOY;
        };
    }

    static boolean free(CompanySavedData data, CompanyProfile p, int x, int z) {
        for (var b : data.ledgers.values()) if (b.conflicts(x,z)) return false;
        for (var m : p.missions) if (!m.closed && Math.hypot(m.x-x,m.z-z)<300) return false;
        return true;
    }

    DailyMission offer(CompanyProfile p, ServerPlayer player, DailyMissionKind kind) {
        var l = player.server.overworld();
        var data = CompanySavedData.get(l);
        var origin = CampaignIntel.playerPos(player);
        UUID id=UUID.randomUUID();
        var site = DailySites.pick(l,origin,kind,id.getLeastSignificantBits(),(x,z)->free(data,p,x,z));
        if (site == null) return null;
        int x = (int)Math.floor(site.x), z=(int)Math.floor(site.z);
        DailyMission m=new DailyMission(id,kind,x,z);
        m.region=kind.fighter()?"前沿空域":switch(kind){
            case HVT_CONVOY -> "运输走廊";
            case SEAD -> "警戒阵地";
            case CAS_FRONTLINE -> "前线战壕";
            default -> "后勤营区";
        };
        double length=kind==DailyMissionKind.INTERCEPT?2400:kind==DailyMissionKind.CAS_FRONTLINE?40:540;
        double dx=origin.x-x,dz=origin.z-z,scale=length/Math.max(1,Math.hypot(dx,dz));
        m.endX=x+(int)(dx*scale); m.endZ=z+(int)(dz*scale);
        return m;
    }

    abstract void plan(MissionSpawnLedger b);
    abstract boolean assess(MissionSpawnLedger b, DailyMission m);

    static void moving(MissionSpawnLedger b, DailyMission m) {
        var lead=b.records.get(0);
        m.movingX=(int)lead.pos.x;
        m.movingZ=(int)lead.pos.z;
    }
}
