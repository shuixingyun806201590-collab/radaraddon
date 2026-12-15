package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundObjectChunk;
import com.seibel.distanthorizons.core.pos.DhSectionPos;
import com.seibel.distanthorizons.core.util.RenderDataPointUtil;

public class AirTest {
    public static void tick(Object level) { DhGroundObjectAirBridge.tick(level, -64, 0, 0); }
    public static void order(Object level, Object tree, Object ahead, Object behind) {
        DhGroundObjectAirBridge.tick(level, -64, 4, 0);
        var base = (java.util.Comparator<Object>) (a, b) -> a == b ? 0 : a == behind ? -1 : 1;
        assert DhGroundObjectAirBridge.order(tree, base).compare(ahead, behind) < 0;
    }
    public static int reused() {
        String status=DhGroundObjectAirBridge.status();
        return Integer.parseInt(status.substring(status.lastIndexOf('/')+1));
    }
    public static void confirmEdge() {
        assert DhGroundObjectAirBridge.status().contains("edge/reuse 1/40");
    }
    public static void check() {
        System.out.println(DhGroundObjectAirBridge.status());
        assert DhGroundObjectAirBridge.status().contains("direct/merged 1/1");
    }

    public static void chunk(int x, int z) {
        int[] offsets = new int[257], rgb = new int[256];
        short[] bottom = new short[256], top = new short[256], ids = new short[256];
        byte[] kinds = new byte[256], lights = new byte[256 * 6];
        for (int c = 0; c < 256; c++) {
            int bx = (x & 3) * 16 + c / 16, bz = (z & 3) * 16 + c % 16;
            boolean roof = bx >= 20 && bx < 44 && bz >= 20 && bz < 44;
            boolean road = bz == 9 || bz == 10;
            offsets[c + 1] = c + 1;
            bottom[c] = 48;
            top[c] = (short) (roof ? 74 : 64);
            kinds[c] = DhGroundObjectChunk.SOLID;
            rgb[c] = roof ? 0xff3030 : road ? 0x888888 : 0x40b040;
            lights[c * 6 + 3] = (byte) 0xf0;
            ids[c] = (short) (roof ? 1 : road ? 2 : 0);
        }
        var source = new DhGroundObjectChunk(x, z, -64, 320, 1, offsets, bottom, top, rgb, kinds,
                new String[]{"minecraft:grass_block", "minecraft:bricks", "minecraft:gray_concrete"}, new byte[3], ids, lights);
        var packed = new DhGroundObjectAirColumns(source, source::color);
        if ((z & 3) == 0) {
            for (int scale : new int[]{1, 2, 4, 8}) {
                long[] data = new long[4096];
                packed.write(data, 1, 0, 0, scale);
                assert data[9 / scale] == RenderDataPointUtil.createDataPoint(128, 112, 0xff888888, 15, 0, 0);
            }
        }
        for (int d = 6; d <= 10; d++) {
            int shift = d - 4;
            assert DhGroundObjectAirBridge.pos(d, -x, -z) == DhSectionPos.encode((byte)d, -x >> shift, -z >> shift);
        }
        var preview = new DhGroundObjectAirColumns(source.withRevision(0), source::color);
        var replay = new DhGroundObjectAirColumns(source.withRevision(2), source::color);
        var colorEdit = new DhGroundObjectAirColumns(source.withRevision(3), i -> source.color(i) ^ 1);
        var oneEdit = new DhGroundObjectAirColumns(source.withRevision(4), i -> source.color(i) ^ (i == 0 ? 1 : 0));
        for (int scale : new int[]{1, 2, 4, 8, 16}) {
            assert packed.sameAt(replay, scale) && !packed.sameAt(preview, scale);
            assert !packed.sameAt(colorEdit, scale);
            long[] left = new long[4096 * 4], right = new long[4096 * 4];
            packed.write(left, 4, 0, 0, scale);
            oneEdit.write(right, 4, 0, 0, scale);
            assert packed.sameAt(oneEdit, scale) == java.util.Arrays.equals(left, right);
        }
        long[] nativeData = new long[4096];
        nativeData[0] = 0x12345678L;
        preview.write(nativeData, 1, 0, 0, 1);
        assert nativeData[0] == 0x12345678L && nativeData[1] != 0L;
        DhGroundObjectAirBridge.put(source.key(), packed);
    }
}
