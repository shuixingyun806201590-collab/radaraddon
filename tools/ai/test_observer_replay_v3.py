"""Replay v3 (OBS-03): kind palette + UUID table, per-projectile velocity, disappearance events.

Compiles the production codec. Old-format compatibility uses the v2-era production ReplayIO from git (the OBS-02 merge
979b2070) to write real v1/v2 files, then the current code reads them. No Minecraft or world.
"""
from pathlib import Path
import subprocess
import tempfile
from test_munition_terrain import java_tools

ROOT = Path(__file__).resolve().parents[2]
REL = "src/main/java/com/yourname/radaraddon/client/observer/replay"
PACKAGE = ROOT / REL
OLD_COMMIT = "979b2070"
OLD_NAMES = ["ReplayVec3", "ReplayBlock", "ReplayBody", "ReplayPose", "ReplayProjectile", "ReplayFrame", "ReplayClip",
             "ReplayLimits", "ReplayReadBudget", "ReplayLimitedInput", "ReplayIO"]
NEW_NAMES = OLD_NAMES[:5] + ["ReplayVanish"] + OLD_NAMES[5:]

COMMON = r'''
    static ReplayVec3 v(double x,double y,double z){return new ReplayVec3(x,y,z);}
    static ReplayBody body(long id){return new ReplayBody(id,"试验飞机",4,2,8,2,v(-2,-1,-4),List.of(new ReplayBlock(0,0,0,"{Name:\"minecraft:iron_block\"}")),true,"初始外观");}
    static ReplayPose pose(long id,double x){return new ReplayPose(id,v(x,80,4),v(0,0,1),v(0,1,0),v(-1,0,0));}
'''

OLD_WRITER = r'''
package com.yourname.radaraddon.client.observer.replay;
import java.nio.file.*;import java.util.*;
public final class OldWriter {
''' + COMMON + r'''
    public static void main(String[] a) throws Exception {
        Path dir=Path.of(a[0]);
        List<ReplayFrame> frames=new ArrayList<>();
        for(int i=0;i<5;i++)frames.add(new ReplayFrame(i*100L,List.of(pose(7,i)),i<4?List.of(new ReplayProjectile(new UUID(1,2),"test:missile",v(10+i*10,80,4))):List.of()));
        ReplayIO.write(dir.resolve("old-v1.rarpl"),new ReplayClip(1,"minecraft:overworld",1,"stop",List.of(body(7)),frames));
        ReplayIO.write(dir.resolve("old-v2.rarpl"),new ReplayClip(2,"minecraft:overworld",1,"stop",List.of(body(7)),frames,"server_1"));
        System.out.println("old writer produced v1/v2");
    }
}
'''

