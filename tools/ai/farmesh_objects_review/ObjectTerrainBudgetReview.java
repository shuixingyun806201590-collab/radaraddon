package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundObjectCapture;
import com.yourname.radaraddon.dhground.DhGroundObjectChunk;
import com.yourname.radaraddon.dhground.DhGroundObjectMaterial;
import com.yourname.radaraddon.dhground.DhGroundObjectSnapshot;
import java.lang.reflect.InvocationTargetException;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.material.Fluids;

/** Reuse the actual server capture fixture, then exercise production 4x4 group geometry and vertex writer. */
public final class ObjectTerrainBudgetReview {
    @SuppressWarnings("unchecked")
    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
        BuiltInRegistries.BLOCK.bindTags(Map.of(
                BlockTags.LEAVES, List.of(Blocks.OAK_LEAVES.builtInRegistryHolder()),
                BlockTags.LOGS, List.of(Blocks.OAK_LOG.builtInRegistryHolder())));
        BuiltInRegistries.FLUID.bindTags(Map.of(
                FluidTags.WATER, List.of(Fluids.WATER.builtInRegistryHolder(), Fluids.FLOWING_WATER.builtInRegistryHolder()),
                FluidTags.LAVA, List.of(Fluids.LAVA.builtInRegistryHolder(), Fluids.FLOWING_LAVA.builtInRegistryHolder())));
        Class<?> fixture = Class.forName("com.yourname.radaraddon.dhground.ObservedCaptureChecks");
        var terrain = fixture.getDeclaredMethod("terrain", double.class); terrain.setAccessible(true);
        var snapshot = fixture.getDeclaredMethod("snapshot", PalettedContainer[].class); snapshot.setAccessible(true);
        var materials = fixture.getDeclaredMethod("materials", DhGroundObjectSnapshot.class); materials.setAccessible(true);
        var constructor = DhGroundObjectGeometry.class.getDeclaredConstructor(DhGroundObjectChunk[].class, java.util.function.BooleanSupplier.class);
        constructor.setAccessible(true);
        var collect = DhGroundObjectGeometry.class.getDeclaredMethod("collect"); collect.setAccessible(true);
        var rawFaces = DhGroundObjectGeometry.class.getDeclaredField("rawFaces"); rawFaces.setAccessible(true);
        var emit = DhGroundObjectGeometry.class.getDeclaredMethod("emit", DhGroundObjectFaceSink.class); emit.setAccessible(true);
        for (double ore : new double[]{.012, .055}) {
            PalettedContainer<BlockState>[] states = (PalettedContainer<BlockState>[]) terrain.invoke(null, ore);
            DhGroundObjectSnapshot data = (DhGroundObjectSnapshot) snapshot.invoke(null, (Object) states);
            Map<BlockState, DhGroundObjectMaterial> colors = (Map<BlockState, DhGroundObjectMaterial>) materials.invoke(null, data);
            DhGroundObjectChunk observed = DhGroundObjectCapture.build(data, colors, 1);
            DhGroundObjectChunk[] group = new DhGroundObjectChunk[16];
            for (int x = 0; x < 4; x++) for (int z = 0; z < 4; z++) group[x * 4 + z] = relocate(observed, x, z);
            long start = System.nanoTime();
            var mesher = constructor.newInstance(group, (java.util.function.BooleanSupplier) () -> false);
            try { collect.invoke(mesher); }
            catch (InvocationTargetException failure) { throw new AssertionError("ordinary captured 4x4 terrain rejected", failure.getCause()); }
            int[] quads = {0}, kinds = new int[6];
            emit.invoke(mesher, (DhGroundObjectFaceSink) (axis, plane, u0, v0, u1, v1, rgb, kind) -> { quads[0]++; kinds[kind]++; });
            long geometryNs = System.nanoTime() - start;
            start = System.nanoTime();
            DhGroundObjectBuilt built = DhGroundObjectMeshBuild.build(1, 0, 1, group, () -> false);
            long buildNs = System.nanoTime() - start;
            int vertices = built.parts.stream().mapToInt(part -> part.vertices).sum();
            if (vertices != quads[0] * 6 || vertices > DhGroundObjectMeshBuild.MAX_VERTICES)
                throw new AssertionError("Actual vertex writer disagrees with bounded geometry");
            if (kinds[DhGroundObjectChunk.LOG] == 0 || kinds[DhGroundObjectChunk.LEAVES] == 0)
                throw new AssertionError("Captured house/tree materials absent from emitted group");
            System.out.printf("GROUP PASS ores=%.3f chunks=16 height=384 spansPerChunk=%d totalSpans=%d rawFaces=%d/%d quads=%d vertices=%d/%d parts=%d bytes=%d geometryColdMs=%.3f vertexBuildMs=%.3f%n",
                    ore, observed.size(), observed.size() * 16, rawFaces.getInt(mesher), DhGroundObjectGeometry.MAX_RAW_FACES,
                    quads[0], vertices, DhGroundObjectMeshBuild.MAX_VERTICES, built.parts.size(), built.bytes,
                    geometryNs / 1e6, buildNs / 1e6);
            built.release();
        }
        System.out.println("OBJECT_TERRAIN_BUDGET_PASS: exact capture fixture -> sixteen positioned immutable chunks -> production geometry and vertex writer.");
        System.out.println("Scope: official MC capture primitives; BufferBuilder boundary captures real writer output. CPU times are one cold fixture execution, not game/GPU performance acceptance.");
    }

    private static DhGroundObjectChunk relocate(DhGroundObjectChunk c, int x, int z) {
        int[] offsets = new int[257], rgb = new int[c.size()];
        short[] bottom = new short[c.size()], top = new short[c.size()]; byte[] kind = new byte[c.size()];
        for (int i = 0; i < 256; i++) offsets[i] = c.offset(i);
        offsets[256] = c.size();
        for (int i = 0; i < c.size(); i++) { bottom[i] = (short) c.bottom(i); top[i] = (short) c.top(i); rgb[i] = c.color(i); kind[i] = (byte) c.kind(i); }
        return new DhGroundObjectChunk(x, z, c.minY, c.maxY, c.revision, offsets, bottom, top, rgb, kind);
    }
}
