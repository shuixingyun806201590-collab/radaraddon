package com.yourname.radaraddon.linecharge;

import com.yourname.radaraddon.ai.ground.secondary.GroundUr77Corridor;
import com.yourname.radaraddon.ai.ground.secondary.GroundUr77Guns;
import com.yourname.radaraddon.bread.cannon.RackNativeFire;
import com.yourname.radaraddon.campaign.soldier.SiegeSoldier;
import com.yourname.radaraddon.contraption.weapon.ContraptionWeapons;
import com.yourname.radaraddon.contraption.weapon.WeaponMount;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Executes actual production launch/admission/state/NBT/AI methods. Only engine/CW/world access are declared boundaries. */
public final class Ur77AdapterTest {
    private static int assertions;
    private static final LineChargeLauncherBlock BAY=new LineChargeLauncherBlock();
    private static void ok(boolean value,String message){assertions++;if(!value)throw new AssertionError(message);}
    private static void near(double a,double b,String message){ok(Math.abs(a-b)<1e-8,message+" expected="+b+" actual="+a);}
    private static BlockState state(Direction facing,LineChargePart part,boolean loaded){return BAY.defaultBlockState().setValue(LineChargeLauncherBlock.FACING,facing).setValue(LineChargeLauncherBlock.PART,part).setValue(LineChargeLauncherBlock.LOADED,loaded);}
    private static LineChargeLauncherBlockEntity place(ServerLevel level,BlockPos back,boolean loaded){
        var state=state(Direction.EAST,LineChargePart.BACK,loaded);var be=new LineChargeLauncherBlockEntity(back,state);be.setLevel(level);
        level.bes.put(back,be);level.states.put(back,state);level.states.put(back.relative(Direction.EAST),state.setValue(LineChargeLauncherBlock.PART,LineChargePart.FRONT));return be;
    }
    private static WeaponMount moving(ServerLevel level,BlockPos local,Vec3 translation){
        var be=new LineChargeLauncherBlockEntity(local,state(Direction.EAST,LineChargePart.BACK,false));
        var mount=new WeaponMount(level,new BlockPos(110000,0,120000),local,translation,be);
        mount.extra.put(mount.original().relative(Direction.EAST),state(Direction.EAST,LineChargePart.FRONT,false));return mount;
    }
    private static boolean loaded(ServerLevel l,BlockPos p){return ContraptionWeapons.state(l,p).getValue(LineChargeLauncherBlock.LOADED);}
    private static LineChargeLine only(ServerLevel level){ok(LineChargeSavedData.get(level).all().size()==1,"one native SavedData task");return LineChargeSavedData.get(level).all().iterator().next();}
    private static void reset(){ContraptionWeapons.bound.clear();ContraptionWeapons.scope=null;RackNativeFire.deny=false;RackNativeFire.failEffects=false;RackNativeFire.receipts=0;LineChargeLevelWorld.terrain=x->64;LineChargeLevelWorld.unknown=false;LineChargeLevelWorld.terrainReads=LineChargeLevelWorld.damageCalls=0;LineChargeLevelWorld.hulls.clear();}
    private static Player player(ServerLevel l,int charges){var p=new Player(l);p.held=new ItemStack(LineChargeRegistry.ITEM,charges);return p;}

