"""OBS-07 server recording: pure-Java checks with the real client replay codec.

Compiles the production observer/record classes, ObserverFeedShip/Shot/Target and the client replay codec (ReplayIO and its records,
no Minecraft types) and checks:
  - a server segment written by ReplayRecordStore decodes with the client's ReplayIO.read (bodies, poses at the frozen anchor,
    rounds, vanish events, kinds); every truncation of the file and a short frame stream are rejected;
  - segment rolls: 5 min / 1501 frames, 128 bodies with crew always admitted (uncrewed capped at 96 slots), munition/kind tables,
    the decoded budget (a budget-full segment still decodes within the client's 96 MiB);
  - every crewed hull is in every frame across rolls, with 200 uncrewed hulls competing;
  - the session stops itself at exactly 2 h of ticks (24 five-minute segments, all readable, manifest finished);
  - retention deletes the oldest recordings, never the active one, never foreign files; crash recovery drops open frames;
  - IO runs on radaraddon-server-replay-io only; a stalled IO thread never blocks frame(...), backlog is reported, nothing is lost;
  - ReplayDownload reassembly (order, ticket, size) and ReplayIO.importAsync (only decodable files are published);
  - mutation run: each listed source mutation must make this harness fail.
Game behaviour (VS poses, real ticks, network) is not claimed: see the task card.
"""
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
from test_munition_terrain import java_tools

REPO = Path(__file__).resolve().parents[2]
SRC = REPO / 'src/main/java'
PKG = SRC / 'com/yourname/radaraddon'
FILES = sorted((PKG / 'observer/record').glob('ReplayRecord*.java'))
FILES = [f for f in FILES if f.name not in ('ReplayRecordServer.java', 'ReplayRecordArchive.java', 'ReplayRecordCommands.java')]
FILES += [PKG / 'observer' / n for n in ('ObserverFeedShip.java', 'ObserverFeedShot.java', 'ObserverTarget.java', 'ReplayCombatEvent.java', 'ReplayCombatBatch.java', 'ReplayCombatTape.java')]
FILES += [PKG / 'client/observer/replay' / n for n in (
    'ReplayIO.java', 'ReplayClip.java', 'ReplayFrame.java', 'ReplayBody.java', 'ReplayProjectile.java', 'ReplayPose.java', 'ReplayLimits.java',
    'ReplayBlock.java', 'ReplayVanish.java', 'ReplayVec3.java', 'ReplayLimitedInput.java', 'ReplayReadBudget.java', 'ReplayDownload.java')]

