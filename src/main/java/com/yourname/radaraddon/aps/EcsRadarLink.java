package com.yourname.radaraddon.aps;

import com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity;
import com.yourname.radaraddon.radar.*;
import com.yourname.radaraddon.sensor.RadarJamRules;
import com.yourname.radaraddon.sensor.RadarQueryMode;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** Explicit ECS binding only: never substitute a neighbouring dish after link loss. */
public record EcsRadarLink(EcsSensorState state, RadarAntennaBlockEntity antenna, ScanContext context) {
    public static EcsRadarLink resolve(ServerLevel level, BlockPos console, BlockPos bound,
                                       boolean powered, int radius, float previousHeading) {
        if (!powered) return new EcsRadarLink(EcsSensorState.OFF, null, null);
        if (bound == null) return new EcsRadarLink(EcsSensorState.UNBOUND, null, null);
        RadarAntennaBlockEntity ant = AntennaIndex.getIfPresent(level, bound);
        if (ant == null) return new EcsRadarLink(EcsSensorState.UNAVAILABLE, null, null);
        if (!AntennaIndex.inBindRange(level, console, bound)) return new EcsRadarLink(EcsSensorState.OUT_OF_RANGE, ant, null);
        if (!AntennaBindOps.iffAllows(level, console, bound, null)) return new EcsRadarLink(EcsSensorState.DENIED, ant, null);
        if (ant.isExclusive() && !ant.isOwner(console)) return new EcsRadarLink(EcsSensorState.BUSY, ant, null);
        if (!ant.isOwner(console) && !ant.isShareUser(console)) return new EcsRadarLink(EcsSensorState.DENIED, ant, null);
        if (!ant.hasFeed()) return new EcsRadarLink(EcsSensorState.NO_FEED, ant, null);
        ScanContext ctx = ScanContext.forEcs(level, console, ant, radius, previousHeading);
        if (!EcsRadarMemory.finite(ctx.origin) || !EcsRadarMemory.finite(ctx.beamDir))
            return new EcsRadarLink(EcsSensorState.UNAVAILABLE, ant, null);
        if (ctx.searchFlooded()) return new EcsRadarLink(EcsSensorState.FLOODED, ant, ctx);
        if (RadarJamRules.suppressed(SensorScanOps.jamVerdict(level,
                SensorScanOps.queryFrom(ctx, level, RadarQueryMode.RWS))))
            return new EcsRadarLink(EcsSensorState.JAMMED, ant, ctx);
        return new EcsRadarLink(EcsSensorState.ACTIVE, ant, ctx);
    }
    public boolean active() { return state == EcsSensorState.ACTIVE; }
}
