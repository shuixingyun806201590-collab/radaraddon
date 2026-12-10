package com.yourname.radaraddon.dhground;

import java.lang.reflect.Constructor;
import java.util.Arrays;
import java.util.IdentityHashMap;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainer;

/** Same probe compiles against V1 and V2. Light-only edits must not collapse to identical cache content. */
public final class LightingCounterexample {
    @SuppressWarnings("unchecked")
    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
        PalettedContainer<BlockState>[] sections = (PalettedContainer<BlockState>[]) new PalettedContainer<?>[1];
        sections[0] = new PalettedContainer<>(Block.BLOCK_STATE_REGISTRY, Blocks.AIR.defaultBlockState(), PalettedContainer.Strategy.SECTION_STATES);
        sections[0].set(5, 5, 5, Blocks.STONE.defaultBlockState());
        DhGroundObjectChunk lit = build(sections, 0xf0), shadowed = build(sections, 0x30);
        if (lit.sameContent(shadowed)) throw new AssertionError("REGRESSION: lit and sheltered geometry lose their lighting distinction");
        System.out.println("LIGHTING_COUNTEREXAMPLE_PASS: identical blocks with changed exposure produce different captured content");
    }

    private static DhGroundObjectChunk build(PalettedContainer<BlockState>[] sections, int light) throws Exception {
        int[] tint = new int[16]; Arrays.fill(tint, 0x88aa44);
        DhGroundObjectSnapshot snapshot;
        try {
            Class<?> lighting = Class.forName("com.yourname.radaraddon.dhground.DhGroundObjectLightSnapshot");
            byte[] packed = new byte[4096]; Arrays.fill(packed, (byte)light);
            int[] heights = new int[256]; Arrays.fill(heights, 6);
            Object captured = lighting.getMethod("fromDense", int.class, int.class, boolean.class, byte[].class, int[].class)
                    .invoke(null, 0, 16, true, packed, heights);
            Constructor<DhGroundObjectSnapshot> ctor = DhGroundObjectSnapshot.class.getDeclaredConstructor(int.class, int.class, int.class,
                    int.class, PalettedContainer[].class, int[].class, int[].class, int[].class, lighting);
            ctor.setAccessible(true); snapshot = ctor.newInstance(0, 0, 0, 16, sections, tint, tint, tint, captured);
        } catch (ClassNotFoundException oldCaptureDoesNotHaveLighting) {
            snapshot = new DhGroundObjectSnapshot(0, 0, 0, 16, sections, tint, tint, tint);
        }
        IdentityHashMap<BlockState, DhGroundObjectMaterial> materials = new IdentityHashMap<>();
        for (BlockState state : snapshot.palette()) materials.put(state, DhGroundObjectCapture.material(snapshot, state));
        return DhGroundObjectCapture.build(snapshot, materials, 1);
    }
}
