package com.yourname.radaraddon.gps;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;

/** Shared world atlas: no Minecraft dependencies, chunk loads, or synchronous filesystem operations. */
public final class GpsAtlasCache{
    private final Path root;private final GpsTileStore io;private final long epoch;
    private final LinkedHashMap<GpsAtlasTileKey,GpsAtlasTile> tiles=new LinkedHashMap<>(64,.75f,true);
    private final Map<String,Path> directories=new HashMap<>();private final Map<Path,String> dimensions=new HashMap<>();
    /** Resident tiles with dirty set (spark 11-03: observe recounted every resident tile per column). Dirty is set only in observe
     *  (GpsAtlasTile.set), cleared only in save, and a dirty tile is never evicted, so the count follows those two places exactly. */
    private int dirty;
    // Confined to the server thread. Reuse addresses, never assume an evicted tile is still resident.
    private final GpsAtlasTileKey[] keys=new GpsAtlasTileKey[8];
    private final GpsAtlasTile[] chain=new GpsAtlasTile[8];
    public GpsAtlasCache(Path root,GpsTileStore io){this.root=root.toAbsolutePath().normalize();this.io=io;epoch=io.beginSession(this.root);}
    private Path directory(String dim){return directories.computeIfAbsent(dim,d->{Path p=root.resolve(Base64.getUrlEncoder().withoutPadding().encodeToString(d.getBytes(StandardCharsets.UTF_8)));dimensions.put(p,d);return p;});}
    private Path file(GpsAtlasTile tile){GpsAtlasTileKey k=tile.key;return directory(k.dimension()).resolve("l"+k.lod()+"_"+k.rx()+"_"+k.rz()+".bin");}
    private int dirtyCount(){return dirty;}
    /** Recount (tests): must always equal dirtyCount(). */
    int recountDirty(){int n=0;for(GpsAtlasTile t:tiles.values())if(t.dirty)n++;return n;}
    private boolean save(GpsAtlasTile t){if(!t.dirty)return true;Path f=file(t);if(!io.canSave(f)||!io.save(f,t.snapshot()))return false;t.dirty=false;dirty--;return true;}
    private GpsAtlasTile tile(GpsAtlasTileKey key){return tile(key,false);}
    private GpsAtlasTile tile(GpsAtlasTileKey key,boolean pinChain){
        if(!GpsTileData.coordinates(key.lod(),key.rx(),key.rz()))return null;
        GpsAtlasTile found=tiles.get(key);if(found!=null)return found;
        if(tiles.size()>=GpsAtlasRules.MAX_RESIDENT){
            var it=tiles.values().iterator();boolean removed=false;
            while(it.hasNext()){GpsAtlasTile old=it.next();if(old.loaded&&!old.dirty&&(!pinChain||!old.key.equals(keys[old.key.lod()]))){it.remove();removed=true;break;}}
            if(!removed)return null;
        }
        if(!io.requestChild(directory(key.dimension()),key.lod(),key.rx(),key.rz(),epoch))return null;
        found=new GpsAtlasTile(key);tiles.put(key,found);return found;
    }
    public void pollLoads(int budget){for(int n=0;n<budget;n++){GpsTileLoad r=io.poll();if(r==null)return;if(r.epoch()!=epoch)continue;String dim=dimensions.get(r.dir());if(dim==null)continue;GpsAtlasTile t=tiles.get(new GpsAtlasTileKey(dim,r.lod(),r.rx(),r.rz()));if(t!=null)t.load(r.data(),r.error());}}
    public boolean observe(String dim,int wx,int wz,int color,int y){
        int newDirty=0,cleanMask=0;
        if(keys[0]==null||keys[0].rx()!=(wx>>8)||keys[0].rz()!=(wz>>8)||!keys[0].dimension().equals(dim))
            for(int lod=0;lod<8;lod++)keys[lod]=GpsAtlasTileKey.at(dim,lod,wx,wz);
        for(int lod=0;lod<8;lod++){
            GpsAtlasTile t=tile(keys[lod],true);chain[lod]=t;
            if(t==null||!t.loaded||t.failed)return false;if(!t.dirty){newDirty++;cleanMask|=1<<lod;}
        }
        // Reserve every newly dirty ancestor before mutating any of them. All dirty data must fit the IO queue at shutdown.
        if(dirtyCount()+io.pendingWrites()+newDirty>GpsTileStore.MAX_WRITES)return false;
        GpsAtlasTile t=chain[0];
        int index=Math.floorMod(wz,256)*256+Math.floorMod(wx,256);
        t.set(index,color,y,GpsTileData.OBSERVED);
        for(int lod=1;lod<8;lod++){
            GpsAtlasTile child=chain[lod-1],parent=chain[lod];int cellX=Math.floorDiv(wx,1<<lod),cellZ=Math.floorDiv(wz,1<<lod);
            int cx=Math.floorMod(cellX*2,256),cz=Math.floorMod(cellZ*2,256),a=cz*256+cx;
            long value=GpsTerrainReducer.reduce(child.colors,child.heights,child.quality,a,a+1,a+256,a+257);
            int dst=Math.floorMod(cellZ,256)*256+Math.floorMod(cellX,256);
            parent.set(dst,GpsTerrainReducer.color(value),GpsTerrainReducer.height(value),GpsTerrainReducer.quality(value));
        }
        for(int lod=0;lod<8;lod++)if((cleanMask&(1<<lod))!=0&&chain[lod].dirty)dirty++;
        return true;
    }
    public void flush(int budget){int done=0;for(GpsAtlasTile t:tiles.values())if(t.dirty){if(done++>=budget)return;save(t);}}
    public boolean flushAll(){boolean accepted=true;for(GpsAtlasTile t:tiles.values())if(!save(t))accepted=false;return accepted;}
    public GpsAtlasResponsePacket response(String dim,GpsAtlasRequestPacket request){
        int lod=Math.min(7,Integer.numberOfTrailingZeros(request.step()));GpsAtlasTile t=tile(GpsAtlasTileKey.at(dim,lod,request.x(),request.z()));
        if(t==null||!t.loaded)return null;
        if(t.failed)return empty(dim,request,GpsMapRules.FAILED,0);
        int[] colors=new int[GpsAtlasRules.SAMPLES];short[] heights=new short[colors.length];byte[] quality=new byte[colors.length];
        for(int i=0;i<colors.length;i++){
            int x=Math.floorMod((request.x()+(i%GpsAtlasRules.GRID)*request.step())>>lod,256),z=Math.floorMod((request.z()+(i/GpsAtlasRules.GRID)*request.step())>>lod,256),p=z*256+x;
            if(request.step()==256){long reduced=GpsTerrainReducer.reduce(t.colors,t.heights,t.quality,p,p+1,p+256,p+257);colors[i]=GpsTerrainReducer.color(reduced);heights[i]=GpsTerrainReducer.height(reduced);quality[i]=(byte)GpsTerrainReducer.quality(reduced);}
            else{colors[i]=t.colors[p];heights[i]=t.heights[p];quality[i]=t.quality[p];}
        }
        long revision=GpsAtlasRules.revision(colors,heights,quality);
        if(request.knownRevision()!=0&&request.knownRevision()==revision)return empty(dim,request,GpsAtlasRules.UNCHANGED,revision);
        return new GpsAtlasResponsePacket(request.session(),dim,request.x(),request.z(),request.step(),GpsMapRules.OK,revision,colors,heights,quality);
    }
    public static GpsAtlasResponsePacket empty(String dim,GpsAtlasRequestPacket r,byte status,long revision){return new GpsAtlasResponsePacket(r.session(),dim,r.x(),r.z(),r.step(),status,revision,new int[0],new short[0],new byte[0]);}
    public int residentTiles(){return tiles.size();}public int dirtyTiles(){return dirtyCount();}
}
