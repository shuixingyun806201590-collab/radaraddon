package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.front.*;
import java.util.*;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A completed shelter. The mask is irreversible, even when players build back with
 * the same material. Never writes to the level. The world itself holds the ruins.
 */
final class FrontSite {
    final long id;
    final int strip, side;
    final FrontRole role;
    final BlockPos[] points;
    final Block[] blocks;
    private long lost;
    long next;
    private static final int LIMIT = 48;

    private FrontSite(long id, int strip, int side, BlockPos[] points, Block[] blocks, long lost) {
        this.id = id;
        this.strip = strip;
        this.side = side;
        role = FrontRole.of(strip);
        this.points = points;
        this.blocks = blocks;
        this.lost = lost;
    }

    // Sample only solids that this exact journal has to install. The first two
    // are the visible post and its support. Sample walls as well as roof blocks.
    static FrontSite plan(FrontStrip strip, FrontPiece part, int base, List<CampaignVillageWrite> writes) {
        FrontPost post = part.post();
        if (post == null || post.role() != FrontRole.of(strip.index) || part.part() != 16) return null;
        BlockPos top = new BlockPos(post.x(), base + post.dy(), post.z());
        Map<BlockPos, Block> samples = new LinkedHashMap<>();
        samples.put(top, null);
        samples.put(top.below(), null);
        List<CampaignVillageWrite> others = new ArrayList<>();
        for (var w : writes) {
            if (w.placed().isAir() || w.placed().hasBlockEntity()) continue;
            BlockPos p = w.pos();
            if (samples.containsKey(p)) samples.put(p, w.placed().getBlock());
            else if (p.getY() >= base && p.getY() <= top.getY() && inside(top, p, strip.index))
                others.add(w);
        }
        if (samples.containsValue(null)) return null;
        // Deterministic stratification over the full height, independent of world RNG.
        int count = Math.min(LIMIT - 2, others.size());
        for (int i = 0; i < count; i++) {
            var w = others.get(i * others.size() / count);
            samples.put(w.pos(), w.placed().getBlock());
        }
        if (samples.size() < 8) return null;
        return new FrontSite(strip.id, strip.index, strip.side, samples.keySet().toArray(BlockPos[]::new),
                samples.values().toArray(Block[]::new), 0);
    }

    BlockPos top() { return points[0]; }
    boolean destroyed() { return (lost & 3L) != 0 || Long.bitCount(lost) * 3 >= points.length; }
    long damage() { return lost; }

    // null is an unloaded chunk, not air. A partial read cannot authorise a shot.
    boolean inspect(Function<BlockPos, BlockState> read) {
        if (destroyed()) return false;
        boolean complete = true;
        for (int i = 0; i < points.length; i++) {
            if ((lost & (1L << i)) != 0) continue;
            BlockState state = read.apply(points[i]);
            if (state == null) complete = false;
            else if (!state.is(blocks[i])) lost |= 1L << i;
        }
        return complete && !destroyed();
    }

    boolean hostile(FrontEdge edge, int age) {
        return side==-edge.home() && active(edge,age);
    }
    boolean friendly;
    boolean active(FrontEdge edge,int age){
        friendly=side==edge.home();
        return !destroyed() && (friendly || side==-edge.home()) && age >= (role == FrontRole.LIGHT ? 3 : 4)
                && id == edge.key(strip, side, 0) && strip * 32L >= edge.lo() && strip * 32L + 32 <= edge.hi()
                && Math.floorDiv(edge.major(top().getX(), top().getZ()), 32) == strip
                && (edge.minor(top().getX(), top().getZ()) - edge.at(edge.major(top().getX(), top().getZ()))) * side > 0;
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putLong("id", id);
        tag.putInt("strip", strip);
        tag.putInt("side", side);
        tag.putLong("lost", lost);
        long[] pos = new long[points.length];
        int[] types = new int[pos.length];
        List<Block> palette = new ArrayList<>();
        ListTag names = new ListTag();
        for (int i = 0; i < pos.length; i++) {
            pos[i] = points[i].asLong();
            int idx = palette.indexOf(blocks[i]);
            if (idx < 0) {
                idx = palette.size();
                palette.add(blocks[i]);
                names.add(StringTag.valueOf(BuiltInRegistries.BLOCK.getKey(blocks[i]).toString()));
            }
            types[i] = idx;
        }
        tag.putLongArray("pos", pos);
        tag.putIntArray("types", types);
        tag.put("palette", names);
        return tag;
    }

    private static boolean inside(BlockPos top, BlockPos p, int strip) {
        return (Math.floorDiv(p.getX(), 32) == strip || Math.floorDiv(p.getZ(), 32) == strip)
                && Math.abs(p.getX() - top.getX()) <= 6 && Math.abs(p.getZ() - top.getZ()) <= 6
                && p.getY() <= top.getY() && p.getY() >= top.getY() - 8;
    }

    static FrontSite load(CompoundTag tag) {
        if (!tag.contains("id", Tag.TAG_LONG) || !tag.contains("strip", Tag.TAG_INT)
                || !tag.contains("side", Tag.TAG_INT) || !tag.contains("lost", Tag.TAG_LONG)) return null;
        int strip = tag.getInt("strip"), side = tag.getInt("side");
        long[] pos = tag.getLongArray("pos");
        int[] types = tag.getIntArray("types");
        ListTag names = tag.getList("palette", Tag.TAG_STRING);
        long lost = tag.getLong("lost");
        if (Math.abs(side) != 1 || pos.length < 8 || pos.length > LIMIT || pos.length != types.length
                || names.size() > pos.length || lost >>> pos.length != 0) return null;
        Block[] palette = new Block[names.size()];
        for (int i = 0; i < palette.length; i++) {
            ResourceLocation name = ResourceLocation.tryParse(names.getString(i));
            if (name == null || !name.getNamespace().equals("minecraft") || !BuiltInRegistries.BLOCK.containsKey(name)) return null;
            Block b = BuiltInRegistries.BLOCK.get(name);
            BlockState state = b.defaultBlockState();
            if (state.isAir() || state.hasBlockEntity() || !state.getFluidState().isEmpty()) return null;
            palette[i] = b;
        }
        BlockPos[] points = new BlockPos[pos.length];
        Block[] blocks = new Block[pos.length];
        Set<Long> seen = new HashSet<>();
        for (int i = 0; i < pos.length; i++) {
            points[i] = BlockPos.of(pos[i]);
            if (!seen.add(pos[i]) || !inside(points[0], points[i], strip) || types[i] < 0 || types[i] >= palette.length) return null;
            blocks[i] = palette[types[i]];
        }
        if (!points[1].equals(points[0].below())) return null;
        return new FrontSite(tag.getLong("id"), strip, side, points, blocks, lost);
    }
}
