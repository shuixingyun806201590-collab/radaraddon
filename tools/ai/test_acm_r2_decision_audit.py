"""Actual surface adapter -> actuator -> episode audit -> existing JSON store and conservative review."""
from pathlib import Path
import test_acm_r2_fire_gate as t

EXTRA = {}
for p in (t.SRC/'deadlystrike/learn').glob('*.java'):
    EXTRA[t.B+'deadlystrike/learn/'+p.name] = p.read_text(encoding='utf-8')
for rel in ['deadlystrike/DsDecisionAudit.java','deadlystrike/DsShotReceipts.java','bench/BenchBuild.java']:
    EXTRA[t.B+rel] = (t.SRC/rel).read_text(encoding='utf-8')

HARNESS = r'''
import com.yourname.radaraddon.deadlystrike.*;
import com.yourname.radaraddon.deadlystrike.v2.*;
import com.yourname.radaraddon.deadlystrike.learn.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import java.util.*;
import java.nio.file.*;
public class R2FireGateProbe {
 static int n;static void ck(boolean b,String m){n++;if(!b)throw new AssertionError(m);}
 static DsSituationSnapshot snap(long tick){return new DsSituationSnapshot(tick,"test",new DsTargetRef("test","SURFACE","g2",90,true,false),null,false,false,false,true,true,Integer.MIN_VALUE,2,3,4,false,300,100,false,false);}
 static DsActionProposal action(String id){return new DsActionProposal(id,"bomber",DsActionKind.BOMB_RELEASE,"g2",List.of("WEAPON"),1,0,true,0);}
 public static void main(String[] args)throws Exception {
  var l=new ServerLevel();l.load=new DsLoadout(1,100,false,List.of(new DsWeaponSlot(DsWeaponChannel.RACK,BlockPos.ZERO,44,true,1)));
  DsLearnPilot.open(l);l.admit=false;var adapter=DsDecisionAudit.wrap(l,1,"policy-v1",new DsSurfaceDriver(l,1));
  var p=action("action-1");var receipt=adapter.apply(p,snap(100));
  var lease=DsLearnPilot.lease(l,1);var ep=DsLearnTrace.of(lease);
  ck(receipt.kind==DsReceiptKind.BLOCKED&&ep.decisionEvidence().size()==1,"real production refusal reaches existing episode");
  var evidence=ep.decisionEvidence().get(0);
  ck(evidence.causes().contains(DsFailureCause.WEAPON_REJECTED)&&evidence.causes().contains(DsFailureCause.UNKNOWN),"reject recorded without invented cause");
  ck(!evidence.eligibleForTacticalReward()&&ep.rows()==0&&ep.damageCredit==0&&ep.kills==0,"weapon fault never creates tactical negative or positive reward");
  ck(evidence.fact("ammo").equals("UNKNOWN")&&evidence.fact("legalCards").equals("UNKNOWN"),"missing ammo and cards not fabricated");
  ck(evidence.fact("observedAt").equals("90")&&evidence.fact("policy").equals("policy-v1"),"before-execution observation age and policy retained");
  adapter.apply(p,snap(100));ck(ep.decisionEvidence().size()==1,"repeated callback does not duplicate evidence");
  l.admit=true;l.tick=120;receipt=adapter.apply(action("action-2"),snap(120));
  ck(receipt.kind==DsReceiptKind.FIRED&&ep.decisionEvidence().size()==2,"actual retry receipt recorded separately");
  var fired=ep.decisionEvidence().get(1);ck(fired.causes().contains(DsFailureCause.UNKNOWN)&&!fired.causes().contains(DsFailureCause.CARD_SELECTION_OR_EXIT),"legal action without confirmed outcome not banned as bad card");
  var facts=new HashMap<>(fired.facts);facts.put("constraintViolation","true");facts.put("receipt","FIRED");
  var lucky=new DsDecisionEvidence(140,"lucky",facts);
  ck(lucky.causes().contains(DsFailureCause.CONSTRAINT_VIOLATION)&&!lucky.eligibleForTacticalReward(),"lucky launch cannot erase an evidenced violation");
  facts.put("communication","LOST");facts.put("observedAt","1");
  var lost=new DsDecisionEvidence(160,"lost",facts);
  ck(lost.causes().contains(DsFailureCause.COMMUNICATION)&&lost.causes().contains(DsFailureCause.OBSERVATION_STALE),"multiple causes coexist");
  var flightFacts=new HashMap<>(fired.facts);flightFacts.put("action","GRAPH_FACE");flightFacts.put("receipt","BLOCKED");flightFacts.put("reason","flight unavailable");
  var flight=new DsDecisionEvidence(160,"flight-refusal",flightFacts);
  ck(flight.causes().contains(DsFailureCause.FLIGHT_EXECUTION)&&!flight.causes().contains(DsFailureCause.WEAPON_REJECTED),"flight failure is not a weapon refusal");
  ck(flight.causes().contains(DsFailureCause.AIRFRAME_CAPABILITY),"airframe unavailable remains separate from card quality");
  var review=new DsDecisionReview(lost);ck(review.status.equals("PENDING_VALIDATION")&&review.candidate.startsWith("NONE"),"review does not publish or fabricate tactical improvement");
  facts.put("truth","critic-target-position");boolean refused=false;
  try{new DsDecisionEvidence(180,"truth-leak",facts);}catch(IllegalArgumentException bad){refused=true;}
  ck(refused,"critic facts cannot enter actor evidence contract");facts.remove("truth");facts.put("reason","quoted \"reason\"\nnext line");
  for(int i=0;i<20;i++)DsLearnTrace.audit(lease,new DsDecisionEvidence(200+i*20,"extra-"+i,facts));
  ck(ep.decisionEvidence().size()==8&&ep.auditDrops>0&&ep.rows()==1,"bounded diagnostics do not create extra weapon trace rows");
  DsLearnPilot.close(l);ck(ep.sealed&&ep.frozen&&ep.trainable(),"actual admitted shot remains distinct from diagnostic-only evidence");
  int count=ep.decisionEvidence().size();ck(!DsLearnTrace.audit(lease,lost)&&ep.decisionEvidence().size()==count,"late audit rejected after close");
  Path dir=Files.createTempDirectory("r2-audit-");Path file=dir.resolve("episode.json");
  ck(DsLearnLog.save(ep,file),"same existing atomic log writer saves evidence");
  var loaded=DsLearnLog.load(file);ck(loaded.decisionEvidence().size()==8&&loaded.auditDrops==ep.auditDrops,"bounded evidence round trip");
  ck(loaded.decisionEvidence().get(2).fact("reason").equals(facts.get("reason")),"escaped evidence text round trip");
  ck(loaded.decisionEvidence().get(0).fact("policy").equals("policy-v1")&&!loaded.decisionEvidence().get(0).eligibleForTacticalReward(),"reload never promotes diagnostics to learning reward");
  String raw=Files.readString(file);int start=raw.indexOf(",\"auditVersion\"");
  Files.writeString(file,raw.substring(0,start)+"}");
  loaded=DsLearnLog.load(file);ck(!loaded.truncated&&loaded.decisionEvidence().isEmpty(),"old schema2 without optional audit remains readable");
  Files.delete(file);Files.delete(dir);
  var next=new ServerLevel();DsLearnPilot.open(next);var nextLease=DsLearnPilot.attach(next,1,100);
  ck(DsLearnTrace.of(nextLease)==null,"new world same actor id has no inherited episode");
  ck(!DsLearnTrace.audit(lease,lost),"retired lease cannot append into new world");DsLearnPilot.closeAll();
  System.out.println("PASS "+n+" production decision-audit assertions");
 }
}'''

