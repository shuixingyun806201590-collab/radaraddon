package com.yourname.radaraddon.company;

import com.yourname.radaraddon.campaign.CampaignChunks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import java.util.Comparator;
import java.util.UUID;

final class MissionTickets {
    static final TicketType<UUID> PREWARM_TICKET = TicketType.create("daily_warm", Comparator.<UUID>naturalOrder(), 80);
    static final TicketType<UUID> APPROACH_TICKET = TicketType.create("daily_approach", Comparator.<UUID>naturalOrder(), 80);
    static final int PREWARM = 3, APPROACH = 4, TIMEOUT = 1800;

    private MissionTickets() {}

    static void set(ServerLevel level, MissionSpawnLedger b, boolean warm, boolean approach) {
        boolean beat = level.getGameTime() % 20 == 0;
        if (!beat && warm == b.warming && approach == b.approach) return;
        ChunkPos center = new ChunkPos(b.x>>4, b.z>>4);
        var src = level.getChunkSource();
        if (warm && (!b.warming || beat)) src.addRegionTicket(PREWARM_TICKET, center, PREWARM, b.missionId, true);
        if (approach && (!b.approach || beat)) src.addRegionTicket(APPROACH_TICKET, center, APPROACH, b.missionId, true);
        if (b.warming && !warm) src.removeRegionTicket(PREWARM_TICKET, center, PREWARM, b.missionId, true);
        if (b.approach && !approach) src.removeRegionTicket(APPROACH_TICKET, center, APPROACH, b.missionId, true);
        b.warming = warm;
        b.approach = approach;
    }

    static int count(ServerLevel l, MissionSpawnLedger b) {
        int n=0;
        for (int i=-PREWARM;i<=PREWARM;i++) for (int j=-PREWARM;j<=PREWARM;j++)
            if (CampaignChunks.loaded(l, new BlockPos(b.x + 16*i, 0, b.z + 16*j))) n++;
        return n;
    }
}
