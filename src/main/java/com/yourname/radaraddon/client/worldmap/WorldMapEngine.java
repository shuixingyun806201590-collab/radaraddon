package com.yourname.radaraddon.client.worldmap;

import com.yourname.radaraddon.gps.GpsTerrainReducer;
import com.yourname.radaraddon.gps.GpsMapRules;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jetbrains.annotations.Nullable;
import java.nio.file.Path;
import java.util.*;

/** Compatibility facade over bounded IO, loaded-column sampling, incremental LODs and view leases. */
public final class WorldMapEngine {
    public static final WorldMapEngine INSTANCE=new WorldMapEngine();
    private static final int MAX_TILES=128,MAX_VIEWS=8,MAX_RETIRED=256;
    // 64 recent pages keep 28 MiB of pixel data. Pressure never changes the hard admission limit.
    private static final int HOT_TILES=64;
    private static final long COLD_AFTER_MS=15_000L;
    private final LinkedHashMap<Long,WorldMapTile> tiles=new LinkedHashMap<>(128,.75f,true);
    private final LinkedHashMap<WorldMapView,WorldMapViewport> views=new LinkedHashMap<>();
    /** A map panel is not required to keep the local copy of the shared terrain up to date. */
    private final WorldMapView surveyView=new WorldMapView();
    private final WorldMapViewport survey=new WorldMapViewport();
    /** OBS-05: background survey slots alternate between the player and the recorded hulls (cursor over them). */
    private int surveySlot,surveyHull,downloadCursor,routeTurn;
    private final LinkedHashMap<Long,WorldMapViewport> recordingWindows=new LinkedHashMap<>(16,.75f,true);
    private final LinkedHashMap<Long,WorldMapOverview> overviews=new LinkedHashMap<>(16,.75f,true);
    private final LinkedHashSet<Long> pendingOverviews=new LinkedHashSet<>();
    private int overviewTurns;
    private List<Long> downloadedRoute=List.of();
    private Set<Long> routeSectors=Set.of();
    private long routeExpires;
    private long progressTick=-20;
    private String progress="";
    private final LinkedHashMap<Long,WorldMapFoldJob> folds=new LinkedHashMap<>();
    private final Set<Long> loading=new HashSet<>();
    private final LinkedHashMap<Long,Long> unavailable=new LinkedHashMap<>(),sampledChunks=new LinkedHashMap<>();
    private final Set<Long> diskChecked=new HashSet<>();
    private final ArrayDeque<WorldMapRetiredTile> retired=new ArrayDeque<>();
    private String worldKey="",dimKey="",warning="";private Path dir;
    private ClientLevel activeLevel;private long epoch,ticks,revision;
    private boolean suspended;
    private int sampled,scan,scanCenterX=Integer.MIN_VALUE,scanCenterZ,scanRadius,viewCursor,requestCursor,chunkX,chunkZ,column;private WorldMapTile sampling,foldSource;
    private com.yourname.radaraddon.gps.GpsMapSample deferredPreview;
    private GpsAtlasSample deferredShared;
    /** Legacy flags remain supported; active panel leases determine actual work priority. */
    public boolean mapOpen,hudPanel;
    private WorldMapEngine(){}

    public void tick(Minecraft mc) {
        if (!com.yourname.radaraddon.debug.AirCombatProbe.enabled()) { tickMap(mc); return; }
        long start=com.yourname.radaraddon.debug.AllocationMeter.start();
        try { tickMap(mc); }
        finally {
            com.yourname.radaraddon.debug.AirCombatProbe.mapBytes(
                    com.yourname.radaraddon.debug.AllocationMeter.delta(start));
        }
    }

