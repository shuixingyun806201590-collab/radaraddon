import com.yourname.radaraddon.ai.acm.*;
import com.yourname.radaraddon.ai.acm.train.*;
import java.nio.file.*;
import java.util.*;
public class AcmReliabilityHarness {
 static int checks;
 static void ck(boolean b,String m) { if(!b) throw new AssertionError(m); checks++; System.out.println("PASS "+m); }
 static AcmRoundResult result(int n, boolean win) {
  return new AcmRoundResult(win?n:0,win?0:n,n,win?n:0,n,win?n:0,1200,1800,true,
   win?1200:-1,n,n,0,0,0,0,0,n);
 }
 static void win(AcmPromotion v) {
  AcmTrainPlan p=v.plan();
  v.accept(p,false,result(p.perSide,p.candidateOnBlue),result(p.perSide,!p.candidateOnBlue));
 }
 static AcmTrainState champion() {
  AcmTrainState s=AcmTrainState.create(AcmTrainConfig.parse("start taov:a taov:b mix 2 4 71","gate"),null,null);
  while(s.generation()==0) {
   AcmTrainPlan p=s.nextPlan();
   s.onRound(p,false,result(p.perSide,p.candidate==1));
  }
  return s;
 }
 static void validate(AcmTrainState s, boolean winner) {
  while(s.nextPlan()!=null && s.nextPlan().validation) {
   AcmTrainPlan p=s.nextPlan();
   s.onRound(p,false,result(p.perSide,p.candidateOnBlue==winner),result(p.perSide,p.candidateOnBlue!=winner));
  }
 }
 public static void main(String[] args) throws Exception {
  Path temp=Paths.get(args[0]);
  AcmGenome g=AcmGenome.defaults().with(AcmGenome.CRANK_DEG,53);
  AcmPromotion v=new AcmPromotion(g,AcmGenome.defaults(),2,7,0);
  Set<Integer> modes=new HashSet<>();
  for(int i=0;i<12;i++) {
   AcmTrainPlan p=v.plan(); modes.add(p.perSide);
   ck(p.candidateOnBlue==(i%2==0),"side swap "+i);
   ck(p.candidateGenome.sameValues(i%2==0?g:AcmGenome.defaults()),"actual blue genome swapped "+i);
   long seed=p.seed; win(v);
   if(i%2==0) ck(v.plan().seed==seed,"paired seed identical "+i);
   v=AcmPromotion.fromMap(v.toMap());
  }
  ck(modes.size()==3 && v.passed(),"all modes covered and sustained winner passes");
  AcmPromotion other=new AcmPromotion(g,AcmGenome.defaults(),99,7,0);
  ck(other.plan().seed==new AcmPromotion(g,AcmGenome.defaults(),0,7,0).plan().seed,"validation schedule independent of generation");
  AcmTrainPlan stale=other.plan(); other.accept(stale,true,null,null); other.accept(stale,false,result(1,true),result(1,false));
  ck(other.index()==0 && other.plan().attempt==1,"stale retry cannot count");
  other.accept(other.plan(),true,null,null); other.accept(other.plan(),true,null,null);
  ck(!other.active() && !other.passed(),"aborted validation rejects instead of rewarding easy subset");
  AcmPromotion bias=new AcmPromotion(g,AcmGenome.defaults(),0,7,0);
  while(bias.active()) { AcmTrainPlan p=bias.plan(); bias.accept(p,false,result(p.perSide,true),result(p.perSide,false)); }
  ck(!bias.passed(),"blue-side advantage cancels across mirrored pair");
  AcmPromotion regression=new AcmPromotion(g,AcmGenome.defaults(),0,7,0);
  while(regression.active()) {
   AcmTrainPlan p=regression.plan(); boolean good=p.perSide!=3;
   regression.accept(p,false,result(p.perSide,p.candidateOnBlue==good),result(p.perSide,p.candidateOnBlue!=good));
  }
  ck(!regression.passed(),"3v3 regression blocks gains in easier modes");
  ck(Math.abs(AcmFitness.score(Arrays.asList(result(1,true)))-AcmFitness.score(Arrays.asList(result(3,true))))<1e-8,"equivalent team outcome normalized per aircraft");
  ck(AcmRoundResult.fromMap(result(3,true).toMap()).perSide==3,"team size persists");
  AcmTrainState s=champion();
  ck(!s.consumeProgress() && s.nextPlan().validation,"high training score only schedules validation");
  long count=s.validTotal();
  AcmTrainPlan p=s.nextPlan(); s.onRound(p,false,result(p.perSide,true),result(p.perSide,false));
  String checkpoint=s.toJson(); s=AcmTrainState.fromJson(checkpoint);
  ck(checkpoint.equals(s.toJson()) && s.nextPlan().round==1,"partial validation resumes exactly");
  validate(s,true);
  ck(s.validTotal()==count && s.consumeProgress(),"validation never contaminates training tally and approval ready");
  ck(s.consumeProgress(),"approval query is non-consuming");
  Path world=temp.resolve("world"), dir=temp.resolve("run");
  Files.createDirectories(world); Files.writeString(world.resolve("radaraddon"),"block directory");
  boolean failed=false;
  try { AcmTrainFiles.writeProgress(world,dir,s); } catch(java.io.IOException e) {failed=true;}
  ck(failed && s.consumeProgress() && s.incumbent().sameValues(AcmGenome.defaults()),"disk failure retains approval and old incumbent");
  Files.delete(world.resolve("radaraddon"));
  AcmTrainState retry=AcmTrainState.fromJson(s.toJson());
  Path cur=AcmTrainFiles.writeProgress(world,dir,retry);
  AcmTierBook book=AcmTierBook.parse(Files.readString(cur),AcmTierBook.SOURCE_TRAIN);
  ck(book.tier(AcmTier.ACE).sameValues(retry.champion()),"only validated ace written");
  ck(book.tier(AcmTier.ROOKIE).sameValues(AcmGenome.defaults()) && book.tier(AcmTier.VETERAN).sameValues(AcmGenome.defaults()),"unvalidated runner-ups never replace other tiers");
  retry.acknowledgePublication();
  ck(!retry.consumeProgress() && retry.incumbent().sameValues(retry.champion()) && retry.nextPlan()!=null,"acknowledge after successful write advances training");
  AcmTrainState loser=champion(); validate(loser,false);
  ck(!loser.consumeProgress() && loser.incumbent().sameValues(AcmGenome.defaults()),"high-scoring training champion losing validation is NOT promoted");
  AcmTrainState interrupted=champion(); AcmTrainPlan pending=interrupted.nextPlan(); interrupted.pause("stop");
  interrupted.onRound(pending,false,result(1,true),result(1,false)); interrupted.resume();
  ck(interrupted.nextPlan().round==0,"paused late callbacks ignored");
  AcmTrainState rebased=champion(); validate(rebased,true);
  AcmGenome external=AcmGenome.defaults().with(AcmGenome.CRANK_DEG,32);
  rebased.productionBook(AcmTierBook.parse(AcmTierBook.toJson(external,external,external,"external"),"external"));
  ck(!rebased.consumeProgress() && rebased.incumbent().sameValues(external) && rebased.nextPlan().validation,"operator book change invalidates stale approval");
  // Within a generation every candidate gets identical seed, mode and opponent, including hall draws.
  AcmTrainState fair=champion(); validate(fair,false);
  Map<Integer,String> schedule=new HashMap<>(); int gen=fair.generation();
  while(fair.generation()==gen) {
   AcmTrainPlan q=fair.nextPlan();
   ck(q.candidateOnBlue==((q.round&1)==0),"training selection swaps sides "+q.round);
   AcmGenome opponent=q.candidateOnBlue?q.opponentGenome:q.candidateGenome;
   String key=q.seed+":"+q.perSide+":"+q.vsChampion+":"+(opponent==null?"legacy":opponent.toJson());
   String prev=schedule.putIfAbsent(q.round,key); ck(prev==null || prev.equals(key),"candidate schedule fair "+q.candidate+"/"+q.round);
   fair.onRound(q,false,result(q.perSide,true));
  }
  Map<String,Object> old=(Map<String,Object>)AcmJson.parse(fair.toJson());old.put("format",2);
  ck(AcmTrainState.fromJson(AcmJson.write(old)).legacyRun(),"format2 single-side scores marked historical");
  ck(fair.describe().contains("generation-winner")&&fair.describe().contains("published=none"),"generation winner not mislabeled as published policy");
  System.out.println("PASS reliability "+checks+" checks");
 }
}
