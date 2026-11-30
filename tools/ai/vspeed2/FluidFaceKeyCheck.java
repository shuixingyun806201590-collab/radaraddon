package com.yourname.radaraddon.world;

import it.unimi.dsi.fastutil.objects.Object2ByteLinkedOpenHashMap;
import java.nio.file.*;
import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;

/** Offline MC 1.20.1 SRG registry replay, without starting a client or server. Optional input lines are
 * S TAB palette ID TAB Block.toString-with-properties, and F TAB from ID TAB to ID TAB direction ordinal. */
public final class FluidFaceKeyCheck {
    private final FluidFaceKeys storage = new FluidFaceKeys();
    private final Object2ByteLinkedOpenHashMap<Block.BlockStatePairKey> lru = new Object2ByteLinkedOpenHashMap<>();
    private final Set<Block.BlockStatePairKey> objects = Collections.newSetFromMap(new IdentityHashMap<>());
    private final boolean cached;
    private long queries, gets, computed, puts, evictions, bypassed, shapeCallOrder;
    private static final Direction[] DIRECTIONS = Direction.values();

    FluidFaceKeyCheck(boolean cached) { this.cached = cached; lru.defaultReturnValue((byte) 127); }

    boolean face(BlockState a, BlockState b, Direction d) {
        queries++;
        boolean dynamic = a.m_60734_().m_49967_() || b.m_60734_().m_49967_();
        Block.BlockStatePairKey key = null;
        if (!dynamic) {
            var original = new Block.BlockStatePairKey(a,b,d);
            key = cached ? storage.recent(a,b,d) : original;
            if (!key.equals(original) || key.hashCode() != original.hashCode()) throw new AssertionError("key");
            objects.add(key);
            gets++;
            byte result = lru.getAndMoveToFirst(key);
            if (result != 127) return result != 0;
        } else bypassed++;
        computed++;
        shapeCallOrder = shapeCallOrder * 31 + System.identityHashCode(a);
        var sf = a.m_60812_(EmptyBlockGetter.INSTANCE, BlockPos.f_121853_);
        shapeCallOrder = shapeCallOrder * 31 + System.identityHashCode(b);
        var st = b.m_60812_(EmptyBlockGetter.INSTANCE, BlockPos.f_121853_.m_121945_(d));
        boolean open = !Shapes.m_83152_(sf, st, d);
        if (key != null) {
            if (lru.size() == 200) { evictions++; lru.removeLastByte(); }
            puts++; lru.putAndMoveToFirst(key, open ? (byte) 1 : (byte) 0);
        }
        return open;
    }

    static void compare(FluidFaceKeyCheck base, FluidFaceKeyCheck next, BlockState a, BlockState b, Direction d) {
        if (base.face(a,b,d) != next.face(a,b,d)) throw new AssertionError("wall result");
    }

    static void audit(FluidFaceKeyCheck a, FluidFaceKeyCheck b) {
        if (a.gets != b.gets || a.computed != b.computed || a.puts != b.puts || a.bypassed != b.bypassed
                || a.evictions != b.evictions || a.shapeCallOrder != b.shapeCallOrder || !a.lru.equals(b.lru)
                || !new ArrayList<>(a.lru.keySet()).equals(new ArrayList<>(b.lru.keySet()))) throw new AssertionError("read, LRU or geometry");
    }

    static Block block(String key) { return BuiltInRegistries.f_256975_.m_7745_(new ResourceLocation(key)); }

    static BlockState resolve(String description) {
        String id = description.substring(6, description.indexOf('}'));
        for (var state : block(id).m_49965_().m_61056_()) if (description.equals(state.toString())) return state;
        return null;
    }

    public static void main(String[] args) throws Exception {
        SharedConstants.m_142977_(); Bootstrap.m_135870_();
        var base = new FluidFaceKeyCheck(false); var next = new FluidFaceKeyCheck(true);
        if (args.length > 0) {
            Map<Integer,BlockState> palette = new HashMap<>();
            try (var in = Files.newBufferedReader(Path.of(args[0]))) {
                for (String line; (line=in.readLine()) != null;) {
                    String[] fields = line.split("\t");
                    if ("S".equals(fields[0])) { palette.put(Integer.parseInt(fields[1]), resolve(fields[2])); continue; }
                    compare(base,next,Objects.requireNonNull(palette.get(Integer.parseInt(fields[1]))),
                            Objects.requireNonNull(palette.get(Integer.parseInt(fields[2]))), DIRECTIONS[Integer.parseInt(fields[3])]);
                }
            }
            audit(base,next);
            System.out.printf("saved water faces=%d nativeKeys=%d pooledKeys=%d computed=%d evicted=%d%n",
                    base.queries,base.objects.size(),next.objects.size(),base.computed,base.evictions);
        }
        var steps = block("minecraft:oak_stairs").m_49965_().m_61056_();
        var water = block("minecraft:water").m_49965_().m_61056_();
        var moving = block("minecraft:moving_piston").m_49966_();
        for (int pass=0;pass<3;pass++) for (int i=0;i<steps.size();i++) for (Direction d:DIRECTIONS) {
            var left=steps.get(i); var right=water.get(i % water.size());
            compare(base,next,left,right,d); compare(base,next,right,left,d);
            compare(base,next,left,moving,d);
        }
        audit(base,next);
        if (base.evictions == 0 || base.bypassed == 0) throw new AssertionError("missing eviction or dynamic test");
        System.out.printf("total=%d gets=%d originalOrderedShapePairs=%d puts=%d evictions=%d dynamicBypasses=%d%n",
                base.queries,base.gets,base.computed,base.puts,base.evictions,base.bypassed);
    }
}
