package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.deadlystrike.learn.DsGameTrainAdapter;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

/** Drops learn-tracked rounds and closes that world's sortie. It does not scan the whole level. */
public final class DsLearnWorldReset {
    private DsLearnWorldReset() {}

    public static int reset(ServerLevel level) {
        if (level == null) return 0;
        return DsGameTrainAdapter.reset(level, id -> {
            Entity entity = level.getEntity(id);
            if (entity != null) entity.discard();
        });
    }
}
