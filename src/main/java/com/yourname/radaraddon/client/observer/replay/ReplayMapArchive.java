package com.yourname.radaraddon.client.observer.replay;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import com.yourname.radaraddon.gps.GpsTileData;

/** Read-only, bounded access to the existing GPS cache, usable after disconnecting from a world. */
public final class ReplayMapArchive {
    public static final int SIDE = 513, MAX_TILES = 64, MAX_LOOKUPS = 256;
    private static final int TILE = 256;
    private ReplayMapArchive() {}

    public static String segment(String value) {
        StringBuilder out = new StringBuilder();
        for (int i=0;i<value.length();i++) { char c=value.charAt(i); out.append(Character.isLetterOrDigit(c)||c=='_'||c=='-'?c:'_'); }
        return out.isEmpty()?"world":out.toString();
    }
    private static Path root(Path game) { return game.resolve("radaraddon/worldmap").toAbsolutePath().normalize(); }
    private static boolean validKey(String key) { return key!=null&&!key.isEmpty()&&key.length()<=256&&key.matches("[\\p{L}\\p{N}_-]+"); }
    private static Path findDirectory(Path game,String key,String dimension) throws IOException {
        if(!validKey(key)||dimension==null||!dimension.matches("[a-z0-9_.-]+:[a-z0-9/._-]+"))return null;
        Path root=root(game), world=root.resolve(key), dir=world.resolve(com.yourname.radaraddon.gps.GpsWorldProfile.dimension(dimension));
        if(!Files.isDirectory(root,LinkOption.NOFOLLOW_LINKS)||!Files.isDirectory(world,LinkOption.NOFOLLOW_LINKS)
                ||!Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS)||Files.isSymbolicLink(world)||Files.isSymbolicLink(dir)
                ||!dir.toRealPath().startsWith(root.toRealPath()))return null;
        return dir;
    }
    public static boolean hasMap(Path game,String key,String dimension) throws IOException {
        return findDirectory(game,key,dimension)!=null;
    }
    public static ReplayMapPatch load(Path game,String key,String dimension,double cx,double cz,double span) throws IOException {
        return load(game,key,dimension,cx,cz,span,new ReplayMapCache());
    }
    public static ReplayMapPatch load(Path game,String key,String dimension,double cx,double cz,double span,ReplayMapCache decoded) throws IOException {
        if(!Double.isFinite(cx)||!Double.isFinite(cz)||!Double.isFinite(span)||Math.abs(cx)>30_000_000||Math.abs(cz)>30_000_000
                ||span<256||span>32768)throw new IOException("地图视野无效");
        return load(game,key,dimension,cx,cz,span,decoded,SIDE-1);
    }
    /** The screen uses 2048 pixels for its persistent wide view; small/offline callers keep 512. */
    public static ReplayMapPatch load(Path game,String key,String dimension,double cx,double cz,double span,ReplayMapCache decoded,int pixels) throws IOException {
        return load(game,key,dimension,cx,cz,span,decoded,pixels,false);
    }
    /** Local detail preserves individually known heights; unknown heights remain explicit. */
    public static ReplayMapPatch load(Path game,String key,String dimension,double cx,double cz,double span,ReplayMapCache decoded,int pixels,boolean localHeights) throws IOException {
        if(!Double.isFinite(cx)||!Double.isFinite(cz)||!Double.isFinite(span)||Math.abs(cx)>30_000_000||Math.abs(cz)>30_000_000
                ||span<256||span>32768||(pixels!=512&&pixels!=1024&&pixels!=2048))throw new IOException("地图视野无效");
        Path dir=findDirectory(game,key,dimension);
        if(dir==null)throw new IOException("没有此世界/维度的GPS缓存");
        int side=pixels+1;
        double step=span/pixels,left=Math.floor((cx-span*.5)/step)*step,top=Math.floor((cz-span*.5)/step)*step;
        // Coverage is independent of the 64 decoded-tile LRU. Include fine tiles even when
        // their coarse parent was never persisted. Enumerating this bounded world window
        // avoids scanning an arbitrarily large cache directory (<= 22,363 addresses at 32 km).
        List<ReplayMapTileRequest> requests=new ArrayList<>();
        for(int level=7;level>=0;level--) {
            long width=(long)TILE<<level;
            int x0=(int)Math.floor(left/width),z0=(int)Math.floor(top/width);
            int x1=(int)Math.floor((left+span)/width),z1=(int)Math.floor((top+span)/width);
            for(int z=z0;z<=z1;z++)for(int x=x0;x<=x1;x++) {
                double dx=x*width+width*.5-cx,dz=z*width+width*.5-cz;
                requests.add(new ReplayMapTileRequest(level,x,z,dx*dx+dz*dz));
            }
        }
        requests.sort(Comparator.comparingInt(ReplayMapTileRequest::lod).reversed().thenComparingDouble(ReplayMapTileRequest::distance));
        int[] colors=new int[side*side];short[] heights=new short[colors.length];byte[] levels=new byte[colors.length],sources=new byte[colors.length];
        Arrays.fill(heights,Short.MIN_VALUE);Arrays.fill(levels,(byte)127);
        int broken=0,lookups=0;
        for(ReplayMapTileRequest request:requests) {
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("地图读取已取消");
            // A batch limit is scheduling, not missing terrain. Continue every batch; the
            // render thread never waits for this worker, and close() interrupts the next read.
            if(lookups>0&&lookups%MAX_LOOKUPS==0) {
                java.util.concurrent.locks.LockSupport.parkNanos(1_000_000);
                if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("地图读取已取消");
            }
            lookups++;
            try {
                ReplayGpsTile tile=decoded.read(dir,request.lod(),request.x(),request.z());if(tile==null)continue;
                int level=request.lod();long width=(long)TILE<<level,tx=(long)request.x()*width,tz=(long)request.z()*width;
                int x0=Math.max(0,(int)Math.floor((tx-left)/step)),z0=Math.max(0,(int)Math.floor((tz-top)/step));
                int x1=Math.min(side,(int)Math.ceil((tx+width-left)/step)),z1=Math.min(side,(int)Math.ceil((tz+width-top)/step));
                double resolution=1<<level;
                for(int z=z0;z<z1;z++) {
                    if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("地图读取已取消");
                    double wz=top+z*step;
                    int sz0=Math.max(0,(int)Math.floor((wz-tz)/resolution)),sz1=Math.min(TILE,(int)Math.ceil((wz+step-tz)/resolution));
                    for(int x=x0;x<x1;x++) {
                        int index=z*side+x;if(level>levels[index])continue;
                        double wx=left+x*step;
                        int sx0=Math.max(0,(int)Math.floor((wx-tx)/resolution)),sx1=Math.min(TILE,(int)Math.ceil((wx+step-tx)/resolution));
                        // Area coverage, not one point: isolated surveyed blocks must survive
                        // a zoomed-out pixel whose top-left sample happens to be unknown.
                        int sample=sample(tile,sx0,sz0,sx1,sz1);if(sample<0)continue;
                        int sourceIndex=sample&65535,source=tile.quality()[sourceIndex];
                        boolean partial=(sample&65536)!=0||wx<tx||wz<tz||wx+step>tx+width||wz+step>tz+width;
                        colors[index]=tile.colors()[sourceIndex]|0xff000000;levels[index]=(byte)level;
                        // Colour can have more detail than elevation. Only replace a
                        // complete coarser height when the finer sample covers this pixel.
                        // A lone fine point in a big pixel never creates a new relief cell.
                        short height=tile.heights()==null?Short.MIN_VALUE:tile.heights()[sourceIndex];
                        int predictedHeight=sources[index]&16;
                        if(!partial&&height!=Short.MIN_VALUE) {
                            heights[index]=height;
                            predictedHeight=source==GpsTileData.SEED?16:0;
                        }
                        sources[index]=(byte)(source|predictedHeight);
                    }
                }
            } catch(InterruptedIOException cancelled){throw cancelled;}
              catch(IOException corrupt){broken++;}
        }
        boolean relief=true;int known=0,predicted=0,legacy=0,minResolution=128,maxResolution=1;
        for(int i=0;i<colors.length;i++) {
            if((i&4095)==0&&Thread.currentThread().isInterrupted())throw new InterruptedIOException("地图读取已取消");
            if((colors[i]>>>24)==0)continue;
            known++;minResolution=Math.min(minResolution,1<<levels[i]);maxResolution=Math.max(maxResolution,1<<levels[i]);
            int source=sources[i]&15;
            if(source==GpsTileData.SEED||(sources[i]&16)!=0)predicted++;
            if(source==GpsTileData.LEGACY)legacy++;
            if(heights[i]==Short.MIN_VALUE)relief=false;
        }
        // A full height mesh must not bridge a surveyed mountain to the unknown sentinel plane.
        // The broad overview remains a reference plane; the local mesh uses valid heights.
        relief=relief&&known==colors.length;
        if(!localHeights&&!relief)Arrays.fill(heights,(short)64);
        String note=known==0?"此区域没有已绘制的GPS地图":relief?"GPS缓存地形（非战时快照）":"GPS平面底图（高度不全，参考面Y=64；非战时快照）";
        if(localHeights&&known>0)note="GPS近景细节（缺高程处保留底图；非战时快照）";
        note+=" · 覆盖"+String.format(java.util.Locale.ROOT,"%.1f",known*100.0/colors.length)+"% · 雾色为未测绘区域";
        if(known>0)note+=" · 显示"+String.format(java.util.Locale.ROOT,"%.1f",step)+"格/像素，原图"+minResolution+(maxResolution==minResolution?"":"–"+maxResolution)+"格/点";
        if(predicted>0)note+=" · 含预测地形（不含玩家建筑）";
        if(legacy>0)note+=" · 含历史地图，来源未核实";
        if(broken>0)note+=" · "+broken+"张缓存损坏已跳过";
        ReplayMapMatte matte=localHeights?null:ReplayMapMatte.build(colors,side,known);
        return new ReplayMapPatch(left,top,step,side,colors,heights,relief,known,note,matte);
    }
    /** Nearest known sample of the best observed quality; no color blending with unknown cells.
     * Bit 16 means partial source coverage, which must not be turned into a complete height mesh. */
    private static int sample(ReplayGpsTile tile,int x0,int z0,int x1,int z1) {
        int best=-1,quality=0,distance=Integer.MAX_VALUE;boolean partial=false;
        for(int z=z0;z<z1;z++)for(int x=x0;x<x1;x++) {
            int index=z*TILE+x,q=tile.quality()[index],color=tile.colors()[index];
            if(q==0||GpsTileData.blank(color)){partial=true;continue;}
            int dx=2*x+1-x0-x1,dz=2*z+1-z0-z1,d=dx*dx+dz*dz;
            if(q>quality||(q==quality&&d<distance)){best=index;quality=q;distance=d;}
        }
        return best<0?-1:best|(partial?65536:0);
    }
}
