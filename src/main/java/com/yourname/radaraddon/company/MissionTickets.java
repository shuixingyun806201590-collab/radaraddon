package com.yourname.radaraddon.company;

import com.yourname.radaraddon.campaign.DailySites;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import java.util.Comparator;
import java.util.UUID;

final class MissionTickets {
    static final TicketType<UUID> PREWARM_TICKET = TicketType.create("daily_warm", Comparator.<UUID>naturalOrder(), 80);
    static final TicketType<UUID> APPROACH_TICKET = TicketType.create("daily_approach", Comparator.<UUID>naturalOrder(), 80);
    static final int PREWARM = 3, APPROACH = DailySites.WORK_RADIUS / 16, TIMEOUT = 1800;

    private MissionTickets() {}

    private static int radius(MissionSpawnLedger b) {
        // Keep the full area until the final fixed work's rollback journal has drained.
        for (var r : b.records) if (!r.mobile()) return APPROACH;
        return PREWARM;
    }

    static int reach(MissionSpawnLedger b) { return radius(b) * 16; }

    static int total(MissionSpawnLedger b) {
        int span = 2 * radius(b) + 1;
        return span * span;
    }

    static void set(ServerLevel level, MissionSpawnLedger b, boolean warm, boolean approach) {
        // Approach covers the work area too. Keep its flag tied to actual player
        // proximity because DailyDefense uses it to authorize a battery.
        warm = warm && !approach;
        boolean beat = level.getGameTime() % 20 == 0;
        if (!beat && warm == b.warming && approach == b.approach) return;
        ChunkPos center = new ChunkPos(b.x>>4, b.z>>4);
        var src = level.getChunkSource();
        if (warm && (!b.warming || beat)) src.addRegionTicket(PREWARM_TICKET, center, radius(b), b.missionId, true);
        if (approach && (!b.approach || beat)) src.addRegionTicket(APPROACH_TICKET, center, APPROACH, b.missionId, true);
        if (b.warming && !warm) {
            // Cleanup may already have removed the final work from the ledger.
            // Both possible levels are scoped to this mission ID at its one centre.
            src.removeRegionTicket(PREWARM_TICKET, center, PREWARM, b.missionId, true);
            src.removeRegionTicket(PREWARM_TICKET, center, APPROACH, b.missionId, true);
        }
        if (b.approach && !approach) src.removeRegionTicket(APPROACH_TICKET, center, APPROACH, b.missionId, true);
        b.warming = warm;
        b.approach = approach;
    }

    static int count(ServerLevel l, MissionSpawnLedger b) {
        int n=0, r=radius(b), cx=b.x>>4, cz=b.z>>4;
        var source=l.getChunkSource();
        for (int i=-r;i<=r;i++) for (int j=-r;j<=r;j++)
            if (source.getChunkNow(cx+i,cz+j)!=null) n++;
        return n;
    }
}
