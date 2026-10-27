package com.yourname.radaraddon.client.observer.replay;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import com.yourname.radaraddon.gps.GpsTileData;

/** Read-only, bounded access to the existing GPS cache, usable after disconnecting from a world. */
public final class ReplayMapArchive {
    public static final int SIDE = 513, MAX_TILES = 64, MAX_LOOKUPS = 256;
    private static final int TILE = 256, BLANK = 0x05080C;
    private ReplayMapArchive() {}

    public static String segment(String value) {
        StringBuilder out = new StringBuilder();
        for (int i=0;i<value.length();i++) { char c=value.charAt(i); out.append(Character.isLetterOrDigit(c)||c=='_'||c=='-'?c:'_'); }
        return out.isEmpty()?"world":out.toString();
    }
    private static Path root(Path game) { return game.resolve("radaraddon/worldmap").toAbsolutePath().normalize(); }
    private static boolean validKey(String key) { return key!=null&&!key.isEmpty()&&key.length()<=256&&key.matches("[\\p{L}\\p{N}_-]+"); }
    private static Path directory(Path game,String key,String dimension) throws IOException {
        if(!validKey(key)||dimension==null||!dimension.matches("[a-z0-9_.-]+:[a-z0-9/._-]+")) throw new IOException("地图分组或维度无效");
        Path root=root(game), world=root.resolve(key), dir=world.resolve(segment(dimension));
        if(!Files.isDirectory(root,LinkOption.NOFOLLOW_LINKS)||!Files.isDirectory(world,LinkOption.NOFOLLOW_LINKS)
                ||!Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS)||Files.isSymbolicLink(world)||Files.isSymbolicLink(dir)
                ||!dir.toRealPath().startsWith(root.toRealPath())) throw new IOException("没有此世界/维度的GPS缓存");
        return dir;
    }
    public static List<String> profiles(Path game,String dimension) throws IOException {
        Path root=root(game); if(!Files.isDirectory(root,LinkOption.NOFOLLOW_LINKS)) return List.of();
        List<String> result=new ArrayList<>();int count=0;
        try(DirectoryStream<Path> dirs=Files.newDirectoryStream(root)) {
            for(Path entry:dirs) {
                if(++count>512) throw new IOException("地图分组超过512，请先整理缓存目录");
                String key=entry.getFileName().toString();
                if(!validKey(key))continue;
                try { directory(game,key,dimension);result.add(key); } catch(IOException missing) { /* Not a cache for this dimension. */ }
            }
        }
        result.sort(String::compareTo);return List.copyOf(result);
    }
    public static ReplayMapPatch load(Path game,String key,String dimension,double cx,double cz,double span) throws IOException {
        return load(game,key,dimension,cx,cz,span,new ReplayMapCache());
    }
    public static ReplayMapPatch load(Path game,String key,String dimension,double cx,double cz,double span,ReplayMapCache decoded) throws IOException {
        if(!Double.isFinite(cx)||!Double.isFinite(cz)||!Double.isFinite(span)||Math.abs(cx)>30_000_000||Math.abs(cz)>30_000_000
                ||span<256||span>32768)throw new IOException("地图视野无效");
        Path dir=directory(game,key,dimension);
        int lod=0;while(lod<7 && (256<<lod)*6<span)lod++;
        double step=span/(SIDE-1),left=Math.floor((cx-span*.5)/step)*step,top=Math.floor((cz-span*.5)/step)*step;
        // Coarse fallback is retained before fine tiles consume the resident budget. Missing files
        // count only toward a separate bounded lookup budget, never as one of 64 decoded tiles.
        List<ReplayMapTileRequest> requests=new ArrayList<>();
        for(int level=7;level>=lod;level--) {
            int width=TILE<<level;
            int minX=Math.floorDiv((int)Math.floor(left),width),maxX=Math.floorDiv((int)Math.floor(left+span),width);
            int minZ=Math.floorDiv((int)Math.floor(top),width),maxZ=Math.floorDiv((int)Math.floor(top+span),width);
            for(int z=minZ;z<=maxZ;z++)for(int x=minX;x<=maxX;x++) {
                double dx=(x+.5)*width-cx,dz=(z+.5)*width-cz;
                requests.add(new ReplayMapTileRequest(level,x,z,dx*dx+dz*dz));
            }
        }
        requests.sort(Comparator.comparingInt(ReplayMapTileRequest::lod).reversed().thenComparingDouble(ReplayMapTileRequest::distance));
        Map<String,ReplayGpsTile> cache=new HashMap<>();int broken=0,lookups=0;boolean budget=false;
        for(ReplayMapTileRequest request:requests) {
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("地图读取已取消");
            if(cache.size()>=MAX_TILES||lookups>=MAX_LOOKUPS){budget=true;break;}
            lookups++;
            try {
                ReplayGpsTile tile=decoded.read(dir,request.lod(),request.x(),request.z());
                if(tile!=null)cache.put(request.key(),tile);
            } catch(IOException corrupt){broken++;}
        }
        int[] colors=new int[SIDE*SIDE];short[] heights=new short[colors.length];
        Arrays.fill(heights,(short)64);
        boolean relief=true;int known=0,predicted=0,legacy=0,minResolution=128,maxResolution=1;
        for(int z=0;z<SIDE;z++)for(int x=0;x<SIDE;x++) {
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("地图读取已取消");
            int wx=(int)Math.floor(left+x*step),wz=(int)Math.floor(top+z*step),index=z*SIDE+x;
            for(int level=lod;level<=7;level++) {
                int width=256<<level,rx=Math.floorDiv(wx,width),rz=Math.floorDiv(wz,width);
                String id=level+"_"+rx+"_"+rz;
                ReplayGpsTile tile=cache.get(id);if(tile==null)continue;
                int pixel=(Math.floorMod(wz,width)>>level)*TILE+(Math.floorMod(wx,width)>>level);
                int source=tile.quality()[pixel];
                int color=tile.colors()[pixel];if(source==0||(color&0xffffff)==BLANK||(color>>>24)==0)continue;
                colors[index]=color|0xff000000;known++;
                minResolution=Math.min(minResolution,1<<level);maxResolution=Math.max(maxResolution,1<<level);
                if(source==GpsTileData.SEED)predicted++;else if(source==GpsTileData.LEGACY)legacy++;
                if(tile.heights()!=null&&tile.heights()[pixel]!=Short.MIN_VALUE)heights[index]=tile.heights()[pixel];else relief=false;
                break;
            }
        }
        // A full height mesh must not bridge a surveyed mountain to the unknown sentinel plane.
        // Partial coverage is intentionally a flat map, with unknown samples shown as a survey grid.
        relief=relief&&known==colors.length;
        if(!relief)Arrays.fill(heights,(short)64);
        String note=known==0?"此区域没有已绘制的GPS地图":relief?"GPS缓存地形（非战时快照）":"GPS平面底图（高度不全，参考面Y=64；非战时快照）";
        note+=" · 覆盖"+Math.round(known*100.0/colors.length)+"% · 灰网格为未绘制";
        if(known>0)note+=" · 显示"+String.format(java.util.Locale.ROOT,"%.1f",step)+"格/像素，原图"+minResolution+(maxResolution==minResolution?"":"–"+maxResolution)+"格/点";
        if(predicted>0)note+=" · 含预测地形（不含玩家建筑）";
        if(legacy>0)note+=" · 含历史地图，来源未核实";
        if(broken>0)note+=" · "+broken+"张缓存损坏已跳过";
        if(budget)note+=" · 细节预算已用满，保留粗图";
        return new ReplayMapPatch(left,top,step,SIDE,colors,heights,relief,known,note);
    }
}
