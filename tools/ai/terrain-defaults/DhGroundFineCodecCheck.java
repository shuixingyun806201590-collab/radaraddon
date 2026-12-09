package com.yourname.radaraddon.dhground;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.util.Arrays;

/** Real fine codec and tile classes; no Minecraft, byte-buffer, or generation fixture. */
public final class DhGroundFineCodecCheck {
    private static int checks;
    private static final int MARKER = 0x519A7C3D;

    private static void check(boolean value, String message) {
        checks++;
        if (!value) throw new AssertionError(message);
    }

    private static short[] filled(int size, int value) {
        short[] values = new short[size];
        Arrays.fill(values, (short) value);
        return values;
    }

    private static DhGroundTile tile(DhGroundFine fine) {
        return new DhGroundTile(0, -2, 7, (short) 63, (short) -64,
                filled(100, 93), new short[64], null, null, null, filled(121, 90)).withFine(fine);
    }

    private static DhGroundFine fine(boolean[] split) {
        return new DhGroundFine(split, filled(72, 87), filled(72, 91), filled(256, 89));
    }

    private static byte[] write(DhGroundFine fine, boolean marker) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        DhGroundFine.write(out, tile(fine));
        if (marker) out.writeInt(MARKER);
        return bytes.toByteArray();
    }

    private static DhGroundFine roundTrip(DhGroundFine fine) throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(write(fine, true)));
        DhGroundFine copy = DhGroundFine.read(in, tile(null));
        check(in.readInt() == MARKER && in.available() == 0, "codec consumes exactly one fine record");
        check(Arrays.equals(copy.split, fine.split), "split flags unchanged");
        return copy;
    }

    private static void invalid(DhGroundFine base, short[] x, short[] z) {
        try {
            base.withWater(x, z);
            throw new AssertionError("invalid water arrays accepted");
        } catch (IllegalArgumentException expected) {
            check(true, "invalid pair rejected");
        }
    }

    private static void malformed(byte[] bytes, Class<? extends IOException> kind) {
        try {
            DhGroundFine.read(new DataInputStream(new ByteArrayInputStream(bytes)), tile(null));
            throw new AssertionError("malformed fine record accepted");
        } catch (IOException expected) {
            check(kind.isInstance(expected), "bounded malformed record rejection");
        }
    }

    public static void main(String[] args) throws Exception {
        DhGroundFine empty = fine(new boolean[100]);
        DhGroundFine emptyCopy = roundTrip(empty);
        check(emptyCopy.waterX == null && emptyCopy.waterZ == null, "legacy constructor has absent local water");
        check(write(empty, false).length == 14, "empty fine record has 13 flag bytes and one water flag");
        invalid(empty, new short[72], null);
        invalid(empty, null, new short[72]);
        invalid(empty, new short[71], new short[72]);
        invalid(empty, new short[72], new short[73]);

        boolean[] split = new boolean[100];
        split[(2 + 1) * 10 + 3 + 1] = true;
        split[(5 + 1) * 10] = true; // outside ring owns the edge at z=0
        split[6 + 1] = true; // outside ring owns the edge at x=0
        DhGroundFine ground = fine(split);
        short[] wx = filled(72, 700), wz = filled(72, 800);
        wx[DhGroundFine.edgeXAt(2, 3)] = 257;
        wx[DhGroundFine.edgeXAt(2, 4)] = DhGroundTile.NO_WATER;
        wx[DhGroundFine.edgeXAt(5, 0)] = -12;
        wz[DhGroundFine.edgeZAt(0, 6)] = 301;
        DhGroundFine wet = ground.withWater(wx, wz);
        check(wet.split == ground.split && wet.edgeX == ground.edgeX && wet.edgeZ == ground.edgeZ && wet.sub == ground.sub,
                "withWater keeps sampled ground and split arrays");
        check(wet.waterX == wx && wet.waterZ == wz && ground.waterX == null, "withWater wraps immutable-by-contract arrays");
        DhGroundFine copy = roundTrip(wet);
        int sampled = 0;
        boolean samplesMatch = true, unobservedDry = true, groundMatch = true;
        for (int i = 0; i < 8; i++) for (int j = 0; j <= 8; j++) {
            int k = DhGroundFine.edgeXAt(i, j);
            if (wet.hasEdgeX(i, j)) { sampled++; samplesMatch &= copy.waterX[k] == wx[k]; groundMatch &= copy.edgeX[k] == wet.edgeX[k]; }
            else unobservedDry &= copy.waterX[k] == DhGroundTile.NO_WATER;
        }
        for (int i = 0; i <= 8; i++) for (int j = 0; j < 8; j++) {
            int k = DhGroundFine.edgeZAt(i, j);
            if (wet.hasEdgeZ(i, j)) { sampled++; samplesMatch &= copy.waterZ[k] == wz[k]; groundMatch &= copy.edgeZ[k] == wet.edgeZ[k]; }
            else unobservedDry &= copy.waterZ[k] == DhGroundTile.NO_WATER;
        }
        check(samplesMatch, "sparse edge water including high, negative, dry and neighbour-ring samples round-trips");
        check(unobservedDry, "unsampled edges are dry rather than transmitted garbage");
        check(groundMatch && copy.sub[DhGroundFine.subAt(2, 3, 3)] == 89, "ground and sub samples unchanged");
        check(write(wet, false).length - write(ground, false).length == sampled * 2, "only sampled edge shorts are transmitted");
        DhGroundFine cleared = roundTrip(wet.withWater(null, null));
        check(cleared.waterX == null && cleared.waterZ == null, "local water can be removed without ground changes");

        boolean[] all = new boolean[100];
        Arrays.fill(all, true);
        DhGroundFine full = fine(all);
        DhGroundFine fullWet = full.withWater(filled(72, 200), filled(72, 300));
        DhGroundFine fullCopy = roundTrip(fullWet);
        check(Arrays.equals(fullCopy.waterX, fullWet.waterX) && Arrays.equals(fullCopy.waterZ, fullWet.waterZ), "all 144 water samples round-trip");
        check(write(fullWet, false).length - write(full, false).length == 288, "water payload is bounded at 288 bytes plus the existing presence byte");
        byte[] badFlag = write(empty, false);
        badFlag[badFlag.length - 1] = 2;
        malformed(badFlag, IOException.class);
        byte[] data = write(wet, false);
        malformed(Arrays.copyOf(data, data.length - 1), EOFException.class);
        malformed(Arrays.copyOf(write(empty, false), 13), EOFException.class);
        System.out.println("DhGroundFineCodecCheck PASS " + checks + " production-codec checks; max_edge_water_bytes=288");
    }
}
