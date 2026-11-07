"""Compile and exercise the production replay codec without Minecraft or a running world."""
from pathlib import Path
import os
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
PACKAGE = ROOT / "src/main/java/com/yourname/radaraddon/client/observer/replay"
JAVA = r'''
package com.yourname.radaraddon.client.observer.replay;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

public final class ReplayProbe {
    static int checks;
    interface Job { void run() throws Exception; }
    static void ok(boolean b, String why) { checks++; if (!b) throw new AssertionError(why); }
    static void rejects(Job job, String why) throws Exception {
        checks++; try { job.run(); } catch (IOException expected) { return; }
        throw new AssertionError("accepted " + why);
    }
    static ReplayVec3 v(double x,double y,double z) { return new ReplayVec3(x,y,z); }
    static ReplayBody body(long id) {
        return new ReplayBody(id,"试验飞机",4,2,8,2,v(-2,-1,-4),
            List.of(new ReplayBlock(0,0,0,"{Name:\"minecraft:iron_block\"}"),new ReplayBlock(1,0,0,"{Name:\"minecraft:glass\"}")),true,"初始外观");
    }
    static ReplayPose pose(long id,double x) { return new ReplayPose(id,v(x,80,4),v(0,0,1),v(0,1,0),v(-1,0,0)); }
    static ReplayFrame frame(long time,double x) { return new ReplayFrame(time,List.of(pose(7,x)),List.of(new ReplayProjectile(new UUID(1,2),"radaraddon:missile",v(x+5,80,4)))); }
    static ReplayClip clip(List<ReplayFrame> frames) { return new ReplayClip(1,"minecraft:overworld",1700000000000L,"用户停止",List.of(body(7)),frames); }
    static byte[] unpack(Path path) throws Exception { try(var in=new GZIPInputStream(Files.newInputStream(path))) { return in.readAllBytes(); } }
    static void pack(Path path,byte[] data) throws Exception { try(var out=new GZIPOutputStream(Files.newOutputStream(path))) { out.write(data); } }
    static void intAt(byte[] data,int at,int value) { java.nio.ByteBuffer.wrap(data).putInt(at,value); }
    public static void main(String[] args) throws Exception {
        Path dir=Path.of(args[0]), file=dir.resolve("roundtrip.rarpl");
        ReplayClip source=clip(List.of(frame(0,1),frame(100,3),frame(200,9)));
        ReplayIO.write(file,source);
        ReplayClip read=ReplayIO.read(file);
        ok(source.equals(read),"production gzip round trip including poses, model states, projectile UUIDs");
        ok(read.durationMillis()==200,"duration");
        for(long t=-10;t<=210;t++) ok(read.floorFrame(t)==(t<100?0:t<200?1:2),"seek floor " + t);
        ok(clip(List.of()).floorFrame(0)==-1,"empty seek");
        ok(clip(List.of()).durationMillis()==0,"empty duration");
        byte[] original=Files.readAllBytes(file);
        rejects(()->ReplayIO.write(file,source),"overwrite existing replay");
        ok(Arrays.equals(original,Files.readAllBytes(file)),"atomic target unchanged");
        try(var ls=Files.list(dir)) { ok(ls.noneMatch(p->p.toString().endsWith(".partial")),"no partial artifact after success"); }
        Path invalid=dir.resolve("invalid.rarpl");
        rejects(()->ReplayIO.write(invalid,clip(List.of(frame(100,1),frame(99,2)))),"out of order time");
        ok(!Files.exists(invalid),"invalid clip never published");
        rejects(()->ReplayIO.validate(clip(List.of(frame(0,1),frame(0,2)))),"duplicate timestamps");
        rejects(()->ReplayIO.validate(clip(List.of(frame(-1,1)))),"negative timestamp");
        rejects(()->ReplayIO.validate(clip(List.of(frame(600001,1)))),"overlong clip");
        rejects(()->ReplayIO.validate(clip(List.of(frame(0,Double.NaN)))),"NaN world position");
        rejects(()->ReplayIO.validate(clip(List.of(frame(0,Double.POSITIVE_INFINITY)))),"infinite position");
        rejects(()->ReplayIO.validate(clip(List.of(frame(0,30000001)))),"out of world position");
        ReplayPose zero=new ReplayPose(7,v(0,0,0),v(0,0,0),v(0,1,0),v(0,0,1));
        rejects(()->ReplayIO.validate(clip(List.of(new ReplayFrame(0,List.of(zero),List.of())))),"degenerate basis");
        rejects(()->ReplayIO.validate(clip(List.of(new ReplayFrame(0,List.of(pose(8,0)),List.of())))),"unknown pose body");
        rejects(()->ReplayIO.validate(clip(List.of(new ReplayFrame(0,List.of(pose(7,0),pose(7,1)),List.of())))),"duplicate pose id");
        ReplayProjectile shot=new ReplayProjectile(new UUID(1,2),"test:shot",v(0,0,0));
        rejects(()->ReplayIO.validate(clip(List.of(new ReplayFrame(0,List.of(),List.of(shot,shot))))),"duplicate projectile id");
        ReplayBody duplicate=new ReplayBody(7,"x",4,2,8,0,v(0,0,0),List.of(new ReplayBlock(1,1,1,"a"),new ReplayBlock(1,1,1,"b")),false,"partial");
        rejects(()->ReplayIO.validate(new ReplayClip(1,"minecraft:overworld",1,"",List.of(duplicate),List.of())),"duplicate model cell");
        ReplayBody partial=new ReplayBody(7,"x",4,2,8,0,v(-2,-1,-4),List.of(),false,"未加载格 100");
        ReplayClip partialClip=new ReplayClip(1,"minecraft:overworld",1,"limit",List.of(partial),List.of());
        Path partialFile=dir.resolve("partial.rarpl"); ReplayIO.write(partialFile,partialClip);
        ok(!ReplayIO.read(partialFile).bodies().get(0).appearanceComplete(),"incomplete geometry survives disk roundtrip");
        byte[] data=unpack(file);
        Path bad=dir.resolve("bad.rarpl");
        Files.write(bad,Arrays.copyOf(original,original.length-5)); rejects(()->ReplayIO.read(bad),"truncated gzip trailer");
        pack(bad,Arrays.copyOf(data,data.length-8)); rejects(()->ReplayIO.read(bad),"truncated payload");
        pack(bad,Arrays.copyOf(data,7)); rejects(()->ReplayIO.read(bad),"short header");
        byte[] mutated=data.clone(); intAt(mutated,0,123); pack(bad,mutated); rejects(()->ReplayIO.read(bad),"bad magic");
        mutated=data.clone(); intAt(mutated,4,999); pack(bad,mutated); rejects(()->ReplayIO.read(bad),"unsupported version");
        mutated=data.clone(); intAt(mutated,8,Integer.MAX_VALUE); pack(bad,mutated); rejects(()->ReplayIO.read(bad),"oversized dimension before allocation");
        mutated=data.clone(); intAt(mutated,8,-1); pack(bad,mutated); rejects(()->ReplayIO.read(bad),"negative string length");
        mutated=data.clone(); mutated[12]=(byte)0xff; pack(bad,mutated); rejects(()->ReplayIO.read(bad),"invalid UTF8");
        pack(bad,Arrays.copyOf(data,data.length+1)); rejects(()->ReplayIO.read(bad),"trailing data");
        // A tiny compressed file cannot inflate past the production hard byte budget.
        Path expansion=dir.resolve("expansion.gz");
        try(var out=new GZIPOutputStream(Files.newOutputStream(expansion))) {
            byte[] zeros=new byte[8192]; for(long n=0;n<=ReplayLimits.MAX_DECODED_BYTES;n+=zeros.length) out.write(zeros);
        }
        rejects(()->{try(var in=new ReplayLimitedInput(new GZIPInputStream(Files.newInputStream(expansion)))) { byte[] b=new byte[8192]; while(in.read(b)!=-1) {} }},"gzip expansion budget");
        Path huge=dir.resolve("huge.rarpl");
        try(var raf=new RandomAccessFile(huge.toFile(),"rw")) { raf.setLength(ReplayLimits.MAX_FILE_BYTES+1); }
        rejects(()->ReplayIO.read(huge),"compressed file size cap");
        Path game=dir.resolve("game"), recordings=ReplayIO.directory(game); Files.createDirectories(recordings);
        Files.copy(file,recordings.resolve("20260101-000000-a.rarpl")); Files.copy(file,recordings.resolve("20260201-000000-b.rarpl"));
        Files.createDirectories(recordings.resolve("nested.rarpl")); Files.writeString(recordings.resolve("ignored.txt"),"ignore");
        List<Path> listing=ReplayIO.listAsync(game).join();
        ok(listing.size()==2 && listing.get(0).getFileName().toString().startsWith("202602"),"local nonrecursive sorted listing");
        ok(ReplayIO.readAsync(listing.get(0)).join().equals(source),"asynchronous read");
        Path saved=ReplayIO.saveAsync(game,source).join(); ok(Files.isRegularFile(saved),"asynchronous atomic save");
        ok(ReplayIO.read(saved).equals(source),"saved async file decodes");
        List<ReplayFrame> tooMany=Collections.nCopies(ReplayLimits.MAX_FRAMES+1,frame(0,0));
        rejects(()->ReplayIO.validate(clip(tooMany)),"frame count cap");
        List<ReplayBody> manyBodies=new ArrayList<>(); for(int i=1;i<=129;i++) manyBodies.add(body(i));
        rejects(()->ReplayIO.validate(new ReplayClip(1,"minecraft:overworld",1,"",manyBodies,List.of())),"body count cap");
        rejects(()->ReplayIO.validate(new ReplayClip(1,"bad dimension",1,"",List.of(),List.of())),"bad dimension syntax");
        rejects(()->ReplayIO.validate(new ReplayClip(1,"test:world",1,"x".repeat(1025),List.of(),List.of())),"long metadata");
        Map<String,String> paints=new LinkedHashMap<>(); paints.put("top", "{Name:\"minecraft:oak_log\",Properties:{axis:\"x\"}}"); paints.put("bottom", "{Name:\"minecraft:red_concrete\"}");
        ReplayBlock painted=new ReplayBlock(0,0,0,"{Name:\"copyfoxies:copycat_slope\"}",paints);
        paints.clear();ok(painted.materials().size()==2,"material snapshot copied immutably");
        ReplayBody paintedBody=new ReplayBody(7,"paint",2,2,2,2,v(0,0,0),List.of(painted),true,"");
        ReplayClip v4=new ReplayClip(4,"minecraft:overworld",1,"",List.of(paintedBody),List.of());
        Path paintFile=dir.resolve("paint-v4.rarpl");ReplayIO.write(paintFile,v4);ok(v4.equals(ReplayIO.read(paintFile)),"v4 material state properties and part names roundtrip");
        rejects(()->ReplayIO.validate(new ReplayClip(3,"minecraft:overworld",1,"",List.of(paintedBody),List.of())),"v3 cannot silently discard visual materials");
        Map<String,String> hugeMaterials=new HashMap<>();for(int i=0;i<33;i++)hugeMaterials.put("part"+i,"state");
        for(Map<String,String> invalidMaterials:List.of(hugeMaterials,Map.of("bad key","state"),Map.of("x".repeat(65),"state"),Map.of("part","x".repeat(1025)),Map.of("part",""))) {
            var invalidBody=new ReplayBody(7,"paint",2,2,2,2,v(0,0,0),List.of(new ReplayBlock(0,0,0,"s",invalidMaterials)),true,"");
            rejects(()->ReplayIO.validate(new ReplayClip(4,"minecraft:overworld",1,"",List.of(invalidBody),List.of())),"bounded material map rejects "+invalidMaterials.size());
        }
        byte[] paintBytes=unpack(paintFile);Path truncatedPaint=dir.resolve("truncated-paint.rarpl");pack(truncatedPaint,Arrays.copyOf(paintBytes,paintBytes.length-7));rejects(()->ReplayIO.read(truncatedPaint),"truncated material recording");
        // Locate the material count directly after the first cell state, then prove the reader caps before allocation.
        var parsed=new DataInputStream(new ByteArrayInputStream(paintBytes));parsed.readInt();parsed.readInt();
        for(int i=0;i<1;i++)parsed.skipNBytes(parsed.readInt());parsed.readLong();
        for(int i=0;i<3;i++)parsed.skipNBytes(parsed.readInt());parsed.readInt();parsed.readInt();parsed.readInt();parsed.readLong();parsed.skipNBytes(parsed.readInt());
        parsed.skipNBytes(24+4+24+1);parsed.skipNBytes(parsed.readInt());parsed.readInt();parsed.skipNBytes(12);parsed.skipNBytes(parsed.readInt());
        int materialCountAt=paintBytes.length-parsed.available();byte[] badCount=paintBytes.clone();intAt(badCount,materialCountAt,33);Path badMaterials=dir.resolve("bad-material-count.rarpl");pack(badMaterials,badCount);rejects(()->ReplayIO.read(badMaterials),"reader rejects 33 materials before allocating");
        System.out.println("PASS: " + checks + " replay codec/seek/bounds/atomic IO checks (production Java; game capture/render NOT_RUN)");
    }
}
'''