    private static void worldAdmission(){
        reset();var level=new ServerLevel();var pos=new BlockPos(0,64,0);var be=place(level,pos,false);var p=player(level,2);
        var front=pos.relative(Direction.EAST);var hit=new BlockHitResult(Vec3.atCenterOf(front),Direction.UP,front,false);
        ok(BAY.use(level.getBlockState(front),level,front,p,InteractionHand.MAIN_HAND,hit).consumesAction(),"native front interaction loads root");
        ok(p.held.getCount()==1,"one real manual item consumed");ok(loaded(level,pos)&&loaded(level,front),"both native halves loaded");
        ok(LineChargeLauncherBlock.fire(level,front,null),"native fire through either cell succeeds");var line=only(level);
        ok(!loaded(level,pos)&&!loaded(level,front),"real shot consumes both state markers");ok(be.fireTick()==100,"native fire clock committed");ok(RackNativeFire.receipts==1,"one crew effect receipt");
        ok(!LineChargeLauncherBlock.fire(level,pos,null),"same-charge retry rejected");ok(!be.mayReload(160)&&be.mayReload(161),"native first legal reload is 61 ticks");ok(!be.mayReload(99),"clock rollback cannot bypass launch wait");
        level.time=160;ok(!LineChargeLauncherBlock.reload(level,pos),"native busy bay refuses reload");level.time=161;ok(LineChargeLauncherBlock.reload(level,pos),"native bay accepts cooldown refill");
        level.states.remove(front);ok(!LineChargeLauncherBlock.fire(level,pos,null),"missing paired FRONT denies launch");ok(loaded(level,pos),"broken partner never consumes stored charge");
        level.states.put(front,state(Direction.EAST,LineChargePart.FRONT,true));RackNativeFire.deny=true;ok(!LineChargeLauncherBlock.fire(level,pos,null),"native crew ownership gate retained");RackNativeFire.deny=false;
        while(LineChargeSavedData.get(level).all().size()<LineChargeSavedData.MAX_LINES){var extra=LineChargeLine.create(UUID.randomUUID(),"",100,0,65,0,1,0,64);ok(LineChargeSavedData.get(level).add(extra),"populate actual SavedData admission queue");}
        ok(!LineChargeLauncherBlock.fire(level,pos,null),"full native SavedData refuses actual shot");ok(loaded(level,pos)&&be.fireTick()==-1,"failed admission leaves charge and clock intact");ok(LineChargeSavedData.get(level).all().contains(line),"live task is never evicted for retry");
        p.held=new ItemStack(new Object(),1);ok(BAY.use(level.getBlockState(pos),level,pos,p,InteractionHand.MAIN_HAND,hit)==InteractionResult.PASS,"non-charge item passes through");
    }

    private static void acceptedFault(){
        reset();var level=new ServerLevel();var pos=new BlockPos(0,64,0);var be=place(level,pos,true);RackNativeFire.failEffects=true;level.failSounds=true;
        var log=com.yourname.radaraddon.RadarAddonMod.LOGGER;log.warnings=0;log.failure=null;
        boolean accepted;try{accepted=LineChargeLauncherBlock.fire(level,pos,null);}catch(RuntimeException failure){accepted=false;}ok(accepted,"accepted native task retains success when optional feedback throws");only(level);
        ok(!loaded(level,pos)&&!loaded(level,pos.relative(Direction.EAST)),"throwing effects cannot preserve a free charge");ok(be.fireTick()==100,"throwing effects preserve launch cooldown");
        ok(!LineChargeLauncherBlock.fire(level,pos,null),"retry after effect exception cannot duplicate native line");ok(LineChargeSavedData.get(level).all().size()==1,"one admitted line after retry");
        ok(log.warnings==1&&log.failure!=null&&log.failure.getStackTrace().length>0,"accepted feedback failure retains a full exception log");
        ok(log.failure.getSuppressed().length==1,"both effect and sound failures remain inspectable in one log");
        level.time=299;be.feedbackFailed(level,pos,new IllegalStateException("repeat"));ok(log.warnings==1,"feedback warnings are bounded per device for 200 ticks");
        level.time=300;be.feedbackFailed(level,pos,new IllegalStateException("next"));ok(log.warnings==2,"feedback warning resumes after the interval");
        level.time=50;be.feedbackFailed(level,pos,new IllegalStateException("clock rollback"));ok(log.warnings==3,"clock rollback does not permanently silence feedback diagnostics");
    }

