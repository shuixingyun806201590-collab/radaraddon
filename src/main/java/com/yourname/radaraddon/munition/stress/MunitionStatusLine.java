package com.yourname.radaraddon.munition.stress;

import com.yourname.radaraddon.munition.runtime.MunitionRecord;
import com.yourname.radaraddon.munition.runtime.MunitionRuntime;
import com.yourname.radaraddon.munition.runtime.MunitionSavedData;
import com.yourname.radaraddon.munition.runtime.MunitionServerTiming;
import com.yourname.radaraddon.munition.terrain.AmmoChunkLeases;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerLevel;

/** Builds one MUNSTAT line from the current dimension. Not called from a tick. */
public final class MunitionStatusLine {
    private MunitionStatusLine() {}

    public static String line(ServerLevel level) {
        MunitionRuntime runtime = MunitionRuntime.get(level);
        List<MunitionStatRow> rows = new ArrayList<>();
        for (MunitionRecord record : runtime.records()) {
            rows.add(new MunitionStatRow(record.kind, record.virtual, record.waitingTerrain,
                    record.pendingImpact, record.dudTicks > 0));
        }
        MunitionStatCounts counts = MunitionStatLine.count(rows);
        String dim = level.dimension().location().toString();
        return MunitionStatLine.line(level.getGameTime(), dim, counts,
                MunitionSavedData.get(level).unread.size(),
                AmmoChunkLeases.active(level), AmmoChunkLeases.pending(level), AmmoChunkLeases.rejected(level),
                runtime.metrics.total.percentile(.5), runtime.metrics.total.percentile(.95),
                MunitionServerTiming.percentile(.5), MunitionServerTiming.percentile(.95), MunitionServerTiming.over50(),
                runtime.metrics.impacts, runtime.metrics.waitTimeouts, runtime.metrics.eventTimeouts, runtime.metrics.invalidSteps,
                MunitionSalvoQueue.queued(level.dimension()), MunitionSalvoQueue.failed(level.dimension()));
    }
}
