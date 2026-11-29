"""Production GPS v7/v8 codec, bounded IO lifecycle and tile provenance (GPU boundary doubles)."""
from pathlib import Path
import os
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / 'src/main/java'
GPS = SRC / 'com/yourname/radaraddon/gps'
WM = SRC / 'com/yourname/radaraddon/client/worldmap'
STUBS = {
'org/jetbrains/annotations/Nullable.java': 'package org.jetbrains.annotations;public @interface Nullable{}',
'net/minecraft/resources/ResourceLocation.java': 'package net.minecraft.resources;public record ResourceLocation(String namespace,String path){}',
'com/mojang/blaze3d/platform/NativeImage.java': '''package com.mojang.blaze3d.platform;public class NativeImage{public enum Format{RGBA}public final int[] pixels=new int[65536];public NativeImage(Format f,int w,int h,boolean clear){}public void setPixelRGBA(int x,int z,int c){pixels[z*256+x]=c;}}''',
'net/minecraft/client/renderer/texture/DynamicTexture.java': '''package net.minecraft.client.renderer.texture;import com.mojang.blaze3d.platform.NativeImage;public class DynamicTexture{public static int uploads;public final NativeImage image;public DynamicTexture(NativeImage i){image=i;}public void upload(){uploads++;}}''',
'net/minecraft/client/Minecraft.java': '''package net.minecraft.client;import net.minecraft.resources.ResourceLocation;import net.minecraft.client.renderer.texture.DynamicTexture;public class Minecraft{private static final Minecraft INSTANCE=new Minecraft();public static Minecraft getInstance(){return INSTANCE;}public TextureManager getTextureManager(){return new TextureManager();}public static class TextureManager{public void register(ResourceLocation id,DynamicTexture tex){}public void release(ResourceLocation id){}}}''',
'com/yourname/radaraddon/client/ShaderPipelineCompat.java': 'package com.yourname.radaraddon.client;public class ShaderPipelineCompat{public static void aroundTextureUpload(Runnable r){r.run();}}',
}
PROBE = r'''
package com.yourname.radaraddon.client.worldmap;
import com.yourname.radaraddon.gps.*;import java.nio.file.*;import java.io.*;import java.util.*;import java.util.zip.*;import java.util.function.*;
public class GpsStorageProbe{
 static int checks;interface Job{void run()throws Exception;}
 static void ok(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
 static void reject(Job job,String why)throws Exception{checks++;try{job.run();}catch(IOException|IllegalArgumentException expected){return;}throw new AssertionError("accepted "+why);}
 static GpsTileData data(int lod,int rx,int quality,int color,int height){int[] c=new int[65536];Arrays.fill(c,GpsTileData.BLANK);short[] h=new short[65536];Arrays.fill(h,GpsTileData.UNKNOWN_HEIGHT);byte[] q=new byte[65536];if(quality>0){c[0]=color;h[0]=(short)height;q[0]=(byte)quality;}return new GpsTileData(lod,rx,0,c,h,q,new long[4]);}
 static byte[] inflate(Path file)throws Exception{try(var in=new InflaterInputStream(Files.newInputStream(file))){return in.readAllBytes();}}
 static void deflate(Path file,byte[] raw)throws Exception{try(var out=new DeflaterOutputStream(Files.newOutputStream(file))){out.write(raw);}}
 static void waitFor(BooleanSupplier condition)throws Exception{long end=System.nanoTime()+6_000_000_000L;while(!condition.getAsBoolean()){if(System.nanoTime()>end)throw new AssertionError("worker timeout");Thread.sleep(5);}}
 static GpsTileLoad take(GpsTileStore store)throws Exception{long end=System.nanoTime()+6_000_000_000L;GpsTileLoad result;while((result=store.poll())==null){if(System.nanoTime()>end)throw new AssertionError("read timeout");Thread.sleep(5);}return result;}
 static void old(Path file,int lod)throws Exception{try(var out=new DataOutputStream(new DeflaterOutputStream(Files.newOutputStream(file)))){out.writeInt(0x5241574d);out.writeByte(7);out.writeByte(lod);out.writeInt(-1);out.writeInt(0);out.writeLong(1);for(int i=1;i<4;i++)out.writeLong(0);for(int i=0;i<65536;i++)out.writeInt(i==0||i==255?0xff779955:GpsTileData.BLANK);if(lod==0)for(int i=0;i<65536;i++)out.writeShort(89);}}
 public static void main(String[] args)throws Exception{
  Path root=Path.of(args[0]);Path file=root.resolve("l0_-1_0.bin");
  old(file,0);var legacy=GpsTileCodec.read(file,0,-1,0);
  ok(legacy.quality()[0]==4&&legacy.quality()[255]==1,"v7 observed chunk mask versus legacy estimate");
  ok(legacy.heights()[0]==89&&legacy.heights()[1]==GpsTileData.UNKNOWN_HEIGHT,"v7 blank height stays unknown");
  Path coarse=root.resolve("l3_-1_0.bin");old(coarse,3);var oldCoarse=GpsTileCodec.read(coarse,3,-1,0);
  ok(oldCoarse.quality()[0]==1&&oldCoarse.heights()[0]==GpsTileData.UNKNOWN_HEIGHT,"v7 coarse no invented height");
  var seed=data(3,-1,2,0xff669944,230);GpsTileCodec.write(coarse,seed);var round=GpsTileCodec.read(coarse,3,-1,0);
  ok(round.heights()[0]==230&&round.quality()[0]==2,"v8 coarse height and provenance survive");
  ok(round.quality()[255]==1,"partial snapshot does not erase old known map");
  Path stale=root.resolve("stale.bin");
  for(int lod:new int[]{0,7}){
   Files.deleteIfExists(stale);GpsTileData dark=data(lod,0,2,0xff000000,74);
   dark.colors()[1]=0xff000000;dark.quality()[1]=4;dark.heights()[1]=75;
   dark.colors()[2]=0xff010101;dark.quality()[2]=2;dark.heights()[2]=76;
   GpsTileCodec.write(stale,dark);var cleaned=GpsTileCodec.read(stale,lod,0,0);
   ok(cleaned.quality()[0]==0&&cleaned.heights()[0]==GpsTileData.UNKNOWN_HEIGHT,"legacy black seed at LOD "+lod+" no longer obscures usable terrain");
   ok(cleaned.colors()[1]==0xff000000&&cleaned.quality()[1]==4&&cleaned.colors()[2]==0xff010101&&cleaned.quality()[2]==2,"observed black and real dark biome survive cache migration");
  }
  GpsTileCodec.write(file,data(0,-1,2,0xff002200,50));ok(GpsTileCodec.read(file,0,-1,0).quality()[0]==4,"seed cannot overwrite observed cache");
  GpsTileCodec.write(file,data(0,-1,4,0xffaa1122,110));ok(GpsTileCodec.read(file,0,-1,0).heights()[0]==110,"new observed correction wins");
  ok(GpsTileCodec.read(root.resolve("missing"),0,0,0)==null,"missing separate from error");
  reject(()->GpsTileCodec.read(file,0,0,0),"header/path coordinate mismatch");
  reject(()->GpsTileCodec.read(file,8,0,0),"LOD bounds");
  reject(()->GpsTileCodec.read(file,0,Integer.MAX_VALUE,0),"world coordinate bounds");
  byte[] good=Files.readAllBytes(coarse),raw=inflate(coarse);Path bad=root.resolve("bad.bin");
  byte[] changed=raw.clone();changed[50]^=1;deflate(bad,changed);reject(()->GpsTileCodec.read(bad,3,-1,0),"payload CRC corruption");
  byte[] wrongVersion=raw.clone();wrongVersion[4]=99;deflate(bad,wrongVersion);reject(()->GpsTileCodec.read(bad,3,-1,0),"unknown format");
  deflate(bad,Arrays.copyOf(raw,raw.length+1));reject(()->GpsTileCodec.read(bad,3,-1,0),"extra decoded bytes");
  Files.write(bad,Arrays.copyOf(good,good.length-3));reject(()->GpsTileCodec.read(bad,3,-1,0),"truncated Adler trailer");
  Files.write(bad,new byte[]{1,2});reject(()->GpsTileCodec.read(bad,3,-1,0),"short compressed input");
  byte[] before=Files.readAllBytes(bad);reject(()->GpsTileCodec.write(bad,seed),"corrupt cache overwrite");ok(Arrays.equals(before,Files.readAllBytes(bad)),"corrupt original preserved");
  try(var raf=new RandomAccessFile(bad.toFile(),"rw")){raf.setLength(GpsTileCodec.MAX_COMPRESSED_BYTES+1L);}reject(()->GpsTileCodec.read(bad,3,-1,0),"compressed size limit");
  int[] c=new int[65536];short[] h=new short[65536];byte[] q=new byte[65536];Arrays.fill(h,GpsTileData.UNKNOWN_HEIGHT);q[0]=127;
  reject(()->GpsTileCodec.validate(new GpsTileData(0,0,0,c,h,q,new long[4])),"quality range");
  var tile=new WorldMapTile(2,0,0);ok(tile.height.length==65536&&tile.height[0]==GpsTileData.UNKNOWN_HEIGHT,"all LOD height unknown by default");
  ok(tile.displayColor(0)==0&&!tile.hasContent(),"unknown pixels transparent");
  long rev=tile.revision();ok(tile.setSample(0,0xff80a060,100,2)&&tile.revision()>rev,"sample advances revision");
  ok(!tile.setSample(0,0xff000001,1,1)&&tile.height[0]==100,"lower quality rejected");
  ok(tile.setSample(0,0xff80a060,120,4)&&tile.height[0]==120,"observed replaces seed");
  rev=tile.revision();ok(!tile.setSample(0,0xff80a060,120,4)&&tile.revision()==rev,"identical observation does not dirty/revise");
  tile.clearDiskDirty();tile.applyLoaded(data(2,0,4,0xff111111,20));ok(tile.height[0]==120&&!tile.isDiskDirty(),"late disk same quality cannot replace newer RAM");
  var loaded=WorldMapTile.fromData(data(3,0,2,0xff80a060,200));ok(loaded.height[0]==200&&!loaded.isDiskDirty()&&loaded.hasContent(),"loaded tile not marked unsaved");
  int original=tile.argb[0],display=tile.displayColor(0);for(int i=0;i<50;i++)ok(tile.displayColor(0)==display,"repeat shade stable");ok(tile.argb[0]==original,"shading never modifies base pixels");
  var snapshot=tile.snapshot();tile.setSample(0,0xff221100,180,4);ok(snapshot.heights()[0]==120,"worker snapshot detached from live tile");
  loaded.ensureGpu();int uploads=net.minecraft.client.renderer.texture.DynamicTexture.uploads;loaded.ensureGpu();ok(net.minecraft.client.renderer.texture.DynamicTexture.uploads==uploads,"unchanged texture not reuploaded");loaded.closeGpu();
  Path a=root.resolve("world-a"),b=root.resolve("world-b");Files.createDirectories(a);Files.createDirectories(b);
  try(var store=new GpsTileStore()){
   long epoch=store.beginSession(a);ok(store.request(a,0,0,0,epoch),"request accepted");var missing=take(store);ok(missing.data()==null&&missing.error().isEmpty(),"async clean miss");
   ok(!store.request(b,0,0,0,epoch),"other world rejected");
   ok(!store.requestChild(a.resolve("../outside"),0,0,0,epoch),"atlas traversal outside root rejected");
   ok(store.requestChild(a.resolve("overworld"),0,0,0,epoch)&&store.requestChild(a.resolve("nether"),0,0,0,epoch),"one atlas store accepts independent dimension directories");
   Set<Path> dimensions=new HashSet<>();dimensions.add(take(store).dir());dimensions.add(take(store).dir());
   ok(dimensions.equals(Set.of(a.resolve("overworld"),a.resolve("nether"))),"same coordinate per dimension is not deduplicated together");
   store.request(a,0,1,0,epoch);long next=store.beginSession(b);ok(!store.request(a,0,1,0,epoch),"stale epoch refused");
   store.request(b,0,2,0,next);ok(take(store).epoch()==next,"old world ready/read results dropped");
   Path target=b.resolve("l0_2_0.bin");ok(store.save(target,data(0,2,2,0xff112233,70)),"save accepted");
   store.save(target,data(0,2,4,0xff334455,95));waitFor(()->store.pendingWrites()==0);
   ok(GpsTileCodec.read(target,0,2,0).heights()[0]==95,"coalesced write keeps latest sample");
   Path fail=b.resolve("l0_3_0.bin");Files.write(fail,new byte[]{1,2,3});store.save(fail,data(0,3,4,0xff556677,88));
   waitFor(()->store.status().contains("失败"));ok(store.pendingWrites()==1&&Files.size(fail)==3,"failed write retains snapshot and old file");
   ok(!store.awaitWrites(0)&&!store.closeGracefully(0)&&store.pendingWrites()==1,"failed graceful close retains writer and pending snapshot");
   store.beginSession(null);ok(store.pendingWrites()==1,"logout preserves pending write");Files.delete(fail);waitFor(()->store.pendingWrites()==0);
   ok(GpsTileCodec.read(fail,0,3,0).heights()[0]==88,"failed snapshot retries after IO recovers");
   ok(store.awaitWrites(100)&&store.closeGracefully(100),"graceful close succeeds only after persistence");
   ok(!store.canSave(fail)&&!store.awaitWriteSlot(0),"closed store cannot promise capacity");
  }
  try(var store=new GpsTileStore()){
   long epoch=store.beginSession(b);int accepted=0;for(int i=0;i<100;i++)if(store.request(b,0,100+i,0,epoch))accepted++;
   ok(accepted==GpsTileStore.MAX_READS,"read plus completion plus active count stays bounded without losing results");
   for(int i=0;i<accepted;i++)ok(take(store).error().isEmpty(),"every accepted load delivers once "+i);
   for(int i=0;i<GpsTileStore.MAX_WRITES;i++){Path path=b.resolve("blocked"+i);Files.createDirectory(path);ok(store.save(path,data(0,i,4,0xff778899,90)),"bounded failed save accepted "+i);}
   ok(!store.save(b.resolve("overflow"),data(0,99,4,0xff778899,90)),"write backpressure refuses overflow");
   ok(store.pendingWrites()==GpsTileStore.MAX_WRITES,"write memory bound maintained");
   ok(!store.awaitWriteSlot(0)&&!store.awaitWrites(0),"full queue shutdown waits are explicitly bounded");
  }
  System.out.println("PASS "+checks+" GPS codec/provenance/IO checks; actual GL/game NOT_RUN");
 }
}'''


