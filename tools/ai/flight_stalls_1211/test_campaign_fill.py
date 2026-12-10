#!/usr/bin/env python3
"""Actual fill/campaign wrapper/neighbor/powered methods with synchronous counted notification fixtures."""
from pathlib import Path
import hashlib,tempfile
import test_read_scopes
from contact_adapter_probe import java_block
from track_probe import compile_probe,run
ROOT=Path(__file__).resolve().parents[3];SRC=ROOT/'src/main/java/com/yourname/radaraddon'
JAVA=r'''
import java.util.*;
public class CampaignFillProbe {
 static int checks;static void check(boolean ok,String why){checks++;if(!ok)throw new AssertionError(why);}
 static final RuntimeException FAILURE=new RuntimeException("deliberate world callback failure");
 record BlockPos(int x,int y,int z){static final BlockPos ZERO=new BlockPos(0,0,0);BlockPos offset(BlockPos b){return new BlockPos(x+b.x,y+b.y,z+b.z);}BlockPos multiply(int n){return new BlockPos(x*n,y*n,z*n);}}
 static class Player{}
 static class Block{BlockState defaultBlockState(){return new BlockState(this,false);}}
 static class BlockState{Block block;boolean replace;BlockState(Block b,boolean r){block=b;replace=r;}Block getBlock(){return block;}boolean is(Block b){return block==b;}boolean canBeReplaced(){return replace;}Object getValue(Object key){return key;}BlockState setValue(Object key,Object v){return this;}}
 static class FleetLauncherBlockEntity{boolean fillingCampaignStructure,structured,powered;int changed,requests;void setChanged(){changed++;}void request(Object a,BlockPos b,BlockPos c){requests++;}}
 static class FleetLauncherBlock extends Block{static final Object FACING=new Object();__NEIGHBOR__}
 static class FleetPartBlock extends Block{static final Object FACING=new Object();}
 static class FleetPartBlockEntity{BlockPos pos,delta=BlockPos.ZERO;FleetPartBlockEntity(BlockPos p){pos=p;}BlockPos root(){return pos.offset(delta);}void attach(BlockPos d){delta=d;}}
 static class FleetRegistry{static final java.util.function.Supplier<FleetPartBlock> PART=FleetPartBlock::new;}
 static class VS2ReflectionHelper{static boolean isLiveMinecraftLevel(Level l){return l.live;}}
 static class CampaignBases{static Object at(Level l,BlockPos root){return l.campaign.contains(root)?root:null;}}
 static class FleetStructure{
  static List<BlockPos> cells(BlockState s){var out=new ArrayList<BlockPos>();for(int i=0;i<81;i++)out.add(new BlockPos(i,0,0));return out;}
  __STRUCTURE__
 }
 static class FleetRedstone{static final Map<BlockPos,Integer> scans=new HashMap<>();static boolean powered(Level l,BlockPos root,BlockState s){scans.merge(root,1,Integer::sum);return actualPowered(l,root,s);}__POWER__}
 static class Level{
  final Map<BlockPos,BlockState> states=new HashMap<>();final Map<BlockPos,Object> entities=new HashMap<>();final Set<BlockPos> campaign=new HashSet<>(),signals=new HashSet<>();
  final BlockState air=new BlockState(new Block(),true);boolean live=true,isClientSide,missingPart;int writes,failAt=-1,throwAt=-1,notifications,signalReads;Runnable once;
  boolean hasChunkAt(BlockPos p){return true;}boolean isOutsideBuildHeight(BlockPos p){return false;}boolean mayInteract(Player p,BlockPos q){return true;}Object getBlockEntity(BlockPos p){return entities.get(p);}BlockState getBlockState(BlockPos p){return states.getOrDefault(p,air);}boolean hasNeighborSignal(BlockPos p){signalReads++;return signals.contains(p);}
  boolean setBlock(BlockPos p,BlockState s,int flags){check(flags==3,"all original flags3 notifications retained");writes++;if(writes==throwAt)throw FAILURE;if(writes==failAt)return false;
   Runnable action=once;once=null;if(action!=null)action.run();states.put(p,s);entities.remove(p);if(s.getBlock() instanceof FleetPartBlock&&!missingPart)entities.put(p,new FleetPartBlockEntity(p));
   for(var entry:new ArrayList<>(states.entrySet()))if(entry.getValue().getBlock() instanceof FleetLauncherBlock block){notifications++;block.neighborChanged(entry.getValue(),this,entry.getKey(),s.getBlock(),p,false);}return true;
  }
 }
 static final BlockPos ROOT=new BlockPos(0,50,0),OTHER=new BlockPos(1000,50,0);
 static Level world(boolean campaign){var l=new Level();add(l,ROOT,campaign);FleetRedstone.scans.clear();return l;}
 static FleetLauncherBlockEntity add(Level l,BlockPos p,boolean campaign){var be=new FleetLauncherBlockEntity();l.states.put(p,new FleetLauncherBlock().defaultBlockState());l.entities.put(p,be);if(campaign)l.campaign.add(p);return be;}
 static int scans(BlockPos p){return FleetRedstone.scans.getOrDefault(p,0);}
 static FleetLauncherBlockEntity be(Level l){return (FleetLauncherBlockEntity)l.getBlockEntity(ROOT);}
 static void notifyRoot(Level l){var s=l.getBlockState(ROOT);((FleetLauncherBlock)s.getBlock()).neighborChanged(s,l,ROOT,s.getBlock(),ROOT,false);}
 public static void main(String[] args){
  Level old=world(true);check(FleetStructure.fill(old,ROOT,old.getBlockState(ROOT),null),"old CampaignBases fill path succeeds");int oldScans=scans(ROOT),oldSignals=old.signalReads;check(oldScans==80,"old path rescans once for every part notification");
  Level fresh=world(true);check(FleetStructure.fillCampaign(fresh,ROOT,fresh.getBlockState(ROOT)),"new campaign fill succeeds");check(scans(ROOT)==1&&fresh.notifications==80,"all notifications retained, only one root power scan");check(fresh.writes==old.writes&&fresh.entities.size()==old.entities.size()&&be(fresh).structured&&!be(fresh).fillingCampaignStructure,"same final structure/ownership and flag released");System.out.println("SCAN old="+oldScans+" new="+scans(ROOT)+" oldSignalReads="+oldSignals+" newSignalReads="+fresh.signalReads);
  Level ordinary=world(false);check(FleetStructure.fillCampaign(ordinary,ROOT,ordinary.getBlockState(ROOT)),"noncampaign API falls through original fill");check(scans(ROOT)==80&&!be(ordinary).fillingCampaignStructure,"ordinary player's notifications never suppressed");
  Level normal=world(true);check(FleetStructure.fill(normal,ROOT,normal.getBlockState(ROOT),new Player()),"original fill entry retains player route even campaign location");check(scans(ROOT)==80,"original API remains unsuppressed");
  Level failure=world(true);failure.failAt=10;check(!FleetStructure.fillCampaign(failure,ROOT,failure.getBlockState(ROOT)),"failed setBlock returns false");check(failure.entities.size()==1&&scans(ROOT)==1&&!be(failure).structured&&!be(failure).fillingCampaignStructure,"false rollback restores parts and reconciles root once");
  Level absentPart=world(true);absentPart.missingPart=true;check(!FleetStructure.fillCampaign(absentPart,ROOT,absentPart.getBlockState(ROOT)),"missing part BE returns false");check(absentPart.entities.size()==1&&scans(ROOT)==1&&!be(absentPart).fillingCampaignStructure,"missing BE rollback and final root power sync");
  Level blocked=world(true);blocked.states.put(ROOT.offset(new BlockPos(1,0,0)),new Block().defaultBlockState());check(!FleetStructure.fillCampaign(blocked,ROOT,blocked.getBlockState(ROOT))&&blocked.writes==0&&scans(ROOT)==1,"canFill false still syncs existing root");
  Level exception=world(true);var survivor=be(exception);exception.throwAt=5;try{FleetStructure.fillCampaign(exception,ROOT,exception.getBlockState(ROOT));throw new AssertionError("exception swallowed");}catch(RuntimeException e){check(e==FAILURE,"original exception identity retained");}check(!survivor.fillingCampaignStructure&&scans(ROOT)==0,"exception releases guard without changing original exception path");notifyRoot(exception);check(scans(ROOT)==1,"subsequent neighbor behavior restored after throw");
  Level nested=world(true);nested.once=()->{check(be(nested).fillingCampaignStructure,"outer root guarded inside setBlock callback");check(FleetStructure.fillCampaign(nested,ROOT,nested.getBlockState(ROOT)),"same-root nested fill succeeds");check(be(nested).fillingCampaignStructure&&scans(ROOT)==0,"nested call restores true and defers final root sync to outer");};check(FleetStructure.fillCampaign(nested,ROOT,nested.getBlockState(ROOT))&&scans(ROOT)==1&&!be(nested).fillingCampaignStructure,"outer-only reconciliation after same-root nesting");
  Level preguard=world(true);be(preguard).fillingCampaignStructure=true;check(FleetStructure.fillCampaign(preguard,ROOT,preguard.getBlockState(ROOT))&&be(preguard).fillingCampaignStructure&&scans(ROOT)==0,"preexisting outer guard restored, no redundant sync");
  Level neighbours=world(true);var other=add(neighbours,OTHER,false);check(FleetStructure.fillCampaign(neighbours,ROOT,neighbours.getBlockState(ROOT)),"campaign with neighboring player launcher");check(scans(ROOT)==1&&scans(OTHER)==80&&!other.fillingCampaignStructure,"other launcher notifications never masked");
  Level both=world(true);add(both,OTHER,true);both.once=()->{check(FleetStructure.fillCampaign(both,OTHER,both.getBlockState(OTHER)),"nested other-root campaign fill");check(be(both).fillingCampaignStructure&&!((FleetLauncherBlockEntity)both.getBlockEntity(OTHER)).fillingCampaignStructure,"nested per-BE flags restored independently");};check(FleetStructure.fillCampaign(both,ROOT,both.getBlockState(ROOT))&&scans(ROOT)==1,"outer still one sync after different-root nesting");
  Level replaced=world(true);var removed=be(replaced);var replacement=new FleetLauncherBlockEntity();replaced.once=()->replaced.entities.put(ROOT,replacement);check(FleetStructure.fillCampaign(replaced,ROOT,replaced.getBlockState(ROOT)),"root BE replaced during callbacks");check(!removed.fillingCampaignStructure&&!replacement.fillingCampaignStructure&&scans(ROOT)==80,"replacement's normal notifications survive, no extra final sync from old wrapper");
  Level changed=world(true);var same=be(changed);changed.once=()->changed.states.put(ROOT,new Block().defaultBlockState());check(FleetStructure.fillCampaign(changed,ROOT,changed.getBlockState(ROOT))&&scans(ROOT)==0&&!same.fillingCampaignStructure,"same BE but changed block skips stale final callback");
  Level gone=world(true);var prior=be(gone);gone.once=()->{gone.states.remove(ROOT);gone.entities.remove(ROOT);};check(FleetStructure.fillCampaign(gone,ROOT,gone.getBlockState(ROOT))&&scans(ROOT)==0&&!prior.fillingCampaignStructure,"removed root not touched by final callback");
  Level powered=world(true);powered.signals.add(ROOT);check(FleetStructure.fillCampaign(powered,ROOT,powered.getBlockState(ROOT))&&be(powered).powered&&be(powered).requests==1,"final power rising edge synchronizes exactly once");notifyRoot(powered);check(be(powered).requests==1,"no duplicate rising edge after sync");
  Level noEntity=world(true);noEntity.entities.remove(ROOT);check(FleetStructure.fillCampaign(noEntity,ROOT,noEntity.getBlockState(ROOT))&&scans(ROOT)==0,"missing root BE uses unchanged fill fallback");
  System.out.println("PASS "+checks+" actual synchronous fill/rollback/neighbor/redstone method checks; explicit Level callback fixture, not live Forge placement");
 }
}
'''