PROBE = r'''
package com.yourname.radaraddon.client.observer.replay;
import java.io.*;import java.nio.file.*;import java.util.*;import java.util.zip.*;
public final class V3Probe {
    static int checks;interface Job{void run()throws Exception;}
    static void ok(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
    static void rejects(Job job,String why)throws Exception{checks++;try{job.run();}catch(IOException expected){return;}throw new AssertionError("accepted "+why);}
''' + COMMON + r'''
    static UUID A=new UUID(1,2),B=new UUID(3,4),C=new UUID(5,6);
    static ReplayProjectile shot(UUID id,String kind,double x,double vx){return new ReplayProjectile(id,kind,v(x,80,4),v(vx,0,0));}
    static ReplayClip v3(List<ReplayFrame> frames){return new ReplayClip(3,"minecraft:overworld",1,"stop",List.of(body(7)),frames,"server_1");}
    static List<ReplayFrame> sample(){
        List<ReplayFrame> f=new ArrayList<>();
        f.add(new ReplayFrame(0,List.of(pose(7,0)),List.of(shot(A,"test:missile",0,100),shot(B,"test:shell",50,-20))));
        f.add(new ReplayFrame(100,List.of(pose(7,1)),List.of(shot(A,"test:missile",10,100)),List.of(new ReplayVanish(B,"test:shell",v(50,80,4)))));
        f.add(new ReplayFrame(200,List.of(pose(7,2)),List.of(shot(A,"test:missile",20,100),shot(C,"test:missile",0,300))));
        f.add(new ReplayFrame(300,List.of(pose(7,3)),List.of(),List.of(new ReplayVanish(A,"test:missile",v(20,80,4)),new ReplayVanish(C,"test:missile",v(0,80,4)))));
        return f;
    }
    static byte[] unpack(Path p)throws Exception{try(var in=new GZIPInputStream(Files.newInputStream(p))){return in.readAllBytes();}}
    static void pack(Path p,byte[] d)throws Exception{Files.deleteIfExists(p);try(var out=new GZIPOutputStream(Files.newOutputStream(p))){out.write(d);}}
    public static void main(String[] a)throws Exception{
        Path dir=Path.of(a[0]);
        ok(ReplayLimits.VERSION>=3,"v3 remains within supported replay versions");
        ReplayClip source=v3(sample());Path file=dir.resolve("v3.rarpl");ReplayIO.write(file,source);ReplayClip read=ReplayIO.read(file);
        ok(source.equals(read),"v3 round trip: velocities, vanish events, kinds, UUIDs");
        ReplayProjectile a0=read.frames().get(0).projectiles().get(0),a2=read.frames().get(2).projectiles().get(0),c2=read.frames().get(2).projectiles().get(1);
        ok(a0.id()==a2.id()&&a0.kind()==a2.kind()&&a0.kind()==c2.kind(),"decoded v3 frames share UUID and kind objects (palette/table)");
        ok(read.frames().get(3).vanished().get(0).id()==a0.id(),"vanish events share the table UUID");
        byte[] data=unpack(file);
        for(int n=0;n<data.length;n++){final int k=n;Path cut=dir.resolve("cut.rarpl");pack(cut,Arrays.copyOf(data,k));rejects(()->ReplayIO.read(cut),"truncated v3 at "+k);}
        Path extra=dir.resolve("extra.rarpl");pack(extra,Arrays.copyOf(data,data.length+1));rejects(()->ReplayIO.read(extra),"trailing byte");
        // locate the kind palette / table indices by re-encoding with a known layout: header ints follow the strings
        int kindCountAt=-1;for(int i=0;i+4<=data.length;i++){if(java.nio.ByteBuffer.wrap(data).getInt(i)==2&&i+8<=data.length&&java.nio.ByteBuffer.wrap(data).getInt(i+4)=="test:missile".getBytes().length){kindCountAt=i;break;}}
        ok(kindCountAt>0,"found kind palette");
        byte[] badKinds=data.clone();java.nio.ByteBuffer.wrap(badKinds).putInt(kindCountAt,ReplayLimits.MAX_KINDS+1);Path bk=dir.resolve("bk.rarpl");pack(bk,badKinds);rejects(()->ReplayIO.read(bk),"kind palette over cap");
        int tableAt=kindCountAt+4+4+"test:missile".length()+4+"test:shell".length();
        ok(java.nio.ByteBuffer.wrap(data).getInt(tableAt)==3,"UUID table has three rows");
        byte[] badRow=data.clone();java.nio.ByteBuffer.wrap(badRow).putInt(tableAt+4+16,7);Path br=dir.resolve("br.rarpl");pack(br,badRow);rejects(()->ReplayIO.read(br),"kind index out of range");
        byte[] dupRow=data.clone();System.arraycopy(data,tableAt+4,dupRow,tableAt+4+20,16);Path dr=dir.resolve("dr.rarpl");pack(dr,dupRow);rejects(()->ReplayIO.read(dr),"duplicate UUID row");
        byte[] nan=data.clone();int velAt=-1;for(int i=0;i+8<=nan.length;i++)if(java.nio.ByteBuffer.wrap(nan).getDouble(i)==100.0){velAt=i;break;}
        ok(velAt>0,"found a stored velocity");java.nio.ByteBuffer.wrap(nan).putDouble(velAt,Double.NaN);Path nv=dir.resolve("nv.rarpl");pack(nv,nan);rejects(()->ReplayIO.read(nv),"NaN velocity");
        rejects(()->ReplayIO.validate(v3(List.of(new ReplayFrame(0,List.of(),List.of(new ReplayProjectile(A,"k",v(0,0,0))))))),"v3 needs a velocity");
        rejects(()->ReplayIO.validate(v3(List.of(new ReplayFrame(0,List.of(),List.of(shot(A,"k",0,ReplayLimits.MAX_SPEED*2)))))),"implausible speed");
        rejects(()->ReplayIO.validate(new ReplayClip(2,"minecraft:overworld",1,"",List.of(),List.of(new ReplayFrame(0,List.of(),List.of(shot(A,"k",0,1)))))),"v2 cannot silently drop velocity");
        rejects(()->ReplayIO.validate(new ReplayClip(2,"minecraft:overworld",1,"",List.of(),List.of(new ReplayFrame(0,List.of(),List.of(),List.of(new ReplayVanish(A,"k",v(0,0,0))))))),"v2 cannot silently drop vanish events");
        rejects(()->ReplayIO.validate(v3(List.of(new ReplayFrame(0,List.of(),List.of(shot(A,"k",0,1)),List.of(new ReplayVanish(A,"k",v(0,0,0))))))),"vanished and present in one frame");
        rejects(()->ReplayIO.validate(v3(List.of(new ReplayFrame(0,List.of(),List.of(),List.of(new ReplayVanish(A,"k",v(0,0,0)),new ReplayVanish(A,"k",v(1,0,0))))))),"duplicate vanish");
        rejects(()->ReplayIO.validate(v3(List.of(new ReplayFrame(0,List.of(),List.of(shot(A,"one",0,1))),new ReplayFrame(100,List.of(),List.of(shot(A,"two",0,1)))))),"one UUID with two kinds");
        List<ReplayProjectile> many=new ArrayList<>();for(int i=0;i<ReplayLimits.MAX_KINDS+1;i++)many.add(shot(new UUID(9,i),"kind:"+i,i,1));
        List<ReplayFrame> manyFrames=new ArrayList<>();for(int i=0;i<many.size();i+=128)manyFrames.add(new ReplayFrame(i,List.of(),many.subList(i,Math.min(many.size(),i+128))));
        rejects(()->ReplayIO.validate(v3(manyFrames)),"more than 256 kinds");
        ReplayClip old1=ReplayIO.read(dir.resolve("old-v1.rarpl")),old2=ReplayIO.read(dir.resolve("old-v2.rarpl"));
        ok(old1.version()==1&&old2.version()==2&&old2.mapKey().equals("server_1"),"files written by the v2-era code still read");
        ok(old1.bodies().get(0).airframeId()==old1.bodies().get(0).id()&&old2.bodies().get(0).airframeId()==old2.bodies().get(0).id(),"old recordings default each hull to its own ID");
        ok(old1.frames().size()==5&&old1.frames().get(3).projectiles().get(0).position().equals(v(40,80,4)),"old projectile positions intact");
        ok(old1.frames().get(0).projectiles().get(0).velocity()==null&&old1.frames().get(4).vanished().isEmpty(),"old files carry no stored velocity/vanish (derived on use)");
        ReplayMunitionTrack track=ReplayMunitionTrack.of(old1,new UUID(1,2));
        ok(track!=null&&track.startTime()==0&&track.endTime()==300&&track.end().equals(v(40,80,4)),"old-file track ends at its last sample");
        ok(Math.abs(track.velocity(150).x()-100)<1e-9,"old-file velocity derived from neighbours (Catmull-Rom): 100 blocks/s");
        Path rewritten=dir.resolve("old-v2-again.rarpl");ReplayIO.write(rewritten,old2);ok(ReplayIO.read(rewritten).equals(old2),"v2 clips still write and read as v2");
        System.out.println("PASS: "+checks+" replay v3 codec/compat checks (production Java; game NOT_RUN)");
    }
}
'''


