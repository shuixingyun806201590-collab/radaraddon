package com.yourname.radaraddon.world;

import java.util.AbstractMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import com.yourname.radaraddon.vs2.VsAheadConfig;

/** A selection view, not another pending queue. The delegate retains every entry until its original owner removes it. */
final class FlightChunkSendingMap extends AbstractMap<ChunkPos, Object> {
    private final ServerPlayer player;
    private final Map<ChunkPos, Object> delegate;
    private final ChunkSendQueue selection = new ChunkSendQueue();
    private final long[] take = new long[256];

    FlightChunkSendingMap(ServerPlayer p, Map<ChunkPos, Object> delegate) { player = p; this.delegate = delegate; }
    @Override public Object put(ChunkPos key, Object value) { return delegate.put(key, value); }
    @Override public void putAll(Map<? extends ChunkPos, ?> values) { delegate.putAll(values); }
    @Override public Object get(Object key) { return delegate.get(key); }
    @Override public Object remove(Object key) { return delegate.remove(key); }
    @Override public boolean containsKey(Object key) { return delegate.containsKey(key); }
    @Override public boolean isEmpty() { return delegate.isEmpty(); }
    @Override public int size() { return delegate.size(); }
    @Override public void clear() { delegate.clear(); selection.clear(); }
    @Override public Set<Entry<ChunkPos, Object>> entrySet() { return delegate.entrySet(); }

    @Override public Set<ChunkPos> keySet() {
        if (!FlightChunkRadius.manages(player)) return delegate.keySet();
        // Chunk Sending copies keySet before sorting and dispatching. Select its next batch using the shared policy;
        // it keeps its own global/per-player cap, unload cancellation, dimensions and cached packet delivery.
        Set<ChunkPos> selected = new LinkedHashSet<>();
        selection.clear();
        int cx = player.getLastSectionPos().x(), cz = player.getLastSectionPos().z();
        for (ChunkPos pos : delegate.keySet()) {
            int distance = Math.max(Math.abs(pos.x - cx), Math.abs(pos.z - cz));
            if (distance > ChunkSendSpread.FAR) { selected.add(pos); continue; } // VS shipyard / remote mod payload
            if (!FlightChunkRadius.allows(player, pos.x, pos.z)) continue;
            if (distance <= ChunkSendSpread.NEAR) selected.add(pos);
            else if (!selection.offer(pos.toLong())) selected.add(pos); // bounded selection; never lose its owner's entry
        }
        int n = FlightChunkRadius.take(player, selection, Math.min(take.length, VsAheadConfig.sendPerTick()), take);
        for (int i = 0; i < n; i++) selected.add(new ChunkPos(take[i]));
        selection.clear();
        return selected;
    }
}
