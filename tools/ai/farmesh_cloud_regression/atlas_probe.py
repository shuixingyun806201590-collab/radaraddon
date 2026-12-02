#!/usr/bin/env python3
"""Compile the real dependency-free ownership atlas and check its public contract.

The rectangle-union oracle works in world block coordinates. It does not reuse
the atlas key packing, sorting, bounds construction, or coverage generation.
The atlas reader follows the same documented integer texture format as GLSL.
This does not compile Forge/Minecraft or exercise a real GL texture upload.
"""
from pathlib import Path
import argparse
import hashlib
import json
import shutil
import subprocess
import tempfile


ROOT = Path(__file__).resolve().parents[3]
PACKAGE = "com/yourname/radaraddon/dhground/client"
JAVA = r'''
package com.yourname.radaraddon.dhground.client;

import java.util.Arrays;
import java.util.Random;

public final class AtlasProbe {
    private static int checks, queries, rejected, datasets;

    private static void check(boolean ok, String message) {
        checks++;
        if (!ok) throw new AssertionError(message);
    }

    private static int[] image(DhGroundDhCoverageAtlas a) {
        return Arrays.copyOf(a.pixels(), a.width() * a.height() * 4);
    }

    // Read the documented RGBA32I texture contract. All arithmetic remains
    // integer, as in GLSL, but no Java production key-packing helper is reused.
    private static boolean covered(DhGroundDhCoverageAtlas a, long x, long z) {
        return coveredChannel(a, x, z, 0);
    }
    private static boolean coveredChannel(DhGroundDhCoverageAtlas a, long x, long z, int channel) {
        long cellX = Math.floorDiv(x, 16), cellZ = Math.floorDiv(z, 16);
        int[] p = a.pixels();
        for (int level = 0; level < a.levels(); level++) {
            int h = level * 4, d = (a.width() + level) * 4;
            long dx = cellX - p[h], dz = cellZ - p[h + 1];
            if (dx < 0 || dz < 0) continue;
            long cx = dx >> p[h + 2], cz = dz >> p[h + 2];
            if (cx >= p[d] || cz >= p[d + 1]) continue;
            if (p[((p[h + 3] + (int) cz) * a.width() + (int) cx) * 4 + channel] != 0) return true;
        }
        return false;
    }

    private static boolean oracle(int[] rectangles, long x, long z) {
        for (int i = 0; i < rectangles.length; i += 3) {
            long minX = rectangles[i], minZ = rectangles[i + 1], size = rectangles[i + 2];
            if (x >= minX && x < minX + size && z >= minZ && z < minZ + size) return true;
        }
        return false;
    }

    private static void point(DhGroundDhCoverageAtlas a, int[] rectangles, long x, long z) {
        queries++;
        check(covered(a, x, z) == oracle(rectangles, x, z),
              "world union mismatch at " + x + "," + z + " for " + Arrays.toString(rectangles));
    }

    private static void format(DhGroundDhCoverageAtlas a) {
        int[] p = a.pixels();
        check(a.width() >= Math.max(1, a.levels()), "header fits width");
        check(a.height() >= 2, "two header rows");
        check((long) a.width() * a.height() <= DhGroundDhCoverageAtlas.MAX_TEXELS, "bounded texel count");
        int previousShift = -1;
        for (int level = 0; level < a.levels(); level++) {
            int h = level * 4, d = (a.width() + level) * 4;
            check(p[h + 2] > previousShift && p[h + 2] < 27, "ascending valid LOD shifts");
            previousShift = p[h + 2];
            check(p[d] > 0 && p[d] <= a.width(), "body columns fit texture");
            check(p[d + 1] > 0 && p[h + 3] >= 2 && p[h + 3] + p[d + 1] <= a.height(), "body rows fit texture");
        }
    }

    private static void boundaries(DhGroundDhCoverageAtlas a, int[] rectangles) {
        for (int i = 0; i < rectangles.length; i += 3) {
            long x = rectangles[i], z = rectangles[i + 1], s = rectangles[i + 2];
            long[] xx = {x - 1, x, x + 1, x + s / 2, x + s - 1, x + s, x + s + 1};
            long[] zz = {z - 1, z, z + 1, z + s / 2, z + s - 1, z + s, z + s + 1};
            for (long px : xx) for (long pz : zz) point(a, rectangles, px, pz);
        }
    }

    private static void updateAndCheck(DhGroundDhCoverageAtlas a, int[] rectangles) {
        check(a.update(rectangles, rectangles.length / 3, 4096), "new atlas set changes texture");
        datasets++;
        format(a);
        boundaries(a, rectangles);
    }

    private static void rejects(DhGroundDhCoverageAtlas a, int[] rectangles, int count, int limit, String name) {
        int width = a.width(), height = a.height(), levels = a.levels();
        int[] before = image(a);
        try {
            a.update(rectangles, count, limit);
            throw new AssertionError("accepted invalid or oversized input: " + name);
        } catch (IllegalArgumentException expected) {
            rejected++;
            check(a.width() == width && a.height() == height && a.levels() == levels,
                  "failed update preserves published dimensions: " + name);
            check(Arrays.equals(before, image(a)), "failed update preserves published texture: " + name);
        }
    }

    private static void fixedCases() {
        DhGroundDhCoverageAtlas a = new DhGroundDhCoverageAtlas();
        int[] empty = new int[0];
        updateAndCheck(a, empty);
        check(a.width() == 1 && a.height() == 2 && a.levels() == 0, "empty atlas header");
        check(!a.update(empty, 0, 4096), "unchanged empty atlas cached");

        int[] negative = {-32, -16, 16, 0, 0, 32, -128, -64, 64};
        updateAndCheck(a, negative);
        for (int z = -144; z <= 64; z++) for (int x = -144; x <= 64; x++) point(a, negative, x, z);
        int[] before = image(a);
        int[] reordered = {-128, -64, 64, 0, 0, 32, -32, -16, 16, 0, 0, 32, -32, -16, 16};
        check(!a.update(reordered, reordered.length / 3, 4096), "order and duplicates do not upload");
        check(Arrays.equals(before, image(a)), "cached texels unchanged");
        a.invalidate();
        check(a.update(negative, negative.length / 3, 4096), "invalidate forces an upload");
        check(Arrays.equals(before, image(a)), "invalidate preserves deterministic layout");

        int[] mixed = {-128, -128, 128, -16, -16, 16, 0, 0, 16, 64, 64, 64, 256, -256, 256};
        updateAndCheck(a, mixed);
        updateAndCheck(a, new int[]{16, 16, 16});
        check(!covered(a, -1, -1) && !covered(a, 64, 64), "shrinking clears stale ownership");
        updateAndCheck(a, empty);
        check(Arrays.stream(image(a)).allMatch(v -> v == 0), "empty atlas zeroes prior data");

        int[][] extremes = {
            {Integer.MIN_VALUE, Integer.MIN_VALUE, 16},
            {Integer.MAX_VALUE - 31, Integer.MAX_VALUE - 31, 16},
            {-1073741824, 0, 1073741824},
            {0, -1073741824, 1073741824},
            {-30000000, 29999984, 16}
        };
        for (int[] rectangles : extremes) updateAndCheck(a, rectangles);

        int[] previous = {0, 0, 16};
        updateAndCheck(a, previous);
        rejects(a, new int[]{1, 0, 16}, 1, 4096, "misaligned X");
        rejects(a, new int[]{0, -1, 16}, 1, 4096, "misaligned negative Z");
        rejects(a, new int[]{0, 0, 24}, 1, 4096, "non-power-of-two width");
        rejects(a, new int[]{0, 0, 8}, 1, 4096, "sub-cell width");
        rejects(a, new int[]{0, 0, 0}, 1, 4096, "zero width");
        rejects(a, new int[]{0, 0, -16}, 1, 4096, "negative width");
        rejects(a, new int[]{Integer.MAX_VALUE - 15, 0, 16}, 1, 4096, "overflowing half-open endpoint");
        rejects(a, new int[]{0, 0, 16}, -1, 4096, "negative count");
        rejects(a, new int[]{0, 0}, 1, 4096, "truncated rectangle");
        rejects(a, new int[0], DhGroundDhCoverageAtlas.MAX_RECTANGLES + 1, 4096, "rectangle count cap");
        rejects(a, previous, 1, 26, "GPU cannot fit all LOD headers");
        rejects(a, new int[]{0, 0, 16, 64 * 16, 0, 16}, 2, 64, "GPU width cap");
        rejects(a, new int[]{0, 0, 16, 0, 62 * 16, 16}, 2, 64, "GPU height includes headers");
        rejects(a, new int[]{0, 0, 16, 1023 * 16, 1023 * 16, 16}, 2, 4096, "16 MiB pixel cap");
        check(!a.update(previous, 1, 4096), "rejected requests preserve the committed cache");
        boundaries(a, previous);

        // All 27 legal widths must fit in 27 independent header records, with
        // the extreme shift interpreted as blocks / 16 rather than blocks.
        int[] allLevels = new int[27 * 3];
        for (int i = 0; i < 27; i++) allLevels[3 * i + 2] = 1 << (i + 4);
        updateAndCheck(a, allLevels);
        check(a.levels() == 27 && a.width() == 27 && a.height() == 29, "all LOD header layout");
    }

    private static void randomizedCases() {
        Random random = new Random(0x5DA7C0FFEE1234L);
        DhGroundDhCoverageAtlas a = new DhGroundDhCoverageAtlas();
        for (int trial = 0; trial < 160; trial++) {
            int n = 1 + random.nextInt(48);
            int[] rectangles = new int[n * 3];
            for (int i = 0; i < n; i++) {
                int size = 16 << random.nextInt(7);
                rectangles[3 * i] = (random.nextInt(65) - 32) * size;
                rectangles[3 * i + 1] = (random.nextInt(65) - 32) * size;
                rectangles[3 * i + 2] = size;
            }
            updateAndCheck(a, rectangles);
            for (int p = 0; p < 1024; p++) point(a, rectangles, random.nextInt(67584) - 33792, random.nextInt(67584) - 33792);
            // Same mathematical set in another order, plus duplicates, must
            // reuse the image; otherwise camera-stable frames upload needlessly.
            int[] rearranged = Arrays.copyOf(rectangles, rectangles.length * 2);
            System.arraycopy(rectangles, 0, rearranged, rectangles.length, rectangles.length);
            for (int i = 2 * n - 1; i > 0; i--) {
                int j = random.nextInt(i + 1);
                for (int c = 0; c < 3; c++) {
                    int temp = rearranged[3 * i + c];
                    rearranged[3 * i + c] = rearranged[3 * j + c];
                    rearranged[3 * j + c] = temp;
                }
            }
            int[] old = image(a);
            check(!a.update(rearranged, rearranged.length / 3, 4096), "random set deduplicates and caches");
            check(Arrays.equals(old, image(a)), "cached random image unchanged");
        }
    }

    public static void main(String[] args) {
        DhGroundDhCoverageAtlas mixed = new DhGroundDhCoverageAtlas();
        int[] identical = {0,0,16, 0,0,16};
        mixed.update(identical, 2, 4096, 1);
        check(coveredChannel(mixed, 1, 1, 0), "overlap retains DH proof");
        check(coveredChannel(mixed, 1, 1, 1), "overlap retains vanilla proof");
        check(mixed.update(identical, 2, 4096, 0), "owner change invalidates atlas even when geometry unchanged");
        check(!coveredChannel(mixed, 1, 1, 0), "old DH proof removed");
        check(coveredChannel(mixed, 1, 1, 1), "vanilla proof retained after owner change");
        mixed.update(new int[]{-32,-16,16, 16,0,16}, 2, 4096, 1);
        check(coveredChannel(mixed,-31,-1,0) && !coveredChannel(mixed,-31,-1,1), "negative DH provenance");
        check(!coveredChannel(mixed,17,1,0) && coveredChannel(mixed,17,1,1), "positive vanilla provenance");
        fixedCases();
        randomizedCases();
        System.out.println("{\"checks\":" + checks + ",\"passed\":" + checks
            + ",\"failed\":0,\"world_union_queries\":" + queries
            + ",\"datasets\":" + datasets + ",\"capacity_or_input_rejections\":" + rejected + "}");
    }
}
'''


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=ROOT)
    parser.add_argument("--report", type=Path)
    args = parser.parse_args()
    production = args.root / "src/main/java" / PACKAGE / "DhGroundDhCoverageAtlas.java"
    with tempfile.TemporaryDirectory(prefix="farmesh-atlas-") as work:
        work = Path(work)
        sources = work / "src" / PACKAGE
        sources.mkdir(parents=True)
        shutil.copy2(production, sources)
        (sources / "AtlasProbe.java").write_text(JAVA)
        classes = work / "classes"
        subprocess.run(["java", "-XX:-UsePerfData", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17",
                        "-Xlint:-options", "-d", str(classes), *map(str, sorted(sources.glob("*.java")))], check=True)
        result = subprocess.run(["java", "-XX:-UsePerfData", "-cp", str(classes), PACKAGE.replace("/", ".") + ".AtlasProbe"],
                                text=True, capture_output=True)
        if result.returncode:
            raise RuntimeError(result.stdout + result.stderr)
        report = json.loads(result.stdout)
        report["scope"] = "actual_dependency_free_Atlas_Java17_language_target_on_JDK21_with_world_rectangle_union_oracle"
        report["production_sha256"] = hashlib.sha256(production.read_bytes()).hexdigest()
        formatted = json.dumps(report, indent=2)
        if args.report:
            args.report.write_text(formatted + "\n")
        print(formatted)


if __name__ == "__main__":
    main()
