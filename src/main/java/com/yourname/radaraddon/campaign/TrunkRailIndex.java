package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.rail.RailBuild;
import com.yourname.radaraddon.campaign.rail.RailJunction;
import com.yourname.radaraddon.campaign.rail.RailGeom;
import com.yourname.radaraddon.worldgen.continent.ContinentTrunkNet;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.core.BlockPos;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.world.level.ChunkPos;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;

/** One frozen alignment per Overworld. Each planned track has one owner and
 * the two ends of each curve share one completion bit, even after eviction. */
final class TrunkRailIndex {
    static final long[] NONE = new long[0];
    static final TrunkRailIndex EMPTY = new TrunkRailIndex(new RailBuild());
    final Long2ObjectOpenHashMap<TrunkRailChunk> chunks = new Long2ObjectOpenHashMap<>();

    TrunkRailIndex(RailBuild plan) { this(plan,null); }

    TrunkRailIndex(RailBuild plan, ContinentTrunkNet net) {
        for (int[] t : plan.track) {
            if (t.length < 6 || RailJunction.shape(t[5]).isEmpty()) throw new IllegalArgumentException("Invalid trunk track");
            long key = ChunkPos.asLong(t[0] >> 4, t[2] >> 4);
            var owner = chunks.get(key);
            if (owner == null) chunks.put(key,owner=new TrunkRailChunk(key));
            owner.tracks.add(t);
        }
        var links=new ArrayList<TrunkRailLink>();
        for (double[] c : plan.curves) {
            var link = new TrunkRailLink(c);
            links.add(link);
            var a = chunks.get(link.first);
            var b = chunks.get(link.last);
            if (a == null || b == null) throw new IllegalArgumentException("Trunk curve without track");
            a.add(link);
            if (a != b) b.add(link);
        }
        if (net!=null) clearance(plan,net,links);
    }

    // The ballast is rounded to full blocks. The railway follows a flat-ended
    // cubic instead. Reserve the two running rails and the sleepers between them.
    private void clearance(RailBuild plan,ContinentTrunkNet net,ArrayList<TrunkRailLink> links) {
        var tops=new Long2IntOpenHashMap();
        tops.defaultReturnValue(Integer.MAX_VALUE);
        for(var link:links) {
            double[] c=link.curve;
            var points=RailGeom.sample(c[6],c[7],c[8],c[9],c[10],c[11],c[12],c[13],c[14],c[15],.125);
            for(int i=0;i<points.length;i++) {
                double[] a=points[Math.max(0,i-1)], b=points[Math.min(i+1,points.length-1)], v=points[i];
                double dx=b[0]-a[0], dz=b[2]-a[2], len=Math.hypot(dx,dz);
                if(len<1e-9) continue;
                // Lower envelope in half blocks. Include both adjacent samples so
                // a sleeper crossing a column boundary never clips the high half.
                int top=(int)Math.floor(2*Math.min(a[1],b[1])+1e-7);
                for(int j=-5;j<=5;j++) {
                    double off=j*.25/len;
                    int x=(int)Math.floor(v[0]-dz*off),z=(int)Math.floor(v[2]+dx*off);
                    long key=ChunkPos.asLong(x,z);
                    if(top<tops.get(key)) tops.put(key,top);
                    link.crosses(ChunkPos.asLong(x>>4,z>>4));
                }
            }
        }
        // Never undermine a physical endpoint, a turnout or a neighbouring straight.
        for(int[] t:plan.track) tops.remove(ChunkPos.asLong(t[0],t[2]));
        for(var e:tops.long2IntEntrySet()) {
            int x=ChunkPos.getX(e.getLongKey()),z=ChunkPos.getZ(e.getLongKey());
            var s=net.nearest(x,z,6,true);
            int y=Math.floorDiv(e.getIntValue(),2);
            if(s==null || s.span()!=null || s.distance2(x,z)>=3.5*3.5 || s.height(x,z)<y) continue;
            long key=ChunkPos.asLong(x>>4,z>>4);
            var owner=chunks.get(key);
            if(owner==null) chunks.put(key,owner=new TrunkRailChunk(key));
            var cut=new BlockPos(x,s.height(x,z),z);
            owner.cuts.add(cut);
            if(s.height(x,z)>y) owner.deep.add(cut);
            if(s.height(x,z)<=y+1 && (e.getIntValue()&1)!=0) owner.slabs.add(cut);
        }
        for(var part:chunks.values()) if(part.cuts.size()>1) part.cuts.sort(BlockPos::compareTo);
    }
}

/** Contains coordinates and progress only. Never holds a chunk, player or level. */
final class TrunkRailChunk {
    final long key;
    final ArrayList<int[]> tracks = new ArrayList<>();
    final ArrayList<BlockPos> cuts = new ArrayList<>();
    final HashSet<BlockPos> slabs = new HashSet<>();
    final HashSet<BlockPos> deep = new HashSet<>();
    int cleared;
    long litAt;
    int columns() { return tracks.size()+cuts.size(); }
    final ArrayList<TrunkRailLink> curves = new ArrayList<>();
    long[] partners = TrunkRailIndex.NONE;
    private long side=Long.MIN_VALUE;
    private TrunkRailLink blocked;
    int cursor;
    boolean placed, changed;

    TrunkRailChunk(long key) { this.key=key; }

    void resume(int saved) {
        cursor=Math.max(cursor,saved<0 ? tracks.size() : Math.min(columns(),saved));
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

    private long[] crossed=TrunkRailIndex.NONE;

    void crosses(long key) {
        if(key==first || key==last) return;
        for(long k:crossed) if(k==key) return;
        crossed=Arrays.copyOf(crossed,crossed.length+1);
        crossed[crossed.length-1]=key;
    }

    // The endpoints can arrive first. Reuse the existing one-neighbour lease
    // sequentially and retain no level or chunk references.
    long pendingBed(TrunkRailIndex index,long now) {
        long litAt=Math.max(index.chunks.get(first).litAt,index.chunks.get(last).litAt);
        for(long key:crossed) {
            var part=index.chunks.get(key);
            if(part==null) continue;
            if(part.cleared<part.cuts.size()) return key;
            litAt=Math.max(litAt,part.litAt);
        }
        retry=Math.max(retry,litAt);
        return Long.MIN_VALUE;
    }

    long other(long key) { return key==first ? last : first; }
}
