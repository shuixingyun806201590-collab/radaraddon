package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.road.RoadColumnGate;
import com.yourname.radaraddon.campaign.road.RoadTerrain;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import net.minecraft.nbt.*;
import net.minecraft.nbt.visitors.CollectFields;
import net.minecraft.nbt.visitors.FieldSelector;
import net.minecraft.util.Mth;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.ChunkScanAccess;

/** Unreviewed mod generators: read just the two heightmaps from full chunks, never run their code.
 * One outstanding asynchronous region request per planner. No synchronous world access on this thread. */
final class CampaignRoadArchive implements RoadTerrain {
    private final ChunkScanAccess scanner;
    private final RoadColumnGate gate;
    private final Thread owner;
    private final int min,height;
    private final Map<Long,Tile> tiles=new LinkedHashMap<>(128,.75f,true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Long,Tile> e){return size()>2048;}
    };
    private volatile Tile supplied;
    private volatile int scans;
    int scans(){return scans;}

    CampaignRoadArchive(ChunkScanAccess scanner,RoadColumnGate gate,Thread owner,int min,int height) {
        this.scanner=scanner;this.gate=gate;this.owner=owner;this.min=min;this.height=height;
    }

    private record Tile(SimpleBitStorage floor,SimpleBitStorage surface) {}
    private Tile tile(long[] a,long[] b) {
        int bits=Mth.ceillog2(height+1), per=64/bits;
        if(a.length!=(256+per-1)/per||b.length!=a.length)return null;
        return new Tile(new SimpleBitStorage(bits,256,a),new SimpleBitStorage(bits,256,b));
    }
    private int[] value(Tile t,int x,int z) {
        int index=(z&15)*16+(x&15);
        int f=t.floor.get(index),s=t.surface.get(index);
        if(f>height||s>height||f>s)throw new IllegalStateException("invalid heightmap at "+x+","+z);
        return new int[]{min+f,min+s};
    }
    // Server tick supplies an immutable copy only for loaded, not-yet-saved chunks.
    int[] supply(int x,int z,long[] floor,long[] surface) {
        Tile tile=tile(floor,surface);
        if(tile==null)throw new IllegalStateException("bad live heightmap");
        supplied=tile;
        return value(tile,x,z);
    }
    private Tile read(ChunkPos pos) {
        CollectFields fields=new CollectFields(new FieldSelector(StringTag.TYPE,"Status"),
                new FieldSelector(IntTag.TYPE,"xPos"),new FieldSelector(IntTag.TYPE,"zPos"),
                new FieldSelector(IntTag.TYPE,"yPos"),
                new FieldSelector("Heightmaps",LongArrayTag.TYPE,"OCEAN_FLOOR"),
                new FieldSelector("Heightmaps",LongArrayTag.TYPE,"WORLD_SURFACE"));
        try {
            scans++;
            scanner.scanChunk(pos,fields).get(10,TimeUnit.SECONDS);
        } catch(InterruptedException stop) {
            Thread.currentThread().interrupt();
            throw new CancellationException("road scan cancelled");
        } catch(ExecutionException|TimeoutException e) {
            throw new IllegalStateException("road height scan failed "+pos,e);
        }
        if(!(fields.getResult() instanceof CompoundTag root)||!root.contains("xPos",3)||!root.contains("zPos",3)
                ||root.getInt("xPos")!=pos.x||root.getInt("zPos")!=pos.z||!root.contains("yPos",3)
                ||root.getInt("yPos")!=min>>4)return null;
        String status=root.getString("Status");
        if(!"minecraft:full".equals(status)&&!"full".equals(status))return null;
        var heights=root.getCompound("Heightmaps");
        return tile(heights.getLongArray("OCEAN_FLOOR"),heights.getLongArray("WORLD_SURFACE"));
    }
    public int[] column(int x,int z){
        if(Thread.currentThread()!=owner)throw new IllegalStateException("wrong road worker");
        long id=ChunkPos.asLong(x>>4,z>>4);
        Tile tile=tiles.get(id);
        if(tile==null) {
            tile=read(new ChunkPos(x>>4,z>>4));
            if(tile==null) {
                supplied=null;
                gate.column(x,z);
                tile=supplied;
                if(tile==null)throw new IllegalStateException("no height tile "+x+","+z);
            }
            tiles.put(id,tile);
        }
        return value(tile,x,z);
    }
    public int floor(int x,int z){return column(x,z)[0];}
    public int surface(int x,int z){return column(x,z)[1];}
    public boolean blocked(int x,int z){return gate.blocked(x,z);}
    public double[][] nodeObstacles(){return gate.nodeObstacles();}
}
