"""Exercise production GPS decoder, trail timeline and v1/v2 replay compatibility without GL."""
from pathlib import Path
import os
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
PKG = ROOT / "src/main/java/com/yourname/radaraddon/client/observer/replay"
JAVA = r'''
package com.yourname.radaraddon.client.observer.replay;
import java.io.*;import java.nio.file.*;import java.util.*;import java.util.zip.*;import com.yourname.radaraddon.gps.*;
public class TacticalProbe {
    static int checks;
    interface Job{void run()throws Exception;}
    static void ok(boolean b,String s){checks++;if(!b)throw new AssertionError(s);}
    static void reject(Job r,String s)throws Exception{checks++;try{r.run();}catch(IOException e){return;}throw new AssertionError(s);}
    static ReplayVec3 v(double x){return new ReplayVec3(x,100,0);}
    static ReplayPose p(long id,double x){return new ReplayPose(id,v(x),new ReplayVec3(1,0,0),new ReplayVec3(0,1,0),new ReplayVec3(0,0,1));}
    static ReplayProjectile shot(double x){return new ReplayProjectile(new UUID(1,2),"test:shot",v(x));}
    static ReplayFrame f(long t,double x){return new ReplayFrame(t,List.of(p(1,x)),List.of(shot(x+5)));}
    static ReplayFrame gap(long t){return new ReplayFrame(t,List.of(),List.of());}
    static ReplayClip clip(List<ReplayFrame> frames){return new ReplayClip(2,"minecraft:overworld",1,"stop",List.of(new ReplayBody(1,"plane",4,2,8,2,v(0),List.of(),false,"unknown")),frames,"海猴_服务器");}
    static Path dir(Path game,String key,String dim)throws Exception{Path d=game.resolve("radaraddon/worldmap").resolve(key).resolve(com.yourname.radaraddon.gps.GpsWorldProfile.dimension(dim));Files.createDirectories(d);return d;}
    static Path tile(Path dir,int lod,int rx,int rz,int color,int height,boolean extra)throws Exception{
        Path file=dir.resolve("l"+lod+"_"+rx+"_"+rz+".bin");
        try(var out=new DataOutputStream(new DeflaterOutputStream(Files.newOutputStream(file)))){
            out.writeInt(0x5241574D);out.writeByte(7);out.writeByte(lod);out.writeInt(rx);out.writeInt(rz);
            for(int i=0;i<4;i++)out.writeLong(-1L);
            for(int i=0;i<65536;i++)out.writeInt(color);
            if(lod==0)for(int i=0;i<65536;i++)out.writeShort(height);
            if(extra)out.writeByte(1);
        }return file;
    }
    static ReplayMapPatch load(Path game,String key,double x,double z)throws Exception{return ReplayMapArchive.load(game,key,"minecraft:overworld",x,z,256);}
    static void tileV8(Path dir,int lod,int color,int height,byte source)throws Exception{
        int[] c=new int[65536];short[] h=new short[65536];byte[] q=new byte[65536];
        Arrays.fill(c,color);Arrays.fill(h,(short)height);Arrays.fill(q,source);
        Path file=dir.resolve("l"+lod+"_0_0.bin");Files.deleteIfExists(file);
        GpsTileCodec.write(file,new GpsTileData(lod,0,0,c,h,q,new long[4]));
    }
    public static void main(String[] args)throws Exception{
        Path work=Path.of(args[0]);
        ReplayClip source=clip(List.of(f(100,0),f(200,10),gap(300),f(400,30),f(500,40)));
        Path disk=work.resolve("v2.rarpl");ReplayIO.write(disk,source);
        ok(ReplayIO.read(disk).equals(source),"v2 preserves GPS group and observations");
        ReplayClip v1=new ReplayClip(1,source.dimension(),1,"stop",source.bodies(),source.frames());
        disk=work.resolve("v1.rarpl");ReplayIO.write(disk,v1);ok(ReplayIO.read(disk).mapKey().isEmpty(),"old v1 has no invented world identity");
        for(String key:List.of("../outside","C:/secret","a\\b","x".repeat(257)))
            reject(()->ReplayIO.validate(new ReplayClip(2,source.dimension(),1,"",List.of(),List.of(),key)),"unsafe metadata key");
        reject(()->ReplayIO.validate(new ReplayClip(1,source.dimension(),1,"",List.of(),List.of(),"server")),"v1 cannot silently lose key");
        ReplayTrailWindow trails=new ReplayTrailWindow();
        ok(trails.update(source,0,30).isEmpty(),"no pre-spawn trail");
        ok(trails.update(source,100,30).isEmpty(),"first sample has no made-up segment");
        ok(trails.update(source,200,30).size()==2,"body plus projectile adjacent samples");
        var all=trails.update(source,500,30);ok(all.size()==4,"absence breaks both object and projectile trajectories");
        ok(all.stream().noneMatch(s->s.from().x()==10&&s.to().x()==30),"no false line across missing observation");
        ok(trails.update(source,200,30).stream().allMatch(s->s.timeMillis()<=200),"seek backward removes future");
        ok(trails.update(source,200,30)==trails.update(source,250,30),"within sampled frame reuses bounded cache");
        ok(ReplayTrailWindow.speed(source,1,1)==100,"speed from real sample time and world positions");
        ok(Double.isNaN(ReplayTrailWindow.speed(source,3,1)),"unknown speed after gap");
        ok(Double.isNaN(ReplayTrailWindow.speed(source,0,1)),"first frame unknown speed");
        var teleport=clip(List.of(f(0,0),f(100,1000)));
        ok(new ReplayTrailWindow().update(teleport,100,30).isEmpty(),"teleport is not a flight trail");
        ok(Double.isNaN(ReplayTrailWindow.speed(teleport,1,1)),"teleport speed unknown");
        var longgap=clip(List.of(f(0,0),f(1000,1)));
        ok(new ReplayTrailWindow().update(longgap,1000,30).isEmpty(),"large time discontinuity not bridged");
        List<ReplayFrame> dense=new ArrayList<>();
        for(int t=0;t<=300;t++){List<ReplayPose> poses=new ArrayList<>();for(int id=1;id<=128;id++)poses.add(p(id,t));dense.add(new ReplayFrame(t*100,poses,List.of()));}
        ok(new ReplayTrailWindow().update(clip(dense),30000,30).size()<=ReplayTrailWindow.MAX_SEGMENTS,"dense trail budget");
        trails=new ReplayTrailWindow();trails.update(clip(dense),30000,30);ok(trails.capped(),"budget truncation visible");
        Path game=work.resolve("game");Path gps=dir(game,"server","minecraft:overworld");
        dir(game,"netherOnly","minecraft:the_nether");dir(game,"other","minecraft:overworld");
        ok(ReplayMapArchive.hasMap(game,"server","minecraft:overworld"),"exact recording world and dimension exist");
        ok(!ReplayMapArchive.hasMap(game,"netherOnly","minecraft:overworld"),"same world in another dimension cannot match");
        ok(!ReplayMapArchive.hasMap(game,"missing","minecraft:overworld"),"another world's overworld cannot match");
        ok(!ReplayMapArchive.hasMap(game,"","minecraft:overworld"),"missing recorded world identity cannot match");
        ok(ReplayMapArchive.segment("地址:25565").equals("地址_25565"),"same GPS directory sanitizer");
        for(var pair:List.of(List.of("a:b_c","a_b:c"),List.of("mod:foo/bar","mod:foo_bar"))){
            String one=pair.get(0),two=pair.get(1);
            Files.createDirectories(game.resolve("radaraddon/worldmap/server").resolve(ReplayMapArchive.segment(one)));
            ok(!ReplayMapArchive.hasMap(game,"server",one)&&!ReplayMapArchive.hasMap(game,"server",two),"ambiguous old custom directory is never adopted");
            tile(dir(game,"server",one),0,0,0,0xff7c3219,73,false);
            ok(ReplayMapArchive.hasMap(game,"server",one)&&!ReplayMapArchive.hasMap(game,"server",two),"custom names that previously collided use distinct sources");
        }
        tile(gps,0,-1,-1,0xff408020,87,false);
        var patch=load(game,"server",-128,-128);
        int centre=(ReplayMapArchive.SIDE/2)*ReplayMapArchive.SIDE+ReplayMapArchive.SIDE/2;
        ok(patch.x()==-256&&patch.z()==-256&&patch.step()==.5,"negative world coordinates floor correctly");
        ok(patch.colors()[centre]==0xff408020&&patch.heights()[centre]==64&&!patch.relief(),"negative tile world placement; unknown edge explicitly flattens map");
        ok(patch.colors()[ReplayMapArchive.SIDE-1]==0,"missing neighbour transparent rather than invented terrain");
        ok(patch.note().contains("非战时"),"cached terrain not historical terrain claim");
        ok(load(game,"other",-128,-128).known()==0,"never borrow another server map");
        tile(gps,1,0,0,0xff889922,0,false);
        patch=load(game,"server",128,128);
        ok(!patch.relief()&&patch.heights()[centre]==64&&patch.note().contains("平面"),"LOD without height is explicitly flat");
        tile(gps,0,0,0,0xff557755,200,false);
        patch=load(game,"server",128,128);
        ok(!patch.relief()&&patch.heights()[centre]==64,"mixed elevation availability flattens entire patch");
        Files.delete(gps.resolve("l1_0_0.bin"));
        patch=load(game,"server",128,128);ok(!patch.relief()&&patch.heights()[centre]==64,"known mountain and unknown edge never create a fictitious slope");
        tile(gps,0,0,0,0xff05080c,200,false);
        ok(load(game,"server",128,128).known()==0,"GPS blank color stays unknown");
        Path corrupt=tile(gps,0,0,0,0xff557755,200,true);
        ok(load(game,"server",128,128).note().contains("损坏"),"extra inflated bytes rejected");
        byte[] bytes=Files.readAllBytes(tile(gps,0,0,0,0xff557755,200,false));Files.write(corrupt,Arrays.copyOf(bytes,bytes.length-5));
        ok(load(game,"server",128,128).known()==0,"truncated deflate trailer rejected");
        Files.write(corrupt,new byte[]{1,2,3});ok(load(game,"server",128,128).known()==0,"short header rejected");
        try(var raf=new RandomAccessFile(corrupt.toFile(),"rw")){raf.setLength(GpsTileCodec.MAX_COMPRESSED_BYTES+1L);}
        ok(load(game,"server",128,128).known()==0,"oversized compressed tile rejected");
        Files.copy(tile(gps,0,1,0,0xff557755,200,false),corrupt,StandardCopyOption.REPLACE_EXISTING);
        ok(load(game,"server",128,128).colors()[centre]==0,"tile header coordinates must match path");
        for(String key:List.of("../outside","server/../other","C:\\secret"))reject(()->load(game,key,0,0),"path traversal");
        reject(()->ReplayMapArchive.load(game,"server","bad dimension",0,0,256),"invalid dimension");
        reject(()->ReplayMapArchive.load(game,"server","minecraft:overworld",Double.NaN,0,256),"nonfinite focus");
        reject(()->ReplayMapArchive.load(game,"server","minecraft:overworld",0,0,65536),"oversized map window");
        Path link=game.resolve("radaraddon/worldmap/linked");
        try{Files.createSymbolicLink(link,game.resolve("radaraddon/worldmap/server"));
            ok(!ReplayMapArchive.hasMap(game,"linked","minecraft:overworld"),"symlink profile excluded");
        }catch(FileSystemException|UnsupportedOperationException denied){System.out.println("SKIP symlink creation: OS denied; traversal covered");}
        Path newer=dir(game,"schema8","minecraft:overworld");
        tileV8(newer,1,0xff557733,143,GpsTileData.OBSERVED);
        patch=load(game,"schema8",128,128);
        ok(patch.relief()&&patch.heights()[centre]==143,"v8 coarse LOD preserves real heights");
        ok(!patch.note().contains("预测"),"observed atlas not mislabeled as prediction");
        tileV8(newer,0,0xff668844,92,GpsTileData.SEED);
        patch=load(game,"schema8",128,128);
        ok(patch.relief()&&patch.heights()[centre]==92&&patch.note().contains("预测地形"),"v8 seed provenance visibly marked");
        ok(patch.note().contains("非战时")&&patch.note().contains("不含玩家建筑"),"historical replay preserves prediction limits");
        Files.delete(newer.resolve("l1_0_0.bin"));
        tileV8(newer,0,0xff668844,Short.MIN_VALUE,GpsTileData.UNKNOWN);
        patch=load(game,"schema8",128,128);ok(patch.known()==0&&patch.colors()[centre]==0,"v8 quality zero remains transparent despite stored RGB");
        Path sparse=dir(game,"sparse","minecraft:overworld");
        for(int z=0;z<=6;z++)for(int x=0;x<=6;x++)if((x+z)%2==0)tile(sparse,0,x,z,0xff306090,88,false);
        var sparsePatch=ReplayMapArchive.load(game,"sparse","minecraft:overworld",768,768,1536);
        int expected=0;
        for(int z=0;z<sparsePatch.side();z++)for(int x=0;x<sparsePatch.side();x++) {
            int wx=(int)(sparsePatch.x()+x*sparsePatch.step()),wz=(int)(sparsePatch.z()+z*sparsePatch.step());
            boolean covered=false;
            for(int dz=0;dz<3;dz++)for(int dx=0;dx<3;dx++)if((Math.floorDiv(wx+dx,256)+Math.floorDiv(wz+dz,256))%2==0)covered=true;
            if(covered)expected++;
        }
        ok(sparsePatch.known()==expected,"fine tile area coverage includes crossed boundaries; missing fallbacks never erase south/east");
        ok(sparsePatch.note().contains("雾色为未测绘区域")&&sparsePatch.note().contains("覆盖"),"unknown matte explicitly described");
        Path wide=dir(game,"wide","minecraft:overworld");
        for(int z=0;z<17;z++)for(int x=0;x<18;x++)tile(wide,0,x,z,0xff376a94,88,false);
        var wideCache=new ReplayMapCache();
        var widePatch=ReplayMapArchive.load(game,"wide","minecraft:overworld",2048,2048,8192,wideCache);
        ok(widePatch.known()==18*17*16*16,"all 306 existing fine tiles survive far zoom without coarse parents or 64/256-tile coverage cutoff");
        int farX=(int)((17*256+128-widePatch.x())/widePatch.step()),farZ=(int)((16*256+128-widePatch.z())/widePatch.step());
        ok(widePatch.colors()[farZ*widePatch.side()+farX]==0xff376a94,"late distant cache batches are consumed instead of permanent holes");
        var entries=ReplayMapCache.class.getDeclaredField("entries");entries.setAccessible(true);
        ok(((Map<?,?>)entries.get(wideCache)).size()<=64,"wide coverage still bounds decoded residency to 64 tiles");
        wideCache.clear();
        var detailPatch=ReplayMapArchive.load(game,"wide","minecraft:overworld",128,128,512,new ReplayMapCache(),1024,true);
        ok(!detailPatch.relief()&&detailPatch.heights()[512*detailPatch.side()+512]==88&&detailPatch.heights()[0]==Short.MIN_VALUE,"local surveyed height remains real despite missing distant cells; unknown height remains sentinel");
        var sharpPatch=ReplayMapArchive.load(game,"wide","minecraft:overworld",2048,2048,8192,new ReplayMapCache(),2048);
        ok(sharpPatch.side()==2049&&sharpPatch.step()==4&&sharpPatch.known()==18*17*64*64,"wide screen texture increases coverage resolution fourfold with a fixed 2048-square budget");
        ok(sharpPatch.note().contains("显示4.0格/像素，原图1格/点")&&sharpPatch.note().contains("未测绘"),"status distinguishes rendering resolution from source data and unknown coverage");
        Path pixels=dir(game,"pixels","minecraft:overworld");
        int[] c=new int[65536];short[] h=new short[65536];byte[] q=new byte[65536];
        Arrays.fill(h,Short.MIN_VALUE);c[17+31*256]=0xffc03060;h[17+31*256]=73;q[17+31*256]=GpsTileData.OBSERVED;
        GpsTileCodec.write(pixels.resolve("l0_0_0.bin"),new GpsTileData(0,0,0,c,h,q,new long[4]));
        var pixelsPatch=ReplayMapArchive.load(game,"pixels","minecraft:overworld",256,256,512);
        ok(pixelsPatch.step()==1&&pixelsPatch.colors()[17+31*pixelsPatch.side()]==0xffc03060,"one-block detail retained at 512-block view");
        ok(pixelsPatch.displayColor(17,31)==0xffc03060,"isolated known pixel survives unknown neighbours without blending");
        ok(pixelsPatch.colors()[18+31*pixelsPatch.side()]==0&&(pixelsPatch.displayColor(18,31)>>>24)==255,"unknown grid is display-only, raw map stays unknown");
        ok(pixelsPatch.displayColor(18,31)!=0xff80919d&&pixelsPatch.displayColor(80,80)==0xff80919d,"isolated survey gets a local fade, remote unknown remains fog");
        int[] edge=new int[513*513];
        int sea=0xff254c87;
        for(int z=0;z<513;z++)Arrays.fill(edge,z*513,z*513+256,sea);
        var matte=ReplayMapMatte.build(edge,513,256*513);
        int previous=(sea>>16)&255,biggest=0;
        for(int x=256;x<300;x++){
            int r=(matte.color(x,160)>>16)&255;
            biggest=Math.max(biggest,Math.abs(r-previous));previous=r;
            ok(edge[160*513+x]==0,"display fade never sets raw coverage");
        }
        ok(biggest<=20&&matte.color(300,160)==ReplayMapMatte.FOG,"no abrupt rectangular colour break at the edge of a uniform sea tile");
        ok(ReplayMapMatte.build(new int[513*513],513,0)==null,"entirely unsurveyed area has no guide allocation");
        System.out.println("unknown edge max red-channel jump: plain="+(((ReplayMapMatte.FOG>>16)&255)-((sea>>16)&255))+" fog="+biggest);
        var areaPatch=ReplayMapArchive.load(game,"pixels","minecraft:overworld",4096,4096,8192,new ReplayMapCache(),2048);
        ok(areaPatch.colors()[4+7*areaPatch.side()]==0xffc03060&&areaPatch.known()==1,"4-block area sampling retains an isolated known pixel missed by point sampling");
        ok(areaPatch.colors()[5+7*areaPatch.side()]==0&&!areaPatch.relief(),"area sampling does not fill adjacent unknown cells or invent complete terrain height");
        tileV8(pixels,1,0xff315781,93,GpsTileData.SEED);
        c[17+31*256]=0xffc03060;h[17+31*256]=Short.MIN_VALUE;
        GpsTileCodec.write(pixels.resolve("l0_0_0.bin"),new GpsTileData(0,0,0,c,h,q,new long[4]));
        var merged=ReplayMapArchive.load(game,"pixels","minecraft:overworld",256,256,512,new ReplayMapCache(),1024,true);
        int mixed=62*merged.side()+34;
        ok(merged.colors()[mixed]==0xffc03060&&merged.heights()[mixed]==93,"fine known colour without height uses complete coarser same-world seed height");
        ok(merged.note().contains("含预测地形"),"coarser predicted height identified alongside overlaid fine colour");
        ReplayMapCache reusable=new ReplayMapCache();var first=reusable.read(pixels,0,0,0);
        ok(first==reusable.read(pixels,0,0,0),"unchanged tile reused without another decoder allocation");
        var pixelFile=pixels.resolve("l0_0_0.bin");var stamp=Files.getLastModifiedTime(pixelFile);
        c[17+31*256]=0xff30c060;Files.delete(pixelFile);
        GpsTileCodec.write(pixelFile,new GpsTileData(0,0,0,c,h,q,new long[4]));
        Files.setLastModifiedTime(pixelFile,java.nio.file.attribute.FileTime.fromMillis(stamp.toMillis()+1000));
        ok(reusable.read(pixels,0,0,0)!=first&&reusable.read(pixels,0,0,0).colors()[17+31*256]==0xff30c060,"replaced cache file invalidates reusable decoded tile");
        reusable.clear();ok(reusable.read(pixels,0,0,0)!=first,"decoded cache can be released");
        Thread.currentThread().interrupt();reject(()->load(game,"server",0,0),"cancelled load stops");Thread.interrupted();
        System.out.println("PASS: "+checks+" production tactical GPS/trails/version checks; game/GL NOT_RUN");
    }
}'''


