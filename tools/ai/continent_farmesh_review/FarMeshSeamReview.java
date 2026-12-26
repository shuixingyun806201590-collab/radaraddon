package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.yourname.radaraddon.dhground.*;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.Registry;
import net.minecraft.world.level.biome.Biome;

/** Production mesh/atlas tests against captured bytes, using the same no-GL fixtures as run_render.py. */
final class FarMeshSeamReview {
    private static int checks;
    private static void require(boolean ok, String message) {
        checks++;
        if (!ok) throw new AssertionError(message);
    }

    private static int hill(int x, int z) {
        return 110 + Math.floorDiv(x, 4) + ((z & 8) == 0 ? 0 : 5) + ((x & 8) == 0 ? 0 : 2);
    }

    private static DhGroundTile tile(int tx, int tz, boolean fine) {
        short[] h = new short[100], corners = new short[121];
        for (int i = -1; i <= 9; ++i) for (int j = -1; j <= 9; ++j) {
            int x = tx * 64 + i * 8, z = tz * 64 + j * 8;
            corners[(i + 1) * 11 + j + 1] = (short) hill(x, z);
            if (i <= 8 && j <= 8) h[DhGroundTile.at(i, j)] = (short) hill(x + 4, z + 4);
        }
        var t = new DhGroundTile(0, tx, tz, (short) 63, (short) -64, h, new short[64],
                null, null, null, corners, null, null, null, null, null);
        return fine ? t.withFine(DhGroundFine.make(FarMeshSeamReview::hill, t, 1, true, true)) : t;
    }

    private static int checkEdge(DhGroundTile t, int arrival, Map<Integer, String> edge, boolean skirt) {
        var bb = new BufferBuilder(8192);
        bb.begin(null, null);
        int count = DhGroundMeshBuild.tile(bb, t, 0, 0, 0, true, true, k -> !skirt, null, arrival);
        ByteBuffer bytes = bb.end().vertexBuffer();
        int moved = 0, seen = 0;
        for (int i = 0; i < count; i++) {
            int off = i * 32;
            if (bytes.getFloat(off) != 0) continue;
            int z = (int) bytes.getFloat(off + 8);
            int delta = bytes.getShort(off + 28);
            require(bytes.getShort(off + 30) == arrival, "tile fade clock changed");
            if (delta != 0) moved++;
            if (!DhGroundConfig.upgrade || bytes.getFloat(off + 4) != hill(0, z) + 1) continue;
            seen++;
            String actual = bytes.getInt(off + 20) + "/" + bytes.getInt(off + 24);
            String old = edge.putIfAbsent(z, actual);
            require(old == null || old.equals(actual), "colour/normal mismatch at " + z + ": " + old + " vs " + actual);
        }
        require(!DhGroundConfig.upgrade || seen >= 9, "missing shared edge");
        return moved;
    }

    private static void mixedEdge(boolean alongZ, boolean river) {
        DhGroundTile a = tile(alongZ ? -1 : 0, alongZ ? 0 : -1, true), b = tile(0, 0, false);
        require(a.fine.splitCells() > 0, "fixture must exercise split cells");
        if (river) {
            short[] x = new short[a.fine.edgeX.length], z = new short[a.fine.edgeZ.length];
            java.util.Arrays.fill(x, DhGroundTile.NO_WATER);
            java.util.Arrays.fill(z, DhGroundTile.NO_WATER);
            for (int i = 0; i < DhGroundTile.N; i++) {
                if (alongZ) z[DhGroundFine.edgeZAt(DhGroundTile.N, i)] = 140;
                else x[DhGroundFine.edgeXAt(i, DhGroundTile.N)] = 140;
            }
            a = a.withFine(a.fine.withWater(x, z));
        }
        var bb = new BufferBuilder(8192);
        bb.begin(null, null);
        int count = DhGroundMeshBuild.tile(bb, a, 0, 0, 0, true, true, k -> k == b.key(), null, 10, null,
                k -> k == b.key() ? b : null);
        ByteBuffer bytes = bb.end().vertexBuffer();
        int seen = 0;
        for (int i = 0; i < count; i++) {
            int off = i * 32;
            int x = (int) bytes.getFloat(off), z = (int) bytes.getFloat(off + 8);
            if ((alongZ ? x : z) != 0 || (alongZ ? z : x) % 8 != 4) continue;
            double expected = 1 + .5 * (alongZ ? hill(0, z - 4) + hill(0, z + 4) : hill(x - 4, 0) + hill(x + 4, 0));
            if (river) {
                if (bytes.getFloat(off + 4) > 140) continue; // explicit wet surface
                expected = hill(x, z) + 1;
            }
            require(bytes.getFloat(off + 4) == expected, "split midpoint off unsplit neighbour at " + x + "/" + z);
            seen++;
        }
        require(seen > 0, "missing adaptive edge");
    }

