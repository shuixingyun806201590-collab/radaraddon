package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.city.CityPlan;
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

    /**
     * Binds the block just written at {@code pos} when it is a train station or buffer stop of the plan: CITY-28's goods siding's
     * by their own record ({@link CityPlan#railBinds}), else the station's.
     */
    static void bind(ServerLevel l, BlockPos pos, BlockState state, CityPlan plan) {
        if (!state.hasBlockEntity()) return;
        var key = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (key == null) return;
        String id = key.toString();
        boolean station = id.equals(CityStation.STATION_BLOCK), buffer = id.equals(CityStation.BUFFER_BLOCK);
        if (!station && !buffer) return;
        BlockEntity be = l.getBlockEntity(pos);
        if (be == null) return;
        BlockPos track = null;
        boolean direction = false;
        String name = null;
        for (int[] b : plan.railBinds)   // CITY-28: the goods siding's buffer stop and goods station
            if (b[0] == pos.getX() && b[1] == pos.getY() && b[2] == pos.getZ()) {
                track = pos.offset(b[3], b[4], b[5]);
                direction = b[6] == 1;
                name = plan.freightName.isEmpty() ? "港站" : plan.freightName;
            }
        CityStation st = plan.station;
        if (track == null) {
            if (st == null) return;
            // the station stands in the platform's face, two across from the track; the buffer stop on the track's last block
            track = station ? new BlockPos(pos.getX() - 2 * st.vx, pos.getY(), pos.getZ() - 2 * st.vz) : pos.below();
            direction = st.targetDirection();
            name = plan.name == null || plan.name.isEmpty() ? "车站" : plan.name + " 站";
        }
        try {
            CompoundTag tag = be.saveWithoutMetadata();   // keeps the block entity's own Id (two stations must never share one)
            tag.put("TargetTrack", NbtUtils.writeBlockPos(track.subtract(pos)));
            tag.putBoolean("TargetDirection", direction);
            if (station) {
                CompoundTag migrate = new CompoundTag();
                migrate.putString("Name", name);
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

    /**
     * CITY-28: writes one of the plan's Create curves (CityPlan#railCurves: ax, ay, az, bx, by, bz, s1xyz, s2xyz, a1x, a1z, a2x,
     * a2z, kind) into the block entities of its two end blocks (track blocks with turn=true), as TrackPlacement leaves them: a
     * BezierConnection in each one's "Connections", keyed by the other end (the first end's the primary), positions and curve
     * starts relative to the block, unit axes into the curve, normals up, the track's material. Then both blocks tick, so
     * Create's TrackPropagator puts the curve into the track graph. Called once both ends' chunks are built: true when done with
     * it - written, already there, or nothing to write it into (an end not Create's track: the pack lacks Create, or someone's
     * block stood there and was kept).
     */
    static boolean curve(ServerLevel l, double[] c) {
        BlockPos a = BlockPos.containing(c[0], c[1], c[2]), b = BlockPos.containing(c[3], c[4], c[5]);
        BlockEntity ea = l.getBlockEntity(a), eb = l.getBlockEntity(b);
        if (ea == null || eb == null) return true;
        try {
            CompoundTag ta = ea.saveWithoutMetadata(), tb = eb.saveWithoutMetadata();
            if (!ta.contains("Connections") || !tb.contains("Connections")) return true;   // not Create's track block entity
            String material = material(l.getBlockState(a));
            boolean wrote = connect(ta, a, b, new double[]{c[6], c[7], c[8]}, new double[]{c[9], c[10], c[11]}, new double[]{c[12], 0, c[13]}, new double[]{c[14], 0, c[15]}, true, material);
            wrote |= connect(tb, b, a, new double[]{c[9], c[10], c[11]}, new double[]{c[6], c[7], c[8]}, new double[]{c[14], 0, c[15]}, new double[]{c[12], 0, c[13]}, false, material);
            if (!wrote) return true;
            ea.load(ta);
            eb.load(tb);
            for (BlockPos q : new BlockPos[]{a, b}) {
                BlockState s = l.getBlockState(q);
                l.getBlockEntity(q).setChanged();
                l.sendBlockUpdated(q, s, s, Block.UPDATE_CLIENTS);
                l.scheduleTick(q, s.getBlock(), 1);   // TrackBlock.tick: TrackPropagator.onRailAdded
            }
            return true;
        } catch (RuntimeException ex) {
            RadarAddonMod.LOGGER.warn("Campaign city: track curve {} - {} not written ({})", a, b, ex.toString());
            return true;
        }
    }

    /** Adds the connection from {@code here} to {@code other} unless one to it is there already; true when added. */
    private static boolean connect(CompoundTag tag, BlockPos here, BlockPos other, double[] start, double[] otherStart, double[] axis, double[] otherAxis, boolean primary, String material) {
        net.minecraft.nbt.ListTag list = tag.getList("Connections", net.minecraft.nbt.Tag.TAG_COMPOUND);
        BlockPos rel = other.subtract(here);
        for (int i = 0; i < list.size(); i++) {
            net.minecraft.nbt.ListTag pos = list.getCompound(i).getList("Positions", net.minecraft.nbt.Tag.TAG_COMPOUND);
            if (pos.size() == 2 && NbtUtils.readBlockPos(pos.getCompound(1)).equals(rel)) return false;
        }
        CompoundTag con = new CompoundTag();
        con.putBoolean("Girder", false);
        con.putBoolean("Primary", primary);
        net.minecraft.nbt.ListTag positions = new net.minecraft.nbt.ListTag();
        positions.add(NbtUtils.writeBlockPos(BlockPos.ZERO));
        positions.add(NbtUtils.writeBlockPos(rel));
        con.put("Positions", positions);
        con.put("Starts", pair(new double[]{start[0] - here.getX(), start[1] - here.getY(), start[2] - here.getZ()}, new double[]{otherStart[0] - here.getX(), otherStart[1] - here.getY(), otherStart[2] - here.getZ()}));
        con.put("Axes", pair(axis, otherAxis));
        con.put("Normals", pair(new double[]{0, 1, 0}, new double[]{0, 1, 0}));
        con.putString("Material", material);
        list.add(con);
        tag.put("Connections", list);
        return true;
    }

    /** Create's Couple of vectors in NBT: a list of two {V: [x, y, z]}. */
    private static net.minecraft.nbt.ListTag pair(double[] p, double[] q) {
        net.minecraft.nbt.ListTag out = new net.minecraft.nbt.ListTag();
        for (double[] v : new double[][]{p, q}) {
            CompoundTag c = new CompoundTag();
            net.minecraft.nbt.ListTag xyz = new net.minecraft.nbt.ListTag();
            for (double d : v) xyz.add(net.minecraft.nbt.DoubleTag.valueOf(d));
            c.put("V", xyz);
            out.add(c);
        }
        return out;
    }

    /** The track material of a track block (TrackMaterial ids: "railways:spruce" for Steam 'n' Rails' track_spruce, Create's own
     *  "create:andesite"). */
    private static String material(BlockState s) {
        var key = BuiltInRegistries.BLOCK.getKey(s.getBlock());
        if (key == null || key.getNamespace().equals("create")) return "create:andesite";
        String path = key.getPath();
        return key.getNamespace() + ":" + (path.startsWith("track_") ? path.substring("track_".length()) : path);
    }
}
