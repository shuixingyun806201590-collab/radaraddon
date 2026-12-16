package com.yourname.radaraddon.client.worldmap;

import java.util.IdentityHashMap;
import java.util.Map;
import com.yourname.radaraddon.RadarAddonMod;
import java.util.concurrent.CompletableFuture;
import net.minecraft.resources.ResourceLocation;

/** Short-lived tactical textures owned by a single radio screen. Never replace a GPS tile's base texture. */
public final class RadioTerrain implements AutoCloseable {
    private final Map<WorldMapTile,RadioSurface> cache=new IdentityHashMap<>();
    private int pending,submitted;
    private long frame;
    private boolean reported;
    boolean tactical,grid;
    public void mode(boolean tactical,boolean grid){this.tactical=tactical;this.grid=grid;}
    void begin(){
        submitted=0;frame++;
        var it=cache.entrySet().iterator();
        while(it.hasNext()){
            var e=it.next();var surface=e.getValue();
            if(frame-surface.used>2 && (surface.result==null || surface.result.isDone())){
                if(surface.result!=null)pending--;
                it.remove();surface.close();
            }
        }
        // Finish even if the camera has just moved. Never block drawing on a worker.
        for(var e:cache.entrySet()){
            var a=e.getValue();
            if(a.result==null || !a.result.isDone())continue;
            if(!a.result.isCompletedExceptionally() && !WorldMapTile.uploadAllowed())break;
            var job=a.result;a.result=null;pending--;
            if(job.isCompletedExceptionally()){
                WorldMapEngine.INSTANCE.reportFailure();
                if(!reported){
                    reported=true;
                    job.exceptionally(failure->{
                        RadarAddonMod.LOGGER.warn("[GPS] Radio relief unavailable, retaining the base map",failure);
                        return null;
                    });
                }
                continue;
            }
            a.upload(job.getNow(null),RadioRelief.side(e.getKey().lod));
        }
    }
    ResourceLocation texture(WorldMapTile tile){
        tile.touch();
        var a=cache.get(tile);
        if(a==null){
            if(cache.size()>=96)return null;
            a=new RadioSurface();cache.put(tile,a);
        }
        a.used=frame;
        if(a.result==null && a.revision!=tile.revision() && pending<3 && submitted<2
            && (a.id==null || frame-a.started>=12)){
            var copy=tile.snapshot();
            a.started=frame;a.revision=tile.revision();
            a.result=CompletableFuture.supplyAsync(()->RadioRelief.paint(copy),net.minecraft.Util.backgroundExecutor());
            pending++;submitted++;
        }
        return a.id==null && a.result==null && a.revision==tile.revision()?tile.ensureGpu():a.id;
    }
    @Override public void close(){
        cache.values().forEach(RadioSurface::close);
        cache.clear();pending=0;
    }
}
