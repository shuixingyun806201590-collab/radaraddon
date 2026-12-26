package com.yourname.radaraddon.dhground.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import static com.yourname.radaraddon.dhground.client.RenderV2Checks.*;

/** Offline checks against production classes and the mapped 1.20.1 dependencies. No game or driver required. */
public final class ObjectLodChecks {
    public static void main(String[] args) {
        geometry(); // Includes valley skirts and exposed surfaces.
        int bands = 0;
        for (int x = -32; x <= 32; x++) for (int z = -32; z <= 32; z++) {
            int near = DhGroundObjectLod.radius(x, z, false);
            int far = DhGroundObjectLod.radius(x, z, true);
            check(near >= 1344 && far <= 1920 && far - near == 128, "bounded hysteresis");
            bands |= 1 << ((near - 1344) / 64);
            double cx = x * 64.0 + 32.0 + (near + far) / 2.0, cz = z * 64.0 + 32.0;
            int bit = 1 << ((x & 3) * 4 + (z & 3));
            check((DhGroundObjectLod.mask(x >> 2, z >> 2, cx, cz, bit) & bit) != 0, "hold fine");
            check((DhGroundObjectLod.mask(x >> 2, z >> 2, cx, cz, 0) & bit) == 0, "hold coarse");
            check((DhGroundObjectLod.mask(x >> 2, z >> 2, cx - 80, cz, 0) & bit) != 0, "upgrade");
            check((DhGroundObjectLod.mask(x >> 2, z >> 2, cx + 80, cz, bit) & bit) == 0, "downgrade");
        }
        check(bands == 255, "all bands exercised");
        var chunks = new DhGroundObjectCoarseChunk[256];
        for (int i = 0; i < chunks.length; i++) {
            final int index = i;
            var source = chunk(i / 16 - 16, i % 16 - 16, 3, (x, z) -> {
                int tile = (x / 8) * 2 + z / 8;
                int h = 58 + tile;
                var ground = new Run(-64, h, 0x426643 + index * 4 + tile, 1);
                return index % 7 == 0 ? List.of(ground, new Run(h, 62, 0x21769b, 4)) : List.of(ground);
            });
            chunks[i] = new DhGroundObjectCoarseChunk(source, true, i == 255);
        }
        for (int mask : new int[]{0, 1, 0x5a5a, 0xffff}) {
            int step = mask == 0 ? 16 : 8;
            var observed = new Capture();
            DhGroundObjectCoarseGeometry.build(chunks, () -> false, observed, Map.of(), step, mask);
            var packed = DhGroundObjectMeshBuild.coarse(1, -1, 7, chunks, () -> false, Map.of(), step, mask, true);
            check(packed.chunks.length == 256 && packed.surfaceChunks == 256, "unchanged ownership");
            check(packed.parts.size() == 1, "bounded upload");
            var data = packed.parts.get(0).packed;
            check(data.water() && data.solid(), "both material passes");
            check(data.bounds().x1 == 256 && data.bounds().z1 == 256 && data.minY() == -64, "whole page bounds");
            var faces = new ArrayList<Face>();
            int[] words = data.words();
            for (int i = 0; i < words.length; i += 4) {
                int a = words[i] >>> 28, meta = words[i + 2], lm = words[i + 3];
                boolean horizontal = a == 2 || a == 3;
                int lo = (short) words[i + 1], hi = words[i + 1] >> 16;
                int q = (words[i] >>> 14 & 127) * 4, end = (words[i] >>> 21 & 127) * 4;
                check((lm & ~255) == 768, "coarse marker");
                faces.add(new Face(a, horizontal ? lo : q, (words[i] & 127) * 4, horizontal ? q : lo,
                        (words[i] >>> 7 & 127) * 4, horizontal ? end : hi, meta & 0xffffff, meta >>> 24 & 15,
                        lm & 255, meta >>> 28));
            }
            var order = java.util.Comparator.comparing(Face::toString);
            observed.faces.sort(order);
            faces.sort(order);
            check(faces.equals(observed.faces), "positions and lighting survive packing");
            check(faces.stream().anyMatch(f -> f.axis() == 3 && f.u0() >= 16 && f.u1() <= 32 && f.v1() <= 64 && f.u1() - f.u0() == 8)
                    == ((mask & 1) != 0), "mixed page preserves patch-level resolution");
            System.out.printf("mask=%04x faces=%d triangleBytes=%d packedBytes=%d%n",mask,faces.size(),192L*faces.size(),packed.bytes);
            packed.release();
        }
        var fine = new DhGroundObjectQuads();
        fine.quad(1, 64, 1, -5, 63, 5, 0xabc123, 1);
        var small = fine.finish();
        check((small.words()[3] & 512) == 0 && small.bounds().x1 == 64, "fine and roof pages unscaled");
        ringBudget(chunks);
        System.out.println("ObjectLodChecks PASS " + checks);
    }

    // Tessellate one 2 km disk using the same repeated relief and water fixture.
    // Reuse source data as a cost sample only, never as residency/ownership proof.
    private static void ringBudget(DhGroundObjectCoarseChunk[] fixture) {
        long cpu = 0, gpu = 0;
        int count = 0, detailed = 0, mixed = 0, pages = 0;
        for (int px = -8; px < 8; px++) for (int pz = -8; pz < 8; pz++) {
            int mask = DhGroundObjectLod.mask(px, pz, 0, 0, 0xffff);
            var page = new DhGroundObjectCoarseChunk[256];
            boolean any = false;
            for (int i = 0; i < page.length; i++) {
                int cx = px * 16 + i / 16, cz = pz * 16 + i % 16;
                if (Math.hypot(cx * 16 + 8, cz * 16 + 8) > 2048) continue;
                any = true;
                boolean fine = DhGroundObjectLod.detailed(cx >> 2, cz >> 2, 0, 0, true);
                page[i] = fine ? fixture[i] : fixture[i].compacted();
                cpu += page[i].bytes;
                if (!page[i].compact) detailed++;
                count++;
            }
            if (!any) continue;
            if (mask != 0 && mask != 0xffff) mixed++;
            pages++;
            var sink = new DhGroundObjectQuads(true);
            DhGroundObjectCoarseGeometry.build(page, () -> false, sink, Map.of(), mask == 0 ? 16 : 8, mask);
            var data = sink.finish();
            gpu += data.bytes();
            check(data.bytes() <= 90200, "fits default two kilometre page quota");
        }
        check(cpu <= DhGroundObjectCoarse.MAX_CPU_BYTES && gpu <= DhGroundObjectCoarse.MAX_GPU_BYTES, "bounded disk");
        check(pages > 192 && mixed > 0 && count > 50000 && detailed > count/2, "detail distribution");
        System.out.printf("2km chunks=%d expanded=%d pages=%d mixed=%d cpuBytes=%d gpuBytes=%d%n",
                count, detailed, pages, mixed, cpu, gpu);
    }
}
