package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.RadarAddonMod;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.server.ServerLifecycleHooks;
import org.joml.Vector3ic;
import org.valkyrienskies.core.apigame.world.chunks.BlockType;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

final class GiantVoxels {
    private static final boolean OFF = Boolean.getBoolean("radaraddon.disableGiantVoxelSimplify");
    private static boolean failed;
    private static long sections, removed, normalized;
    static final byte FULL = 1, DECOR = 2;
    private static net.minecraft.tags.TagKey<Block> decorTag;

    static boolean enabled() { return !OFF && !failed && VSPhysicsSoftTuner.options.giantShipVoxelSimplify; }

    private static boolean giant(LevelChunkSection section, Vector3ic pos, double min) {
        if (!ShipyardBand.enabled() || !ShipyardBand.maybeShipyardChunk(pos.x(),pos.z())) return false;
        var server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || !server.isSameThread()) return false;
        for (var level : server.getAllLevels()) {
            var chunk = level.getChunkSource().getChunkNow(pos.x(),pos.z());
            int y = level.getSectionIndexFromSectionY(pos.y());
            if (chunk == null || y < 0 || y >= chunk.getSections().length || chunk.getSection(y) != section) continue;
            var ship = VsPhysics.deviceCarrier(level,new BlockPos(pos.x()<<4,pos.y()<<4,pos.z()<<4));
            return ship != null && (large(VsPhysics.localBounds(ship),min) || large(VsPhysics.worldBounds(ship),min));
        }
        return false;
    }

    static boolean large(AABB b, double min) {
        if (b == null) return false;
        double volume = b.getXsize()*b.getYsize()*b.getZsize();
        return Double.isFinite(volume) && volume >= min;
    }

    private static byte classify(BlockState state) {
        if (state.isAir() || !state.getFluidState().isEmpty()) return 0;
        var world = EmptyBlockGetter.INSTANCE;
        if (state.isCollisionShapeFullBlock(world,BlockPos.ZERO)) return FULL;
        var block = state.getBlock();
        if (decorTag == null) decorTag = net.minecraft.tags.TagKey.create(
                net.minecraft.core.registries.Registries.BLOCK,new ResourceLocation("radaraddon","giant_voxel_decor"));
        if (state.getCollisionShape(world,BlockPos.ZERO).isEmpty() || state.is(decorTag)
                || block instanceof TorchBlock || block instanceof LanternBlock || block instanceof SignBlock
                || block instanceof ButtonBlock || block instanceof BasePressurePlateBlock
                || block instanceof CarpetBlock || block instanceof VineBlock) return DECOR;
        var names = VSPhysicsSoftTuner.options.giantVoxelDecorClasses;
        if (names != null) for (String name : names) if (block.getClass().getName().equals(name)) return DECOR;
        return 0;
    }

    static byte replacement(byte[] mask, int i) {
        int x=i>>8, y=(i>>4)&15, z=i&15;
        if (x==0 || x==15 || y==0 || y==15 || z==0 || z==15) return 0;
        if (mask[i] == DECOR) return DECOR;
        if (mask[i] != FULL) return 0;
        return mask[i-256]==FULL && mask[i+256]==FULL && mask[i-16]==FULL && mask[i+16]==FULL
                && mask[i-1]==FULL && mask[i+1]==FULL ? FULL : 0;
    }

    static BlockType[] simplify(LevelChunkSection section, Vector3ic pos, BlockType[] types,
                                BlockType uniform, BlockType air) {
        if (!enabled() || !ShipyardBand.enabled() || !ShipyardBand.maybeShipyardChunk(pos.x(),pos.z())) return types;
        try {
            if (!giant(section,pos,VSPhysicsSoftTuner.options.giantShipVoxelSimplifyMinBox)) return types;
            BlockType solid = VSGameUtilsKt.getVsCore().getBlockTypes().getSolid();
            if (types == null && (uniform == air || uniform == solid)) return null;
            var memo = new IdentityHashMap<BlockState,Byte>();
            byte[] mask = new byte[4096];
            for (int i=0;i<4096;i++) {
                BlockState state = section.getBlockState(i>>8,(i>>4)&15,i&15);
                mask[i] = memo.computeIfAbsent(state,GiantVoxels::classify);
            }
            return apply(mask,types,uniform,solid,air);
        } catch (RuntimeException | LinkageError error) {
            failed = true;
            RadarAddonMod.LOGGER.warn("[vsphys] unsupported voxel provider, keeping original shapes",error);
            return types;
        }
    }

    static BlockType[] apply(byte[] mask, BlockType[] types, BlockType uniform, BlockType solid, BlockType air) {
        boolean changed = false;
        for (int i=0;i<4096;i++) {
            byte rule = replacement(mask,i);
            if (rule == 0) continue;
            BlockType next = rule == FULL ? solid : air;
            BlockType old = types == null ? uniform : types[i];
            if (old == next || old == air) continue;
            if (types == null) {
                types = VsDenseScratch.take();
                Arrays.fill(types,uniform);
            }
            types[i] = next;
            changed = true;
            if (rule == FULL) normalized++; else removed++;
        }
        if (changed) sections++;
        return types;
    }

    static String status() {
        return "simplify=" + enabled() + " sections=" + sections + " decor=" + removed + " solid=" + normalized;
    }
}
