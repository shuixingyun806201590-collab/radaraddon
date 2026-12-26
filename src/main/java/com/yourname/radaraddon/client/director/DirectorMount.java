package com.yourname.radaraddon.client.director;

import com.simibubi.create.content.contraptions.bearing.MechanicalBearingBlockEntity;
import com.yourname.radaraddon.limb.LimbBaseBlockEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.*;

/** A live render dependency. Keep the real BE, its synchronized fields and its native renderer together. */
record DirectorMount(BlockPos pos, Block block, String facing, boolean active) {
    static Map<Long, List<DirectorMount>> index(DirectorHulls hulls) {
        Map<Long, List<DirectorMount>> byShip = new HashMap<>();
        hulls.bodies.forEach((id, hull) -> {
            var origin = hulls.origins.get(id);
            for (var cell : hull.blocks()) {
                String name = field(cell.state(), "Name");
                if (!name.startsWith("radaraddon:") && !name.startsWith("create:")) continue;
                ResourceLocation key = ResourceLocation.tryParse(name);
                if (key == null) continue;
                Block block = BuiltInRegistries.BLOCK.get(key);
                if (!block.defaultBlockState().hasBlockEntity()) continue;
                var p = new BlockPos((int)origin.x()+cell.x(), (int)origin.y()+cell.y(), (int)origin.z()+cell.z());
                byShip.computeIfAbsent(id, ignored -> new ArrayList<>()).add(
                        new DirectorMount(p, block, field(cell.state(), "facing"), hulls.activeMounts.contains(p.asLong())));
            }
        });
        return byShip;
    }

    // The writer uses NbtUtils.writeBlockState; do not deserialize user-supplied BE tags.
    static String field(String state, String key) {
        int start = state.indexOf(key + ":\"");
        if (start < 0) return "";
        start += key.length() + 2;
        int end = state.indexOf('"', start);
        return end < 0 ? "" : state.substring(start, end);
    }

    boolean ready(ClientLevel level, long id) {
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        var be = chunk == null ? null : chunk.getBlockEntities().get(pos);
        if (be == null || be.isRemoved() || be.getLevel() != level || !be.getBlockState().is(block)) return false;
        var ship = VsPhysics.clientShipAt(level, pos);
        if (ship == null || ship.getId() != id) return false;
        var state = be.getBlockState();
        if (!facing.isEmpty()) {
            if (state.hasProperty(BlockStateProperties.FACING)
                    && !state.getValue(BlockStateProperties.FACING).getName().equals(facing)) return false;
            if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                    && !state.getValue(BlockStateProperties.HORIZONTAL_FACING).getName().equals(facing)) return false;
        }
        if (be instanceof MechanicalBearingBlockEntity bearing && (active || bearing.isRunning())) {
            var c = bearing.getMovedContraption();
            return bearing.isRunning() && c != null && c.isAlive() && c.getContraption() != null && c.isReadyForRender();
        }
        if (be instanceof LimbBaseBlockEntity limb && (active || limb.assembled())) {
            if (!limb.assembled()) return false;
            var parts = limb.boundParts();
            if (parts.isEmpty()) return false;
            for (var part : parts) {
                if (part == null || !part.isAlive() || !pos.equals(part.owner()) || part.getContraption() == null
                        || !part.isReadyForRender()) return false;
            }
        }
        return true;
    }
}
