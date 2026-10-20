"""Regression probes for the real B2 classes; failures are independent and all reported."""
from pathlib import Path
import subprocess,tempfile
ROOT=Path(__file__).resolve().parents[2]
JAVA=Path(r'C:\Program Files\BellSoft\LibericaJDK-17\bin')
HARNESS=r"""
import com.yourname.radaraddon.deadlystrike.learn.*;
import java.nio.file.*;
public class B2Review {
 static int n,failed;
 static void check(boolean v,String m){n++;if(!v){failed++;System.out.println("FAIL "+m);}}
 public static void main(String[] args)throws Exception {
  Object w=new Object();DsLearnPilot.open(w);var lease=DsLearnPilot.attach(w,100,10);
  DsLearnPilot.nose(lease,10,false,false,true,true,true,100,0.5,()->2);
  var ep=DsLearnTrace.of(lease);long id=ep.row(0).shotId;
  check(!DsLearnTrace.report(id,1,DsLearnKind.HIT,1,9),"result cannot precede launch");
  DsLearnTrace.report(id,2,DsLearnKind.HIT,1,11);
  check(DsLearnTrace.outcome(id+1)==DsLearnKind.UNKNOWN,"one hit does not change its sibling round");
  check(DsLearnTrace.report(id+1,2,DsLearnKind.FRIENDLY,1,11),"same event may include distinct projectiles");
  check(DsLearnTrace.outcome(id)==DsLearnKind.HIT,"second round does not rewrite first round");
  check(!DsLearnTrace.report(id,3,DsLearnKind.HIT,1,12),"duplicate shot does not earn twice");
  var lease2=DsLearnPilot.attach(w,101,11);
  DsLearnPilot.nose(lease2,11,false,true,false,false,false,100,0.5,()->1);
  var flags=DsLearnTrace.of(lease2);DsLearnPilot.retire(lease2,12);
  var dir=Files.createTempDirectory("b2-review");var path=dir.resolve("data.json");DsLearnLog.save(flags,path);
  var loaded=DsLearnLog.load(path);var obs=loaded.row(0).obs;
  check(obs.threatened&&!obs.closing&&!obs.aligned&&!obs.ammo,"log roundtrip preserves actor flags");
  check(!flags.trainable(),"settlement window is not a frozen training sample");
  Files.writeString(path,"{\"sealed\":true}");
  check(DsLearnLog.load(path)==null||!DsLearnLog.load(path).trainable(),"incomplete JSON cannot become a valid episode");
  Files.writeString(path,"{\"id\":1,\"ship\":1,\"gen\":1,\"sealed\":true,\"rows\":[{\"decision\":1,\"proposed\":\"");
  boolean safe=true;try{DsLearnLog.load(path);}catch(RuntimeException ex){safe=false;}
  check(safe,"cut string cannot crash loader");
  var env=new DsApproxEnv();env.reset(1);var picture=new DsLearnObs(false,false,true,true,true,100,0.5);
  env.step(picture,10,1);
  check(env.step(picture,9,1)==null,"approximate time cannot go backwards");
  var bridge=new DsTrainBridge();bridge.handle("reset 1 1");
  check(bridge.handle("step 1 NaN 1 0 0 1 1 1 100 0.5").startsWith("err"),"NaN tick cannot become zero");
  check(bridge.handle("step 1 1 1.5 0 0 1 1 1 100 0.5").startsWith("err"),"fractional timestep cannot silently truncate");
  check(bridge.handle("reset -1 1").startsWith("err"),"invalid reset rejected");
  check(DsLearnReward.contribution(DsLearnKind.HIT,Double.POSITIVE_INFINITY,100,false)==0,"nonfinite reward rejected");
  check(DsLearnReward.time(-1)==0,"negative elapsed time cannot earn positive reward");
  var roundFile=dir.resolve("rounds.json");
  check(DsLearnLog.save(ep,roundFile),"independent round snapshot saves");
  var roundtrip=DsLearnLog.load(roundFile);
  check(roundtrip.outcome(id)==DsLearnKind.HIT&&roundtrip.outcome(id+1)==DsLearnKind.FRIENDLY,
     "independent hit and friendly-fire survive reload");
  check(roundtrip.damageCredit==ep.damageCredit && roundtrip.critic().equals(ep.critic()),"reward and critic snapshot preserved");
  var unknown=DsLearnPilot.attach(w,102,13);
  DsLearnPilot.nose(unknown,13,true,false,false,false,false,Double.NaN,Double.NaN,()->0);
  var unknownFile=dir.resolve("unknown.json");DsLearnLog.save(DsLearnTrace.of(unknown),unknownFile);
  check(!Files.readString(unknownFile).contains("NaN"),"unknown numbers use valid JSON null");
  check(Double.isNaN(DsLearnLog.load(unknownFile).row(0).obs.range),"unknown range is not fabricated as zero");
  Files.writeString(path," ".repeat(DsLearnLog.MAX_BYTES+1));
  check(DsLearnLog.load(path).truncated,"oversize file is bounded and excluded from training");
  var stable=env.episode();try{env.reset(-1);}catch(IllegalArgumentException expected){}
  check(env.episode()==stable&&!stable.sealed,"invalid direct reset leaves current session intact");
  var clocks=new DsTrainBridge();clocks.handle("reset 1 1");
  check(clocks.handle("step 1 1 1.5 0 0 1 1 1 100 0.5").equals("err step"),"fractional dt rejected independently of sequence");
  check(clocks.handle("step 1 1 1 2 0 1 1 1 100 0.5").equals("err step"),"invalid boolean does not become false");
  check(clocks.handle("step 1 1 1 0 0 1 1 1 100 0.5").startsWith("ok"),"invalid requests leave sequence usable");
  check(clocks.handle("step 2 1 1 0 0 1 1 1 100 0.5").equals("err step"),"same tick cannot produce another simulation step");
  check(clocks.handle("step 2 3 2 0 0 1 1 1 100 0.5").startsWith("ok"),"bounded multi-tick step accepted");
  DsLearnPilot.tick(w,100);
  check(flags.trainable(),"settled complete episode can become trainable");
  DsLearnPilot.close(w);
  check(!DsLearnTrace.report(id+1,99,DsLearnKind.HIT,1,12),"closed world cannot accept more results");
  check(DsLearnTrace.outcome(id)==null,"closed world releases shot index");
  Object longWorld=new Object();DsLearnPilot.open(longWorld);var longLease=DsLearnPilot.attach(longWorld,1,1);
  for(int t=1;t<=400;t++)DsLearnPilot.nose(longLease,t,false,false,true,true,true,100,0.5,()->2);
  var longEpisode=DsLearnTrace.of(longLease);
  check(DsLearnTrace.retainedShots()<=DsLearnBudget.MAX_EPISODE_SHOTS,"overflow cannot grow shot indexes beyond episode budget");
  check(longEpisode.truncated&&!longEpisode.trainable(),"budget exhaustion is a marked gap");
  DsLearnPilot.retire(longLease,401);
  for(int i=2;i<=160;i++) {
   var l=DsLearnPilot.attach(longWorld,i,500+i);
   DsLearnPilot.nose(l,500+i,false,false,true,true,true,100,0.5,()->1);DsLearnPilot.retire(l,500+i);
  }
  check(DsLearnTrace.retainedEpisodes()<=DsLearnBudget.MAX_RETAINED_EPISODES,"retired episode retention is bounded");
  check(longEpisode.frozen&&longEpisode.truncated,"evicted episode cannot be silently reused");
  DsLearnPilot.close(longWorld);
  check(DsLearnTrace.retainedShots()==0&&DsLearnTrace.retainedEpisodes()==0,"closing world clears retired as well as active episodes");
  Object wa=new Object(),wb=new Object();DsLearnPilot.open(wa);DsLearnPilot.open(wb);
  var la=DsLearnPilot.attach(wa,7,1);var lb=DsLearnPilot.attach(wb,7,1);
  DsLearnPilot.nose(la,1,false,false,true,true,true,100,0.5,()->1);
  DsLearnPilot.nose(lb,1,false,false,true,true,true,100,0.5,()->1);
  DsLearnTrace.rtb(la);
  check(DsLearnTrace.of(la).rtb&&!DsLearnTrace.of(lb).rtb,"RTB uses world-bound lease rather than shared numeric ship id");
  DsLearnPilot.close(wa);
  check(DsLearnTrace.report(DsLearnTrace.of(lb).row(0).shotId,1,DsLearnKind.HIT,1,2),"closing one world does not invalidate another");
  DsLearnPilot.closeAll();
  Files.writeString(path,Files.readString(roundFile).replace("\"id\":"+ep.id+",", "\"id\":9223372036854775806,"));
  DsLearnLog.load(path);
  var idEnv=new DsApproxEnv();var next=idEnv.reset(88);var after=idEnv.reset(88);
  check(next.id>0&&after.id>next.id&&after.id<Long.MAX_VALUE-100,"offline IDs cannot overflow live episode allocator");
  Object idle=new Object();DsLearnPilot.open(idle);var stopped=DsLearnPilot.attach(idle,8,10);
  DsLearnPilot.nose(stopped,10,false,false,true,true,true,100,0.5,()->1);
  var settled=DsLearnTrace.of(stopped);DsLearnPilot.retire(stopped,11);
  DsLearnPilot.tick(idle,51);
  check(!settled.frozen,"settlement includes its last tick");
  DsLearnPilot.tick(idle,52);
  check(settled.trainable(),"world heartbeat settles episodes after last pilot retires");
  DsLearnPilot.close(idle);DsLearnPilot.tick(idle,53);
  check(DsLearnPilot.attach(idle,8,53)==null,"heartbeat cannot reopen an unloaded world");
  if(failed>0)throw new AssertionError(failed+" / "+n+" failures");
  System.out.println("PASS "+n+" B2 regressions");
 }
}
"""
def main():
 work=Path(tempfile.mkdtemp(prefix='b2-review-'));p=work/'B2Review.java';p.write_text(HARNESS,encoding='utf-8')
 files=list((ROOT/'src/main/java/com/yourname/radaraddon/deadlystrike/learn').glob('*.java'))
 subprocess.run([str(JAVA/'javac.exe'),'-encoding','UTF-8','-d',str(work),str(p),*map(str,files)],check=True)
 subprocess.run([str(JAVA/'java.exe'),'-cp',str(work),'B2Review'],check=True)
if __name__=='__main__':main()
