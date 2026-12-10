#!/usr/bin/env python3
"""Actual eye redirect/helper methods on explicit world/seat fixtures, plus pre-fix negative control."""
from pathlib import Path
import hashlib
import subprocess
import tempfile
import test_read_scopes as scopes
from contact_adapter_probe import java_block
from track_probe import compile_probe, run

ROOT=Path(__file__).resolve().parents[3]
SRC=ROOT/'src/main/java/com/yourname/radaraddon'

MAIN=r'''
 static BlockPos pos(int x,int y,int z){var p=new BlockPos(false);p.x=x;p.y=y;p.z=z;return p;}
 static ServerPlayer player(ServerLevel world,ResourceLocation type){var p=new ServerPlayer();p.level=world;p.pos=pos(0,100,0);p.seat=new Entity();p.seat.type=type;p.seat.pos.shipyard=true;return p;}
 static void unchanged(EyeHook e,Level world,BlockPos pos,String label){int before=world.fluidReads;check(e.radaraddon$loadedEyeFluid(world,pos)==world.fluid&&world.fluidReads==before+1,label);}
 static void empty(EyeHook e,Level world,BlockPos pos,String label){int before=world.fluidReads;check(e.radaraddon$loadedEyeFluid(world,pos)==Fluids.EMPTY.state&&world.fluidReads==before,label);}
 public static void main(String[] args)throws Exception{
  for(var type:new ResourceLocation[]{new ResourceLocation("create","seat"),new ResourceLocation("radaraddon","seat_2")}){
   var world=new ServerLevel();var p=player(world,type);var eye=pos(0,101,0);EyeHook hook=p;
   check(world.cache.hasChunk(0,0)&&world.cache.full==null,"ticket exists but FULL column pending fixture");int ticketReads=world.cache.ticketReads;
   int reads=world.fluidReads;check(hook.radaraddon$loadedEyeFluidBefore(world,eye)==world.fluid&&world.fluidReads==reads+1,"old production body reaches blocking-capable reader despite ticket");
   empty(p,world,eye,"new body skips pending actual eye cell without body scope");check(world.cache.ticketReads==ticketReads,"new branch does not use pending-ticket hasChunk");
   reads=world.fluidReads;check(hook.radaraddon$eyeFluidSrg(world,eye)==Fluids.EMPTY.state&&hook.radaraddon$eyeFluidDev(world,eye)==Fluids.EMPTY.state&&world.fluidReads==reads,"both original selectors forward to corrected body");
   world.cache.full=new ChunkAccess();unchanged(p,world,eye,"loaded world water object and read retained");world.fluid=Fluids.EMPTY.state;unchanged(p,world,eye,"loaded world air read retained");world.cache.full=null;world.fluid=new FluidState();
   unchanged(p,world,pos(0,102,0),"above body preserved");unchanged(p,world,pos(0,99,0),"below body preserved");unchanged(p,world,pos(-1,101,0),"left touching face preserved");unchanged(p,world,pos(1,101,0),"right touching face preserved");unchanged(p,world,pos(0,101,-1),"front touching face preserved");unchanged(p,world,pos(0,101,1),"back touching face preserved");unchanged(p,world,pos(30000000,101,0),"VS transformed ship cell retains original reader");
   RiderChunkGate.moving=false;unchanged(p,world,eye,"stationary seat retains original");RiderChunkGate.moving=true;
   Entity seat=p.seat;p.seat=null;unchanged(p,world,eye,"walking player retains original");p.seat=seat;
   p.seat.type=new ResourceLocation("other","seat");unchanged(p,world,eye,"other mount retains original");p.seat.type=type;
   p.seat.pos.shipyard=false;unchanged(p,world,eye,"ordinary world seat retains original");p.seat.pos.shipyard=true;
   p.pos.shipyard=true;unchanged(p,world,eye,"player in shipyard retains original");p.pos.shipyard=false;
   VS2ReflectionHelper.official=true;unchanged(p,world,eye,"official shipyard column retains original");VS2ReflectionHelper.official=false;
   VsAheadConfig.enabled=false;unchanged(p,world,eye,"disabled rider option retains original");VsAheadConfig.enabled=true;
   world.server.same=false;unchanged(p,world,eye,"off server thread retains original");world.server.same=true;
   world.debug=true;unchanged(p,world,eye,"debug world retains original");world.debug=false;
   unchanged(p,new ServerLevel(),eye,"different real level retains original");var derived=new ServerLevel(){};p.level=derived;unchanged(p,derived,eye,"non-real ServerLevel subclass retains original");p.level=world;
   unchanged(p,new Level(),eye,"client level retains original");p.pos.x=1000;unchanged(p,world,eye,"remote body column retains original");p.pos.x=0;
   var fake=new FakePlayer();fake.level=world;fake.seat=p.seat;fake.pos=p.pos;unchanged(fake,world,eye,"FakePlayer never opts in");
   unchanged(new Entity(),world,eye,"unmounted ordinary entity retains original");
   p.pos=pos(-1,100,-1);p.body.minX=-1;p.body.maxX=0;p.body.minZ=-1;p.body.maxZ=0;empty(p,world,pos(-1,101,-1),"negative column eye cell correctly deferred");check(world.cache.cx==-1&&world.cache.cz==-1,"negative cell maps to floor chunk");
   check(FlightReadScope.fluid()==null,"eye redirect never enters or leaks body scope");
  }
  var world=new ServerLevel();var eye=pos(-17,101,31);var create=new AbstractContraptionEntity();var marked=new ProbeEntity();
  empty(create,world,eye,"existing Create contraption pending policy preserved");empty(marked,world,eye,"existing LoadedEyeFluidProbe pending policy preserved");world.cache.full=new ChunkAccess();unchanged(create,world,eye,"existing Create loaded water retained");unchanged(marked,world,eye,"existing marker loaded water retained");unchanged(marked,new Level(),eye,"existing marker client behavior retained");
  System.out.println("PASS "+checks+" actual eye/helper method checks, including old-code counterexample; explicit world/VS fixtures, not live Mixin verification");
 }
'''

