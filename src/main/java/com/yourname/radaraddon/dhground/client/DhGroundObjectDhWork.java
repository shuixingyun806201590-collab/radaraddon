package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundObjectDhContext;
import com.yourname.radaraddon.dhground.DhGroundObjectReadTask;
import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;

/** Immutable ownership token plus the one physical DH batch. */
final class DhGroundObjectDhWork {
    final ClientLevel world;
    final Object connection;
    final long epoch;
    final boolean rereading, guided;
    final DhGroundObjectRoofs.Batch roofs;
    final DhGroundObjectDhContext context;
    final List<Long> keys;
    final DhGroundObjectReadTask<List<DhGroundObjectDhPrepared>> read;
    DhGroundObjectDhWork(ClientLevel world, Object connection, long epoch, DhGroundObjectDhContext context,
            List<Long> keys, boolean rereading, boolean guided, DhGroundObjectRoofs.Batch roofs, DhGroundObjectReadTask<List<DhGroundObjectDhPrepared>> read) {
        this.world = world; this.connection = connection; this.epoch = epoch; this.context = context;
        this.keys = keys; this.rereading = rereading; this.guided = guided; this.read = read; this.roofs = roofs;
    }
}
