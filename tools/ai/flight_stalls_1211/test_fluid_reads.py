#!/usr/bin/env python3
"""Production fluid scopes/helpers/hooks with explicit MC/VS fixtures and actual dependency descriptors."""
from pathlib import Path
import io
import os
import re
import tempfile
import zipfile
import test_read_scopes as scopes
from contact_adapter_probe import java_block
from track_probe import compile_probe, run

ROOT = Path(__file__).resolve().parents[3]
SRC = ROOT / 'src/main/java/com/yourname/radaraddon'
PACK = Path('C:/Users/3k9s/Desktop/mcmc/.minecraft/versions/大冒险海权论V2.3 海猴V1.0')

MAIN = r'''
 static BlockPos pos(int x,int y,int z){BlockPos p=new BlockPos(false);p.x=x;p.y=y;p.z=z;return p;}
 static ServerPlayer player(ServerLevel world,ResourceLocation seatType){ServerPlayer p=new ServerPlayer();p.level=world;p.pos=pos(0,100,0);p.seat=new Entity();p.seat.type=seatType;p.seat.pos.shipyard=true;return p;}
 static FluidState read(Level level,BlockPos p){var result=new CallbackInfoReturnable<FluidState>();((FluidLevelHook)level).radaraddon$fluidCell(p,result);if(result.cancelled)return result.value;level.fluidReads++;return level.fluid;}
 static void unchanged(Level level,BlockPos pos,String label){int before=level.fluidReads;check(read(level,pos)==level.fluid&&level.fluidReads==before+1,label);}
 static void empty(Level level,BlockPos pos,String label){int before=level.fluidReads;check(read(level,pos)==Fluids.EMPTY.state&&level.fluidReads==before,label);}
 public static void main(String[] args)throws Exception{
  for(ResourceLocation seatType:new ResourceLocation[]{new ResourceLocation("create","seat"),new ResourceLocation("radaraddon","seat_2")}){
   ServerLevel world=new ServerLevel();ServerPlayer p=player(world,seatType);FluidHook hook=p;BlockPos feet=pos(0,100,0);
   unchanged(world,feet,"outside scope preserves original");
   check(hook.radaraddon$fluidBodySrg(p,arguments->{
    check(arguments.length==1&&arguments[0]==p,"original receiver identity forwarded");check(FlightReadScope.fluid()==p,"VS no-arg HEAD covered");empty(world,feet,"world callback skips missing column");
    unchanged(world,pos(30000000,100,0),"ship callback keeps ship fluid");
    check(FlightReadScope.fluid()==p,"following Predicate body keeps surrounding scope");empty(world,feet,"missing predicate world scan");return true;
   }),"SRG wrapper preserves true result");
   check(FlightReadScope.fluid()==null,"normal return releases reader");
   unchanged(world,feet,"subsequent eye-fluid check outside body scope preserves original");
   check(!hook.radaraddon$fluidBodyNamed(p,a->{check(a.length==1&&a[0]==p,"named wrapper receiver preserved");check(FlightReadScope.fluid()==p,"named wrapper enters scope");return false;}),"named wrapper preserves false result");
   check(FlightReadScope.fluid()==null,"named wrapper restores outside eye scope");
   Object outer=FlightReadScope.enterFluid(p);
   world.cache.full=new ChunkAccess();unchanged(world,feet,"resident world water preserved");world.cache.full=null;
   unchanged(world,pos(-1,100,0),"left boundary contact only preserved");unchanged(world,pos(1,100,0),"right boundary contact only preserved");
   unchanged(world,pos(0,99,0),"bottom boundary contact only preserved");unchanged(world,pos(0,102,0),"above body preserved");
   unchanged(world,pos(0,100,-1),"near boundary contact only preserved");unchanged(world,pos(0,100,1),"far boundary contact only preserved");
   p.body.minX=-0.2;empty(world,pos(-1,100,0),"negative crossed chunk included");p.body.minX=0;
   p.body.maxX=16.2;empty(world,pos(16,100,0),"positive crossed chunk included");p.body.maxX=1;
   p.body.maxY=101.9;empty(world,pos(0,101,0),"upper body cell included");p.body.maxY=101;
   unchanged(new ServerLevel(),feet,"other world preserved");unchanged(new Level(),feet,"client Level preserved");
   ServerLevel special=new ServerLevel(){};p.level=special;unchanged(special,feet,"ServerLevel subclass preserved");p.level=world;
   world.server.same=false;unchanged(world,feet,"off-thread world preserved");world.server.same=true;
   world.debug=true;unchanged(world,feet,"debug world preserved");world.debug=false;
   VsAheadConfig.enabled=false;unchanged(world,feet,"disabled config preserved");VsAheadConfig.enabled=true;
   RiderChunkGate.moving=false;unchanged(world,feet,"stationary passenger preserved");RiderChunkGate.moving=true;
   p.seat.pos.shipyard=false;unchanged(world,feet,"ground seat preserved");p.seat.pos.shipyard=true;
   p.pos.shipyard=true;unchanged(world,feet,"shipyard player preserved");p.pos.shipyard=false;
   VS2ReflectionHelper.official=true;unchanged(world,feet,"official shipyard column preserved");VS2ReflectionHelper.official=false;
   Entity seat=p.seat;p.seat=null;unchanged(world,feet,"dismount preserved");p.seat=seat;
   p.seat.type=new ResourceLocation("other","seat");unchanged(world,feet,"unreviewed seat preserved");p.seat.type=seatType;
   ServerPlayer nested=player(world,seatType);FluidHook inner=nested;
   inner.radaraddon$fluidBodySrg(nested,a->{check(FlightReadScope.fluid()==nested,"nested qualified reader replaces outer");return true;});check(FlightReadScope.fluid()==p,"qualified nested restores outer");
   FluidHook ordinary=new Entity();
   ordinary.radaraddon$fluidBodySrg((Entity)ordinary,a->{check(FlightReadScope.fluid()==null,"ordinary SRG masks outer");unchanged(world,feet,"ordinary SRG retains original read");return false;});
   ordinary.radaraddon$fluidBodyNamed((Entity)ordinary,a->{check(FlightReadScope.fluid()==null,"ordinary named masks outer");unchanged(world,feet,"ordinary named retains original read");return true;});
   check(FlightReadScope.fluid()==p,"ordinary nested restores reader");
   FakePlayer fake=new FakePlayer();fake.level=world;fake.pos=p.pos;fake.seat=p.seat;FluidHook fakeHook=fake;
   fakeHook.radaraddon$fluidBodySrg(fake,a->{check(FlightReadScope.fluid()==null,"FakePlayer masks outer");return false;});
   Object prev=FlightReadScope.enterFluid(fake);unchanged(world,feet,"FakePlayer helper rejects forced scope");FlightReadScope.leaveFluid(prev);
   RiderChunkGate.thread=false;hook.radaraddon$fluidBodySrg(p,a->{check(FlightReadScope.fluid()==null,"off-thread wrapper masks outer");return false;});RiderChunkGate.thread=true;
   RiderChunkGate.moving=false;hook.radaraddon$fluidBodyNamed(p,a->{check(FlightReadScope.fluid()==null,"stationary nested masks outer");return false;});RiderChunkGate.moving=true;
   try{inner.radaraddon$fluidBodySrg(nested,a->{throw FAILURE;});throw new AssertionError("exception swallowed");}catch(RuntimeException ex){check(ex==FAILURE,"SRG exception identity preserved");}
   check(FlightReadScope.fluid()==p,"SRG exception restores outer");
   try{ordinary.radaraddon$fluidBodyNamed((Entity)ordinary,a->{throw FAILURE;});throw new AssertionError("exception swallowed");}catch(RuntimeException ex){check(ex==FAILURE,"named exception identity preserved");}
   check(FlightReadScope.fluid()==p,"masked named exception restores outer");
   var executor=java.util.concurrent.Executors.newSingleThreadExecutor();try{check(executor.submit(()->FlightReadScope.fluid()==null).get(),"reader does not cross threads");}finally{executor.shutdown();}
   Object weather=FlightReadScope.enterWeather(world),support=FlightReadScope.enterSupport(p);check(FlightReadScope.fluid()==p&&FlightReadScope.weather(world)&&FlightReadScope.support(p),"three scopes independent");FlightReadScope.leaveSupport(support);FlightReadScope.leaveWeather(weather);
   FlightReadScope.leaveFluid(outer);check(FlightReadScope.fluid()==null,"outer close releases player/world reference");
  }
  System.out.println("PASS "+checks+" production fluid scope/helper/hook checks");
 }
'''