HARNESS = r'''
package com.yourname.radaraddon.observer.record;
import com.yourname.radaraddon.observer.*;
import com.yourname.radaraddon.client.observer.replay.*;
import java.nio.file.*;import java.util.*;import java.util.concurrent.*;import java.io.*;
public class RecordChecks {
 static int cases;static void check(boolean b,String why){if(!b)throw new AssertionError(why);cases++;}
 static ObserverFeedShip hull(long id,double x,double y,double z,double yaw,double grow){double c=Math.cos(yaw),s=Math.sin(yaw);
  return new ObserverFeedShip(id,-5-grow,-2,-10,5,2,10,x,y,z,(float)c,0,(float)s,0,1,0,(float)-s,0,(float)c);}
 static ReplayRecordHull crew(long id,double x){return new ReplayRecordHull(hull(id,x,64,0,0,0),true,0,"玩家机 "+id,3);}
 static ReplayRecordHull ai(long id,double x){return new ReplayRecordHull(hull(id,x,64,500,0,0),false,1000,"AI "+id,5);}
 static ObserverFeedShot shot(UUID id,String kind,double x){return new ObserverFeedShot(id,kind,x,70,5,300,-2,0);}
 static Path temp;
 static ReplayClip writeRead(ReplayRecordSegment seg,List<byte[]> frames,String reason)throws Exception{
  Path dir=Files.createTempDirectory(temp,"seg");String file=ReplayRecordStore.segmentFile(seg.dimension,seg.index);
  try(OutputStream o=ReplayRecordStore.openFrames(dir,file)){for(byte[] f:frames)ReplayRecordStore.append(o,f);}
  ReplayRecordStore.writeSegment(dir,file,seg.header(reason));return ReplayIO.read(dir.resolve(file));}
 static boolean rejects(Path f){try{ReplayIO.read(f);return false;}catch(IOException ok){return true;}}
 static void await(ReplayRecordWriter w){check(w.drain(60000),"IO drained");}
 static List<ReplayRecordEvent> events(ReplayRecordWriter w){List<ReplayRecordEvent> out=new ArrayList<>();for(ReplayRecordEvent e;(e=w.poll())!=null;)out.add(e);return out;}

 static void codec()throws Exception{
  ReplayRecordSegment seg=new ReplayRecordSegment("minecraft:overworld",0,1000,1_700_000_000_000L);List<byte[]> frames=new ArrayList<>();
  UUID a=UUID.randomUUID(),b=UUID.randomUUID(),d=UUID.randomUUID();
  frames.add(seg.frame(1000,List.of(crew(7,100),ai(9,-300)),List.of(shot(a,"createbigcannons:he_shell",1),shot(d,"radaraddon:decoy_flare",2))));
  // hull 7 grows its shipyard box by 4 on -x: the pose must stay on the anchor frozen at first sight
  frames.add(seg.frame(1004,List.of(new ReplayRecordHull(hull(7,110,64,0,Math.PI/2,4),true,0,"",0)),List.of(shot(a,"createbigcannons:he_shell",30),shot(b,"test:missile",3))));
  frames.add(seg.frame(1008,List.of(crew(7,120)),List.of(shot(b,"test:missile",9))));
  for(byte[] f:frames)check(f!=null&&f!=ReplayRecordSegment.ROLL,"frames accepted");
  check(seg.frame(1008,List.of(crew(7,1)),List.of())==null,"same tick adds nothing");
  ReplayClip clip=writeRead(seg,frames,"测试停止");
  check(clip.version()==5&&clip.dimension().equals("minecraft:overworld")&&clip.startedAtEpochMs()==1_700_000_000_000L&&clip.stopReason().equals("测试停止"),"header decodes in the client codec");
  check(clip.bodies().size()==2&&clip.bodies().get(0).id()==7&&clip.bodies().get(0).name().equals("玩家机 7")&&clip.bodies().get(1).facing()==5,"bodies: id, name, facing");
  check(clip.bodies().get(0).blocks().isEmpty()&&!clip.bodies().get(0).appearanceComplete()&&clip.bodies().get(0).appearanceNote().equals(ReplayRecordLimits.BODY_NOTE),"no blocks, honest note");
  check(Math.abs(clip.bodies().get(0).sizeX()-10)<1e-9&&Math.abs(clip.bodies().get(0).originOffset().x()+5)<1e-9,"size and origin offset");
  check(clip.frames().size()==3&&clip.frames().get(0).timeMillis()==0&&clip.frames().get(1).timeMillis()==200&&clip.frames().get(2).timeMillis()==400,"frame times from the segment start, 5 Hz");
  ReplayPose p0=clip.frames().get(0).poses().get(0);check(p0.id()==7&&Math.abs(p0.position().x()-100)<1e-9&&Math.abs(p0.axisX().x()-1)<1e-6,"first pose at the centre");
  ReplayPose p1=clip.frames().get(1).poses().get(0);
  // anchor (0,0,0) local; grown box centre is (-2,0,0): anchor = centre + 2 local x; yaw 90 deg: local x is world +z
  check(Math.abs(p1.position().x()-110)<1e-6&&Math.abs(p1.position().z()-2)<1e-6,"grown box: pose stays on the frozen anchor along the hull's own axis ("+p1.position()+")");
  check(clip.frames().get(0).projectiles().size()==2&&clip.frames().get(0).projectiles().get(1).kind().equals("radaraddon:decoy_flare"),"rounds and decoys");
  check(Math.abs(clip.frames().get(0).projectiles().get(0).velocity().x()-300)<1e-3,"round velocity");
  check(clip.frames().get(1).vanished().size()==1&&clip.frames().get(1).vanished().get(0).id().equals(d)&&Math.abs(clip.frames().get(1).vanished().get(0).position().x()-2)<1e-9,"vanish at last seen position");
  check(clip.frames().get(2).vanished().size()==1&&clip.frames().get(2).vanished().get(0).id().equals(a),"second vanish");
  check(seg.munitions()==3,"munition table rows");
  // a round id whose kind changes keeps its first kind (codec rule), the frame drops the odd sample
  ReplayRecordSegment k=new ReplayRecordSegment("minecraft:overworld",0,0,0);byte[] f0=k.frame(0,List.of(),List.of(shot(a,"x:a",0)));byte[] f1=k.frame(4,List.of(),List.of(shot(a,"x:b",0)));
  ReplayClip kc=writeRead(k,List.of(f0,f1),"");check(kc.frames().get(1).projectiles().isEmpty()&&kc.frames().get(1).vanished().size()==1,"kind change: sample dropped, reported vanished");
  // too fast velocity is zeroed (codec MAX_SPEED)
  ReplayRecordSegment v=new ReplayRecordSegment("minecraft:overworld",0,0,0);byte[] fv=v.frame(0,List.of(),List.of(new ObserverFeedShot(UUID.randomUUID(),"x:a",0,0,0,30000,0,0)));
  check(writeRead(v,List.of(fv),"").frames().get(0).projectiles().get(0).velocity().x()==0,"implausible velocity zeroed");
  // truncation: every prefix of the file, and a frame stream shorter than the header's count
  Path dir=Files.createTempDirectory(temp,"cut");String file=ReplayRecordStore.segmentFile("minecraft:overworld",0);
  try(OutputStream o=ReplayRecordStore.openFrames(dir,file)){for(byte[] f:frames)ReplayRecordStore.append(o,f);}
  ReplayRecordStore.writeSegment(dir,file,seg.header("x"));byte[] whole=Files.readAllBytes(dir.resolve(file));
  for(int n=0;n<whole.length;n++){Path cut=dir.resolve("cut.rarpl");Files.write(cut,Arrays.copyOf(whole,n));check(rejects(cut),"truncated file at "+n+" rejected");}
  Path extra=dir.resolve("extra.rarpl");
  try(OutputStream o=ReplayRecordStore.openFrames(dir,"extra.rarpl")){o.write(frames.get(0));o.write(frames.get(1));}
  ReplayRecordStore.writeSegment(dir,"extra.rarpl",seg.header("x"));check(rejects(extra),"frame stream shorter than the header count rejected");
  try(OutputStream o=ReplayRecordStore.openFrames(dir,"long.rarpl")){for(byte[] f:frames)o.write(f);o.write(frames.get(2));}
  ReplayRecordStore.writeSegment(dir,"long.rarpl",seg.header("x"));check(rejects(dir.resolve("long.rarpl")),"extra frame bytes rejected");
  check(!Files.exists(dir.resolve(file+".frames")),"frames file removed after the segment is written");
  check(ReplayRecordLimits.SCOPE_NOTE.equals(new ReplayClip(5,"a:b",0,"",List.of(),List.of()).scopeNote()),"scope note equals the client's");
 }

 static void appearance()throws Exception{
  ReplayRecordSegment seg=new ReplayRecordSegment("minecraft:overworld",0,0,0);List<byte[]> frames=new ArrayList<>();
  ReplayRecordHull h=crew(7,100);frames.add(seg.frame(0,List.of(h),List.of()));
  ReplayRecordCell cell=new ReplayRecordCell(1,0,2,"{Name:\"copyfoxies:copycat_slope\"}",Map.of("upper","{Name:\"minecraft:red_concrete\"}"));
  ReplayRecordAppearance paint=new ReplayRecordAppearance(-5,-2,-10,10,4,20,List.of(cell),true,"初始外观",cell.cost());
  long before=seg.budget();frames.add(seg.frame(4,List.of(new ReplayRecordHull(h.pose(),true,0,h.name(),h.facing(),paint)),List.of()));
  check(seg.budget()>before+cell.cost(),"appearance charged to segment decoder budget");
  ReplayClip saved=writeRead(seg,frames,"model");ReplayBody b=saved.bodies().get(0);
  check(b.blocks().size()==1&&b.appearanceComplete(),"server saved model passes real v4 decoder");
  check(b.blocks().get(0).materials().equals(cell.materials()),"server Copyfox material survives file codec");
  check(b.blocks().get(0).x()==1&&b.originOffset().x()==-5,"model local cell and frozen offset survive");
  check(saved.frames().get(0).poses().get(0).position().equals(saved.frames().get(1).poses().get(0).position()),"late appearance never moves the frozen pose");
  var grown=new ReplayRecordHull(hull(7,100,64,0,0,4),true,0,"same",3,paint);
  frames.add(seg.frame(8,List.of(grown),List.of()));ReplayClip growing=writeRead(seg,frames,"grown");
  check(growing.bodies().get(0).originOffset().x()==-5&&growing.frames().get(2).poses().get(0).position().x()==102,"bounds change does not re-anchor captured geometry");
  ReplayRecordAppearance tooBig=new ReplayRecordAppearance(-5,-2,-10,10,4,20,List.of(cell),true,"large",ReplayRecordLimits.SEGMENT_DECODED_BUDGET);
  long budget=seg.budget();seg.appearance(7,tooBig);check(seg.budget()==budget&&seg.header("").bodies().get(0).appearance()==paint,"optional appearance never exceeds decoded budget");
 }

 static void rolls()throws Exception{
  ReplayRecordSegment s=new ReplayRecordSegment("minecraft:overworld",0,0,0);int n=0;byte[] last=null;
  for(long t=0;;t+=4){last=s.frame(t,List.of(crew(1,t)),List.of());if(last==ReplayRecordSegment.ROLL)break;n++;}
  check(n==1501&&s.durationMs()==300_000,"segment holds 5 minutes, 1501 frames ("+n+")");
  // sparse frames (one per 2 s): the 5-minute cap, not the frame cap, closes the segment
  ReplayRecordSegment sp=new ReplayRecordSegment("minecraft:overworld",0,0,0);int m=0;
  for(long t=0;;t+=40){if(sp.frame(t,List.of(crew(1,t)),List.of())==ReplayRecordSegment.ROLL)break;m++;}
  check(m==151&&sp.durationMs()==300_000,"sparse frames: 5-minute cap ("+m+")");
  // bodies: crew always gets a slot; uncrewed stop at 96
  ReplayRecordSegment b=new ReplayRecordSegment("minecraft:overworld",0,0,0);List<ReplayRecordHull> many=new ArrayList<>();
  for(int i=1;i<=200;i++)many.add(ai(i,i*10));b.frame(0,many,List.of());check(b.bodies()==96,"uncrewed hulls take at most 96 body slots ("+b.bodies()+")");
  List<ReplayRecordHull> crews=new ArrayList<>();for(int i=1001;i<=1032;i++)crews.add(crew(i,i));check(b.frame(4,crews,List.of())!=ReplayRecordSegment.ROLL&&b.bodies()==128,"32 crewed hulls fill the reserved slots");
  check(b.frame(8,List.of(crew(5000,0)),List.of())==ReplayRecordSegment.ROLL,"a new crewed hull in a full table rolls the segment");
  check(b.frame(8,List.of(ai(6000,0)),List.of())!=ReplayRecordSegment.ROLL,"a new uncrewed hull in a full table is left out instead");
  // a refused frame changes nothing
  int frames=b.frames();long budget=b.budget();b.frame(12,List.of(crew(5001,0)),List.of());check(b.frames()==frames&&b.budget()==budget&&!b.knows(5001),"a rolled frame leaves the tables unchanged");
  // kinds table
  ReplayRecordSegment k=new ReplayRecordSegment("minecraft:overworld",0,0,0);for(int i=0;i<256;i++)k.frame(i*4,List.of(),List.of(shot(UUID.randomUUID(),"k:"+i,0)));
  check(k.frame(2000,List.of(),List.of(shot(UUID.randomUUID(),"k:new",0)))==ReplayRecordSegment.ROLL,"257th kind rolls");
  // budget: 128 crewed + 256 rounds per frame until the decoded budget, then the file must decode within the client's budget
  ReplayRecordSegment big=new ReplayRecordSegment("minecraft:overworld",0,0,0);List<byte[]> bytes=new ArrayList<>();List<ReplayRecordHull> full=new ArrayList<>();
  for(int i=1;i<=128;i++)full.add(crew(i,i*20));
  for(long t=0;;t+=4){List<ObserverFeedShot> rounds=new ArrayList<>();for(int i=0;i<256;i++)rounds.add(shot(new UUID(t/4/40,i),"createbigcannons:armor_piercing_shell_"+(i%32),i));
   byte[] f=big.frame(t,full,rounds);if(f==ReplayRecordSegment.ROLL)break;bytes.add(f);}
  check(big.budget()<=ReplayRecordLimits.SEGMENT_DECODED_BUDGET&&bytes.size()>100&&bytes.size()<1501,"decoded budget rolls a crowded segment ("+bytes.size()+" frames)");
  ReplayClip clip=writeRead(big,bytes,"x");check(clip.frames().size()==bytes.size()&&clip.frames().get(0).poses().size()==128&&clip.frames().get(0).projectiles().size()==256,"a budget-full segment decodes in the client codec");
 }

 static void crewAlways()throws Exception{
  Path root=Files.createTempDirectory(temp,"crew");ReplayRecordWriter w=new ReplayRecordWriter();
  ReplayRecordSession s=new ReplayRecordSession(w,root,ReplayRecordStore.newId(0,"crew"),"crew","op",0,0);
  int rolled=0;for(long t=0;t<4*2000;t+=4){
   if(!s.due(t))continue;s.beginFrame(t);List<ReplayRecordHull> hulls=new ArrayList<>();
   for(int i=1;i<=40;i++)hulls.add(new ReplayRecordHull(hull(i,i*1000+t,64,0,0,0),true,0,"P"+i,3));            // 40 players, 1 km apart
   for(int i=0;i<200;i++)hulls.add(ai(10_000+(t/4)*7+i,i));                                                      // 200 ever-new AI hulls
   s.frame(t,"minecraft:overworld",hulls,List.of());}
  s.stop(8000,"x");await(w);events(w);
  ReplayRecordManifest m=ReplayRecordStore.list(root).get(0);check(m.finished()&&m.segments().size()>1,"AI churn rolled several segments ("+m.segments().size()+")");
  int frames=0;for(ReplayRecordSegmentInfo info:m.segments()){ReplayClip c=ReplayIO.read(root.resolve(m.id()).resolve(info.file()));
   for(ReplayFrame f:c.frames()){Set<Long> ids=new HashSet<>();for(ReplayPose p:f.poses())ids.add(p.id());for(long i=1;i<=40;i++)check(ids.contains(i),"crewed hull "+i+" in every frame");frames++;}}
  check(frames==2000,"no frame lost across rolls ("+frames+")");
 }

 static void twoHours()throws Exception{
  Path root=Files.createTempDirectory(temp,"2h");ReplayRecordWriter w=new ReplayRecordWriter();long start=5000;
  ReplayRecordSession s=new ReplayRecordSession(w,root,ReplayRecordStore.newId(0,"2h"),"两小时","op",1_700_000_000_000L,start);
  long t=start;String reason=null;
  for(;;t++){reason=s.autoStopReason(t);if(reason!=null)break;if(!s.due(t))continue;s.beginFrame(t);s.frame(t,"minecraft:overworld",List.of(crew(1,t%1000)),List.of());
   if(t%2000==0)for(ReplayRecordEvent e:events(w))s.accept(e);}
  check(t-start==ReplayRecordLimits.MAX_TICKS&&ReplayRecordLimits.MAX_TICKS==144_000&&reason.contains("2 小时"),"auto stop at exactly 2 h of ticks ("+(t-start)+")");
  s.stop(t,reason);check(s.stopped()&&!s.due(t+4),"stopped session takes no frames");await(w);for(ReplayRecordEvent e:events(w))s.accept(e);
  ReplayRecordManifest m=ReplayRecordStore.list(root).get(0);check(m.finished()&&m.stopReason().contains("2 小时")&&m.durationMs()==7_200_000,"manifest finished with the reason, 2:00:00");
  check(m.segments().size()==24,"24 five-minute segments ("+m.segments().size()+")");
  long sum=0;for(ReplayRecordSegmentInfo info:m.segments()){sum+=info.frames();check(info.durationMs()<=300_000,"segment ≤ 5 min");}
  check(sum==36_000,"36000 frames in 2 h at 5 Hz ("+sum+")");
  ReplayClip lastClip=ReplayIO.read(root.resolve(m.id()).resolve(m.segments().get(23).file()));
  check(lastClip.startedAtEpochMs()==1_700_000_000_000L+m.segments().get(23).startMs()&&lastClip.frames().size()>1000,"last segment readable, wall start offset");
  check(m.bytes()>0&&m.bytes()==s.bytesOnDisk(),"saved bytes reported back to the session");
 }

 static void retention()throws Exception{
  Path root=Files.createTempDirectory(temp,"keep");List<String> ids=new ArrayList<>();
  for(int i=0;i<5;i++){String id=ReplayRecordStore.newId(1_700_000_000_000L+i*3_600_000L,"r"+i);ids.add(id);Path d=root.resolve(id);
   ReplayRecordStore.writeManifest(d,new ReplayRecordManifest(id,"r"+i,"op",1_700_000_000_000L+i*3_600_000L,true,"",1000,List.of(new ReplayRecordSegmentInfo("minecraft:overworld",0,"minecraft_overworld-000.rarpl",1000,0,1000,1))));
   Files.write(d.resolve("minecraft_overworld-000.rarpl"),new byte[1000]);}
  Files.write(root.resolve(ids.get(1)).resolve("notes.txt"),new byte[10]);
  long each=ReplayRecordStore.size(root.resolve(ids.get(0)));
  List<String> gone=ReplayRecordStore.prune(root,each*3+20,ids.get(0));
  check(!gone.contains(ids.get(0))&&Files.exists(root.resolve(ids.get(0))),"the active recording is never deleted, even when oldest");
  check(gone.equals(List.of(ids.get(1),ids.get(2))),"oldest finished deleted first until under the cap: "+gone);
  check(Files.exists(root.resolve(ids.get(1)).resolve("notes.txt"))&&!Files.exists(root.resolve(ids.get(1)).resolve(ReplayRecordStore.MANIFEST)),"a foreign file is kept (and its directory)");
  check(!Files.exists(root.resolve(ids.get(2)))&&Files.exists(root.resolve(ids.get(4))),"newest kept");
  check(ReplayRecordStore.list(root).size()==3,"listing after retention");
  check(ReplayRecordStore.prune(root,Long.MAX_VALUE,"").isEmpty(),"under the cap nothing is deleted");
  // writer applies the 2 GiB rule (here a small cap) after each saved segment
  Path r2=Files.createTempDirectory(temp,"keep2");ReplayRecordWriter w=new ReplayRecordWriter(1);
  ReplayRecordSession a=new ReplayRecordSession(w,r2,ReplayRecordStore.newId(1000,"a"),"a","op",1000,0);a.beginFrame(0);a.frame(0,"minecraft:overworld",List.of(crew(1,0)),List.of());a.stop(4,"x");
  ReplayRecordSession b=new ReplayRecordSession(w,r2,ReplayRecordStore.newId(2000,"b"),"b","op",2000,0);b.beginFrame(0);b.frame(0,"minecraft:overworld",List.of(crew(1,0)),List.of());
  b.stop(4,"x");await(w);List<ReplayRecordEvent> ev=events(w);
  check(ReplayRecordStore.list(r2).size()==0||ReplayRecordStore.list(r2).get(0).id().equals(b.id()),"writer retention keeps only the newest under a tiny cap");
  boolean pruned=false;for(ReplayRecordEvent e:ev)pruned|=e.kind()==ReplayRecordEvent.Kind.PRUNED;check(pruned,"retention reported to the server");
  // crash recovery: an unfinished recording with an open frames file
  Path r3=Files.createTempDirectory(temp,"crash");String id=ReplayRecordStore.newId(5,"c");ReplayRecordStore.writeManifest(r3.resolve(id),new ReplayRecordManifest(id,"c","op",5,false,"",0,List.of()));
  Files.write(r3.resolve(id).resolve("minecraft_overworld-000.rarpl.frames"),new byte[50]);check(ReplayRecordStore.recover(r3,"")==1,"crashed recording recovered");
  check(ReplayRecordStore.list(r3).get(0).finished()&&!Files.exists(r3.resolve(id).resolve("minecraft_overworld-000.rarpl.frames")),"open frames dropped, marked finished");
  // ids and files are path-safe; downloads only of listed segments
  check(ReplayRecordStore.validId(ReplayRecordStore.newId(0,"../../etc 战局"))&&!ReplayRecordStore.validId("../x")&&!ReplayRecordStore.validSegmentFile("../a-000.rarpl"),"path-safe ids and files");
  try{ReplayRecordStore.readSegment(root,ids.get(4),"other-000.rarpl");check(false,"unlisted file");}catch(IOException ok){cases++;}
  check(ReplayRecordStore.readSegment(root,ids.get(4),"minecraft_overworld-000.rarpl").length==1000,"listed segment readable");
 }

 static void ioThread()throws Exception{
  Path root=Files.createTempDirectory(temp,"io");ReplayRecordWriter w=new ReplayRecordWriter();
  java.lang.reflect.Field f=ReplayRecordWriter.class.getDeclaredField("io");f.setAccessible(true);ExecutorService io=(ExecutorService)f.get(w);
  CountDownLatch hold=new CountDownLatch(1);io.execute(()->{try{hold.await();}catch(InterruptedException e){}});   // stall the IO thread
  ReplayRecordSession s=new ReplayRecordSession(w,root,ReplayRecordStore.newId(0,"io"),"io","op",0,0);
  List<ReplayRecordHull> hulls=new ArrayList<>();for(int i=1;i<=128;i++)hulls.add(crew(i,i));
  long t0=System.nanoTime();long t=0;int frames=0;
  for(;!w.backlogged()&&frames<20_000;t+=4){s.beginFrame(t);s.frame(t,"minecraft:overworld",hulls,List.of());frames++;}
  double ms=(System.nanoTime()-t0)/1e6;
  check(frames>100&&w.pendingBytes()>ReplayRecordLimits.MAX_PENDING_IO_BYTES,"frames queue while IO is stalled; backlog reported ("+frames+" frames, "+ms+" ms)");
  check(ms/frames<50,"frame(...) never waits for disk");
  check(ReplayRecordStore.list(root).isEmpty(),"nothing written on the calling thread");
  hold.countDown();s.stop(t,"x");await(w);
  check(ReplayRecordWriter.lastThread.equals(ReplayThreadName.NAME)&&!Thread.currentThread().getName().equals(ReplayThreadName.NAME),"IO ran on "+ReplayRecordWriter.lastThread);
  int read=0;for(ReplayRecordSegmentInfo info:ReplayRecordStore.list(root).get(0).segments())read+=ReplayIO.read(root.resolve(ReplayRecordStore.list(root).get(0).id()).resolve(info.file())).frames().size();
  check(read==frames,"every queued frame written after the stall ("+read+"/"+frames+")");
 }

 static void download()throws Exception{
  byte[] file=new byte[30*1024*2+17];new Random(3).nextBytes(file);int count=(file.length+30*1024-1)/(30*1024);
  ReplayDownload d=new ReplayDownload("id","f-000.rarpl");
  check(d.accept(1,"other","f-000.rarpl",0,count,file.length,new byte[1])==ReplayDownload.State.IGNORED,"other recording ignored");
  for(int i=0;i<count;i++){byte[] piece=Arrays.copyOfRange(file,i*30*1024,Math.min(file.length,(i+1)*30*1024));ReplayDownload.State st=d.accept(5,"id","f-000.rarpl",i,count,file.length,piece);
   check(st==(i==count-1?ReplayDownload.State.DONE:ReplayDownload.State.PROGRESS),"piece "+i);}
  check(Arrays.equals(d.bytes(),file),"reassembled bytes");
  ReplayDownload o=new ReplayDownload("id","f-000.rarpl");o.accept(5,"id","f-000.rarpl",0,count,file.length,Arrays.copyOf(file,30*1024));
  check(o.accept(5,"id","f-000.rarpl",2,count,file.length,new byte[17])==ReplayDownload.State.ABORTED,"out of order aborts");
  ReplayDownload t=new ReplayDownload("id","f-000.rarpl");t.accept(5,"id","f-000.rarpl",0,count,file.length,Arrays.copyOf(file,30*1024));
  check(t.accept(6,"id","f-000.rarpl",1,count,file.length,new byte[30*1024])==ReplayDownload.State.ABORTED,"other ticket aborts");
  check(new ReplayDownload("id","f").accept(5,"id","f",1,count,file.length,new byte[1])==ReplayDownload.State.ABORTED,"start in the middle aborts");
  check(new ReplayDownload("id","f").accept(5,"id","f",0,1,(int)ReplayLimits.MAX_FILE_BYTES+1,new byte[1])==ReplayDownload.State.ABORTED,"oversize aborts");
  // import: a decodable segment is published as srv-*.rarpl, garbage is not
  Path game=Files.createTempDirectory(temp,"game");ReplayRecordSegment seg=new ReplayRecordSegment("minecraft:overworld",0,0,0);
  var attached=new ObserverFeedShip(3,-2,0,-3,2,2,3,0,64,0,1,0,0,0,1,0,0,0,1,1);
  byte[] fr=seg.frame(0,List.of(new ReplayRecordHull(attached,true,0,"wing",3)),List.of());
  Path dir=Files.createTempDirectory(temp,"imp");try(OutputStream out=ReplayRecordStore.openFrames(dir,"minecraft_overworld-000.rarpl")){out.write(fr);}
  ReplayRecordStore.writeSegment(dir,"minecraft_overworld-000.rarpl",seg.header(""));byte[] good=Files.readAllBytes(dir.resolve("minecraft_overworld-000.rarpl"));
  ReplayDownload ok=new ReplayDownload(ReplayRecordStore.newId(0,"x"),"minecraft_overworld-000.rarpl");
  Path saved=ReplayIO.importAsync(game,ok.localName(),good).get(30,TimeUnit.SECONDS);check(ReplayIO.list(game).contains(saved)&&ReplayIO.read(saved).bodies().size()==1,"imported segment listed locally and readable");
  ReplayClip raw=ReplayIO.read(saved);check(raw.mapKey().isEmpty(),"detached archive does not invent a GPS identity");
  ReplayIO.importAsync(game,ok.localName(),good,raw.dimension(),"同名存档_A").get();
  ReplayClip mapped=ReplayIO.read(saved);
  check(raw.bodies().get(0).airframeId()==1&&mapped.bodies().get(0).airframeId()==1,"download rebinding preserves recorded airframe group");
  check(mapped.mapKey().equals("同名存档_A")&&mapped.dimension().equals(raw.dimension())
      &&mapped.bodies().equals(raw.bodies())&&mapped.frames().equals(raw.frames()),"redownload repairs a byte-identical unbound copy and preserves its poses, model and dimension");
  byte[] bound=Files.readAllBytes(saved);
  ReplayIO.importAsync(game,ok.localName(),good,raw.dimension(),"同名存档_A").get();
  check(Arrays.equals(bound,Files.readAllBytes(saved)),"same source repeated import is idempotent");
  try{ReplayIO.importAsync(game,ok.localName(),good,raw.dimension(),"另一个服务器").get();check(false,"name collision");}catch(ExecutionException expected){cases++;}
  check(Arrays.equals(bound,Files.readAllBytes(saved)),"same file name from a different source cannot silently relabel a bound replay");
  try{ReplayIO.importAsync(game,"srv-wrong-dim.rarpl",good,"minecraft:the_nether","测试").get();check(false,"wrong dimension");}catch(ExecutionException expected){cases++;}
  check(!Files.exists(ReplayIO.directory(game).resolve("srv-wrong-dim.rarpl")),"manifest/header dimension mismatch publishes nothing");
  byte[] authoritative=bound;
  try{ReplayIO.importAsync(game,"srv-foreign.rarpl",authoritative,raw.dimension(),"replayworld_other").get();check(false,"world mismatch");}catch(ExecutionException expected){cases++;}
  check(!Files.exists(ReplayIO.directory(game).resolve("srv-foreign.rarpl")),"known map of one world cannot be rebound to a different world");
  Path stagedGame=Files.createTempDirectory(temp,"direct-copy"),local=ReplayIO.directory(stagedGame).resolve("minecraft_overworld-000.rarpl");
  Files.createDirectories(local.getParent());Files.write(local,good);
  ReplayDownload direct=new ReplayDownload(ReplayRecordStore.newId(0,"direct"),local.getFileName().toString(),raw.dimension(),"same_world");
  direct.accept(23,direct.recordingId(),direct.file(),0,1,good.length,good);
  check(direct.save(stagedGame).get().equals(local)&&ReplayIO.read(local).mapKey().equals("same_world"),"manual raw copy upgraded in place only when it matches the archive bytes");
  check(direct.save(stagedGame).get().equals(local)&&ReplayIO.list(stagedGame).size()==1,"already repaired copy is recognized on repeat");
  byte[] unrelated="different content".getBytes(java.nio.charset.StandardCharsets.UTF_8);Files.write(local,unrelated);
  Path other=direct.save(stagedGame).get();
  check(!other.equals(local)&&Arrays.equals(unrelated,Files.readAllBytes(local)),"unrelated file with same raw name preserved; the verified record uses its srv name");
  try{ReplayIO.importAsync(game,"srv-bad-000.rarpl",Arrays.copyOf(good,good.length-4)).get(30,TimeUnit.SECONDS);check(false,"bad import");}catch(ExecutionException e){cases++;}
  check(ReplayIO.list(game).size()==1,"a file the codec rejects is not published");
  try{ReplayIO.importAsync(game,"../srv-x.rarpl",good).get(30,TimeUnit.SECONDS);check(false,"path");}catch(ExecutionException e){cases++;}
 }

 public static void main(String[] a)throws Exception{
  temp=Files.createTempDirectory("rec-checks");
  try{codec();appearance();rolls();crewAlways();twoHours();retention();ioThread();download();}
  finally{try(var walk=Files.walk(temp)){walk.sorted(Comparator.reverseOrder()).forEach(p->p.toFile().delete());}}
  System.out.println("replay record checks: "+cases);
 }
}
'''

