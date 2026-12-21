package com.yourname.radaraddon.dhground;

import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Compile beside ObjectSnapshotReplay. Takes the decoded .fsn.gz fixture. */
public final class ObjectWorkspaceChecks {
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("cross-snapshot contamination");
    }

    @SuppressWarnings("unchecked")
    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        for (var block : BuiltInRegistries.BLOCK)
            for (var state : block.getStateDefinition().getPossibleStates()) state.initCache();
        check(Blocks.STONE.defaultBlockState().blocksMotion());
        var snapshot = ObjectSnapshotReplay.read(Path.of(args[0]));
        Map<BlockState,DhGroundObjectMaterial> palette = new IdentityHashMap<>();
        for (var state : snapshot.palette()) palette.put(state, DhGroundObjectCapture.material(snapshot, state));
        var first = DhGroundObjectCapture.build(snapshot, palette, 1);
        byte[] expected = DhGroundObjectCodec.encode(first);
        List<DhGroundObjectColumnData>[] blank = (List<DhGroundObjectColumnData>[])new List<?>[256];
        Arrays.fill(blank, List.of());
        int[] tint = new int[16];
        Runnable replay = () -> {
            check(DhGroundObjectCapture.fromColumns(0,0,0,16,2,blank,tint,tint,tint,true).size() == 0);
            check(Arrays.equals(expected, DhGroundObjectCodec.encode(DhGroundObjectCapture.build(snapshot,palette,1))));
        };
        try {
            DhGroundObjectCapture.build(snapshot, Map.of(), 1);
            throw new AssertionError("missing palette accepted");
        } catch (IllegalStateException expectedFailure) {
            check(expectedFailure.getMessage().contains("Missing captured"));
        }
        replay.run();
        var executor = Executors.newFixedThreadPool(4);
        try {
            var results = new ArrayList<Future<?>>();
            for (int i=0; i<60; i++) results.add(executor.submit(replay));
            for (var job : results) job.get();
        } finally {
            executor.shutdownNow();
        }
        check(Arrays.equals(expected,DhGroundObjectCodec.encode(first)));
        System.out.println("PASS failed build, empty/dense reuse, retained result, four workers and 60 paired replays");
    }
}