def dependency_checks(wrapper):
    dependencies = [
        PACK.parents[1] / 'libraries/net/minecraftforge/forge/1.20.1-47.3.32/forge-1.20.1-47.3.32-client.jar',
        Path.home() / '.gradle/caches/forge_gradle/minecraft_user_repo/net/minecraftforge/forge/1.20.1-47.2.0/forge-1.20.1-47.2.0-srg.jar',
    ]
    for jar in dependencies:
        output = run(['javap', '-p', '-s', '-c', '-classpath', str(jar), 'net.minecraft.world.entity.Entity']).stdout
        for declaration, descriptor in [('public void updateFluidHeightAndDoFluidPushing();', '()V'), ('public void updateFluidHeightAndDoFluidPushing(java.util.function.Predicate<net.minecraft.world.level.material.FluidState>);', '(Ljava/util/function/Predicate;)V')]:
            assert re.search(re.escape(declaration) + r'\s+descriptor: ' + re.escape(descriptor), output), str(jar)
        base_tick = re.split(r'\n  (?=\S)', output[output.index('public void m_6075_();'):])[0]
        assert base_tick.count('Method m_20073_:()Z') == 1
        assert base_tick.index('Method m_20073_:()Z') < base_tick.index('Method m_20323_:()V')
        fluid = re.split(r'\n  (?=\S)', output[output.index('protected boolean m_20073_();'):])[0]
        assert 'Method m_20074_:()V' in fluid
        water = re.split(r'\n  (?=\S)', output[output.index('void m_20074_();'):])[0]
        assert 'BooleanSupplier.getAsBoolean:()Z' in water
        assert 'Method m_204031_:(Lnet/minecraft/tags/TagKey;D)Z' in output
        tagged = re.split(r'\n  (?=\S)', output[output.index('public boolean m_204031_('):])[0]
        assert 'Method updateFluidHeightAndDoFluidPushing:()V' in tagged
    vs = PACK / 'mods/valkyrienskies-120-2.3.0-beta.10.jar'
    output = run(['javap', '-p', '-c', '-v', '-classpath', str(vs), 'org.valkyrienskies.mod.forge.mixin.feature.water_in_ships_entity.MixinEntity']).stdout
    handler = output[output.index('private void afterFluidStateUpdate('):output.index('private net.minecraft.world.level.material.FluidState getFluidStateRedirect(')]
    assert 'value="HEAD"' in handler and 'method=["updateFluidHeightAndDoFluidPushing()V"]' in handler
    assert 'transformFromWorldToNearbyShipsAndWorld' in handler
    assert 'Level.m_6425_:(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/material/FluidState;' in output
    assert 'WrapMethod' not in wrapper
    assert wrapper.count('@Group(name = "radaraddonBodyFluidRead", min = 1, max = 1)') == 2
    for method, target in [('m_6075_()V', 'm_20073_()Z'), ('baseTick()V', 'updateInWaterStateAndDoFluidPushing()Z')]:
        assert '@WrapOperation(method = "' + method + '"' in wrapper
        assert 'target = "Lnet/minecraft/world/entity/Entity;' + target + '"' in wrapper
    print('PASS actual Forge 47.2.0/47.3.32 baseTick body call covers fluid overloads and VS HEAD; following eye call excluded; production named/SRG group exact-one')