def main():
    paths=[SRC/'fleet/FleetStructure.java',SRC/'fleet/FleetLauncherBlock.java',SRC/'fleet/FleetRedstone.java',SRC/'fleet/FleetLauncherBlockEntity.java',SRC/'campaign/CampaignBases.java']
    structure,block,power,entity,campaign=[p.read_text(encoding='utf-8') for p in paths];hashes={str(p):hashlib.sha256(p.read_bytes()).hexdigest() for p in paths}
    assert campaign.index('n.blocks.putAll(ownership)')<campaign.index('FleetStructure.fillCampaign(')
    assert 'if(com.yourname.radaraddon.campaign.CampaignBases.at(sl,original)!=null)return false;' in entity
    assert entity.count('fillingCampaignStructure')==1,'Transient assembly flag unexpectedly serialized or used elsewhere'
    code=JAVA.replace('__STRUCTURE__','\n'.join(java_block(structure,s) for s in ['public static boolean owns(','public static boolean canFill(','public static boolean fill(','public static boolean fillCampaign(']))
    code=code.replace('__NEIGHBOR__',java_block(block,'public void neighborChanged(')).replace('__POWER__',java_block(power,'public static boolean powered(').replace(' powered(',' actualPowered('))
    code=code.replace('com.yourname.radaraddon.campaign.CampaignBases','CampaignBases').replace('com.yourname.radaraddon.vs2.VS2ReflectionHelper','VS2ReflectionHelper')
    with tempfile.TemporaryDirectory(prefix='campaign-fill-review-') as td:
        classes=compile_probe(Path(td),[],{'CampaignFillProbe':code});print(run(['java','-Xverify:all','-cp',str(classes),'CampaignFillProbe']).stdout.strip())
    assert hashes=={str(p):hashlib.sha256(p.read_bytes()).hexdigest() for p in paths}

if __name__=='__main__':main()
