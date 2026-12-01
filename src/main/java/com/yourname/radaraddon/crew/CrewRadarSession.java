package com.yourname.radaraddon.crew;

import com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Transient, per vehicle and actual level. No saved target ids or simulated sensors. */
public final class CrewRadarSession {
    public final ServerLevel level;
    public final UUID identity=UUID.randomUUID();
    public final CrewRadarMemory memory=new CrewRadarMemory();
    public final Map<UUID,Integer> pages=new HashMap<>();
    public final Map<UUID,Long> actions=new HashMap<>();
    public RadarAntennaBlockEntity antenna;
    public Object ship;
    public long epoch,lastTick=Long.MIN_VALUE/2,lastScan=Long.MIN_VALUE/2;
    public float previous=Float.NaN;
    public int state=CrewRadarFramePacket.NONE,range;
    public boolean drove,emitting;
    public Vec3 origin=Vec3.ZERO;
    public CrewRadarSession(ServerLevel level) { this.level=level; }
}