def compile_api_check(work):
    with zipfile.ZipFile(ROOT / 'libs/embeddium-0.3.31+mc1.20.1.jar') as outer:
        with zipfile.ZipFile(io.BytesIO(outer.read('META-INF/jarjar/mixinextras-forge-0.3.5.jar'))) as forge:
            extras = forge.read('META-INF/jars/MixinExtras-0.3.5.jar')
    path = work / 'mixinextras-0.3.5.jar'
    path.write_bytes(extras)
    with zipfile.ZipFile(io.BytesIO(extras)) as z:
        assert 'com/llamalad7/mixinextras/injector/wrapoperation/WrapOperation.class' in z.namelist()
        assert 'com/llamalad7/mixinextras/injector/wrapmethod/WrapMethod.class' not in z.namelist()
    mixin = next((Path.home() / '.gradle/caches/modules-2/files-2.1/org.spongepowered/mixin/0.8.5').rglob('mixin-0.8.5.jar'))
    probe = work / 'ApiProbe.java'
    probe.write_text('import com.llamalad7.mixinextras.injector.wrapoperation.*;import org.spongepowered.asm.mixin.injection.*;class ApiProbe {@Group(name="probe",min=1,max=1) @WrapOperation(method="baseTick()V",at=@At(value="INVOKE",target="Lnet/minecraft/world/entity/Entity;updateInWaterStateAndDoFluidPushing()Z"),remap=false,require=0) boolean body(Object entity,Operation<Boolean> original){return original.call(entity);}}', encoding='utf-8')
    run(['java', '-m', 'jdk.compiler/com.sun.tools.javac.Main', '-proc:none', '-encoding', 'UTF-8', '-cp', str(path) + os.pathsep + str(mixin), str(probe)])
    print('PASS WrapOperation/Operation/Group API compiles against actual nested MixinExtras 0.3.5 + Mixin 0.8.5 dependency')