if __name__ == '__main__':
    code, output=t.run(extra=EXTRA,harness=HARNESS);print(output,end='')
    if code:raise SystemExit(code)
    mutant=dict(EXTRA)
    key=t.B+'deadlystrike/learn/DsDecisionEvidence.java'
    mutant[key]=mutant[key].replace('eligibleForTacticalReward() { return false; }','eligibleForTacticalReward() { return true; }')
    code, output=t.run(extra=mutant,harness=HARNESS)
    if not code or 'weapon fault never creates tactical' not in output:raise AssertionError('fault/reward mutation did not fail: '+output)
    print('EXPECTED MUTATION FAILURE: '+output.splitlines()[0])

    import subprocess
    old=subprocess.check_output(['git','show','e7dd2a0e:src/main/java/'+t.B+'deadlystrike/learn/DsDecisionEvidence.java'],cwd=t.ROOT).decode('utf-8')
    baseline=dict(EXTRA);baseline[key]=EXTRA[key].replace(t.method(EXTRA[key],'public Set<DsFailureCause> causes()'),t.method(old,'public Set<DsFailureCause> causes()'))
    code,output=t.run(extra=baseline,harness=HARNESS)
    if not code or 'flight failure is not a weapon refusal' not in output:raise AssertionError(output)
    print('EXPECTED OLD-CODE FAILURE: '+output.splitlines()[0])
