package com.yourname.radaraddon.client.worldmap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * 柱顶采样：地表（含树冠），不含洞穴层。
 * Xaero 风格：顶面贴图均色 × 群系染色 + 坡光照。
 */
final class WorldMapSampler {

    // Reuse scratch only within one sampler thread. Section summaries are valid for
    // a single slice, even when the next slice belongs to the same chunk.
    private static final ThreadLocal<Scratch> LOCAL=ThreadLocal.withInitial(Scratch::new);
    private static final class Scratch {
        final BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
        final int[] height=new int[1];
        byte[] sections=new byte[0];
        byte[] reset(int count){
            if(sections.length!=count)sections=new byte[count];
            else java.util.Arrays.fill(sections,(byte)0);
            return sections;
        }
    }

    static final int BLANK = 0xFF05080C;

    private WorldMapSampler() {}

    static boolean isBlank(int argb) {
        return (argb & 0x00FFFFFF) == 0x05080C;
    }

    static void sampleChunk(Level level, LevelChunk chunk, WorldMapTile tile) {
        var pos = chunk.getPos();
        int lcx = Math.floorMod(pos.x, WorldMapCoords.CHUNKS);
        int lcz = Math.floorMod(pos.z, WorldMapCoords.CHUNKS);
        int ox = lcx * 16;
        int oz = lcz * 16;
        Scratch scratch=LOCAL.get();
        BlockPos.MutableBlockPos mp = scratch.pos;
        int[] hy = scratch.height;
        byte[] waterSections = scratch.reset(chunk.getSectionsCount());
        for (int lz = 0; lz < 16; lz++) {
            for (int lx = 0; lx < 16; lx++) {
                int col = sampleColumn(level, chunk, lx, lz, mp, hy, waterSections);
                tile.setPixel(ox + lx, oz + lz, col, hy[0]);
            }
        }
        tile.markChunkFilled(lcx, lcz);
        // Shading is derived at upload; never multiply a previously shaded cached colour again.
    }

    /** Incremental real-world sampling; no chunk loads, and a slow block cannot expand into a whole chunk loop. */
    static int sampleRange(Level level,LevelChunk chunk,WorldMapTile tile,int start,int count,long deadline) {
        int ox=Math.floorMod(chunk.getPos().x,16)*16,oz=Math.floorMod(chunk.getPos().z,16)*16;
        Scratch scratch=LOCAL.get();
        BlockPos.MutableBlockPos pos=scratch.pos;int[] height=scratch.height;
        byte[] waterSections = scratch.reset(chunk.getSectionsCount());
        int index=start,end=Math.min(256,start+Math.max(0,count));
        while(index<end&&System.nanoTime()<deadline) {
            int x=index&15,z=index>>4,color=sampleColumn(level,chunk,x,z,pos,height,waterSections);
            tile.setPixel(ox+x,oz+z,color,height[0]);index++;
        }
        return index;
    }

    /** 用已写入的高度给一块区域做北/西受光。argb 必须是未着色原色。 */
    static void shadeRect(WorldMapTile tile, int ox, int oz, int w, int h) {
        if (tile.height == null) return;
        int x1 = Math.min(WorldMapCoords.TILE, ox + w);
        int z1 = Math.min(WorldMapCoords.TILE, oz + h);
        for (int z = oz; z < z1; z++) {
            for (int x = ox; x < x1; x++) {
                int i = z * WorldMapCoords.TILE + x;
                int y = tile.height[i];
                int yN = heightNear(tile, x, z - 1, y);
                int yW = heightNear(tile, x - 1, z, y);
                float slope = (y - yN) * 0.14f + (y - yW) * 0.06f;
                float drop = 0f;
                int dn = yN - y;
                if (dn >= 2) drop = Mth.clamp(dn * 0.055f, 0f, 0.4f);
                float m = Mth.clamp(0.90f + slope * 0.85f - drop, 0.58f, 1.16f);
                tile.setArgb(i, mulRgb(tile.argb[i], m));
            }
        }
    }

    static void shadePixel(WorldMapTile tile, int x, int z) {
        if (tile.height == null) return;
        if (x < 0 || z < 0 || x >= WorldMapCoords.TILE || z >= WorldMapCoords.TILE) return;
        int i = z * WorldMapCoords.TILE + x;
        if (isBlank(tile.argb[i])) return;
        int y = tile.height[i];
        int yN = heightNear(tile, x, z - 1, y);
        int yW = heightNear(tile, x - 1, z, y);
        float slope = (y - yN) * 0.14f + (y - yW) * 0.06f;
        float drop = 0f;
        int dn = yN - y;
        if (dn >= 2) drop = Mth.clamp(dn * 0.055f, 0f, 0.4f);
        float m = Mth.clamp(0.90f + slope * 0.85f - drop, 0.58f, 1.16f);
        tile.setArgb(i, mulRgb(tile.argb[i], m));
    }