def main():
    wrapper = (SRC / 'mixin/MixinEntityRiderFluidScope.java').read_text(encoding='utf-8')
    dependency_checks(wrapper)
    helper = (SRC / 'world/RiderWorldHeight.java').read_text(encoding='utf-8')
    hook = (SRC / 'mixin/MixinLevelRiderFluidNoWait.java').read_text(encoding='utf-8')
    harness = scopes.JAVA
    harness = harness.replace(java_block(harness, 'public static void main(String[] args)'), MAIN)
    harness = harness.replace('static class Entity {', 'static class Entity extends FluidHook {AABB body=new AABB();AABB getBoundingBox(){return body;}')
    harness = harness.replace('static class AABB {double minY=100,maxY=101;}', 'static class AABB {double minX=0,maxX=1,minY=100,maxY=101,minZ=0,maxZ=1;}')
    harness = harness.replace('boolean shipyard;int x,z;', 'boolean shipyard;int x,y,z;').replace('int getZ(){return z;}', 'int getY(){return y;}int getZ(){return z;}')
    harness = harness.replace('static class Level implements CollisionGetter {', 'static class Level extends FluidLevelHook implements CollisionGetter {int fluidReads;FluidState fluid=new FluidState();')
    wrapper_methods = '\n'.join(java_block(wrapper, signature) for signature in ['private boolean radaraddon$fluidBodySrg(', 'private boolean radaraddon$fluidBodyNamed(', 'private boolean radaraddon$fluidBody(', 'private static Object radaraddon$fluidOwner('])
    level_method = java_block(hook, 'private void radaraddon$fluidCell(')
    types = 'static class FakePlayer extends ServerPlayer {} static class FluidState {} static class Fluid {FluidState state=new FluidState();FluidState defaultFluidState(){return state;}} static class Fluids {static final Fluid EMPTY=new Fluid();}static class CallbackInfoReturnable<T>{boolean cancelled;T value;void setReturnValue(T v){value=v;cancelled=true;}}'
    harness = harness.replace('public class ReadScopesProbe {', 'public class ReadScopesProbe {' + types + 'static class FluidHook {' + wrapper_methods + '}static class FluidLevelHook {' + level_method + '}')
    harness = harness.replace('import java.util.*;', 'import java.util.*;import java.util.function.Predicate;')
    for marker in ['__CACHE__', '__WEATHER__', '__SUPPORT__', '__COLUMN__']:
        harness = harness.replace(marker, '')
    harness = harness.replace('__SEAT__', java_block(helper, 'public static boolean isFlightSeat('))
    harness = harness.replace('__MISSING__', java_block(helper, 'public static boolean missingWorldColumn(') + java_block(helper, 'public static boolean missingFluidCell('))
    harness = harness.replace('net.minecraftforge.common.util.FakePlayer', 'FakePlayer')
    with tempfile.TemporaryDirectory(prefix='fluid-read-review-') as td:
        compile_api_check(Path(td))
        classes = compile_probe(Path(td), [SRC / 'world/FlightReadScope.java'], {'ReadScopesProbe': harness})
        print(run(['java', '-Xverify:all', '-cp', str(classes), 'ReadScopesProbe']).stdout.strip())
    print('NOT_RUN full Forge/Mixin weaving or gameplay. Actual production methods run on explicit MC/VS fixtures; dependency descriptors checked by javap.')


if __name__ == '__main__':
    main()
