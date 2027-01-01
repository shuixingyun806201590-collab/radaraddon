package com.yourname.radaraddon.dhground;

import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;

/** Detached 64-block preview. A missing column disqualifies its whole chunk.
 * Never used as a server snapshot, a fine cache hit, or proof for retiring a VBO. */
public final class DhGroundObjectRoof {
    public final long page;
    public final int minimum;
    public final short[] y = new short[4096], floor = new short[4096];
    public final int[] material = new int[4096], bed = new int[4096];
    public final byte[] light = new byte[4096];
    // One contiguous crown above the independent surface and (for water) bed.
    // Signed world heights, light and RGB fit in one word. Treeless pages allocate nothing extra.
    private long[] crowns;
    public int mask;

    DhGroundObjectRoof(long page, int minimum) {
        this.page = page;
        this.minimum = minimum;
    }

    @FunctionalInterface interface Palette { BlockState state(int id) throws ReflectiveOperationException; }

    public boolean hasCrowns() { return crowns != null; }
    public long crown(int i) { return crowns == null ? 0 : crowns[i]; }
    public static int crownTop(long span) { return (short)(span >>> 48); }
    public static int crownBottom(long span) { return (short)(span >>> 32); }
    public static int crownLight(long span) { return (int)(span >>> 24) & 255; }

    private static long material(BlockState s) {
        if (s == null) return -1;
        if (s.isAir()) return 1L << 32;
        s = DhGroundObjectCapture.surfaceMaterial(s);
        boolean liquid = s.getBlock() instanceof LiquidBlock || (!s.blocksMotion() && s.canBeReplaced());
        if (liquid && s.getFluidState().is(FluidTags.WATER))
            return DhGroundObjectChunk.WATER << 24 | MapColor.WATER.col;
        if (liquid && s.getFluidState().is(FluidTags.LAVA))
            return DhGroundObjectChunk.LAVA << 24 | MapColor.FIRE.col;
        int kind = s.getBlock() instanceof LeavesBlock || s.is(BlockTags.LEAVES)
                ? DhGroundObjectChunk.LEAVES : DhGroundObjectChunk.SOLID;
        if ((kind == DhGroundObjectChunk.SOLID && !s.blocksMotion()) || s.getRenderShape() == RenderShape.INVISIBLE) return 0;
        MapColor map = s.getMapColor(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        return kind << 24 | (map == MapColor.NONE ? 0x999999 : map.col & 0xffffff);
    }

    boolean column(int index, LongArrayList data, int max, Palette palette, Int2LongOpenHashMap materials)
            throws ReflectiveOperationException {
        if (data == null || data.isEmpty() || data.size() > max - minimum + 1) return false;
        boolean desc = (data.getLong(0) >>> 44 & 4095) != 0;
        int previous = Integer.MAX_VALUE, upper = 0, surface = 0;
        int leafTop = 0, leafBottom = 0, leafColor = 0, leafLight = 0;
        for (int n = 0; n < data.size(); n++) {
            long run = data.getLong(desc ? n : data.size() - 1 - n);
            int low = minimum + (int)(run >>> 44 & 4095), high = low + (int)(run >>> 32 & 4095);
            if (high <= low || (n > 0 && high != previous) || high > max + 1) return false;
            previous = low;
            int id = (int)run & Integer.MAX_VALUE;
            long value = materials.getOrDefault(id, -2L);
            if (value == -2L) {
                value = material(palette.state(id));
                materials.put(id, value);
            }
            if (value == -1 || (high > max && value != (1L << 32))) return false;
            int visible = (int)value;
            int lit = (int)(run >>> 56);
            if (visible >>> 24 == DhGroundObjectChunk.LEAVES) {
                if (surface == 0) {
                    // DH can split one crown at every change of light. Never close an air gap.
                    if (leafColor == 0) {
                        leafTop = high;
                        leafBottom = low;
                        leafColor = visible;
                        leafLight = Math.max(upper & 240, lit & 240) | Math.max(upper & 15, lit & 15);
                    } else if (high == leafBottom) leafBottom = low;
                }
            } else if (visible != 0) {
                if (surface == 0) {
                    y[index] = (short)high;
                    light[index] = (byte)(Math.max(upper & 240, lit & 240) | Math.max(upper & 15, lit & 15));
                    material[index] = surface = visible;
                } else if (surface >>> 24 == DhGroundObjectChunk.WATER && bed[index] == 0
                        && visible >>> 24 != DhGroundObjectChunk.WATER) {
                    bed[index] = visible;
                    floor[index] = (short)high;
                }
            }
            upper = lit;
        }
        if (previous != minimum || surface == 0
                || (surface >>> 24 == DhGroundObjectChunk.WATER && bed[index] == 0)) return false;
        if (leafColor != 0) {
            if (crowns == null) crowns = new long[y.length];
            crowns[index] = (long)leafTop << 48 | (leafBottom & 65535L) << 32
                    | (long)leafLight << 24 | (leafColor & 0xffffffL);
        }
        return true;
    }
}