    private static int sampleColumn(Level level, LevelChunk chunk, int lx, int lz,
                                    BlockPos.MutableBlockPos mp, int[] hy, byte[] waterSections) {
        int min = level.getMinBuildHeight();
        int y = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, lx, lz);
        if (y <= min + 1) {
            y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, lx, lz);
        }
        if (y <= min + 1) {
            hy[0] = min;
            return 0xFF070B10;
        }
        int wx = chunk.getPos().getMinBlockX() + lx;
        int wz = chunk.getPos().getMinBlockZ() + lz;
        int top = y, skipped = 0;
        BlockState st;
        do {
            st = chunk.getBlockState(mp.set(wx, top, wz));
            if (!WorldMapAppearance.skippable(st)) break;
            top--;
        } while (++skipped < 16 && top > min);
        hy[0] = top;
        mp.setY(top);
        if (isWater(st)) {
            return waterColumn(level, chunk, wx, wz, top, min, mp, hy, waterSections);
        }
        int rgb = WorldMapAppearance.color(level, mp, st, true);
        if (rgb == 0) return 0xFF0A1210;
        return 0xFF000000 | rgb;
    }

    private static int waterColumn(Level level, LevelChunk chunk, int wx, int wz, int surface,
                                   int min, BlockPos.MutableBlockPos mp, int[] hy, byte[] waterSections) {
        hy[0] = surface;
        int depth = 1;
        int floorRgb = -1;
        int maxDepth = Math.min(24, surface - min);
        for (int dy = 1; dy <= maxDepth; dy++) {
            int y = surface - dy;
            // Only inspect the section palette after the shallows. A negative answer
            // proves every remaining block in this section is air or water.
            if (dy >= 4 && (dy == 4 || (y & 15) == 15)) {
                int last = Math.min(maxDepth, dy + (y & 15));
                if (last - dy >= 3 && onlyAirOrWater(chunk, y, waterSections)) {
                    depth = last + 1;
                    dy = last;
                    continue;
                }
            }
            mp.setY(y);
            BlockState b = chunk.getBlockState(mp);
            if (isWater(b)) {
                depth = dy + 1;
                continue;
            }
            if (b.isAir()) {
                depth = dy + 1;
                continue;
            }
            int floor = WorldMapAppearance.color(level, mp, b, true);
            if (floor != 0) floorRgb = floor;
            depth = dy;
            break;
        }
        mp.set(wx, surface, wz);
        int biome = waterColor(level, mp);
        float t = Mth.clamp(depth / 12f, 0f, 1f);
        t = t * t;
        int rgb = mixRgb(mixRgb(biome, 0x3A6EA8, 0.28f), mixRgb(0x1A3A58, biome, 0.35f), t);
        if (floorRgb >= 0 && depth <= 4) {
            rgb = mixRgb(rgb, floorRgb, 0.28f * (1f - depth / 4f));
        }
        return 0xFF000000 | rgb;
    }

    private static boolean isWater(BlockState state) {
        var fluid = state.getFluidState();
        return !fluid.isEmpty() && fluid.is(FluidTags.WATER);
    }

    // Valid only for the current synchronous batch on one already-loaded client chunk.
    private static boolean onlyAirOrWater(LevelChunk chunk, int y, byte[] sections) {
        int index = chunk.getSectionIndex(y);
        if (index < 0 || index >= sections.length) return false;
        if (sections[index] == 0) {
            boolean maybeFloor = chunk.getSection(index).maybeHas(state ->
                    !state.isAir() && !isWater(state));
            sections[index] = (byte) (maybeFloor ? 1 : 2);
        }
        return sections[index] == 2;
    }

    private static int heightNear(WorldMapTile tile, int lx, int lz, int fallback) {
        if (tile.height == null) return fallback;
        if (lx >= 0 && lz >= 0 && lx < WorldMapCoords.TILE && lz < WorldMapCoords.TILE) {
            if (isBlank(tile.argb[lz * WorldMapCoords.TILE + lx])) return fallback;
            return tile.height[lz * WorldMapCoords.TILE + lx];
        }
        int wx = tile.rx * WorldMapCoords.TILE + lx;
        int wz = tile.rz * WorldMapCoords.TILE + lz;
        WorldMapTile n = WorldMapEngine.INSTANCE.peekResident(0,
                WorldMapCoords.tile(wx, 0), WorldMapCoords.tile(wz, 0));
        if (n == null || n.height == null) return fallback;
        int i = WorldMapCoords.pixel(wz, 0) * WorldMapCoords.TILE + WorldMapCoords.pixel(wx, 0);
        if (isBlank(n.argb[i])) return fallback;
        return n.height[i];
    }

    private static int waterColor(Level level, BlockPos pos) {
        Holder<Biome> h = level.getBiome(pos);
        return h.value().getWaterColor();
    }

    private static int mulRgb(int argb, float m) {
        int r = Mth.clamp((int) (((argb >>> 16) & 0xFF) * m), 0, 255);
        int g = Mth.clamp((int) (((argb >>> 8) & 0xFF) * m), 0, 255);
        int b = Mth.clamp((int) ((argb & 0xFF) * m), 0, 255);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    static int mixRgb(int a, int b, float t) {
        t = Mth.clamp(t, 0f, 1f);
        int ar = (a >>> 16) & 0xFF, ag = (a >>> 8) & 0xFF, ab = a & 0xFF;
        int br = (b >>> 16) & 0xFF, bg = (b >>> 8) & 0xFF, bb = b & 0xFF;
        int r = (int) (ar + (br - ar) * t);
        int g = (int) (ag + (bg - ag) * t);
        int bl = (int) (ab + (bb - ab) * t);
        return (r << 16) | (g << 8) | bl;
    }
}
