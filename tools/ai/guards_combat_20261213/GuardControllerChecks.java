package com.yourname.radaraddon.ai.ground.core;

import com.yourname.radaraddon.ai.ground.guards.*;
import com.yourname.radaraddon.ai.ground.ifv.*;
import com.yourname.radaraddon.ai.ground.secondary.GroundGuardDevices;
import com.yourname.radaraddon.ai.ground.body.GroundTankSpawner;
import com.yourname.radaraddon.arena.TaovAiBridge;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;

/** No reimplementation of the state machine: calls the production core tick, load/save, cleanup and controller. */
public final class GuardControllerChecks {
    static int assertions,scenarios;
    static void check(boolean b,String why){assertions++;if(!b)throw new AssertionError(why);}
    static ServerLevel reset(){
        GroundGuardCombat.clearAll();GroundIfvTargets.feed.clear();GroundIfvTargets.valid=true;GroundIfvTargets.friendly=false;
        NativeGunBoundary.found=true;NativeGunBoundary.manual=false;NativeGunBoundary.solved=true;NativeGunBoundary.ready=true;NativeGunBoundary.lane=true;NativeGunBoundary.unsolvable="";
        NativeGunBoundary.fires=0;NativeGunBoundary.aims=0;NativeGunBoundary.idles=0;NativeGunBoundary.releases=0;NativeGunBoundary.finds=0;NativeGunBoundary.lastTarget=null;
        GroundGuardDevices.defenses=0;GroundGuardDevices.attacks=0;GroundGuardDevices.authorized=0;GroundGuardDevices.releases=0;GroundGuardDevices.lastTarget=null;
        GroundTankSpawner.building=false;TaovAiBridge.inPool=false;scenarios++;return new ServerLevel();
    }
    static GroundCoreBlockEntity core(ServerLevel l,String model,int x){var c=new GroundCoreBlockEntity(new BlockPos(x,0,0),new BlockState());c.level=l;var t=new CompoundTag();t.putString("DriveModel",model);c.load(t);l.blocks.put(c.getBlockPos(),c);return c;}
    static GroundIfvTarget target(String key,double z){return new GroundIfvTarget(key,null,0,null,"","",new Vec3(0,2,z),Vec3.ZERO,.5);}
    static void tick(ServerLevel l,GroundCoreBlockEntity c,long time){l.time=time;c.serverTick();}
    static void run(ServerLevel l,GroundCoreBlockEntity c,long from,long through){for(long t=from;t<=through;t++)tick(l,c,t);}
    static GroundCoreBlockEntity armed(ServerLevel l,String model){var c=core(l,model,0);GroundIfvTargets.feed.add(target("player:enemy",50));run(l,c,0,40);return c;}
    public static void main(String[] args){
        {
            var l=reset();var c=core(l,"n90m",0);
            c.getPersistentData().values.put("SupportOwner",java.util.UUID.randomUUID());
            var hull=new GroundIfvTarget("campaignTank:1",null,1,null,"","",new Vec3(0,2,30),Vec3.ZERO,2);
            var uuid=java.util.UUID.randomUUID();
            var npc=new GroundIfvTarget("infantry:"+uuid,null,0,uuid,"","",new Vec3(0,2,42),Vec3.ZERO,.5);
            GroundIfvTargets.feed.add(hull);GroundIfvTargets.feed.add(npc);run(l,c,0,24);
            check(hull.key().equals(NativeGunBoundary.lastTarget),"primary retains vehicle");
            check(npc.key().equals(GroundGuardDevices.lastTarget)&&GroundGuardDevices.authorized>0,"independent infantry contact");
            int seen=GroundGuardDevices.authorized;
            l.visible=false;tick(l,c,25);check(GroundGuardDevices.authorized==seen,"no contact through wall");
            l.visible=true;run(l,c,26,32);check(GroundGuardDevices.authorized>seen,"reacquire on sight");
            c.getPersistentData().putBoolean("SupportCease",true);tick(l,c,33);
            check(GroundGuardDevices.lastTarget==null,"cease clears both");
            c.getPersistentData().putBoolean("SupportCease",false);GroundIfvTargets.feed.remove(npc);tick(l,c,34);
            check(!npc.key().equals(GroundGuardDevices.lastTarget),"lost identity not reused");
        }
        {
            var l=reset();var c=core(l,"t72",0);tick(l,c,0);check(GroundGuardCombat.model(l,42).isEmpty(),"unchanged model never binds new controller");
            c=core(l,"n90m",0);GroundIfvTargets.feed.add(target("player:enemy",50));run(l,c,0,19);
            check(GroundGuardDevices.defenses==20,"APS maintenance during20tick warmup");check(NativeGunBoundary.fires==0&&NativeGunBoundary.finds==0,"warmup prohibits native gun takeover");
            run(l,c,20,29);check(NativeGunBoundary.fires==0,"continuous10tick acquisition");run(l,c,30,35);
            check(NativeGunBoundary.fires>0,"native main gun eventually fires through true controller");
            check(NativeGunBoundary.lastTarget.equals(GroundGuardDevices.lastTarget),"main and mounted secondaries share target");int fired=NativeGunBoundary.fires;tick(l,c,35);check(NativeGunBoundary.fires==fired,"duplicate core callback same tick cannot duplicate fire");
        }
        {
            var l=reset();var c=armed(l,"z90m");int fired=NativeGunBoundary.fires;
            l.visible=false;run(l,c,41,45);check(NativeGunBoundary.fires==fired,"LOS loss stops shots immediately");check(GroundGuardCombat.status(l,42).contains("无"),"occluded target is released");
            l.visible=true;GroundIfvTargets.friendly=true;run(l,c,46,65);check(NativeGunBoundary.fires==fired,"live friendly path veto after reacquisition");
            GroundIfvTargets.friendly=false;NativeGunBoundary.lane=false;run(l,c,66,70);check(NativeGunBoundary.fires==fired,"invalid curved path cannot fire");
            NativeGunBoundary.lane=true;GroundIfvTargets.valid=false;tick(l,c,71);check(NativeGunBoundary.fires==fired,"stale ownership prevents shot");
        }
        {
            var l=reset();var c=armed(l,"n90m");int fired=NativeGunBoundary.fires,aux=GroundGuardDevices.authorized,aps=GroundGuardDevices.defenses;
            NativeGunBoundary.manual=true;run(l,c,41,45);check(NativeGunBoundary.fires==fired&&GroundGuardDevices.authorized==aux,"manual main gun yields all attack writes");check(GroundGuardDevices.defenses==aps+5,"manual aim retains APS");
            NativeGunBoundary.manual=false;check(GroundGuardCombat.setAttackEnabled(l,42,false),"supported attack-off command");var saved=c.saveWithoutMetadata();
            run(l,c,46,50);check(NativeGunBoundary.fires==fired&&GroundGuardDevices.authorized==aux,"attack-off stops both guns");check(GroundGuardDevices.defenses==aps+10,"attack-off keeps APS");
            c.load(saved);run(l,c,51,80);check(NativeGunBoundary.fires==fired,"attack-off survives core load");
            check(GroundGuardCombat.setAttackEnabled(l,42,true),"attack-on allowed");run(l,c,81,96);check(NativeGunBoundary.fires>fired,"explicit resume reacquires and fires");
        }
        {
            var l=reset();var c=armed(l,"n90m");GroundGuardCombat.buildFinished(l,42,c.getBlockPos(),false);var saved=c.saveWithoutMetadata();check(saved.getBoolean("GuardCombatBlocked"),"failed build latch persisted");
            GroundGuardCombat.forget(42);c.load(saved);run(l,c,41,75);check(GroundGuardCombat.model(l,42).isEmpty(),"restart/pool cleanup cannot bypass persisted failed latch");
            GroundGuardCombat.buildFinished(l,42,c.getBlockPos(),true);run(l,c,76,116);check(GroundGuardCombat.model(l,42).equals("n90m"),"successful explicit rebuild clears failure latch");
        }
        {
            var l=reset();var c=armed(l,"z90m");var duplicate=core(l,"n90m",1);tick(l,c,41);tick(l,duplicate,41);check(GroundGuardCombat.model(l,42).equals("z90m"),"live first core owns hull against duplicate core");
            c.setRemoved();l.blocks.remove(c.getBlockPos());run(l,duplicate,42,64);check(GroundGuardCombat.model(l,42).equals("n90m"),"removed primary core can transfer ownership");
            int released=GroundGuardDevices.releases;l.time=68;GroundGuardCombat.tick(new TickEvent.ServerTickEvent(TickEvent.Phase.END));check(GroundGuardCombat.model(l,42).isEmpty()&&GroundGuardDevices.releases>released,"missed heartbeat releases native controls");
        }
        {
            var l=reset();var c=armed(l,"n90m");GroundGuardCombat.capApsRemaining(l,42,0);check(GroundGuardCombat.apsRemaining(l,42)==0,"command facade observes core aggregate");
            TaovAiBridge.inPool=true;tick(l,c,41);check(GroundGuardCombat.model(l,42).isEmpty(),"pooled hull has no gun owner");GroundGuardCombat.forget(42);TaovAiBridge.inPool=false;
            var fresh=core(l,"z90m",0);tick(l,fresh,42);check(GroundGuardCombat.apsRemaining(l,42)==4,"new physical core on reused pool id gets own identity budget");check(GroundGuardCombat.status(l,42).contains("主武器已发 0"),"pool id does not inherit previous shot state");
            l.time=43;GroundGuardCombat.unloaded(new LevelEvent.Unload(l));check(GroundGuardCombat.apsRemaining(l,42)==-1,"world unload drops owned state");
        }
        {
            var l=reset();var c=core(l,"z90m",0);var unreachable=target("player:too-close",3);var reachable=target("soldier:enemy-player-team",50);
            GroundIfvTargets.feed.add(unreachable);GroundIfvTargets.feed.add(reachable);NativeGunBoundary.unsolvable=unreachable.key();run(l,c,0,65);
            check(NativeGunBoundary.fires>0,"unsolvable nearest target does not starve reachable target");check(NativeGunBoundary.lastTarget.equals(reachable.key()),"rejected target holds40tick cooldown while next target acquired");
            GroundTankSpawner.building=true;int fired=NativeGunBoundary.fires;run(l,c,66,70);check(NativeGunBoundary.fires==fired,"ongoing rebuild stops firing");
        }
        {
            var l=reset();var c=armed(l,"z90m");int fired=NativeGunBoundary.fires;tick(l,c,10);run(l,c,11,29);check(NativeGunBoundary.fires==fired,"clock rollback resets controller warmup");
            c.onChunkUnloaded();check(GroundGuardCombat.model(l,42).isEmpty(),"core chunk unload cleanup");var f=reset();var d=core(f,"n90m",0);f.live=false;tick(f,d,0);check(GroundGuardCombat.model(f,42).isEmpty(),"fake/nonlive level ignored");
            f.live=true;f.server.sameThread=false;tick(f,d,1);check(GroundGuardCombat.model(f,42).isEmpty(),"offthread controller entry rejected");
        }
        GroundGuardCombat.clearAll();System.out.println("PASS production guard controller/core: "+scenarios+" scenarios / "+assertions+" assertions; native weapons/engine/feed are explicit boundaries");
    }
}
