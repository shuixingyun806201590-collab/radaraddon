package com.yourname.radaraddon.ecs2;

import com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity;
import com.yourname.radaraddon.radar.AntennaBindOps;
import com.yourname.radaraddon.radar.AntennaIndex;
import com.yourname.radaraddon.radar.ScanContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

/**
 * Antenna page data and the one-click bind. Reads the same physical antenna directory as the bind packet
 * (assembled dishes already in the index); binding still goes through {@link AntennaBindOps#apply}.
 */
public final class EcsAntennaScan {
    private EcsAntennaScan() {}

    public static List<EcsAntennaOption> options(ServerLevel sl, BlockPos console, BlockPos bound) {
        List<EcsAntennaOption> out = new ArrayList<>();
        long own = ScanContext.ownShipId(sl, console);
        for (AntennaIndex.Nearby n : AntennaIndex.listNearbyWorld(sl, console)) {
            if (out.size() >= Ecs2Frame.MAX_ANTENNAS) break;
            RadarAntennaBlockEntity ant = n.ant();
            if (ant == null) continue;
            boolean sameShip = own == 0L ? n.shipId() == 0L : n.shipId() == own;
            boolean feed = ant.hasFeed();
            boolean busy = ant.isExclusive() && !ant.isOwner(console);
            boolean canBind = AntennaIndex.inBindRange(sl, console, n.pos()) && AntennaBindOps.iffAllows(sl, console, n.pos(), null);
            int drive = switch (ant.driveMode()) {
                case SECTOR -> 1;
                case STARE -> 2;
                default -> 0;
            };
            float range = (float) ant.detectRange();
            out.add(new EcsAntennaOption(n.pos().asLong(), ant.effectiveCallsign(), (float) n.distM(), range, drive,
                    sameShip, feed, busy, canBind, n.pos().equals(bound),
                    EcsAntennaPick.score(sameShip, feed, busy, canBind, range, drive, (float) n.distM()),
                    EcsAntennaPick.reason(sameShip, feed, busy, canBind)));
        }
        return out;
    }

    /**
     * Bind the recommended dish: share a dish that already spins (keeps its other users), take exclusive
     * search control of an idle / staring one. Returns false when nothing is recommendable.
     */
    public static boolean bindRecommended(ServerPlayer player, ServerLevel sl, BlockPos console, BlockPos bound) {
        List<EcsAntennaOption> opts = options(sl, console, bound);
        int best = EcsAntennaPick.best(opts);
        if (best < 0) return false;
        EcsAntennaOption o = opts.get(best);
        if (o.bound()) return true;
        AntennaBindOps.Mode mode = o.drive() == 0 ? AntennaBindOps.Mode.SHARE : AntennaBindOps.Mode.EXCL;
        var r = AntennaBindOps.apply(player, console, BlockPos.of(o.key()), mode);
        if (r != AntennaBindOps.Result.OK && mode == AntennaBindOps.Mode.EXCL)
            r = AntennaBindOps.apply(player, console, BlockPos.of(o.key()), AntennaBindOps.Mode.SHARE);
        return r == AntennaBindOps.Result.OK;
    }
}