    private static void movingIdentity(){
        reset();var level=new ServerLevel();var local=new BlockPos(4,0,7);var mount=moving(level,local,new Vec3(30,64,40));var root=(LineChargeLauncherBlockEntity)mount.blockEntity();var device=new LineChargeContraptionDevice();var p=player(level,2);
        ok(device.interactionRoot(state(Direction.EAST,LineChargePart.FRONT,false),local.relative(Direction.EAST)).equals(local),"FRONT routes to exact BACK local address");
        ok(BAY.newBlockEntity(local.relative(Direction.EAST),state(Direction.EAST,LineChargePart.FRONT,false))==null,"FRONT never creates a second BE");
        int writes=level.writes;ok(ContraptionWeapons.call(mount,()->device.interact(mount,p,InteractionHand.MAIN_HAND,Direction.UP)),"captured manual native reload accepted");ok(p.held.getCount()==1,"captured manual reload consumes real item");ok(level.writes==writes,"captured use does not write original world blocks");
        ok(ContraptionWeapons.call(mount,()->loaded(level,mount.original())&&loaded(level,mount.original().relative(Direction.EAST))),"captured FRONT and BACK share loaded state");
        var pose=ContraptionWeapons.call(mount,()->LineChargeServer.launchPose(level,mount.original(),Direction.EAST));
        var expected=mount.point(LineChargeServer.exitOf(mount.original(),Direction.EAST));near(pose.exit().x,expected.x,"captured launch exit x");near(pose.exit().y,expected.y,"captured launch exit y");near(pose.exit().z,expected.z,"captured launch exit z");near(pose.axis().x,0,"captured yaw axis x");near(pose.axis().z,1,"captured yaw axis z");ok(pose.shipId()==99,"captured host ship identity");
        ok(ContraptionWeapons.call(mount,()->LineChargeLauncherBlock.fire(level,mount.original(),null)),"captured fire admits real native task");var line=only(level);
        near(line.ox,expected.x,"native line starts at captured world exit");near(line.oz,expected.z,"native line world exit z");ok(mount.entity().getUUID().equals(line.launcherEntity)&&line.launcherLocal==local.asLong(),"persistent tether uses exact UUID/local");
        var n=LineChargeLineNbt.save(line);var copy=LineChargeLineNbt.load(n);ok(copy!=null&&line.launcherEntity.equals(copy.launcherEntity)&&copy.launcherLocal==line.launcherLocal,"NBT roundtrip preserves captured UUID/local");
        n.putInt("v",1);n.remove("launcherEntity");n.remove("launcherLocal");copy=LineChargeLineNbt.load(n);ok(copy!=null&&copy.launcherEntity==null&&copy.launcherLocal==Long.MIN_VALUE,"version 1 world save loads without guessed host");
        var other=moving(level,local,new Vec3(80,64,40));ok(ContraptionWeapons.call(other,()->LineChargeLauncherBlock.reload(level,other.original())),"second same-coordinate host loads");ok(ContraptionWeapons.call(other,()->LineChargeLauncherBlock.fire(level,other.original(),null)),"second same-coordinate host fires");
        var second=LineChargeSavedData.get(level).all().stream().filter(x->x!=line).findFirst().orElseThrow();
        LineChargeServer.launcherRemoved(level,mount.original());ok(!line.detached&&!second.detached&&line.fadeTick==0&&second.fadeTick==0,"world-coordinate removal cannot orphan either captured host");
        ContraptionWeapons.run(other,()->LineChargeServer.launcherRemoved(level,other.original()));ok(second.state==LineChargeLine.ABORTED&&line.state==LineChargeLine.DEPLOYING,"captured removal only orphans exact host UUID/local");
        LineChargeServer.tether(level,new LineChargeLevelWorld(level),line);ok(!line.detached,"stationary exact host keeps tether");
        level.entities.remove(mount.uuid);LineChargeServer.tether(level,new LineChargeLevelWorld(level),line);ok(line.detached&&line.state==LineChargeLine.DEPLOYING,"unloaded or disassembled host drops tether without guessing another bay");
        var saved=root.saveWithFullMetadata();var restored=new LineChargeLauncherBlockEntity(local,root.getBlockState());restored.load(saved);ok(restored.fireTick()==100&&!restored.mayReload(160)&&restored.mayReload(161),"captured native launch clock survives BE save/load");
        var destroyed=moving(level,new BlockPos(9,0,9),new Vec3(0,64,0));ok(ContraptionWeapons.call(destroyed,()->LineChargeLauncherBlock.reload(level,destroyed.original()))&&ContraptionWeapons.call(destroyed,()->LineChargeLauncherBlock.fire(level,destroyed.original(),null)),"third host creates a native task");
        var doomed=LineChargeSavedData.get(level).all().stream().filter(x->destroyed.uuid.equals(x.launcherEntity)).findFirst().orElseThrow();destroyed.actor.contraption.blocks.remove(destroyed.local());
        LineChargeServer.tether(level,new LineChargeLevelWorld(level),doomed);ok(doomed.state==LineChargeLine.ABORTED,"removed bay in loaded exact host disarms native task");
    }

    private static void assemblyRemoval(){
        reset();var level=new ServerLevel();var pos=new BlockPos(0,64,0);place(level,pos,true);ok(LineChargeLauncherBlock.fire(level,pos,null),"world shot before capture");var line=only(level);
        BAY.onRemove(level.getBlockState(pos),level,pos,Blocks.AIR.defaultBlockState(),true);ok(line.state==LineChargeLine.DEPLOYING,"Create moving removal must not orphan original line");
        BAY.onRemove(level.getBlockState(pos),level,pos,Blocks.AIR.defaultBlockState(),false);ok(line.state==LineChargeLine.ABORTED,"actual destroyed bay retains native orphan behavior");
    }