THREAD_NAME = '''package com.yourname.radaraddon.observer.record;
final class ReplayThreadName { static final String NAME = ReplayRecordThreads.NAME; }'''

MUTATIONS = [
    ('observer/record/ReplayRecordLimits.java', 'MAX_TICKS = 2L * 60 * 60 * 20', 'MAX_TICKS = 3L * 60 * 60 * 20', '2 h stop'),
    ('observer/record/ReplayRecordSegment.java', 'cost += ReplayRecordLimits.SHOT_COST + 48 + text(s.kind());', 'cost += 16;', 'decoded budget mirror'),
    ('observer/record/ReplayRecordSegment.java', 'if (h.crewed() && !first) return ROLL;', '', 'crew always gets a slot'),
    ('observer/record/ReplayRecordSegment.java', '(!first && (millis > ReplayRecordLimits.SEGMENT_MAX_MS ||', '(!first && (false ||', '5-minute roll'),
    ('observer/record/ReplayRecordSegment.java', 'double dx = body.anchorX() - (f.minX() + f.maxX()) * .5', 'double dx = 0 * body.anchorX()', 'frozen anchor'),
    ('observer/record/ReplayRecordStore.java', 'if (m.id().equals(activeId)) continue;', '', 'active recording kept'),
    ('observer/record/ReplayRecordStore.java', 'string(out, h.mapKey());', '', 'header layout'),
    ('observer/record/ReplayRecordWriter.java', 'io.execute(t);', 't.run();', 'IO off the tick thread'),
    ('observer/record/ReplayRecordSession.java', 'closeSegment(seg, "分段已满，下一段继续");\n            seg = openSegment(dimension, firstCombatTick(tick,batch));\n            bytes = seg.frame(tick, hulls, shots);', 'closeSegment(seg, "x");\n            return;', 'roll keeps the frame'),
    ('client/observer/replay/ReplayDownload.java', '|| index != next)', ')', 'download order'),
    ('client/observer/replay/ReplayIO.java', 'ReplayClip clip = read(temp);', 'ReplayClip clip = new ReplayClip(4, dimension, 0, "", List.of(), List.of());', 'import validation'),
]


