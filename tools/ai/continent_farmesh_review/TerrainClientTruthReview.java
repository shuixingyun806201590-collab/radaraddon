package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundTile;
import com.yourname.radaraddon.dhground.DhGroundTruthApply;
import java.util.Arrays;

/** Tests the actual client equality predicate and retention primitive used at both colour-queue boundaries. */
public final class TerrainClientTruthReview {
    private static int checks;
    private static void require(boolean ok, String why) {
        checks++;
        if (!ok) throw new AssertionError(why);
    }
    private static short[] fill(int n, int value) { short[] a = new short[n]; Arrays.fill(a, (short) value); return a; }
    private static byte[] source(int n, byte value) { byte[] a = new byte[n]; Arrays.fill(a, value); return a; }
    private static DhGroundTile tile(int ground, int water, byte from) {
        return new DhGroundTile(0, -2, 3, (short) 63, (short) -64, fill(100, ground), fill(64, 1),
                null, null, null, fill(121, ground), source(121, from), source(100, from), fill(121, water))
                .withWater(fill(121, water), fill(100, water));
    }
    public static void main(String[] args) {
        DhGroundTile incoming = tile(90, 100, DhGroundTruthApply.L2);
        DhGroundTile borrowed = tile(70, DhGroundTile.NO_WATER, DhGroundTruthApply.L0);
        DhGroundTile completed = DhGroundTruthApply.retain(incoming, borrowed);
        DhGroundTile duringWork = tile(60, 80, DhGroundTruthApply.L0);
        require(!DhGroundMeshTruthLay.same(borrowed, duringWork), "same-priority L0 update not noticed during colouring");
        DhGroundTile rebuilt = DhGroundTruthApply.retain(incoming, duringWork);
        require(rebuilt.heights[0] == 60 && rebuilt.heightWater[0] == 80, "rebuild from original packet retained obsolete borrowed L0");
        require(completed.heights[0] == 70, "original immutable colour input changed underneath worker");
        DhGroundTile equalCopy = borrowed.withSamples(borrowed.heights.clone(), borrowed.corners.clone(),
                borrowed.heightFrom.clone(), borrowed.cornerFrom.clone(), borrowed.cornerWater.clone(), borrowed.heightWater.clone());
        require(equalCopy != borrowed && DhGroundMeshTruthLay.same(borrowed, equalCopy),
                "equal copied truth would cause pointless colour requeue");
        require(DhGroundMeshTruthLay.same(completed, DhGroundTruthApply.retain(incoming, equalCopy)),
                "retention is not stable after an equal-content truth copy");
        require(!DhGroundMeshTruthLay.same(borrowed, tile(70, 80, DhGroundTruthApply.L0)), "water-only update was ignored");
        require(!DhGroundMeshTruthLay.same(borrowed, tile(70, DhGroundTile.NO_WATER, DhGroundTruthApply.L1)),
                "provenance-only update was ignored");
        DhGroundTile freshSamePriorityPacket = tile(55, DhGroundTile.NO_WATER, DhGroundTruthApply.L0);
        require(DhGroundTruthApply.retain(freshSamePriorityPacket, duringWork) == freshSamePriorityPacket,
                "fresh incoming same-priority packet lost its authority");
        require(!DhGroundMeshTruthLay.same(null, duringWork) && !DhGroundMeshTruthLay.same(borrowed, null),
                "appearance/disappearance of truth was not noticed");
        System.out.println("CLIENT_TRUTH_RESULT checks=" + checks + " failed=0; actual equality/retention primitives, no GPU claim");
    }
}