def main():
    java_home = Path(os.environ.get("JAVA_HOME", "C:/Program Files/BellSoft/LibericaJDK-17"))
    javac = java_home / "bin/javac.exe"
    java = java_home / "bin/java.exe"
    if not javac.exists():
        javac = shutil.which("javac")
        java = shutil.which("java")
    names = ["ReplayVec3", "ReplayBlock", "ReplayBody", "ReplayPose", "ReplayProjectile", "ReplayVanish", "ReplayFrame", "ReplayClip", "ReplayLimits", "ReplayReadBudget", "ReplayLimitedInput", "ReplayIO"]
    with tempfile.TemporaryDirectory(prefix="observer-replay-") as temp:
        work = Path(temp)
        probe = work / "ReplayProbe.java"
        probe.write_text(JAVA, encoding="utf-8")
        classes = work / "classes"
        classes.mkdir()
        subprocess.run([str(javac), "-encoding", "UTF-8", "-d", str(classes), str(PACKAGE.parents[2]/'observer/ReplayCombatEvent.java'), *[str(PACKAGE / (n + ".java")) for n in names], str(probe)], check=True)
        subprocess.run([str(java), "-Xmx256m", "-cp", str(classes), "com.yourname.radaraddon.client.observer.replay.ReplayProbe", str(work)], check=True)


if __name__ == "__main__":
    main()