    private void tickMap(Minecraft mc) {
        ticks++;drainRetired(2);
        if(mc.level==null&&activeLevel!=null)onLogout();
        if(mc.level==null||mc.player==null||!VsPhysics.isLiveLevel(mc.level))return;
        if("valkyrienskies".equals(mc.level.dimension().location().getNamespace()))return;
        // A local level cannot change save roots. Remote world keys can change in place.
        boolean sameLevel = !suspended && activeLevel == mc.level;
        String wk = sameLevel && mc.getSingleplayerServer() != null ? worldKey : worldId(mc);
        String dk = sameLevel ? dimKey : mc.level.dimension().location().toString();
        if(wk.isEmpty()){
            if(!suspended){suspended=true;revision++;}
            return;
        }
        if(suspended||activeLevel!=mc.level||!wk.equals(worldKey)||!dk.equals(dimKey)) {
            if(!suspended){suspended=true;revision++;}
            if(!retireCurrent())return;
            activeLevel=mc.level;worldKey=wk;dimKey=dk;dir=WorldMapDisk.dir(wk,dk);
            epoch=WorldMapDisk.beginSession(dir);suspended=false;revision++;
            WorldMapDh.onLogout();WorldMapPreview.onLogout();WorldMapSharedAtlas.onLogout();
        }
        boolean emergency=com.yourname.radaraddon.dhground.DhGroundMemoryGuard.emergency();
        boolean tight=emergency && com.yourname.radaraddon.world.TerrainPacing.recent(System.nanoTime())>0;
        WorldMapPreview.tick(mc,mc.level);WorldMapSharedAtlas.tick(mc,mc.level);drainLoads(tight?1:2);
        views.entrySet().removeIf(e->ticks-e.getValue().lastTick>12);
        if(retired.size()>=MAX_TILES){warning="正在保存先前世界的地图";return;}
        WorldMapViewport view=nextView();if(view!=null)prefetch(view,tight?3:6);
        long until=System.nanoTime()+(view==null?650_000:1_500_000);
        // Always retain a low-power survey of already loaded client chunks. The server's
        // shared atlas does not write this client's replay cache on its own.
        if(ticks%4==0||view!=null&&WorldMapSharedAtlas.unavailable())sampleLoaded(mc,view,until);
        boolean idle=view==null && !mapOpen && !hudPanel;
        boolean background=tight && idle;
        boolean reclaim=emergency && idle && (downloadedRoute.isEmpty() || ticks>=routeExpires)
                && WorldMapSurveyFocus.point(0)==null;
        // Leave queued tiles and folding cursors in place. Keep receiving, saving
        // and servicing visible panels, even during a sustained stream.
        boolean deferFold = background && (ticks & 3) != 0
                && com.yourname.radaraddon.world.TerrainPacing.streaming(System.nanoTime());
        mergeSurvey();drainShared(background?128:512);drainPreview(background?16:64);
        if (!deferFold) foldIncrementally(background?256:1024,System.nanoTime()+(background?250_000:600_000));
        // All seed surveys share these four slots per second, including the broad replay map.
        if(ticks%(background?10:5)==0){
            // This cursor advances only on request slots. Reusing the every-tick cursor
            // would serve the same panel forever when exactly five panels are open.
            boolean recordingSlot=(surveySlot++&1)==0;
            WorldMapViewport demand=recordingSlot?recordingView():null;
            if(demand==null)demand=viewAt(requestCursor++);
            if(demand==null){
                var center=mc.player.chunkPosition();
                surveyView.center(center.x*16.0+8,center.z*16.0+8);
                survey.update(surveyView,512,512,ticks);demand=survey;
                // Do not immediately refill cold pages with speculative disk reads.
                // Observations and real panels still request their tiles on demand.
                if(!reclaim)prefetch(demand,2);
            }
            requestShared(mc,demand);
            boolean broad=demand.recorded?sampleOverview(mc,demand):
                    (demand==survey||recordingSlot)&&continueOverview(mc);
            if(!broad)sampleDistant(mc,demand);
        }
        if(ticks%20==0)flushSome(2,true);
        if(reclaim && (ticks&3)==0)trimColdTile();
        hudPanel=false;
    }
    /** Called after a verified download, on its original client connection. */
    public boolean surveyRecording(Minecraft mc,String key,String dimension,List<Long> areas) {
        if(mc.level==null||!VsPhysics.isLiveLevel(mc.level)||key.isEmpty()||!key.equals(replayMapKey(mc))
                ||!dimension.equals(mc.level.dimension().location().toString())||areas.isEmpty())return false;
        if(activeLevel!=mc.level||!dimension.equals(dimKey)||suspended)return false;
        // Several consecutive segments may overlap. Prefer recent segments and retain at most 128 cells.
        var unique=new LinkedHashSet<Long>();
        for(long area:areas){unique.add(area);if(unique.size()>=128)break;}
        if(ticks<routeExpires)for(long area:downloadedRoute){if(unique.size()>=128)break;unique.add(area);}
        var next=List.copyOf(unique);
        if(!next.equals(downloadedRoute)){
            downloadedRoute=next;downloadCursor=0;
            Set<Long> sectors=new LinkedHashSet<>();
            for(long area:next){
                int sx=Math.floorDiv((int)(area>>32),4),sz=Math.floorDiv((int)area,4);
                sectors.add(((long)sx<<32)|(sz&0xffffffffL));
            }
            routeSectors=Set.copyOf(sectors);progressTick=-20;
        }
        routeExpires=ticks+3600;
        return true;
    }
    /** Client-thread status for the replay's verified route. Overlapping sectors each have their own progress. */
    public String surveyProgress() {
        if(downloadedRoute.isEmpty())return "";
        if(ticks-progressTick<20)return progress;
        Minecraft mc=Minecraft.getInstance();
        if(mc.player==null||mc.level!=activeLevel||suspended)return "";
        progressTick=ticks;
        double px=mc.player.getX(),pz=mc.player.getZ();
        int planned=0,covered=0;
        for(long key:routeSectors){
            WorldMapOverview map=overviews.get(key);
            if(map==null)map=new WorldMapOverview((int)(key>>32),(int)key);
            int half=WorldMapOverview.SIDE*WorldMapOverview.PATCH/2;
            if(GpsMapRules.inRange(px,pz,map.centerX-half,map.centerZ-half,WorldMapOverview.STEP)
                    &&GpsMapRules.inRange(px,pz,map.centerX+half-WorldMapOverview.PATCH,map.centerZ+half-WorldMapOverview.PATCH,WorldMapOverview.STEP)){
                planned+=WorldMapOverview.SIDE*WorldMapOverview.SIDE;
                covered+=map.covered.cardinality();
                continue;
            }
            for(int i=0;i<WorldMapOverview.SIDE*WorldMapOverview.SIDE;i++){
                long patch=map.patch(i);
                if(GpsMapRules.inRange(px,pz,(int)(patch>>32),(int)patch,WorldMapOverview.STEP)){
                    planned++;if(map.covered.get(i))covered++;
                }
            }
        }
        progress=planned==0?"战区在 64km 预览范围外":"战区预测 "+covered+"/"+planned+" 分区样片";
        if(planned>0&&planned<routeSectors.size()*WorldMapOverview.SIDE*WorldMapOverview.SIDE)progress+=" · 部分范围外";
        if(planned>0&&covered<planned)progress+=" · "+WorldMapPreview.status();
        return progress;
    }
    private WorldMapViewport recordingView() {
        if(!downloadedRoute.isEmpty()&&ticks>=routeExpires){downloadedRoute=List.of();routeSectors=Set.of();}
        double[] live=WorldMapSurveyFocus.point(surveyHull);
        if(live==null&&downloadedRoute.isEmpty())return null;
        long area;
        if(live!=null&&(downloadedRoute.isEmpty()||(routeTurn++&1)==0)) {
            area=WorldMapSurveyFocus.area(live[0],live[1]);surveyHull++;
        } else area=downloadedRoute.get(Math.floorMod(downloadCursor++,downloadedRoute.size()));
        WorldMapViewport window=recordingWindows.get(area);
        if(window==null){
            var view=new WorldMapView();
            view.center((int)(area>>32)*1024.0+512,(int)area*1024.0+512);
            view.pxPerBlock=.125;
            window=new WorldMapViewport();window.recorded=true;window.update(view,512,512,ticks);
            recordingWindows.put(area,window);limit(recordingWindows,128);
        }
        // One 4 km window per visited area. Alternating distant aircraft must not reset one cursor.
        prefetch(window,2);
        return window;
    }
    private WorldMapViewport nextView() {
        return viewAt(viewCursor++);
    }
    private WorldMapViewport viewAt(int cursor) {
        if(views.isEmpty())return null;int target=Math.floorMod(cursor,views.size()),i=0;
        for(WorldMapViewport view:views.values())if(i++==target)return view;return null;
    }
    public void noteView(WorldMapView view,int w,int h) {
        if(view==null||w<=0||h<=0||!Double.isFinite(view.camX)||!Double.isFinite(view.camZ)
                ||!Double.isFinite(view.pxPerBlock)||view.pxPerBlock<=0)return;
        WorldMapViewport demand=views.get(view);
        if(demand==null) {
            if(views.size()>=MAX_VIEWS)views.remove(views.keySet().iterator().next());
            demand=new WorldMapViewport();views.put(view,demand);
        }
        demand.update(view,Math.min(w,8192),Math.min(h,8192),ticks);
    }
    private void prefetch(WorldMapViewport view,int budget) {
        for(int i=0;i<budget;i++) {
            int serial=view.cursor++,phase=Math.floorMod(serial,3);
            int lod=Mth.clamp(view.lod+(phase==0?1:phase==1?0:-1),0,7),span=WorldMapCoords.span(lod);
            int minX=Math.floorDiv(Mth.floor(view.left),span),minZ=Math.floorDiv(Mth.floor(view.top),span);
            int nx=Math.min(9,Math.max(1,Math.floorDiv(Mth.floor(view.right),span)-minX+1));
            int nz=Math.min(9,Math.max(1,Math.floorDiv(Mth.floor(view.bottom),span)-minZ+1));
            int slot=Math.floorMod(serial/3,nx*nz);requestTile(lod,minX+slot%nx,minZ+slot/nx);
        }
    }
    private void requestTile(int lod,int rx,int rz) {
        if(dir==null)return;long key=WorldMapCoords.key(lod,rx,rz);
        if(loading.contains(key))return;
        Long retry=unavailable.get(key);if(retry!=null&&retry>ticks)return;
        if(diskChecked.contains(key))return;
        if(WorldMapDisk.requestLoad(dir,lod,rx,rz,epoch))loading.add(key);
    }
    private void drainLoads(int max) {
        for(int n=0;n<max;n++) {
            WorldMapLoadResult result=WorldMapDisk.pollLoad();if(result==null)break;
            if(result.epoch()!=epoch||dir==null||!dir.equals(result.dir()))continue;
            long key=WorldMapCoords.key(result.lod(),result.rx(),result.rz());loading.remove(key);
            if(result.data()==null) {
                unavailable.put(key,ticks+1200);limit(unavailable,512);
                if(!result.error().isEmpty())warning="部分地图缓存读取失败，原文件已保留";
                continue;
            }
            WorldMapTile tile=tiles.get(key);
            if(tile==null) {
                if(tiles.size()>=MAX_TILES&&!evictOne())continue;
                tile=WorldMapTile.fromData(result.data());tiles.put(key,tile);
            } else tile.applyLoaded(result.data());
            diskChecked.add(key);tile.touch();revision++;dirty(tile,0,0,256,256);
        }
    }
    @Nullable public WorldMapTile getOrCreate(int lod,int rx,int rz) {
        if(!visibleWorld())return null;
        if(lod<0||lod>7)throw new IllegalArgumentException("GPS LOD out of range");
        long key=WorldMapCoords.key(lod,rx,rz);WorldMapTile tile=tiles.get(key);
        if(tile!=null){requestTile(lod,rx,rz);tile.touch();return tile;}
        requestTile(lod,rx,rz);
        if(tiles.size()>=MAX_TILES&&!evictOne())return null;
        tile=new WorldMapTile(lod,rx,rz);tiles.put(key,tile);return tile;
    }
    @Nullable public WorldMapTile peekResident(int lod,int rx,int rz) {
        if(!visibleWorld())return null;
        WorldMapTile tile=tiles.get(WorldMapCoords.key(lod,rx,rz));if(tile!=null)tile.touch();return tile;
    }
    @Nullable public WorldMapTile getIfPresent(int lod,int rx,int rz){return peekResident(lod,rx,rz);}
    private void sampleLoaded(Minecraft mc,WorldMapViewport view,long until) {
        ClientLevel level=mc.level;
        if(sampling==null) {
            int radius=Mth.clamp(mc.options.renderDistance().get(),2,24);
            int midX=mc.player.chunkPosition().x,midZ=mc.player.chunkPosition().z;
            if(view!=null){midX=Mth.floor((view.left+view.right)*.5)>>4;midZ=Mth.floor((view.top+view.bottom)*.5)>>4;radius=16;}
            if(midX!=scanCenterX||midZ!=scanCenterZ||radius!=scanRadius){
                scan=0;scanCenterX=midX;scanCenterZ=midZ;scanRadius=radius;
            }
            int width=radius*2+1;
            for(int attempt=0;attempt<16&&System.nanoTime()<until;attempt++) {
                int at=Math.floorMod(scan++,width*width);
                int cx=midX+WorldMapViewport.centred(at%width,width)-radius;
                int cz=midZ+WorldMapViewport.centred(at/width,width)-radius;
                long ck=((long)cx<<32)^(cz&0xffffffffL);Long last=sampledChunks.get(ck);
                if(last!=null&&ticks-last<400)continue;
                LevelChunk chunk=level.getChunkSource().getChunkNow(cx,cz);if(chunk==null||chunk.isEmpty())continue;
                sampling=getOrCreate(0,Math.floorDiv(cx,16),Math.floorDiv(cz,16));if(sampling==null)return;
                chunkX=cx;chunkZ=cz;column=0;break;
            }
        }
        if(sampling==null)return;
        LevelChunk chunk=level.getChunkSource().getChunkNow(chunkX,chunkZ);
        if(chunk==null||chunk.isEmpty()){sampling=null;return;}
        int start=column;long before=sampling.revision();column=WorldMapSampler.sampleRange(level,chunk,sampling,column,64,until);
        if(column>start&&sampling.revision()!=before) {
            int row=start>>4,last=(column-1)>>4;
            dirty(sampling,Math.floorMod(chunkX,16)*16,Math.floorMod(chunkZ,16)*16+row,16,last-row+1);revision++;
        }
        if(column>=256) {
            sampling.markChunkFilled(Math.floorMod(chunkX,16),Math.floorMod(chunkZ,16));
            sampledChunks.put(((long)chunkX<<32)^(chunkZ&0xffffffffL),ticks);limit(sampledChunks,4096);sampled++;sampling=null;
        }
    }
    private void dirty(WorldMapTile tile,int x,int z,int w,int h) {
        if(tile.lod>=7)return;
        WorldMapFoldJob added=new WorldMapFoldJob(tile.key(),x,z,w,h),old=folds.get(tile.key());
        if(old!=null)old.merge(added);else folds.put(tile.key(),added);
    }
    private void foldIncrementally(int cells,long until) {
        while(cells>0&&!folds.isEmpty()&&System.nanoTime()<until) {
            Iterator<WorldMapFoldJob> iterator=folds.values().iterator();WorldMapFoldJob job=iterator.next();iterator.remove();
            WorldMapTile child=tiles.get(job.key);if(child==null)continue;
            WorldMapTile parent;
            foldSource=child;try{parent=getOrCreate(child.lod+1,Math.floorDiv(child.rx,2),Math.floorDiv(child.rz,2));}finally{foldSource=null;}
            if(parent==null){folds.put(job.key,job);return;}
            int ox=(child.rx&1)*128,oz=(child.rz&1)*128,z=job.z0,begin=z;boolean changed=false;
            int rowCells=(job.x1-job.x0)/2;
            if(cells<rowCells){folds.put(job.key,job);return;}
            for(;z<job.z1&&cells>=rowCells&&System.nanoTime()<until;z+=2) {
                for(int x=job.x0;x<job.x1;x+=2) {
                    int a=z*256+x;long reduced=GpsTerrainReducer.reduce(child.argb,child.height,child.quality,a,a+1,a+256,a+257);
                    int destination=(oz+(z>>1))*256+ox+(x>>1),quality=GpsTerrainReducer.quality(reduced);
                    // A partly loaded child must not replace stronger terrain already cached at this LOD.
                    if(quality>0&&quality>=(parent.quality[destination]&255))
                        changed|=parent.setReduced(destination,GpsTerrainReducer.color(reduced),GpsTerrainReducer.height(reduced),quality);
                    cells--;
                }
            }
            if(changed){revision++;dirty(parent,ox+(job.x0>>1),oz+(begin>>1),(job.x1-job.x0)>>1,(z-begin)>>1);}
            if(z<job.z1){job.z0=z;folds.put(job.key,job);}
        }
    }
    private boolean sampleOverview(Minecraft mc,WorldMapViewport view) {
        int cx=Mth.floor((view.left+view.right)*.5),cz=Mth.floor((view.top+view.bottom)*.5);
        int sx=Math.floorDiv(cx,WorldMapOverview.SECTOR),sz=Math.floorDiv(cz,WorldMapOverview.SECTOR);
        long key=((long)sx<<32)|(sz&0xffffffffL);
        WorldMapOverview current=overviews.computeIfAbsent(key,ignored->new WorldMapOverview(sx,sz));
        limit(overviews,256);
        if(current.complete())return continueOverview(mc);
        pendingOverviews.add(key);
        if(pendingOverviews.size()>256){var oldest=pendingOverviews.iterator();oldest.next();oldest.remove();}
        current.expires=ticks+3600;
        if(WorldMapPreview.unavailable())return false;
        double px=mc.player.getX(),pz=mc.player.getZ();
        int turn=overviewTurns++&3;
        int x=GpsMapRules.origin(cx,WorldMapOverview.STEP),z=GpsMapRules.origin(cz,WorldMapOverview.STEP);
        // A short clip first needs its own aircraft's footprint. A fast moving hull can use
        // this priority slot without continually restarting the surrounding sector's ring.
        if((turn==0||current.covered.isEmpty())&&GpsMapRules.inRange(px,pz,x,z,WorldMapOverview.STEP)
                &&!patchKnown(WorldMapOverview.LOD,x,z)){
            if(!overviewDiskReady(x,z))return true;
            WorldMapPreview.request(mc,mc.level,x,z,WorldMapOverview.STEP);
            return !WorldMapPreview.unavailable();
        }
        if(turn==3&&pendingOverviews.size()>1&&continueOverview(mc))return true;
        return surveyOverview(mc,current,px,pz);
    }
    /** Only sectors opened by a real recording/download enter this queue. Honor slow replies after a clip ends. */
    private boolean continueOverview(Minecraft mc) {
        if(WorldMapPreview.unavailable())return false;
        for(int i=0,n=Math.min(4,pendingOverviews.size());i<n;i++){
            Iterator<Long> iterator=pendingOverviews.iterator();
            long key=iterator.next();iterator.remove();
            WorldMapOverview map=overviews.get(key);
            if(map==null||map.complete()||ticks>=map.expires)continue;
            pendingOverviews.add(key);
            if(surveyOverview(mc,map,mc.player.getX(),mc.player.getZ()))return true;
        }
        return false;
    }
    private boolean surveyOverview(Minecraft mc,WorldMapOverview map,double px,double pz) {
        for(int i=0;i<16;i++){
            long patch=map.patch(map.cursor);
            int x=(int)(patch>>32),z=(int)patch;
            if(!map.covered.get(map.cursor)&&GpsMapRules.inRange(px,pz,x,z,WorldMapOverview.STEP)){
                if(!patchKnown(WorldMapOverview.LOD,x,z)){
                    if(!overviewDiskReady(x,z))return true;
                    // Keep this cell until materialised in the atlas. PENDING or BUSY is not coverage.
                    WorldMapPreview.request(mc,mc.level,x,z,WorldMapOverview.STEP);
                    return !WorldMapPreview.unavailable();
                }
                map.covered.set(map.cursor);
                map.expires=ticks+3600;
                int sx=Math.floorDiv(map.centerX,WorldMapOverview.SECTOR),sz=Math.floorDiv(map.centerZ,WorldMapOverview.SECTOR);
                if(routeSectors.contains(((long)sx<<32)|(sz&0xffffffffL)))routeExpires=ticks+3600;
            }
            map.advance();
            if(map.complete())return false;
        }
        return false;
    }
    private boolean patchKnown(int lod,int x,int z) {
        WorldMapTile tile=peekResident(lod,WorldMapCoords.tile(x,lod),WorldMapCoords.tile(z,lod));
        long empty=WorldMapPreview.emptySamples(x,z,1<<lod);
        if(tile==null)return empty==-1L;
        int px=WorldMapCoords.pixel(x,lod),pz=WorldMapCoords.pixel(z,lod);
        for(int row=0;row<8;row++)for(int col=0;col<8;col++)
            if(tile.quality[(pz+row)*256+px+col]<2&&(empty&(1L<<(row*8+col)))==0)return false;
        return true;
    }
    private boolean overviewDiskReady(int x,int z) {
        int lod=WorldMapOverview.LOD,rx=WorldMapCoords.tile(x,lod),rz=WorldMapCoords.tile(z,lod);
        long key=WorldMapCoords.key(lod,rx,rz);
        if(diskChecked.contains(key)||unavailable.getOrDefault(key,0L)>ticks)return true;
        requestTile(lod,rx,rz);return false;
    }
    private void sampleDistant(Minecraft mc,WorldMapViewport view) {
        // Coarse first, then refine. A continent preview never manufactures full-resolution L0 tiles.
        int lod=view.recorded&&view.seedPass==0?7:Mth.clamp(Math.max(3,view.lod)+(view.seedPass==0?2:0),0,7);
        int step=1<<lod,patch=step*8;
        int x0=Math.floorDiv(Mth.floor(view.left),patch),z0=Math.floorDiv(Mth.floor(view.top),patch);
        int nx=Math.max(1,Math.floorDiv(Mth.floor(view.right),patch)-x0+1);
        int nz=Math.max(1,Math.floorDiv(Mth.floor(view.bottom),patch)-z0+1);
        if(view.farCursor>=nx*nz){
            if(view.seedPass==0){view.seedPass=1;view.farCursor=0;}
            else if(view.finishedAt==0)view.finishedAt=ticks;
            else if(ticks-view.finishedAt>400){view.farCursor=view.seedPass=0;view.finishedAt=0;}
            return;
        }
        int at=view.farCursor,wx=(x0+WorldMapViewport.centred(at%nx,nx))*patch,wz=(z0+WorldMapViewport.centred(at/nx,nz))*patch;
        if(Math.abs((long)wx)>30_000_000||Math.abs((long)wz)>30_000_000){view.farCursor++;return;}
        if(view.recorded){
            var playerChunk=mc.player.chunkPosition();
            if(!com.yourname.radaraddon.gps.GpsMapRules.inRange(playerChunk.x*16.0+8,playerChunk.z*16.0+8,wx,wz,step)){
                view.farCursor++;return;
            }
        }
        if(patchKnown(lod,wx,wz)){view.farCursor++;view.dhCursor=0;return;}
        if(WorldMapPreview.request(mc,mc.level,wx,wz,step)){view.dhCursor=0;return;}
        if(WorldMapPreview.unavailable()) {
            int dx=wx+(view.dhCursor%8)*step,dz=wz+(view.dhCursor/8)*step;
            int[] dh=WorldMapDh.column(mc.level,dx,dz);
            if(dh!=null)applyDistant(dx,dz,step,dh[0],dh[1],3);
            if(!WorldMapDh.budgetSkip()&&++view.dhCursor>=64){view.dhCursor=0;view.farCursor++;}
        }
    }
    private final java.util.ArrayDeque<net.minecraft.nbt.CompoundTag> surveyInbox=new java.util.ArrayDeque<>();
    public void surveyTile(net.minecraft.nbt.CompoundTag tag){
        if(activeLevel!=null && activeLevel==Minecraft.getInstance().level && surveyInbox.size()<512)surveyInbox.addLast(tag);
    }
    private void mergeSurvey(){
        for(int n=0;n<12 && !surveyInbox.isEmpty();n++){
            var tag=surveyInbox.peekFirst();
            int cx=tag.getInt("cx"),cz=tag.getInt("cz");
            var tile=getOrCreate(0,cx>>4,cz>>4);
            if(tile==null)return;
            surveyInbox.removeFirst();
            int[] data=tag.getIntArray("surface");
            if(data.length!=512)continue;
            int ox=(cx&15)*16,oz=(cz&15)*16;
            long before=tile.revision();
            for(int i=0;i<256;i++)if(data[i]!=0)tile.setPixel(ox+(i&15),oz+(i>>4),data[i],data[i+256]);
            if(before!=tile.revision()){dirty(tile,ox,oz,16,16);revision++;sampled++;}
        }
    }
    private void drainPreview(int budget) {
        for(int i=0;i<budget;i++) {
            var point=deferredPreview!=null?deferredPreview:WorldMapPreview.poll();if(point==null)return;
            if(point.argb()==0){deferredPreview=null;continue;}
            if(!applyDistant(point.wx(),point.wz(),point.step(),point.argb(),point.y(),2)){deferredPreview=point;return;}
            deferredPreview=null;
        }
    }
    private void requestShared(Minecraft mc,WorldMapViewport view) {
        if(WorldMapSharedAtlas.unavailable())return;
        // Common terrain is requested in 32x32 patches: coarse coverage first, then
        // the visible resolution. Traversal covers the entire view, including wide panels.
        int lod=Math.min(7,view.lod+(view.sharedPass==0?3:0)),step=1<<lod,patch=32*step;
        int x0=Math.floorDiv(Mth.floor(view.left),patch),z0=Math.floorDiv(Mth.floor(view.top),patch);
        int nx=Math.max(1,Math.floorDiv(Mth.floor(view.right),patch)-x0+1);
        int nz=Math.max(1,Math.floorDiv(Mth.floor(view.bottom),patch)-z0+1);
        long count=(long)nx*nz;
        if(view.sharedCursor>=count){
            if(view.sharedPass==0){view.sharedPass=1;view.sharedCursor=0;}
            else if(view.sharedFinishedAt==0)view.sharedFinishedAt=ticks;
            else if(ticks-view.sharedFinishedAt>=100){view.sharedCursor=view.sharedPass=0;view.sharedFinishedAt=0;}
            return;
        }
        int at=view.sharedCursor;
        long x=(long)(x0+WorldMapViewport.centred(at%nx,nx))*patch,z=(long)(z0+WorldMapViewport.centred(at/nx,nz))*patch;
        if(x< -30_000_000||z< -30_000_000||x+patch>30_000_000||z+patch>30_000_000){view.sharedCursor++;return;}
        if(WorldMapSharedAtlas.request(mc,mc.level,(int)x,(int)z,step))view.sharedCursor++;
    }
    private void drainShared(int budget) {
        for(int i=0;i<budget;i++){
            GpsAtlasSample point=deferredShared!=null?deferredShared:WorldMapSharedAtlas.poll();if(point==null)return;
            if(!applyDistant(point.wx(),point.wz(),point.step(),point.argb(),point.y(),point.quality())){deferredShared=point;return;}
            deferredShared=null;
        }
    }
    private boolean applyDistant(int wx,int wz,int step,int argb,int y,int quality) {
        int lod=Math.max(0,Math.min(7,Integer.numberOfTrailingZeros(Integer.highestOneBit(Math.max(1,step)))));
        WorldMapTile tile=getOrCreate(lod,WorldMapCoords.tile(wx,lod),WorldMapCoords.tile(wz,lod));if(tile==null)return false;
        int x=WorldMapCoords.pixel(wx,lod),z=WorldMapCoords.pixel(wz,lod);
        if(tile.setSample(z*256+x,argb,y,quality)){dirty(tile,x,z,1,1);revision++;sampled++;}
        return true;
    }
    void applyFarStamp(int wx,int wz,int step,int argb,int y){applyDistant(wx,wz,step,argb,y,3);}
    public int colorAt(int wx,int wz) {
        for(int lod=0;lod<=7;lod++) {
            WorldMapTile t=peekResident(lod,WorldMapCoords.tile(wx,lod),WorldMapCoords.tile(wz,lod));if(t==null)continue;
            int i=WorldMapCoords.pixel(wz,lod)*256+WorldMapCoords.pixel(wx,lod);if(t.quality[i]>0)return t.argb[i];
        }return 0;
    }
    private long heightSample(int wx,int wz) {
        for(int lod=0;lod<=7;lod++) {
            WorldMapTile t=peekResident(lod,WorldMapCoords.tile(wx,lod),WorldMapCoords.tile(wz,lod));if(t==null)continue;
            int i=WorldMapCoords.pixel(wz,lod)*256+WorldMapCoords.pixel(wx,lod);
            if(t.quality[i]>0&&t.height[i]!=Short.MIN_VALUE)return ((long)(t.quality[i]&255)<<32)|(t.height[i]&0xffffffffL);
        }return 0;
    }
    public int heightAt(int wx,int wz){long h=heightSample(wx,wz);return h==0?64:(int)h;}
    public boolean heightKnownAt(int wx,int wz){return heightSample(wx,wz)!=0;}
    public int qualityAt(int wx,int wz){return (int)(heightSample(wx,wz)>>>32);}
    private boolean visibleWorld(){return !suspended&&activeLevel!=null&&activeLevel==Minecraft.getInstance().level;}
    public int sampledThisSession(){return visibleWorld()?sampled:0;}
    public int residentTiles(){return visibleWorld()?tiles.size():0;}
    public long revision(){return visibleWorld()?revision:~revision;}
    public void reportFailure(){warning="地图更新出错，已保留缓存；请查看日志";}
    public String status(){
        if(!warning.isEmpty())return warning;
        String diskFailure=WorldMapDisk.failure();if(!diskFailure.isEmpty())return diskFailure;
        return !retired.isEmpty()?"正在保存地图 · "+retired.size():WorldMapSharedAtlas.status()+" · "+WorldMapPreview.status();
    }
    public void flush(){flushSome(4,false);}
    private void flushSome(int count, boolean periodic) {
        if(dir==null)return;
        for(WorldMapTile tile:tiles.values())if(tile.isDiskDirty()) {
            if(periodic&&!tile.checkpointDue())continue;
            if(!WorldMapDisk.trySave(dir,tile))return;if(--count==0)return;
        }
    }
    private boolean evictOne() {
        Iterator<Map.Entry<Long,WorldMapTile>> it=tiles.entrySet().iterator();
        while(it.hasNext()) {
            var item=it.next();WorldMapTile tile=item.getValue();if(tile==sampling||tile==foldSource)continue;
            if(tile.isDiskDirty()&&(dir==null||!WorldMapDisk.trySave(dir,tile)))continue;
            tile.closeGpu();it.remove();folds.remove(item.getKey());diskChecked.remove(item.getKey());revision++;return true;
        }return false;
    }
    /** Client tick end, outside map drawing. Release at most one clean texture and never enqueue a save here. */
    private void trimColdTile() {
        int candidates=tiles.size()-HOT_TILES;
        if(candidates<=0)return;
        long now=System.currentTimeMillis();
        var it=tiles.entrySet().iterator();
        // Access-ordered map. Even when the oldest pages are pinned, protect the entire hot tail.
        while(candidates-->0 && it.hasNext()) {
            var entry=it.next();
            WorldMapTile tile=entry.getValue();
            Long key=entry.getKey();
            if(tile==sampling || tile==foldSource || tile.isDiskDirty() || now-tile.lastUseMs()<COLD_AFTER_MS
                    || loading.contains(key) || folds.containsKey(key))continue;
            tile.closeGpu();
            it.remove();
            diskChecked.remove(key);
            // A previously missing file may have been saved since the negative lookup.
            if(tile.hasContent())unavailable.remove(key);
            revision++;
            return;
        }
    }
    private void drainRetired(int budget) {
        while(budget-->0&&!retired.isEmpty()) {
            WorldMapRetiredTile first=retired.peek();if(!WorldMapDisk.trySave(first.directory(),first.tile()))return;retired.remove();
        }
    }
    private boolean retireCurrent() {
        long dirty=tiles.values().stream().filter(WorldMapTile::isDiskDirty).count();
        if(retired.size()+dirty>MAX_RETIRED){warning="地图保存积压，等待磁盘恢复";return false;}
        for(WorldMapTile tile:tiles.values()) {
            tile.closeGpu();if(tile.isDiskDirty()&&dir!=null)retired.add(new WorldMapRetiredTile(dir,tile));
        }
        surveyInbox.clear();tiles.clear();folds.clear();loading.clear();diskChecked.clear();unavailable.clear();sampledChunks.clear();views.clear();
        survey.initialized=false;
        recordingWindows.clear();overviews.clear();pendingOverviews.clear();overviewTurns=0;
        downloadedRoute=List.of();routeSectors=Set.of();progressTick=-20;
        downloadCursor=surveyHull=routeTurn=0;
        sampling=null;deferredPreview=null;deferredShared=null;scan=0;scanCenterX=Integer.MIN_VALUE;sampled=0;warning="";revision++;return true;
    }
    public void onLogout() {
        if(!suspended){suspended=true;revision++;}
        if(!retireCurrent())return;
        activeLevel=null;worldKey=dimKey="";dir=null;mapOpen=hudPanel=false;
        epoch=WorldMapDisk.beginSession(null);WorldMapDh.onLogout();WorldMapPreview.onLogout();WorldMapSharedAtlas.onLogout();drainRetired(2);
    }
    /** Only called when the application is closing; ordinary world changes never wait for disk. */
    public boolean finishSaving(long millis) {
        long deadline=System.nanoTime()+Math.max(0,Math.min(5000,millis))*1_000_000L;
        while(!retired.isEmpty()&&System.nanoTime()<deadline){
            int before=retired.size();drainRetired(8);
            if(retired.size()==before)WorldMapDisk.awaitWriteSlot(Math.min(50,Math.max(1,(deadline-System.nanoTime())/1_000_000)));
        }
        if(dir!=null)for(WorldMapTile tile:tiles.values())while(tile.isDiskDirty()&&System.nanoTime()<deadline){
            if(WorldMapDisk.trySave(dir,tile))break;
            WorldMapDisk.awaitWriteSlot(Math.min(50,Math.max(1,(deadline-System.nanoTime())/1_000_000)));
        }
        boolean saved=WorldMapDisk.awaitWrites(Math.max(0,(deadline-System.nanoTime())/1_000_000));
        return saved&&retired.isEmpty()&&tiles.values().stream().noneMatch(WorldMapTile::isDiskDirty);
    }
    private static void limit(Map<?,?> map,int max){while(map.size()>max){var it=map.keySet().iterator();it.next();it.remove();}}
    public static String replayMapKey(Minecraft mc) {
        String identity=mc.getSingleplayerServer()==null?GpsClientWorldKey.get(mc):worldId(mc);
        if(identity.isBlank()||identity.equals("session"))return "";
        String key=WorldMapDisk.safe(identity);
        return key.getBytes(java.nio.charset.StandardCharsets.UTF_8).length<=256 ? key : "";
    }
    static String worldId(Minecraft mc) {
        if(mc.getSingleplayerServer()!=null) {
            return com.yourname.radaraddon.gps.GpsWorldProfile.singleplayer(
                    mc.getSingleplayerServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT));
        }
        String remote=GpsClientWorldKey.get(mc);
        if(!remote.isEmpty())return remote;
        // A negotiated peer sends its save ID on login. No writes to the previous
        // address bucket in the few ticks before that message reaches this client.
        if(GpsClientWorldKey.waiting(mc))return "";
        if(mc.getCurrentServer()!=null&&mc.getCurrentServer().ip!=null&&!mc.getCurrentServer().ip.isBlank())
            return mc.getCurrentServer().ip;
        return "session";
    }
}
