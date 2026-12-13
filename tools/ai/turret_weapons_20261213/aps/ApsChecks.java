package com.yourname.radaraddon.bread.hardkill;

import com.yourname.radaraddon.contraption.weapon.*;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.combat.IncomingMunitionFilter;
import com.yourname.radaraddon.turret.TurretFrames;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.energy.IEnergyStorage;

/** Assertions execute the actual APS implementation; fake engine/bridge observables are explicitly separate. */
public final class ApsChecks {
    static int checks, scenarios;
    static final BreadApsContraptionDevice DEVICE = new BreadApsContraptionDevice();
    static void check(boolean ok,String why){checks++;if(!ok)throw new AssertionError(why);}
    static void eq(double a,double b,String why){check(Math.abs(a-b)<1e-7,why+" expected="+b+" actual="+a);}
    static void point(Vec3 a,Vec3 b,String why){check(a!=null,why+" non-null");eq(a.x,b.x,why+" x");eq(a.y,b.y,why+" y");eq(a.z,b.z,why+" z");}
    static void scenario(String name,Runnable run){reset();run.run();scenarios++;System.out.println("PASS "+name);}
    static void reset(){com.yourname.radaraddon.ai.ground.secondary.GroundTankAps.stopped(null);ContraptionWeapons.bound.clear();ContraptionWeapons.dirty.clear();ContraptionWeapons.scope=null;ContraptionWeapons.stateWrites=0;ContraptionWeapons.membersCalls=0;BreadApsThreats.list.clear();BreadApsThreats.scanned=BreadApsThreats.clips=BreadApsThreats.kills=0;VsPhysics.ship=null;VsPhysics.shipLoaded=true;VsPhysics.offset=Vec3.ZERO;TurretFrames.offset=Vec3.ZERO;BreadApsShipPower.onStopped(null);}
    static final class Rig {
        final ServerLevel level=new ServerLevel();
        final BreadApsLauncherBlock launcher=new BreadApsLauncherBlock(BreadApsColor.GREEN,4,BreadApsKind.ROTATING);
        final BlockPos local=new BlockPos(2,1,3), anchor=new BlockPos(100,40,100);
        final BreadApsBlockEntity be=new BreadApsBlockEntity(launcher.type,local,launcher.defaultBlockState());
        final BreadApsBaseBlock base=new BreadApsBaseBlock(BreadApsColor.GREEN);
        final BreadApsBlockEntity baseBe=new BreadApsBlockEntity(new BlockEntityType<>(),local.below(),base.defaultBlockState());
        final WeaponMount mount;
        Rig(){WeaponMount root=new WeaponMount(level,anchor,local,new Vec3(1000,80,2000));root.put(local,be);root.put(local.below(),baseBe);mount=ContraptionWeapons.byBE(be);avoidStandby();}
        void avoidStandby(){while(BreadApsPower.standbyTick(level.time,mount.original().asLong()))level.time++;}
        void ready(int rounds,int energy){be.addRounds(rounds);be.setEnergy(energy);ContraptionWeapons.run(mount,()->ContraptionWeapons.setState(level,mount.original(),mount.state().setValue(BreadApsLauncherBlock.POWERED,true),3));level.writes=level.reads=level.dirty=level.updates=0;}
        Vec3 origin(){return mount.point(Vec3.atCenterOf(mount.original()));}
        Entity incoming(double distance){Entity e=new Entity();e.p=origin().add(distance,0,0);e.v=new Vec3(-1,0,0);BreadApsThreats.list.add(e);return e;}
        void addBattery(BlockPos local,Energy e){BlockEntity b=new BlockEntity(new BlockEntityType<>(),local,new Block().defaultBlockState());b.testEnergy=e;mount.put(local,b);}
    }
    static final class Energy implements IEnergyStorage {
        int stored,transactions;final int cap,limit;
        Energy(int stored,int cap){this(stored,cap,Integer.MAX_VALUE);}
        Energy(int stored,int cap,int limit){this.stored=stored;this.cap=cap;this.limit=limit;}
        public int extractEnergy(int n,boolean sim){int got=Math.max(0,Math.min(Math.min(n,stored),limit));if(!sim){transactions++;stored-=got;}return got;}
        public int receiveEnergy(int n,boolean sim){return 0;}public int getEnergyStored(){return stored;}public int getMaxEnergyStored(){return cap;}public boolean canExtract(){return true;}public boolean canReceive(){return false;}
    }
    public static void main(String[] args){
        scenario("vehicle scope and exact moving interaction",()->{
            Rig r=new Rig();Player p=new Player();p.held=new ItemStack(MianbaosModernwarfareModItems.AP_SAMMO.get(),7);
            check(DEVICE.supports(r.mount.state()),"launcher supported");check(DEVICE.supports(r.base.defaultBlockState()),"base supported");check(!DEVICE.supports(new Block().defaultBlockState()),"other block not claimed");
            check(!DEVICE.permitsMissingNbt(r.mount.state()),"launcher never invents missing inventory");check(DEVICE.permitsMissingNbt(r.base.defaultBlockState()),"legacy empty base may recover");
            check(DEVICE.interact(r.mount,p,InteractionHand.MAIN_HAND,Direction.EAST),"actual use consumes moving ammo click");
            check(r.be.rounds()==4&&p.held.getCount()==3,"load exactly capacity, conserve held ammunition");check(r.mount.state().getValue(r.launcher.roundsProperty())==4,"captured appearance count updated");
            check(r.level.reads==0&&r.level.writes==0&&r.level.dirty==0,"moving inventory touches no world block/chunk at local/original address");
            check(!DEVICE.interact(r.mount,p,InteractionHand.OFF_HAND,Direction.UP),"offhand passed through");
            r.be.setEnergy(8000);p.held=ItemStack.EMPTY;p.sneak=true;check(DEVICE.interact(r.mount,p,InteractionHand.MAIN_HAND,Direction.UP),"moving switch click");check(r.mount.state().getValue(BreadApsLauncherBlock.POWERED),"valid captured base permits on");
            point(r.level.sounds.get(r.level.sounds.size()-1),r.origin(),"switch sound follows moved launcher");
            p.sneak=false;int before=p.messages.size();DEVICE.interact(r.mount,p,InteractionHand.MAIN_HAND,Direction.UP);check(p.messages.size()==before+1,"status from moving BE");
            before=p.messages.size();DEVICE.interact(ContraptionWeapons.byBE(r.baseBe),p,InteractionHand.MAIN_HAND,Direction.UP);check(p.messages.size()==before+1,"base status reads captured launcher above");
            p.held=new ItemStack(MianbaosModernwarfareModItems.AP_SAMMO.get(),1);DEVICE.interact(r.mount,p,InteractionHand.MAIN_HAND,Direction.UP);check(p.held.getCount()==1&&r.be.rounds()==4,"on-state rejects reload without consuming");
        });
        scenario("captured base authority and unconditional switch off",()->{
            Rig r=new Rig();r.be.addRounds(1);r.be.setEnergy(5000);Player p=new Player();p.sneak=true;
            r.mount.states.remove(r.mount.original().below());r.level.states.put(r.mount.original().below(),r.base.defaultBlockState());
            DEVICE.interact(r.mount,p,InteractionHand.MAIN_HAND,Direction.UP);check(!r.mount.state().getValue(BreadApsLauncherBlock.POWERED),"world decoy base cannot satisfy missing captured base");
            r.mount.states.put(r.mount.original().below(),new BreadApsBaseBlock(BreadApsColor.SAND).defaultBlockState());DEVICE.interact(r.mount,p,InteractionHand.MAIN_HAND,Direction.UP);check(!r.mount.state().getValue(BreadApsLauncherBlock.POWERED),"wrong colour captured base rejected");
            r.mount.states.put(r.mount.original().below(),r.base.defaultBlockState());DEVICE.interact(r.mount,p,InteractionHand.MAIN_HAND,Direction.UP);check(r.mount.state().getValue(BreadApsLauncherBlock.POWERED),"matching captured base accepted");
            r.mount.states.remove(r.mount.original().below());r.be.setEnergy(0);DEVICE.interact(r.mount,p,InteractionHand.MAIN_HAND,Direction.UP);check(!r.mount.state().getValue(BreadApsLauncherBlock.POWERED),"off always works without base or energy");check(r.level.writes==0,"toggle never writes world");
        });
        scenario("moving frame, inverse bearing and existing stationary frames",()->{
            Rig r=new Rig();ContraptionWeapons.run(r.mount,()->{
                point(BreadApsFrame.worldPoint(r.level,r.mount.original(),Vec3.atCenterOf(r.mount.original())),new Vec3(996.5,81.5,2002.5),"moving origin");
                point(BreadApsFrame.worldDir(r.level,r.mount.original(),new Vec3(0,0,-1)),new Vec3(1,0,0),"moving forward");
                point(BreadApsFrame.toBuilt(r.level,r.mount.original(),new Vec3(1,0,0)),new Vec3(0,0,-1),"inverse world direction");
                eq(BreadApsEngage.bearing(r.level,r.mount.original(),Direction.NORTH,r.origin().add(10,0,0)),0,"head bearing is in the captured frame");
            });
            VsPhysics.ship=new Object();VsPhysics.offset=new Vec3(100,0,0);TurretFrames.offset=new Vec3(0,5,0);
            point(BreadApsFrame.worldPoint(r.level,r.mount.original(),new Vec3(1,2,3)),new Vec3(101,7,3),"stationary turret then VS behaviour preserved");
        });
        scenario("real APS tick intercepts at the moved point and conserves resources",()->{
            Rig r=new Rig();r.ready(1,10000);Entity e=r.incoming(8);DEVICE.tick(r.mount);
            check(e.removed&&BreadApsThreats.kills==1,"actual scan/filter/alignment/fire kills incoming target");check(r.be.rounds()==0&&r.be.energy()==8000,"exactly one round and 2000 FE spent");check(r.be.cooldown()==10,"existing cooldown set");
            check(!r.mount.state().getValue(BreadApsLauncherBlock.POWERED),"last shot switches off captured state");check(r.mount.state().getValue(r.launcher.roundsProperty())==0,"zero rounds appearance committed");
            check(r.level.writes==0&&r.level.dirty==0&&r.level.updates==0,"no world-local state or update writes");check(r.level.clips==1,"one clip");point(r.level.lastClip,r.origin().add(1,0,0),"clip starts at actual muzzle neighbourhood");
            point(r.level.sounds.get(0),r.origin(),"fire sound transformed once");point(r.level.sounds.get(1),e.position(),"intercept sound remains target world point");point(r.level.sounds.get(2),e.position(),"far intercept sound remains world point");
            check(ContraptionWeapons.dirty.contains(r.be),"captured NBT marked dirty");CompoundTag tag=r.be.saveWithFullMetadata();check(tag.getInt("aps_fe")==8000&&tag.getInt("aps_cd")==10,"actual NBT preserves FE and cooldown");
            BreadApsBlockEntity restored=new BreadApsBlockEntity(r.launcher.type,r.local,r.mount.state());restored.load(tag);check(restored.rounds()==0&&restored.energy()==8000&&restored.cooldown()==10,"actual BE NBT round trip does not refill");
        });
        scenario("friendly and blocked threats do not consume ammo",()->{
            Rig r=new Rig();r.mount.ship=new Object();r.ready(4,10000);Entity e=r.incoming(8);e.friendly=true;DEVICE.tick(r.mount);check(!e.removed&&r.be.rounds()==4&&r.level.clips==0,"friendly target left alone");check(IncomingMunitionFilter.lastOwn==7,"parent ship ID reaches existing IFF filter");
            e.friendly=false;r.level.blocked=true;DEVICE.tick(r.mount);check(!e.removed&&r.be.rounds()==4&&r.level.clips==1,"occlusion leaves target and ammunition");
        });
        scenario("cooldown, scan budget and off-state work",()->{
            Rig r=new Rig();r.ready(4,10000);r.be.setCooldown(5);r.incoming(8);DEVICE.tick(r.mount);check(r.be.cooldown()==4&&r.be.rounds()==4,"cooldown counts once, no early fire");
            BreadApsThreats.list.clear();for(int i=0;i<50;i++){Entity e=new Entity();e.p=r.origin().add(100+i,0,0);e.v=new Vec3(-1,0,0);BreadApsThreats.list.add(e);}BreadApsThreats.scanned=0;int clips=r.level.clips;DEVICE.tick(r.mount);check(BreadApsThreats.scanned==32&&r.level.clips==clips,"existing 32 cap, no unnecessary clip");
            ContraptionWeapons.run(r.mount,()->ContraptionWeapons.setState(r.level,r.mount.original(),r.mount.state().setValue(BreadApsLauncherBlock.POWERED,false),3));int cd=r.be.cooldown(),fe=r.be.energy(),scan=BreadApsThreats.scanned;DEVICE.tick(r.mount);check(r.be.cooldown()==cd&&r.be.energy()==fe&&BreadApsThreats.scanned==scan,"off-state ticker does no work as before");
        });
        scenario("moving energy neighbours and captured batteries share one budget",()->{
            Rig r=new Rig();Energy neighbour=new Energy(1000,1000),far=new Energy(10000,20000);r.addBattery(r.local.relative(Direction.EAST),neighbour);r.addBattery(new BlockPos(8,2,9),far);
            ContraptionWeapons.run(r.mount,()->BreadApsShipPower.refill(r.level,r.mount.original(),r.be));check(r.be.energy()==4000&&neighbour.stored==0&&far.stored==7000,"exact bounded 4000 FE transfer from nearby then same structure");
            check(neighbour.transactions==1&&far.transactions==1,"each source extracted once");check(r.level.reads==0&&r.level.writes==0&&r.level.dirty==0,"captured supply never probes local-world blocks");
            check(ContraptionWeapons.dirty.size()>=3,"both captured batteries and APS persisted");
            var capability=r.baseBe.getCapability(ForgeCapabilities.ENERGY,Direction.DOWN).orElse(null);check(capability!=null&&capability.getEnergyStored()==4000,"captured base forwards FE to exact launcher above");
            r.be.setEnergy(BreadApsPower.CAPACITY);int calls=ContraptionWeapons.membersCalls;ContraptionWeapons.run(r.mount,()->BreadApsShipPower.refill(r.level,r.mount.original(),r.be));check(ContraptionWeapons.membersCalls==calls,"full battery short circuits structure scan");
        });
        scenario("parent ship supply, source limit and room limit",()->{
            Rig r=new Rig();r.mount.ship=new Object();Energy mother=new Energy(20000,40000);BlockEntity b=new BlockEntity(new BlockEntityType<>(),new BlockPos(30000000,50,30000000),new Block().defaultBlockState());b.testEnergy=mother;r.level.bes.put(b.getBlockPos(),b);
            ContraptionWeapons.run(r.mount,()->BreadApsShipPower.refill(r.level,r.mount.original(),r.be));check(r.be.energy()==4000&&mother.stored==16000,"real parent ship supplies moving launcher");
            r.be.setEnergy(39500);ContraptionWeapons.run(r.mount,()->BreadApsShipPower.refill(r.level,r.mount.original(),r.be));check(r.be.energy()==40000&&mother.stored==15500,"never overdraw room");
            reset();Rig many=new Rig();java.util.List<Energy> list=new java.util.ArrayList<>();for(int i=0;i<12;i++){Energy e=new Energy(10000,20000,100);list.add(e);many.addBattery(new BlockPos(10+i,0,10),e);}ContraptionWeapons.run(many.mount,()->BreadApsShipPower.refill(many.level,many.mount.original(),many.be));check(many.be.energy()==800&&list.stream().mapToInt(e->e.transactions).sum()==8,"at most eight energy providers per draw");
        });
        scenario("standby power loss shuts down only captured state",()->{
            Rig r=new Rig();r.ready(2,399);while(!BreadApsPower.standbyTick(r.level.time,r.mount.original().asLong()))r.level.time++;DEVICE.tick(r.mount);
            check(!r.mount.state().getValue(BreadApsLauncherBlock.POWERED),"insufficient standby energy shuts off");check(r.be.rounds()==2&&r.be.energy()==399,"failed standby does not spend ammunition or negative energy");check(r.level.writes==0,"standby shutdown never touches the world local cell");
        });
        scenario("initial NBT and moving client target interpolation",()->{
            Rig r=new Rig();r.be.addRounds(2);r.be.setEnergy(8000);r.be.aimAt(60);r.be.turnHead();eq(r.be.headYaw(),30,"head initial step");CompoundTag saved=r.be.saveWithFullMetadata();
            Level client=new Level();client.client=true;BreadApsBlockEntity cb=new BreadApsBlockEntity(r.launcher.type,r.local,r.mount.state().setValue(BreadApsLauncherBlock.POWERED,true));cb.load(saved);eq(cb.headYaw(),30,"initial head NBT restored before binding");
            WeaponMount cm=new WeaponMount(client,r.anchor,r.local,new Vec3(0,0,0));cm.put(r.local,cb);CompoundTag update=saved.copy();update.putFloat("aps_yaw",-100);update.putFloat("aps_yaw_t",60);cb.load(update);eq(cb.headYaw(),30,"subsequent captured NBT does not snap interpolated head");
            DEVICE.tick(ContraptionWeapons.byBE(cb));eq(cb.headYaw(),60,"client tick approaches synchronized target");check(client.writes==0&&client.dirty==0,"client applies no world-local mutations");
            cb.setBlockState(cb.getBlockState().setValue(BreadApsLauncherBlock.POWERED,false));update.putFloat("aps_yaw",0);update.putFloat("aps_yaw_t",0);cb.load(update);eq(cb.headYaw(),0,"power-off snapshot parks head even though client ticker stops");
        });
        scenario("stationary block use remains authoritative",()->{
            ServerLevel level=new ServerLevel();BreadApsLauncherBlock launcher=new BreadApsLauncherBlock(BreadApsColor.SAND,2,BreadApsKind.ROTATING);BlockPos pos=new BlockPos(4,6,8);BreadApsBlockEntity be=new BreadApsBlockEntity(launcher.type,pos,launcher.defaultBlockState());be.setLevel(level);level.bes.put(pos,be);level.states.put(pos,be.getBlockState());level.states.put(pos.below(),new BreadApsBaseBlock(BreadApsColor.SAND).defaultBlockState());Player player=new Player();player.held=new ItemStack(MianbaosModernwarfareModItems.AP_SAMMO.get(),2);
            launcher.use(level.getBlockState(pos),level,pos,player,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(pos),Direction.UP,pos,false));check(be.rounds()==2&&player.held.isEmpty(),"world load remains exact");be.setEnergy(4000);player.sneak=true;launcher.use(level.getBlockState(pos),level,pos,player,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(pos),Direction.UP,pos,false));check(level.getBlockState(pos).getValue(BreadApsLauncherBlock.POWERED),"world toggle remains active");check(level.writes>0&&level.dirty>0,"ordinary BE still uses ordinary world lifecycle");
        });
        scenario("whitelist exclusions and immutable consumption constants",()->{
            check(BreadApsEligibility.eligible("rocket",(tag,id)->tag.equals(BreadApsEligibility.TARGETS)),"target-only type accepted");check(!BreadApsEligibility.eligible("shell",(tag,id)->false),"unlisted shell excluded");check(!BreadApsEligibility.eligible("bomb",(tag,id)->true),"excluded-tag type rejected");
            check(BreadApsPower.CAPACITY==40000&&BreadApsPower.START_MIN==2400&&BreadApsPower.STANDBY_COST==400&&BreadApsPower.SHOT_COST==2000,"energy constants unchanged");check(BreadApsEngage.MAX_SCAN==32&&BreadApsEngage.COOLDOWN==10,"scan/cooldown unchanged");
        });
        AiApsChecks.run();
        System.out.println("ApsChecks scenarios="+scenarios+" assertions="+checks+" failures=0");
    }
}
