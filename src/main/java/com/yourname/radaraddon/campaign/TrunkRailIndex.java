package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.rail.RailBuild;
import com.yourname.radaraddon.campaign.rail.RailJunction;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.world.level.ChunkPos;

import java.util.ArrayList;
import java.util.Arrays;

/** One frozen alignment per Overworld. Each planned track has one owner and
 * the two ends of each curve share one completion bit, even after eviction. */
final class TrunkRailIndex {
    static final long[] NONE = new long[0];
    static final TrunkRailIndex EMPTY = new TrunkRailIndex(new RailBuild());
    final Long2ObjectOpenHashMap<TrunkRailChunk> chunks = new Long2ObjectOpenHashMap<>();

    TrunkRailIndex(RailBuild plan) {
        for (int[] t : plan.track) {
            if (t.length < 6 || RailJunction.shape(t[5]).isEmpty()) throw new IllegalArgumentException("Invalid trunk track");
            long key = ChunkPos.asLong(t[0] >> 4, t[2] >> 4);
            var owner = chunks.get(key);
            if (owner == null) chunks.put(key,owner=new TrunkRailChunk(key));
            owner.tracks.add(t);
        }
        for (double[] c : plan.curves) {
            var link = new TrunkRailLink(c);
            var a = chunks.get(link.first);
            var b = chunks.get(link.last);
            if (a == null || b == null) throw new IllegalArgumentException("Trunk curve without track");
            a.add(link);
            if (a != b) b.add(link);
        }
    }
}

/** Contains coordinates and progress only. Never holds a chunk, player or level. */
final class TrunkRailChunk {
    final long key;
    final ArrayList<int[]> tracks = new ArrayList<>();
    final ArrayList<TrunkRailLink> curves = new ArrayList<>();
    long[] partners = TrunkRailIndex.NONE;
    private long side=Long.MIN_VALUE;
    private TrunkRailLink blocked;
    int cursor;
    boolean placed, changed;

    TrunkRailChunk(long key) { this.key=key; }

    void resume(int saved) {
        cursor=Math.max(cursor,saved<0 ? tracks.size() : Math.min(tracks.size(),saved));
    }

    void add(TrunkRailLink link) {
        curves.add(link);
        long other=link.other(key);
        if (key==other) return;
        for (long p : partners) if (p==other) return;
        partners=Arrays.copyOf(partners,partners.length+1);
        partners[partners.length-1]=other;
    }

    boolean linked(long other) {
        for (var link : curves) if (!link.done && link.other(key)==other) return false;
        return true;
    }

    void await(long neighbour,TrunkRailLink link) {
        side=neighbour;
        blocked=link;
    }

    // The opposite endpoint may complete a link while this owner is not queued.
    long support() { return blocked!=null && blocked.done ? Long.MIN_VALUE : side; }
    boolean ready() { return placed && support()==Long.MIN_VALUE && linked(key); }
    boolean retrying(long now) {
        for (var link : curves) if (!link.done && link.attempts<3 && link.retry>now) return true;
        return false;
    }
    boolean finished() {
        if (!placed) return false;
        for (var link : curves) if (!link.done) return false;
        return true;
    }
}

final class TrunkRailLink {
    final long first,last;
    final double[] curve;
    boolean done;
    int attempts;
    long retry;

    TrunkRailLink(double[] c) {
        if (c.length!=17) throw new IllegalArgumentException("Invalid trunk curve");
        curve=c;
        first=ChunkPos.asLong((int)Math.floor(c[0])>>4,(int)Math.floor(c[2])>>4);
        last=ChunkPos.asLong((int)Math.floor(c[3])>>4,(int)Math.floor(c[5])>>4);
    }

    long other(long key) { return key==first ? last : first; }
}