def main():
    home = Path(os.environ.get("JAVA_HOME", "C:/Program Files/BellSoft/LibericaJDK-17"))
    javac, java = home / "bin/javac.exe", home / "bin/java.exe"
    if not javac.exists():
        javac, java = shutil.which("javac"), shutil.which("java")
    excluded = {"ReplayRecorder.java", "ReplayBodyCapture.java", "ReplayAppearanceCapture.java", "ReplayFeed.java"}
    with tempfile.TemporaryDirectory(prefix="observer-tactical-") as temp:
        work = Path(temp)
        probe = work / "TacticalProbe.java"
        probe.write_text(JAVA, encoding="utf-8")
        classes = work / "classes"
        classes.mkdir()
        production = [PKG.parents[2]/'observer/ReplayCombatEvent.java'] + [p for p in PKG.glob("*.java") if p.name not in excluded]
        production.extend(ROOT / "src/main/java/com/yourname/radaraddon/gps" / name for name in ["GpsTileCodec.java", "GpsTileData.java","GpsWorldProfile.java"])
        subprocess.run([str(javac), "-encoding", "UTF-8", "-d", str(classes), *map(str, production), str(probe)], check=True)
        subprocess.run([str(java), "-Xmx256m", "-cp", str(classes), "com.yourname.radaraddon.client.observer.replay.TacticalProbe", str(work)], check=True)


if __name__ == "__main__":
    main()
