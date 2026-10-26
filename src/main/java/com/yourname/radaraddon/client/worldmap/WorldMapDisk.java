package com.yourname.radaraddon.client.worldmap;

import com.yourname.radaraddon.gps.GpsTileLoad;
import com.yourname.radaraddon.gps.GpsTileStore;
import net.minecraft.client.Minecraft;
import java.nio.file.Path;

/** Read-only request/copy boundary. No client-tick filesystem calls or compression. */
final class WorldMapDisk {
    private static final GpsTileStore IO=new GpsTileStore();
    private WorldMapDisk(){}
    static Path dir(String worldKey,String dimKey){return Minecraft.getInstance().gameDirectory.toPath().resolve("radaraddon/worldmap").resolve(safe(worldKey)).resolve(safe(dimKey)).toAbsolutePath().normalize();}
    static Path file(Path dir,int lod,int rx,int rz){return dir.resolve("l"+lod+"_"+rx+"_"+rz+".bin");}
    static long beginSession(Path dir){return IO.beginSession(dir);}
    static boolean requestLoad(Path dir,int lod,int rx,int rz,long epoch){return IO.request(dir,lod,rx,rz,epoch);}
    static WorldMapLoadResult pollLoad(){GpsTileLoad r=IO.poll();return r==null?null:new WorldMapLoadResult(r.dir(),r.epoch(),r.lod(),r.rx(),r.rz(),r.data(),r.error());}
    static boolean trySave(Path dir,WorldMapTile tile){
        if(dir==null)return false;Path f=file(dir,tile.lod,tile.rx,tile.rz);
        if(!IO.canSave(f))return false;
        WorldMapSaveJob job=new WorldMapSaveJob(f,tile.snapshot());
        if(!IO.save(job.file(),job.data()))return false;
        tile.clearDiskDirty();return true;
    }
    static int pendingWrites(){return IO.pendingWrites();}
    static int pendingReads(){return IO.pendingReads();}
    static boolean awaitWriteSlot(long millis){return IO.awaitWriteSlot(millis);}
    static boolean awaitWrites(long millis){return IO.awaitWrites(millis);}
    static String status(){return IO.status();}
    static String failure(){return IO.failure();}
    static String safe(String value){StringBuilder out=new StringBuilder();for(int i=0;i<value.length();i++){char c=value.charAt(i);out.append(Character.isLetterOrDigit(c)||c=='_'||c=='-'?c:'_');}return out.isEmpty()?"world":out.toString();}
}
