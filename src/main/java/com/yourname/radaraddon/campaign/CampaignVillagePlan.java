package com.yourname.radaraddon.campaign;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeSet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;

/** A bounded write plan with an incremental column-height index; route endpoints never re-scan the entire plan. */
final class CampaignVillagePlan extends LinkedHashMap<BlockPos, BlockState> {
    static final int MAX_CELLS = 65_536;
    private final Map<Long, TreeSet<Integer>> solids = new HashMap<>();
    @Override public BlockState put(BlockPos pos, BlockState state) {
        if (!containsKey(pos) && size() == MAX_CELLS) throw new IllegalStateException("village plan cell bound");
        BlockState old = super.put(pos, state);
        long column = ChunkPos.asLong(pos.getX(), pos.getZ());
        if (old != null && !old.isAir()) {
            TreeSet<Integer> values = solids.get(column);
            if (values != null) { values.remove(pos.getY()); if (values.isEmpty()) solids.remove(column); }
        }
        if (!state.isAir()) solids.computeIfAbsent(column, key -> new TreeSet<>()).add(pos.getY());
        return old;
    }
    @Override public BlockState putIfAbsent(BlockPos pos, BlockState state) {
        BlockState old = get(pos); if (old == null) put(pos, state); return old;
    }
    @Override public void putAll(Map<? extends BlockPos, ? extends BlockState> map) { map.forEach(this::put); }
    int top(int x, int z, int floor) {
        TreeSet<Integer> values = solids.get(ChunkPos.asLong(x, z));
        return values == null || values.isEmpty() ? floor : Math.max(floor, values.last());
    }
    @Override public void clear() { super.clear(); solids.clear(); }
}