def build_and_run(work, overrides):
    javac, java = java_tools()
    src = work / 'src'
    for f in FILES:
        rel = f.relative_to(SRC)
        out = src / rel
        out.parent.mkdir(parents=True, exist_ok=True)
        text = f.read_text(encoding='utf-8')
        key = str(f.relative_to(PKG)).replace('\\', '/')
        for path, old, new in overrides:
            if path == key:
                if old not in text:
                    raise SystemExit('mutation anchor missing in ' + key + ': ' + old)
                text = text.replace(old, new, 1)
        out.write_text(text, encoding='utf-8')
    h = src / 'com/yourname/radaraddon/observer/record'
    (h / 'RecordChecks.java').write_text(HARNESS, encoding='utf-8')
    (h / 'ReplayThreadName.java').write_text(THREAD_NAME, encoding='utf-8')
    classes = work / 'classes'
    classes.mkdir()
    sources = [str(p) for p in src.rglob('*.java')]
    r = subprocess.run([javac, '-encoding', 'UTF-8', '-d', str(classes)] + sources, capture_output=True, text=True)
    if r.returncode:
        return r.returncode, r.stdout + r.stderr
    r = subprocess.run([java, '-Xmx1g', '-cp', str(classes), 'com.yourname.radaraddon.observer.record.RecordChecks'], capture_output=True, text=True, timeout=900)
    return r.returncode, r.stdout + r.stderr


