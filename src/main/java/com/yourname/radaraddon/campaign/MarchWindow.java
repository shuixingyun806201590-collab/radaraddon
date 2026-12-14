package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Sliding, expiring ticket window. No requests at a distant destination and no blocking chunk reads. */
final class MarchWindow {
    private static final TicketType<ChunkPos> TICKET=TicketType.create("radaraddon_march",Comparator.comparingLong((ChunkPos c)->c.toLong()),80);
    private static final int RADIUS=3, LIMIT=48;
    private final Map<ChunkPos,Long> held=new HashMap<>();
    private final Set<ChunkPos> used=new HashSet<>();
    private int added;

    void begin(){used.clear();added=0;}
    boolean request(ServerLevel level,double x,double z) {
        if(!CampaignIntel.inWorld(new Vec3(x,0,z)))return false;
        BlockPos p=BlockPos.containing(x,0,z);
        ChunkPos c=new ChunkPos(p);
        if(!level.getWorldBorder().isWithinBounds(p))return false;
        Long last=held.get(c);
        if(last==null && VS2ReflectionHelper.chunkRegionTouchesShipyard(level,c.x,c.z,RADIUS))return false;
        if(last==null && (held.size()>=LIMIT || added>=8))return false;
        long now=level.getGameTime();
        if(last==null || now-last>=30) {
            if(last==null)added++;
            level.getChunkSource().addRegionTicket(TICKET,c,RADIUS,c,true);
            held.put(c,now);
        }
        used.add(c);
        return CampaignChunks.loaded(level,p);
    }
    void finish(ServerLevel level) {
        for(Iterator<ChunkPos> it=held.keySet().iterator();it.hasNext();) {
            ChunkPos c=it.next();
            if(used.contains(c))continue;
            level.getChunkSource().removeRegionTicket(TICKET,c,RADIUS,c,true);
            it.remove();
        }
    }
}