def run(cmd):
    subprocess.run(cmd, check=True)


def main():
    javac, java = java_tools()
    with tempfile.TemporaryDirectory(prefix="observer-replay-v3-") as temp:
        work = Path(temp)
        old_src = work / "old"
        old_src.mkdir()
        for name in OLD_NAMES:
            text = subprocess.run(["git", "-C", str(ROOT), "show", f"{OLD_COMMIT}:{REL}/{name}.java"], check=True,
                                  capture_output=True).stdout
            (old_src / f"{name}.java").write_bytes(text)
        (old_src / "OldWriter.java").write_text(OLD_WRITER, encoding="utf-8")
        old_classes = work / "old-classes"
        old_classes.mkdir()
        run([javac, "-encoding", "UTF-8", "-d", str(old_classes), *map(str, old_src.glob("*.java"))])
        run([java, "-cp", str(old_classes), "com.yourname.radaraddon.client.observer.replay.OldWriter", str(work)])
        probe = work / "V3Probe.java"
        probe.write_text(PROBE, encoding="utf-8")
        classes = work / "classes"
        classes.mkdir()
        sources = [PACKAGE / f"{n}.java" for n in NEW_NAMES] + [PACKAGE / "ReplayMunitionTrack.java", PACKAGE / "ReplayTrailWindow.java",
                                                                 PACKAGE / "ReplayTrailSegment.java", PACKAGE / "ReplayTrailFade.java", PACKAGE / "ReplayDecoys.java"]
        run([javac, "-encoding", "UTF-8", "-d", str(classes), str(PACKAGE.parents[2]/'observer/ReplayCombatEvent.java'), *map(str, sources), str(probe)])
        run([java, "-Xmx256m", "-cp", str(classes), "com.yourname.radaraddon.client.observer.replay.V3Probe", str(work)])


if __name__ == "__main__":
    main()
