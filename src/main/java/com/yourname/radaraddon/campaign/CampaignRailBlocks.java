package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.city.CityStation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * CITY-17 / RAIL-1: the block entities a town's station needs, written as a player's placing item would (TK-011 §5, read from
 * Create 0.5.1.j and Steam 'n' Rails 1.6.3): Create's train station and Steam 'n' Rails' buffer stop both target a track block
 * ({@code TargetTrack}, relative to themselves) and the way trains come in ({@code TargetDirection}); the station takes its name
 * through Create's migration data when its edge point is made. No compile dependency on either mod: only the block entity's NBT
 * (absent mods: CityBlocks.fallback put other blocks there, nothing to bind). Server thread, after the block is set.
 * Top-level (project rule: the tick path's data and helpers are top-level classes).
 */
final class CampaignRailBlocks {
    private CampaignRailBlocks() {}

    /** Binds the block just written at {@code pos} when it is the station's train station or buffer stop. */
    static void bind(ServerLevel l, BlockPos pos, BlockState state, CityStation st, String town) {
        if (st == null || !state.hasBlockEntity()) return;
        var key = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (key == null) return;
        String id = key.toString();
        boolean station = id.equals(CityStation.STATION_BLOCK), buffer = id.equals(CityStation.BUFFER_BLOCK);
        if (!station && !buffer) return;
        BlockEntity be = l.getBlockEntity(pos);
        if (be == null) return;
        // the station stands in the platform's face, two across from the track; the buffer stop on the track's last block
        BlockPos track = station ? new BlockPos(pos.getX() - 2 * st.vx, pos.getY(), pos.getZ() - 2 * st.vz) : pos.below();
        try {
            CompoundTag tag = be.saveWithoutMetadata();   // keeps the block entity's own Id (two stations must never share one)
            tag.put("TargetTrack", NbtUtils.writeBlockPos(track.subtract(pos)));
            tag.putBoolean("TargetDirection", st.targetDirection());
            if (station) {
                CompoundTag migrate = new CompoundTag();
                migrate.putString("Name", (town == null || town.isEmpty() ? "车站" : town + " 站"));
                migrate.putBoolean("Assembling", false);
                tag.put("Migrate", migrate);
            }
            be.load(tag);
            be.setChanged();
            l.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
        } catch (RuntimeException ex) {
            RadarAddonMod.LOGGER.warn("Campaign city: {} at {} not bound to its track ({})", id, pos, ex.toString());
        }
    }
}