    // Make the world texel visible in the value. Four distinct colours meet at (0,0).
    private static int pixel(int x, int z, int pass, int revision) {
        return ((pass + 1) << 24) | (revision << 16) | ((x + 64) << 8) | (z + 64);
    }

    private static void publish(DhGroundTile t, int revision) {
        int[] pixels = new int[2048];
        for (int pass = 0; pass < 2; pass++) for (int i = 0; i < 32; i++) for (int j = 0; j < 32; j++)
            pixels[pass * 1024 + i * 32 + j] = pixel(t.tx * 32 + i, t.tz * 32 + j, pass, revision);
        DhGroundMeshColours.put(t, pixels, true, key -> true);
        DhGroundMeshColours.flush();
    }

    private static NativeImage image(int pass) {
        try {
            var field = DhGroundMeshColours.class.getDeclaredField(pass == 0 ? "TEXTURES" : "WATER");
            field.setAccessible(true);
            return ((DynamicTexture[]) field.get(null))[0].getPixels();
        } catch (ReflectiveOperationException ex) {
            throw new AssertionError(ex);
        }
    }

    private static void junction(DhGroundTile[] tiles, int revision) {
        for (int pass = 0; pass < 2; pass++) {
            NativeImage img = image(pass);
            for (DhGroundTile t : tiles) {
                int px = Math.round(DhGroundMeshColours.uv(t, true, -32 * t.tx) * img.getWidth());
                int pz = Math.round(DhGroundMeshColours.uv(t, false, -32 * t.tz) * img.getHeight());
                for (int dx = -2; dx < 2; dx++) for (int dz = -2; dz < 2; dz++) {
                    int expected = pixel(dx, dz, pass, dx >= 0 && dz < 0 ? revision : 0);
                    require(img.gpu[(pz + dz) * img.getWidth() + px + dx] == expected, "bad uploaded gutter at "
                            + t.tx + "/" + t.tz + " relative " + dx + "/" + dz + " pass " + pass);
                }
            }
        }
    }

    static void run() {
        var edge = new HashMap<Integer, String>();
        DhGroundConfig.upgrade = false;
        int moved = checkEdge(tile(-1, 0, false), 10, edge, false);
        require(moved > 0, "fixture must reproduce unlocked edge with master off");
        DhGroundConfig.upgrade = true;
        for (boolean fine : new boolean[]{false, true}) {
            edge.clear();
            require(checkEdge(tile(-1, 0, fine), 10, edge, false) == 0, "left edge opened during fade");
            require(checkEdge(tile(0, 0, fine), 20, edge, false) == 0, "right edge opened during fade");
            require(checkEdge(tile(0, 0, fine), 20, edge, true) == 0, "skirt edge opened during fade");
        }

        for (boolean river : new boolean[]{false, true}) {
            mixedEdge(true, river);
            mixedEdge(false, river);
        }
        Registry<Biome> biomes = new Registry<>();
        biomes.add(0, new Biome(0.5f, 0x1b42aa, 0x70a344, 0x60a040));
        DhGroundLook cold = DhGroundLook.of(biomes, 0);
        require(DhGroundMeshColours.continuousWater(cold, 2, true) == DhGroundMeshColours.seenWater(cold, .25, 0),
                "changed shallow biome colour");
        int deep = DhGroundMeshColours.continuousWater(cold, 30, true) & 255;
        int ordinary = DhGroundMeshColours.continuousWater(DhGroundLook.UNKNOWN, 30, true) & 255;
        int river = DhGroundMeshColours.continuousWater(cold, 30, false) & 255;
        require(Math.abs(deep - ordinary) < Math.abs(river - ordinary) * .5, "abrupt deep-water biome jump");
        DhGroundConfig.slots = true;
        DhGroundTile[] tiles = {tile(-1, 0, false), tile(0, 0, false), tile(-1, -1, false), tile(0, -1, false)};
        for (DhGroundTile t : tiles) publish(t, 0);
        junction(tiles, 0);
        publish(tiles[3], 1);
        junction(tiles, 1);
        DhGroundMeshColours.clear();
        DhGroundConfig.slots = false;
        System.out.println("CPU_SEAMS PASS checks=" + checks + " moving_edge_vertices_old=" + moved
                + " new=0 gutters=4x4 ground+water reupload=true deep_blue_difference=" + Math.abs(river - ordinary)
                + "->" + Math.abs(deep - ordinary));
    }
}