def main():
    home = Path(os.environ.get('JAVA_HOME', 'C:/Program Files/BellSoft/LibericaJDK-17'))
    javac, java = home / 'bin/javac.exe', home / 'bin/java.exe'
    if not javac.exists():
        javac, java = shutil.which('javac'), shutil.which('java')
    with tempfile.TemporaryDirectory(prefix='gps-storage-') as temp:
        work = Path(temp)
        files = []
        for name, source in STUBS.items():
            path = work / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(source, encoding='utf8')
            files.append(path)
        probe = work / 'GpsStorageProbe.java'
        probe.write_text(PROBE, encoding='utf8')
        files += [probe, WM / 'WorldMapTile.java', WM / 'WorldMapCoords.java']
        files += [GPS / (name + '.java') for name in ['GpsTileData', 'GpsTileCodec', 'GpsTileLoad', 'GpsTileRead', 'GpsTileWrite', 'GpsTileStore']]
        files.append(ROOT / 'tools/ai/gps-tests/GpsIoQueueCheck.java')
        classes = work / 'classes'
        classes.mkdir()
        subprocess.run([str(javac), '-encoding', 'UTF-8', '-d', str(classes), *map(str, files)], check=True)
        subprocess.run([str(java), '-Xmx256m', '-cp', str(classes), 'com.yourname.radaraddon.client.worldmap.GpsStorageProbe', str(work)], check=True)
        subprocess.run([str(java), '-XX:-DoEscapeAnalysis', '-cp', str(classes), 'com.yourname.radaraddon.gps.GpsIoQueueCheck'], check=True)


if __name__ == '__main__':
    main()