def source_checks():
    n = 0
    lim = (PKG / 'client/observer/replay/ReplayLimits.java').read_text(encoding='utf-8')
    rec = (PKG / 'observer/record/ReplayRecordLimits.java').read_text(encoding='utf-8')
    import re
    for name, mine in (('VERSION', 'FILE_VERSION'), ('MAX_BODIES', 'MAX_BODIES'), ('MAX_PROJECTILES', 'MAX_SHOTS'), ('MAX_KINDS', 'MAX_KINDS'), ('MAX_MUNITIONS', 'MAX_MUNITIONS')):
        a = re.search(r'\b' + name + r' = ([0-9_]+)', lim).group(1)
        b = re.search(r'\b' + mine + r' = ([0-9_]+)', rec).group(1)
        assert a == b, (name, a, b)
        n += 1
    assert re.search(r'MAX_MEMORY_BYTES = 96L \* 1024 \* 1024', lim) and 'SEGMENT_DECODED_BUDGET = 88L * 1024 * 1024' in rec
    assert re.search(r'MAX_DURATION_MS = 600_000', lim) and 'SEGMENT_MAX_MS = 300_000' in rec
    n += 2
    # disk access only in Store / Writer (IO thread); the tick-side classes never touch java.nio.file.Files or streams to disk
    for f in ('ReplayRecordServer.java', 'ReplayRecordSession.java', 'ReplayRecordSegment.java', 'ReplayRecordArchive.java', 'ReplayRecordCommands.java'):
        text = (PKG / 'observer/record' / f).read_text(encoding='utf-8')
        for bad in ('Files.', 'FileOutputStream', 'FileInputStream', 'RandomAccessFile', 'ReplayRecordStore.write', 'ReplayRecordStore.read', 'ReplayRecordStore.list', 'ReplayRecordStore.prune', '.drain('):
            if bad == '.drain(' and f == 'ReplayRecordServer.java':
                assert text.count('.drain(') == 1 and 'onStopping' in text.split('.drain(')[0].rsplit('@SubscribeEvent', 1)[1], 'drain only while stopping'
                continue
            assert bad not in text, (f, bad)
            n += 1
    # commands: one root, operator permission, the three subcommands
    cmd = (PKG / 'observer/record/ReplayRecordCommands.java').read_text(encoding='utf-8')
    assert 'Commands.literal("radar_replay")' in cmd and '.requires(s -> s.hasPermission(PERMISSION))' in cmd and 'PERMISSION = 2' in cmd
    for sub in ('start', 'stop', 'status'):
        assert 'Commands.literal("' + sub + '")' in cmd
    assert cmd.index('.requires(') < cmd.index('Commands.literal("record")')
    n += 4
    return n


def main():
    n = source_checks()
    with tempfile.TemporaryDirectory(prefix='replay-record-') as d:
        code, out = build_and_run(Path(d), [])
        print(out.strip())
        if code:
            raise SystemExit('replay record checks failed')
    print('source checks:', n)
    if '--no-mutations' in sys.argv:
        return
    survived = []
    for path, old, new, what in MUTATIONS:
        with tempfile.TemporaryDirectory(prefix='replay-record-mut-') as d:
            code, out = build_and_run(Path(d), [(path, old, new)])
            status = 'killed' if code else 'SURVIVED'
            why = [l for l in out.splitlines() if 'AssertionError' in l or 'error:' in l or 'Exception' in l][:1]
            if code and why and 'error:' in why[0]:
                raise SystemExit('mutation ' + what + ' does not compile: ' + why[0])
            print('mutation', what + ':', status, why[0][:160] if code and why else '')
            if not code:
                survived.append(what)
    if survived:
        raise SystemExit('mutations survived: ' + ', '.join(survived))
    print('mutations killed:', len(MUTATIONS))


if __name__ == '__main__':
    main()