def main():
    eye_path=SRC/'mixin/create/MixinContraptionEyeFluid.java'
    helper_path=SRC/'world/RiderWorldHeight.java'
    eye=eye_path.read_text(encoding='utf-8');helper=helper_path.read_text(encoding='utf-8')
    hashes={str(p):hashlib.sha256(p.read_bytes()).hexdigest() for p in [eye_path,helper_path]}
    baseline=subprocess.check_output(['git','-C',str(ROOT),'show','a57233e4e5f91e02fe969c0fde899188c5a44491:src/main/java/com/yourname/radaraddon/mixin/create/MixinContraptionEyeFluid.java'],text=True,encoding='utf-8')
    assert 'missingFluidCell' not in baseline
    assert eye.count('@Group(name = "radaraddonEyeFluid", min = 1, max = 1)')==2
    for selector in ['m_20323_()V','updateFluidOnEyes()V']:
        assert selector in eye
    harness=scopes.JAVA.replace(java_block(scopes.JAVA,'public static void main(String[] args)'),MAIN)
    harness=harness.replace('static class Entity {','static class Entity extends EyeHook {AABB body=new AABB();AABB getBoundingBox(){return body;}')
    harness=harness.replace('static class AABB {double minY=100,maxY=101;}','static class AABB {double minX=0,maxX=1,minY=100,maxY=101.8,minZ=0,maxZ=1;}')
    harness=harness.replace('boolean shipyard;int x,z;','boolean shipyard;int x,y,z;').replace('int getZ(){return z;}','int getY(){return y;}int getZ(){return z;}')
    harness=harness.replace('static class Level implements CollisionGetter {','static class Level implements CollisionGetter {int fluidReads;FluidState fluid=new FluidState();FluidState getFluidState(BlockPos p){fluidReads++;return fluid;}')
    harness=harness.replace('static class ServerChunkCache {ChunkAccess full;ChunkAccess getChunkNow(int x,int z){return full;}}','static class ServerChunkCache {ChunkAccess full;int ticketReads,cx,cz;boolean hasChunk(int x,int z){ticketReads++;return true;}ChunkAccess getChunkNow(int x,int z){cx=x;cz=z;return full;}}')
    methods='\n'.join(java_block(eye,sig) for sig in ['private FluidState radaraddon$eyeFluidSrg(','private FluidState radaraddon$eyeFluidDev(','private FluidState radaraddon$loadedEyeFluid('])
    methods+='\n'+java_block(baseline,'private FluidState radaraddon$loadedEyeFluid(').replace('radaraddon$loadedEyeFluid(','radaraddon$loadedEyeFluidBefore(')
    types='static class FakePlayer extends ServerPlayer {} static class FluidState {} static class Fluid {FluidState state=new FluidState();FluidState defaultFluidState(){return state;}} static class Fluids {static final Fluid EMPTY=new Fluid();} interface LoadedEyeFluidProbe{}static class AbstractContraptionEntity extends Entity{}static class ProbeEntity extends Entity implements LoadedEyeFluidProbe{}'
    harness=harness.replace('public class ReadScopesProbe {','public class ReadScopesProbe {'+types+'static class EyeHook {'+methods+'}')
    for marker in ['__CACHE__','__WEATHER__','__SUPPORT__','__COLUMN__']:harness=harness.replace(marker,'')
    harness=harness.replace('__SEAT__',java_block(helper,'public static boolean isFlightSeat('))
    harness=harness.replace('__MISSING__',java_block(helper,'public static boolean missingWorldColumn(')+java_block(helper,'public static boolean missingFluidCell('))
    for qualified in ['net.minecraftforge.common.util.FakePlayer','net.minecraft.server.level.ServerPlayer','com.yourname.radaraddon.world.RiderWorldHeight','com.yourname.radaraddon.world.LoadedEyeFluidProbe']:harness=harness.replace(qualified,qualified.split('.')[-1])
    with tempfile.TemporaryDirectory(prefix='eye-fluid-review-') as td:
        classes=compile_probe(Path(td),[SRC/'world/FlightReadScope.java'],{'ReadScopesProbe':harness})
        print(run(['java','-Xverify:all','-cp',str(classes),'ReadScopesProbe']).stdout.strip())
    assert hashes=={str(p):hashlib.sha256(p.read_bytes()).hexdigest() for p in [eye_path,helper_path]}

if __name__=='__main__':main()
