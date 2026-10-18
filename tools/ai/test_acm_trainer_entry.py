"""Real AcmTrainer entry points; Minecraft and bench boundaries are fixtures."""
import sys, pathlib, subprocess, tempfile
sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import test_acm_train as t

def run():
    files = t.tree(); files.pop('AcmTrainHarness.java')
    base = 'com/yourname/radaraddon/'
    files[base+'ai/acm/train/AcmTrainer.java'] = (t.TRAIN/'AcmTrainer.java').read_text(encoding='utf-8')
    files[base+'ai/acm/AcmTierFiles.java'] = 'package com.yourname.radaraddon.ai.acm; public class AcmTierFiles {}'
    for n in ['BenchRoundPlan', 'BenchRoundDriver', 'BenchEndReason']:
        files[base+'bench/'+n+'.java'] = (t.BENCH/(n+'.java')).read_text(encoding='utf-8')
    key = 'net/minecraft/server/MinecraftServer.java'
    files[key] = files[key].replace('private final ServerLevel', 'public java.nio.file.Path path; public java.nio.file.Path getWorldPath(net.minecraft.world.level.storage.LevelResource r){return path;} private final ServerLevel')
    files['net/minecraft/server/level/ServerPlayer.java'] = 'package net.minecraft.server.level; public class ServerPlayer {}'
    files['net/minecraft/world/level/storage/LevelResource.java'] = 'package net.minecraft.world.level.storage; public class LevelResource {public static final LevelResource ROOT=new LevelResource();}'
    files['org/apache/logging/log4j/Logger.java'] = 'package org.apache.logging.log4j; public class Logger {public void info(String s,Object... args){} public void warn(String s,Object... args){}}'
    files['org/apache/logging/log4j/LogManager.java'] = 'package org.apache.logging.log4j; public class LogManager {public static Logger getLogger(String s){return new Logger();}}'
    def bench(n, body): files[base+'bench/'+n+'.java'] = 'package com.yourname.radaraddon.bench; '+body
    bench('BenchInline', 'public class BenchInline {public static final String DUEL_BASE="duel";}')
    bench('BenchScenario', 'public class BenchScenario {public static BenchScenario parseResource(String s) throws java.io.IOException {return new BenchScenario();} public BenchScenario duel(String a,String b,int c,int d,long e){return this;} public BenchScenario withIdFightSettle(String s,int f,int t){return this;}}')
    bench('BenchRunner', 'public class BenchRunner {public static boolean running(){return false;} public static String status(){return "fixture";} public static void stop(String s){} public static String startDriven(net.minecraft.server.MinecraftServer s,net.minecraft.server.level.ServerPlayer p,BenchScenario c,BenchRoundDriver d){return "started";}}')
    bench('BenchTally', 'public class BenchTally {public int n; public boolean blue; public BenchTally(int n,boolean b){this.n=n;blue=b;} public int blueKills(){return blue?n:0;} public int redKills(){return blue?0:n;} public int blueLosses(){return redKills();} public int redLosses(){return blueKills();} public int firstLossTick(String s){return ("blue".equals(s)!=blue)?1200:-1;} public int coopKills(String s){return 0;}}')
    bench('BenchAcmTally', 'public class BenchAcmTally {public int n;public boolean blue;public BenchAcmTally(int n,boolean b){this.n=n;blue=b;} public int aamLaunched(String s){return n;} public int aamHits(String s){return ("blue".equals(s)==blue)?n:0;} public int inboundEvents(String s){return n;} public int inboundSurvived(String s){return aamHits(s);} public int engagementTicks(String s){return 1200;} public int ammoStart(String s){return n;} public int gunHits(String s){return 0;}}')
    files['TrainerEntryProbe.java'] = r'''
import com.yourname.radaraddon.ai.acm.*;
import com.yourname.radaraddon.ai.acm.train.*;
import com.yourname.radaraddon.bench.*;
import net.minecraft.server.MinecraftServer;
import java.nio.file.*;
public class TrainerEntryProbe {
 static void ck(boolean b,String m){if(!b)throw new AssertionError(m);System.out.println("PASS "+m);}
 public static void main(String[] args)throws Exception {
  for(boolean fail:new boolean[]{false,true}) {
   AcmTierBook.install(null);
   MinecraftServer server=new MinecraftServer();server.path=Paths.get(args[0],fail?"io-fail":"normal");
   AcmTrainState st=AcmTrainState.create(AcmTrainConfig.parse("start taov:a taov:b mix 2 4 71","entry"),null,null);
   Path dir=AcmTrainFiles.runDir(server.path,"entry");
   if(fail){Files.createDirectories(server.path.resolve("radaraddon"));Files.writeString(server.path.resolve("radaraddon/acm"),"obstruction");}
   var ctor=AcmTrainer.class.getDeclaredConstructor(Path.class,AcmTrainState.class,MinecraftServer.class);ctor.setAccessible(true);
   AcmTrainer driver=ctor.newInstance(dir,st,server);
   AcmGenome expected=st.population().get(1);
   int validation=0;
   for(int i=0;i<30;i++) {
    BenchRoundPlan round=driver.nextRound(i);
    AcmTrainPlan p=st.nextPlan();ck(round!=null && p!=null,"real nextRound produces plan "+i);
    boolean blue=p.validation?p.candidateOnBlue:((p.candidate==1)==p.candidateOnBlue);
    if(!p.validation) {
     ck(round.blueAcm()==p.blueAcm() && round.redAcm()==p.redAcm(), "real driver assigns ACM switches for both candidate sides");
     ck((p.candidateOnBlue?round.blueGenome():round.redGenome()).sameValues(st.population().get(p.candidate)), "candidate genome follows actual side");
    }
    if(p.validation){validation++;ck(round.blueGenome().sameValues(p.candidateOnBlue?st.champion():st.incumbent()),"bench receives swapped validation genome");}
    driver.roundEnded(round,blue?BenchEndReason.BLUE_WIN:BenchEndReason.RED_WIN,new BenchTally(p.perSide,blue),new BenchAcmTally(p.perSide,blue),1800);
    if(validation==12)break;
   }
   ck(st.champion().sameValues(expected),"red-side candidate wins counted toward the correct genome");
   ck(validation==12,"real driver consumes both sides of all twelve validation rounds");
   if(fail) {
    ck(st.consumeProgress() && st.status().equals(AcmTrainState.PAUSED) && AcmTierBook.current()==null,"real publication IO failure pauses and retains old live book");
    Files.delete(server.path.resolve("radaraddon/acm"));st.resume();driver.nextRound(99);
   }
   ck(!st.consumeProgress() && AcmTierBook.current()!=null && AcmTierBook.current().tier(AcmTier.ACE).sameValues(st.champion()),"real driver installs validated ace only after write");
   AcmTrainState saved=AcmTrainFiles.load(dir);
   ck(saved.incumbent().sameValues(st.incumbent())&&!saved.consumeProgress(),"acknowledged state persisted");
   ck(Files.isRegularFile(server.path.resolve(AcmTierBook.TRAIN_CURRENT_RELATIVE)),"production file exists");
   var old=(java.util.Map<String,Object>)AcmJson.parse(saved.toJson());old.put("format",2);
   String oldText=AcmJson.write(old);Files.writeString(dir.resolve("run.json"),oldText);
   ck(AcmTrainer.resume(server,null,"entry").contains("old scoring/side format"),"actual resume refuses biased historical scoring");
   ck(Files.readString(dir.resolve("run.json")).equals(oldText),"historical run untouched by resume refusal");
  }
 }
}
'''
    with tempfile.TemporaryDirectory() as d:
        paths=[]; root=pathlib.Path(d)
        for n,s in files.items():
            p=root/'src'/n; p.parent.mkdir(parents=True, exist_ok=True); p.write_text(s, encoding='utf-8'); paths.append(str(p))
        out=root/'out'; out.mkdir()
        c=subprocess.run([t.tool('javac'), '-encoding', 'UTF-8', '--release', '17', '-d', str(out), *paths], capture_output=True, text=True)
        if c.returncode: print(c.stderr); return c.returncode
        r=subprocess.run([t.tool('java'), '-cp', str(out), 'TrainerEntryProbe', str(root/'worlds')], capture_output=True, text=True, timeout=30)
        print(r.stdout); print(r.stderr); return r.returncode
if __name__=='__main__': sys.exit(run())
