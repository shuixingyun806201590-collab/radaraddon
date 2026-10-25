package com.yourname.radaraddon.client.observer.replay;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.InflaterInputStream;

/** Read-only, bounded access to the existing GPS cache, usable after disconnecting from a world. */
public final class ReplayMapArchive {
    public static final int SIDE = 129, MAX_TILES = 64;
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
        if(!Double.isFinite(cx)||!Double.isFinite(cz)||!Double.isFinite(span)||Math.abs(cx)>30_000_000||Math.abs(cz)>30_000_000
                ||span<256||span>32768)throw new IOException("地图视野无效");
        Path dir=directory(game,key,dimension);
        int lod=0;while(lod<7 && (256<<lod)*6<span)lod++;
        double step=span/(SIDE-1),left=Math.floor((cx-span*.5)/step)*step,top=Math.floor((cz-span*.5)/step)*step;
        Map<String,Optional<ReplayGpsTile>> cache=new HashMap<>();
        int[] colors=new int[SIDE*SIDE];short[] heights=new short[colors.length];
        boolean relief=true;int known=0,broken=0;
        for(int z=0;z<SIDE;z++)for(int x=0;x<SIDE;x++) {
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("地图读取已取消");
            int wx=(int)Math.floor(left+x*step),wz=(int)Math.floor(top+z*step),index=z*SIDE+x;
            for(int level=lod;level<=7;level++) {
                int width=256<<level,rx=Math.floorDiv(wx,width),rz=Math.floorDiv(wz,width);
                String id=level+"_"+rx+"_"+rz;
                Optional<ReplayGpsTile> entry=cache.get(id);
                if(entry==null) {
                    if(cache.size()>=MAX_TILES)continue; // Coarser tiles already cached remain usable.
                    try { entry=Optional.ofNullable(read(dir,level,rx,rz)); }
                    catch(IOException corrupt){entry=Optional.empty();broken++;}
                    cache.put(id,entry);
                }
                if(entry.isEmpty())continue;
                ReplayGpsTile tile=entry.get();int pixel=(Math.floorMod(wz,width)>>level)*TILE+(Math.floorMod(wx,width)>>level);
                int color=tile.colors()[pixel];if((color&0xffffff)==BLANK||(color>>>24)==0)continue;
                colors[index]=color|0xff000000;known++;
                if(tile.heights()!=null)heights[index]=tile.heights()[pixel];else relief=false;
                break;
            }
        }
        if(!relief)Arrays.fill(heights,(short)64);
        String note=known==0?"此区域没有已绘制的GPS地图":relief?"GPS缓存地形（非战时快照）":"GPS平面底图（高度不全，参考面Y=64；非战时快照）";
        if(broken>0)note+=" · "+broken+"张缓存损坏已跳过";
        if(cache.size()>=MAX_TILES)note+=" · 地图读取预算已用满";
        return new ReplayMapPatch(left,top,step,SIDE,colors,heights,relief,known,note);
    }
    private static ReplayGpsTile read(Path dir,int lod,int rx,int rz) throws IOException {
        Path file=dir.resolve("l"+lod+"_"+rx+"_"+rz+".bin");
        if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS))return null;
        if(Files.isSymbolicLink(file)||!file.toRealPath().getParent().equals(dir.toRealPath())||Files.size(file)>512*1024)throw new IOException("缓存文件越界或过大");
        try(DataInputStream in=new DataInputStream(new InflaterInputStream(new BufferedInputStream(Files.newInputStream(file))))) {
            if(in.readInt()!=0x5241574D||in.readUnsignedByte()!=7||in.readUnsignedByte()!=lod||in.readInt()!=rx||in.readInt()!=rz)
                throw new IOException("GPS缓存格式/坐标不符");
            for(int i=0;i<4;i++)in.readLong();
            int[] colors=new int[TILE*TILE];for(int i=0;i<colors.length;i++)colors[i]=in.readInt();
            short[] heights=lod==0?new short[colors.length]:null;
            if(heights!=null)for(int i=0;i<heights.length;i++)heights[i]=in.readShort();
            if(in.read()!=-1)throw new IOException("GPS缓存含额外数据");
            return new ReplayGpsTile(colors,heights);
        }
    }
}