    private static void aiReloadAndCorridor(){
        reset();var level=new ServerLevel();var pos=new BlockPos(0,64,0);var be=place(level,pos,false);ok(GroundUr77Guns.supported(be),"exact native UR77 BACK is AI-supported");
        ok(!GroundUr77Guns.service(level,0,be,null,null,Vec3.ZERO,100)&&!loaded(level,pos),"empty AI begins CD without immediate ammo");level.time=160;
        ok(!GroundUr77Guns.service(level,0,be,null,null,Vec3.ZERO,160)&&!loaded(level,pos),"AI cannot refill before 61 ticks");
        var tag=be.saveWithFullMetadata();var restored=new LineChargeLauncherBlockEntity(pos,be.getBlockState());restored.load(tag);restored.setLevel(level);level.bes.put(pos,restored);be=restored;level.time=161;
        ok(!GroundUr77Guns.service(level,0,be,null,null,Vec3.ZERO,161)&&loaded(level,pos),"saved AI cooldown completes via actual native reload and no fire receipt");
        level.time=162;ok(GroundUr77Guns.service(level,0,be,null,new Vec3(60,64.9,.5),Vec3.ZERO,162),"clear stationary FOOT corridor launches real native SavedData task");only(level);ok(!loaded(level,pos),"AI native shot consumes single loaded charge");ok(LineChargeLevelWorld.damageCalls==0,"preflight cannot inflict direct damage");ok(LineChargeLevelWorld.terrainReads<=204,"native preview bounded to hose-length terrain probes");
        level.time=163;ok(!GroundUr77Guns.service(level,0,be,null,null,Vec3.ZERO,163),"post-shot empty observation starts new CD");level.time=224;ok(!GroundUr77Guns.service(level,0,be,null,null,Vec3.ZERO,224)&&loaded(level,pos),"targetless AI refills after native CD only");
        var pose=LineChargeServer.launchPose(level,pos,Direction.EAST);ok(!GroundUr77Corridor.clear(level,pose,new Vec3(15,64.9,.5),Vec3.ZERO,224),"uncharged lead segment cannot be target");ok(!GroundUr77Corridor.clear(level,pose,new Vec3(-60,64.9,.5),Vec3.ZERO,224),"fixed bay cannot shoot behind itself");ok(!GroundUr77Corridor.clear(level,pose,new Vec3(60,64.9,.5),new Vec3(0,0,1),224),"delayed target prediction leaving corridor rejects shot");
        LineChargeLevelWorld.unknown=true;ok(!GroundUr77Corridor.clear(level,pose,new Vec3(60,64.9,.5),Vec3.ZERO,224),"unknown terrain refuses native flight preview");LineChargeLevelWorld.unknown=false;
        LineChargeLevelWorld.terrain=x->x>=35?68:64;ok(!GroundUr77Corridor.clear(level,pose,new Vec3(60,64.9,.5),Vec3.ZERO,224),"native two-meter rise cutoff before target rejects shot");LineChargeLevelWorld.terrain=x->64;
        var friend=new SiegeSoldier(level);friend.setPos(100,64,.5);level.friends.add(friend);ok(!GroundUr77Corridor.clear(level,pose,new Vec3(60,64.9,.5),Vec3.ZERO,224),"ally beyond target but inside full blast corridor vetoes shot");level.friends.clear();
        LineChargeLevelWorld.hulls.add(new LineChargeTarget(LineChargeTarget.SHIP,UUID.randomUUID(),88,100,64,.5,2,98,63,-2,102,68,2,null));ok(!GroundUr77Corridor.clear(level,pose,new Vec3(60,64.9,.5),Vec3.ZERO,224),"other ship in full charged corridor vetoes FOOT shot");LineChargeLevelWorld.hulls.clear();
        ok(GroundUr77Corridor.clear(level,pose,new Vec3(60,64.9,.5),Vec3.ZERO,224),"known empty native terrain corridor passes");ok(LineChargeLevelWorld.damageCalls==0,"all previews stay strictly before native blast phase");
    }

    public static void main(String[] args){String only=args.length==0?"all":args[0];switch(only){case "world"->worldAdmission();case "fault"->acceptedFault();case "moving"->movingIdentity();case "assembly"->assemblyRemoval();case "ai"->aiReloadAndCorridor();case "all"->{worldAdmission();acceptedFault();movingIdentity();assemblyRemoval();aiReloadAndCorridor();}default->throw new IllegalArgumentException(only);}System.out.println("UR77 production adapter PASS assertions="+assertions);}
}
