package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.WeaponFlightChunkSupport;
import com.yourname.radaraddon.network.*;
import com.yourname.radaraddon.radionet.*;
import com.yourname.radaraddon.shipyard.ChequeCurrency;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.server.ServerLifecycleHooks;
import rbasamoyai.createbigcannons.munitions.big_cannon.FuzedBigCannonProjectile;

import java.lang.reflect.Field;
import java.util.*;

/** Behavioral inputs are specified independently of the production implementation. */
public final class MotorBehaviorChecks {
    static int assertions, scenarios, failures;
    static final ResourceKey<Level> NETHER=ResourceKey.create(null,new ResourceLocation("minecraft:the_nether"));
    static final Vec3 AIM=new Vec3(160,64,0);
    static void check(boolean ok,String message){assertions++;if(!ok)throw new AssertionError(message);}
    static void eq(Object expected,Object actual,String why){check(Objects.equals(expected,actual),why+": expected="+expected+" actual="+actual);}
    static void close(double expected,double actual,String why){check(Math.abs(expected-actual)<1e-9,why+": expected="+expected+" actual="+actual);}
    static void scenario(String name,Runnable test){scenarios++;try{test.run();System.out.println("PASS "+name);}catch(Throwable failure){failures++;System.out.println("FAIL "+name+": "+failure);failure.printStackTrace(System.out);}}
    static void reset(){
        SiegeInfantry.squads.clear();SiegeInfantry.members.clear();SiegeInfantry.sightings=0;SiegeInfantry.visits=0;
        ForgeRegistries.ENTITY_TYPES.values.clear();ForgeRegistries.ITEMS.values.clear();
        ForgeRegistries.ENTITY_TYPES.values.put(new ResourceLocation("createbigcannons:he_shell"),new EntityType<>(FuzedBigCannonProjectile::new));
        ForgeRegistries.ITEMS.values.put(new ResourceLocation("createbigcannons:impact_fuze"),new Item());
        WeaponFlightChunkSupport.pulses=0;BreadMissileVsSafety.fail=false;ChequeCurrency.charges=0;ChequeCurrency.refunds=0;
        RadarAddonNetwork.sent=0;MiluStrikeVolleyAudio.played=0;RadioServerConfig.grief=true;
        try{Field jobs=MiluStrikeOps.class.getDeclaredField("JOBS");jobs.setAccessible(true);((Map<?,?>)jobs.get(null)).clear();}catch(ReflectiveOperationException ex){throw new AssertionError(ex);}
    }
    static final class Env {
        final MinecraftServer server=new MinecraftServer();
        final ServerLevel world=new ServerLevel(server,Level.OVERWORLD), nether=new ServerLevel(server,NETHER);
        Env(){reset();ServerLifecycleHooks.current=server;world.onAdd=e->MotorArtillery.joined(new EntityJoinLevelEvent(e,world));nether.onAdd=e->MotorArtillery.joined(new EntityJoinLevelEvent(e,nether));}
        MotorArtilleryData data(){return MotorArtilleryData.get(server);}
        SiegeSoldier soldier(int town,int squad,boolean motor){return soldier(world,town,squad,motor);}
        SiegeSoldier soldier(ServerLevel level,int town,int squad,boolean motor){
            SoldierSquad q=SiegeInfantry.squads.computeIfAbsent(squad,id->new SoldierSquad(id,town,0,160,0));q.motorized=motor;
            SiegeSoldier s=new SiegeSoldier(level,town,squad);s.setPos(0,64,0);SiegeInfantry.members.computeIfAbsent(town,x->new LinkedHashSet<>()).add(s);return s;
        }
        boolean ask(SiegeSoldier s){return MotorArtillery.sighted((ServerLevel)s.level(),s,AIM,((ServerLevel)s.level()).time);}
        void tick(long t){world.time=nether.time=t;MotorArtillery.tick(new TickEvent.ServerTickEvent(TickEvent.Phase.END,server));}
        void both(long t){tick(t);MiluStrikeOps.onServerTick(new TickEvent.ServerTickEvent(TickEvent.Phase.END,server));}
        void end(Entity e){ServerLevel l=(ServerLevel)e.level();e.remove(Entity.RemovalReason.DISCARDED);l.entities.remove(e.getUUID());e.added=false;MotorArtillery.left(new EntityLeaveLevelEvent(e,l));}
        Entity first(){return world.accepted.get(0);}
        void five(){for(int i=0;i<5;i++)tick(600+i*8);}
    }

    static void permission(){
        Env e=new Env();SiegeSoldier normal=e.soldier(0,1,false);normal.name="摩托化 · 队长";
        check(!e.ask(normal),"name imitation cannot call");check(!e.data().busy(),"denial keeps slot free");
        SoldierSquad ordinary=SiegeInfantry.squads.get(1);check(!new SoldierSquad(99,0,0,0,0).motorized,"ordinary production squad defaults false");
        ordinary.motorized=true;SiegeInfantry.members.get(0).remove(normal);check(!e.ask(normal),"unregistered soldier cannot call");
        SiegeInfantry.members.get(0).add(normal);normal.alive=false;check(!e.ask(normal),"dead member cannot call");normal.alive=true;normal.wanted=false;check(!e.ask(normal),"ended battle cannot call");normal.wanted=true;
        normal.squadId=2;check(!e.ask(normal),"wrong squad cannot call");normal.squadId=1;
        e.world.live=false;check(!e.ask(normal),"FakeLevel refused");e.world.live=true;e.server.sameThread=false;check(!e.ask(normal),"off thread refused");e.server.sameThread=true;
        check(e.ask(normal),"registered motorized member accepted");eq(0,ChequeCurrency.charges,"AI spends no player currency");eq(0,RadarAddonNetwork.sent,"AI sends no player task state");
        check(!e.ask(e.soldier(1,2,true)),"second town denied");check(!e.ask(e.soldier(999,3,true)),"independent test squad shares slot");check(!e.ask(e.soldier(e.nether,4,4,true)),"another dimension shares slot");
    }
    static void observationHook(){
        Env e=new Env();SiegeSoldier s=e.soldier(999,1,true);ServerPlayer p=new ServerPlayer(e.world);p.setPos(160,64,0);
        SiegeGroup.INSTANCE.sighted(s,AIM,p.getUUID(),0,e.world,0);
        check(e.data().pending!=null,"actual SiegeGroup player observation starts independent test squad");eq(1,SiegeInfantry.sightings,"old town sight memory preserved");
        MotorArtillery.cancelTown(999);eq(false,e.data().busy(),"waiting cancelled");
        SiegeGroup.INSTANCE.sighted(s,AIM,null,0,e.world,0);check(e.data().pending!=null,"actual shared hook covers visible friendly NPC target with no player UUID");
        MotorArtillery.cancelTown(999);SiegeInfantry.squads.get(1).motorized=false;SiegeGroup.INSTANCE.sighted(s,AIM,p.getUUID(),0,e.world,0);check(!e.data().busy(),"ordinary observed target grants no artillery");
    }
    static void coordinates(){
        Env e=new Env();SiegeSoldier s=e.soldier(0,1,true);
        for(Vec3 p:List.of(new Vec3(Double.NaN,64,0),new Vec3(160,Double.POSITIVE_INFINITY,0),new Vec3(27_000_000,64,0),new Vec3(79,64,0),new Vec3(2501,64,0))) check(!MotorArtillery.sighted(e.world,s,p,0),"invalid / shipyard / radio-range point refused "+p);
        e.world.chunks.defaultLoaded=false;check(!e.ask(s),"unloaded aim refused");check(!e.data().busy(),"coordinate denials do not occupy slot");
    }
    static void volley(){
        Env e=new Env();SiegeSoldier s=e.soldier(0,1,true);check(e.ask(s),"call accepted");MotorArtilleryMission mission=e.data().pending;
        eq((byte)40,mission.job.ammo,"small CBC HE exact catalog ID");eq((byte)4,mission.job.kind,"cannon exact kind");eq(1,mission.job.volleysLeft,"one volley");eq(5,mission.job.roundsLeft,"five rounds");close(80,mission.job.scatterM,"80m scatter");eq(600L,mission.job.nextTick,"30 second inbound");eq(1,MiluStrikeVolleyAudio.played,"one far sound");
        for(long t=0;t<600;t++)e.tick(t);eq(0,e.world.accepted.size(),"nothing before 600 tick");
        for(long t=600;t<=632;t++)e.tick(t);eq(5,e.world.accepted.size(),"exactly five accepted shells");eq(List.of(600L,608L,616L,624L,632L),e.world.acceptedAt,"8 tick cadence");
        check(e.data().pending==null,"all launch work complete");eq(5,e.data().rounds.size(),"last launch keeps five flights");check(e.data().busy(),"last launch does not release slot");
        for(Entity shell:e.world.accepted){check(shell instanceof FuzedBigCannonProjectile,"native CBC type");check(((FuzedBigCannonProjectile)shell).fuze!=null,"impact fuze set");check(((Projectile)shell).owner==s,"AI native ownership");eq(s.stamp(),shell.getPersistentData().getLong("CampaignSource"),"campaign soldier source code");check(shell.getPersistentData().hasUUID(MotorArtilleryData.PROJECTILE_MISSION),"recovery tag");close(64,shell.getPersistentData().getDouble("target_y"),"fixed target altitude");eq(0,shell.discardCalls,"never deletes native shell");}
        for(int i=0;i<4;i++)e.end(e.world.accepted.get(i));check(e.data().busy(),"four deaths still leaves one flight");
        check(!e.ask(e.soldier(2,2,true)),"new squad cannot overlap final live shell");e.end(e.world.accepted.get(4));check(!e.data().busy(),"last terminal event releases");
        check(e.ask(e.soldier(3,3,true)),"next squad accepted after terminal");
    }
    static void failures(){
        Env e=new Env();check(e.ask(e.soldier(0,1,true)),"call");e.world.accept=false;e.tick(600);
        eq(0,e.world.accepted.size(),"rejected native insert did not spawn");eq(0,e.data().rounds.size(),"failed insert rolls back attempted UUID");eq(5,e.data().pending.job.roundsLeft,"failed insert spends no round");eq(0,WeaponFlightChunkSupport.pulses,"failed insert issues no flight pulse");
        for(long t=608;t<=900;t+=8)e.tick(t);e.tick(900);check(!e.data().busy(),"bounded launch retries free empty mission");
        Env missing=new Env();check(missing.ask(missing.soldier(0,1,true)),"missing type request accepted pending");ForgeRegistries.ENTITY_TYPES.values.clear();missing.tick(600);eq(5,missing.data().pending.job.roundsLeft,"missing type not counted as fired");missing.tick(900);check(!missing.data().busy(),"missing registry expires without fake flight");
        Env unloaded=new Env();check(unloaded.ask(unloaded.soldier(0,1,true)),"loaded at sight");unloaded.world.chunks.defaultLoaded=false;unloaded.tick(600);eq(0,unloaded.world.addCalls,"unloaded path never inserts entity");eq(5,unloaded.data().pending.job.roundsLeft,"path refusal retains round");unloaded.tick(900);check(!unloaded.data().busy(),"unloaded path deadline releases only pending");
        Env partial=new Env();check(partial.ask(partial.soldier(0,1,true)),"partial call");partial.tick(600);partial.world.accept=false;partial.tick(608);partial.tick(900);check(partial.data().pending==null,"partial retry deadline stops unfired work");eq(1,partial.data().rounds.size(),"partial timeout retains live shell");check(partial.data().busy(),"partial timeout cannot unlock");partial.end(partial.first());check(!partial.data().busy(),"partial final shell terminates");
    }
    static void exceptions(){
        Env before=new Env();check(before.ask(before.soldier(0,1,true)),"before-insert call");before.world.throwBefore=true;before.tick(600);check(before.data().pending==null,"before-insert exception stops firing");before.tick(601);before.tick(602);check(!before.data().busy(),"uninserted object cannot pin slot forever");eq(0,before.world.accepted.size(),"nothing inserted before exception");
        Env hook=new Env();check(hook.ask(hook.soldier(0,1,true)),"launch-hook call");BreadMissileVsSafety.fail=true;hook.tick(600);hook.tick(601);hook.tick(602);check(!hook.data().busy(),"launch context exception before insertion drains absent record");
        Env after=new Env();check(after.ask(after.soldier(0,1,true)),"after-insert call");after.world.throwAfter=true;after.tick(600);after.tick(601);after.tick(602);check(after.data().busy(),"after-insert exception preserves actual live shell");eq(1,after.data().rounds.size(),"actual shell tracked");after.end(after.first());check(!after.data().busy(),"actual shell terminal frees failed mission");
    }
    static void cancellation(){
        Env e=new Env();SiegeSoldier observer=e.soldier(0,1,true);check(e.ask(observer),"waiting call");MotorArtillery.cancelTown(2);check(e.data().pending!=null,"other town cannot cancel");MotorArtillery.cancelTown(0);check(!e.data().busy(),"issuing town cancels waiting work");
        check(e.ask(observer),"second call");e.tick(600);MotorArtillery.cancelTown(0);check(e.data().pending==null,"cancel after first shell stops pending");eq(1,e.data().rounds.size(),"cancel preserves first shell");e.tick(1000);eq(1,e.world.accepted.size(),"cancel stops later rounds");e.end(e.first());check(!e.data().busy(),"cancelled task fully drains");
        Env survivors=new Env();SiegeSoldier lead=survivors.soldier(1,2,true);SiegeSoldier mate=survivors.soldier(1,2,true);check(survivors.ask(lead),"leader called");lead.alive=false;survivors.tick(600);eq(1,survivors.world.accepted.size(),"surviving mate keeps squad call");check(((Projectile)survivors.first()).owner==mate,"survivor owns actual shell");mate.alive=false;survivors.tick(608);check(survivors.data().pending==null,"last member gone stops unfired rounds");check(survivors.data().busy(),"last member gone cannot erase flown shell");
    }
    static void unloadReload(){
        Env e=new Env();check(e.ask(e.soldier(0,1,true)),"call");e.tick(600);MotorArtillery.cancelTown(0);Entity shell=e.first();UUID id=shell.getUUID();
        shell.added=false;shell.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);e.world.entities.remove(id);MotorArtillery.left(new EntityLeaveLevelEvent(shell,e.world));
        for(int i=601;i<610;i++)e.tick(i);check(e.data().busy(),"unload still in progress is not terminal even if old loaded flag true");eq(0,shell.discardCalls,"unload handling never discards native shell");
        e.world.entitiesLoaded=false;e.tick(610);check(e.data().busy(),"unloaded chunk retains flight");
        Entity reload=new FuzedBigCannonProjectile(e.world);reload.setUUID(id);reload.setPos(shell.getX(),shell.getY(),shell.getZ());reload.getPersistentData().putUUID(MotorArtilleryData.PROJECTILE_MISSION,shell.getPersistentData().getUUID(MotorArtilleryData.PROJECTILE_MISSION));
        e.world.entitiesLoaded=true;reload.added=true;e.world.entities.put(id,reload);MotorArtillery.joined(new EntityJoinLevelEvent(reload,e.world));e.tick(611);eq(reload,e.data().rounds.get(id).entity,"same UUID rebinds after reload");e.tick(5000);check(e.data().busy(),"no arbitrary lifetime kills a live native shell");e.end(reload);check(!e.data().busy(),"reloaded shell completion frees slot");
    }
    static void savedLedger(){
        Env first=new Env();check(first.ask(first.soldier(0,1,true)),"call");first.tick(600);first.tick(608);CompoundTag save=first.data().save(new CompoundTag());Set<UUID> ids=new HashSet<>(first.data().rounds.keySet());
        Env restart=new Env();restart.world.storage.disk.put(MotorArtilleryData.NAME,save);restart.world.entitiesLoaded=false;MotorArtilleryData data=restart.data();
        eq(ids,data.rounds.keySet(),"saved flying UUIDs recovered");check(data.pending==null,"restart cancels unsaved soldiers' pending rounds");check(data.busy(),"restart retains launched ownership");restart.tick(10_000);check(data.busy(),"unloaded saved rounds remain occupied");
        for(MotorArtilleryRound r:new ArrayList<>(data.rounds.values())){Entity shell=new FuzedBigCannonProjectile(restart.world);shell.setUUID(r.id);shell.setPos(r.chunkX*16+1,450,r.chunkZ*16+1);shell.getPersistentData().putUUID(MotorArtilleryData.PROJECTILE_MISSION,r.mission);shell.added=true;restart.world.entities.put(r.id,shell);MotorArtillery.joined(new EntityJoinLevelEvent(shell,restart.world));restart.end(shell);}
        check(!data.busy(),"all reloaded saved shells finish");
        Env independent=new Env();check(!independent.data().busy(),"different server / save starts empty");eq(1,independent.data().save(new CompoundTag()).getInt("Schema"),"new save schema");
        CompoundTag invalid=new CompoundTag();invalid.putInt("Schema",99);check(MotorArtilleryData.load(invalid).busy(),"unknown schema fails closed");
    }
    static void recoveredAbsent(){
        Env first=new Env();check(first.ask(first.soldier(0,1,true)),"call");first.tick(600);CompoundTag saved=first.data().save(new CompoundTag());
        Env restart=new Env();restart.world.storage.disk.put(MotorArtilleryData.NAME,saved);restart.world.entitiesLoaded=false;restart.tick(0);restart.tick(100);check(restart.data().busy(),"getEntity null while unread chunk is no proof");restart.world.entitiesLoaded=true;restart.tick(101);check(restart.data().busy(),"single loaded check is not enough");restart.tick(102);check(!restart.data().busy(),"fully loaded missing entity reconciles stale saved record");
        Env recovered=new Env();Entity orphan=new FuzedBigCannonProjectile(recovered.world);orphan.setPos(100,450,0);orphan.getPersistentData().putUUID(MotorArtilleryData.PROJECTILE_MISSION,UUID.randomUUID());orphan.added=true;recovered.world.entities.put(orphan.getUUID(),orphan);MotorArtillery.joined(new EntityJoinLevelEvent(orphan,recovered.world));check(recovered.data().busy(),"projectile tag recovers ledger on load");check(!recovered.ask(recovered.soldier(0,1,true)),"tag recovery blocks overlapping request");recovered.end(orphan);check(!recovered.data().busy(),"orphan recovery terminates normally");
    }
    static void dimensionAndWorldUnload(){
        Env e=new Env();check(e.ask(e.soldier(0,1,true)),"call");e.tick(600);MotorArtillery.cancelTown(0);Entity old=e.first();old.added=false;old.remove(Entity.RemovalReason.CHANGED_DIMENSION);e.world.entities.remove(old.getUUID());MotorArtillery.left(new EntityLeaveLevelEvent(old,e.world));
        Entity next=new FuzedBigCannonProjectile(e.nether);next.setUUID(old.getUUID());next.setPos(100,450,0);next.getPersistentData().putUUID(MotorArtilleryData.PROJECTILE_MISSION,old.getPersistentData().getUUID(MotorArtilleryData.PROJECTILE_MISSION));next.added=true;e.nether.entities.put(next.getUUID(),next);MotorArtillery.joined(new EntityJoinLevelEvent(next,e.nether));e.tick(601);eq(NETHER,e.data().rounds.get(next.getUUID()).dimension,"dimension transfer rebinds global record");check(!e.ask(e.soldier(1,2,true)),"cross-dimension flight holds overworld slot");e.end(next);check(!e.data().busy(),"new-dimension terminal releases global slot");
        Env unload=new Env();check(unload.ask(unload.soldier(0,1,true)),"waiting before world unload");MotorArtillery.unload(new LevelEvent.Unload(unload.world));check(!unload.data().busy(),"world unload cancels unlaunched mission");
    }
    static void hiddenAndCancelledJoin(){
        Env origin=new Env();check(origin.ask(origin.soldier(0,1,true)),"hidden case call");origin.tick(600);CompoundTag save=origin.data().save(new CompoundTag());
        Env hidden=new Env();hidden.world.storage.disk.put(MotorArtilleryData.NAME,save);hidden.world.ticking=false;hidden.world.entitiesLoaded=true;
        for(int i=0;i<10;i++)hidden.tick(i);check(hidden.data().busy(),"loaded but HIDDEN/non-ticking section cannot prove UUID absent");
        MotorArtilleryRound r=hidden.data().rounds.values().iterator().next();Entity nativeShell=new FuzedBigCannonProjectile(hidden.world);nativeShell.setUUID(r.id);nativeShell.setPos(r.chunkX*16+1,450,r.chunkZ*16+1);nativeShell.getPersistentData().putUUID(MotorArtilleryData.PROJECTILE_MISSION,r.mission);nativeShell.added=true;hidden.world.entities.put(r.id,nativeShell);hidden.world.ticking=true;hidden.tick(10);
        check(hidden.data().rounds.get(r.id).entity==nativeShell,"becoming visible recovers live shell before absence cleanup");hidden.end(nativeShell);check(!hidden.data().busy(),"hidden then visible shell ends normally");
        Env cancelled=new Env();Entity candidate=new FuzedBigCannonProjectile(cancelled.world);candidate.setPos(100,450,0);candidate.getPersistentData().putUUID(MotorArtilleryData.PROJECTILE_MISSION,UUID.randomUUID());
        MotorArtillery.joined(new EntityJoinLevelEvent(candidate,cancelled.world));check(cancelled.data().busy(),"join hook provisionally tracks before later listener cancellation");check(!candidate.isAddedToWorld(),"later cancelled candidate was never added");cancelled.tick(0);cancelled.tick(1);check(!cancelled.data().busy(),"cancelled join candidate cannot hold slot forever");eq(0,candidate.discardCalls,"does not discard cancelled native candidate");
        Env cancelOwn=new Env();check(cancelOwn.ask(cancelOwn.soldier(0,1,true)),"own cancelled join call");cancelOwn.world.cancelAfterJoin=true;cancelOwn.tick(600);eq(0,cancelOwn.world.accepted.size(),"later join handler cancelled own insertion");eq(0,cancelOwn.data().rounds.size(),"cancelled own insertion rolls back candidate");eq(5,cancelOwn.data().pending.job.roundsLeft,"cancelled own insertion spends no round");
    }
    static void teleportRealOrder(){
        Env e=new Env();check(e.ask(e.soldier(0,1,true)),"teleport call");e.tick(600);MotorArtillery.cancelTown(0);Entity old=e.first();
        Entity replacement=new FuzedBigCannonProjectile(e.nether);replacement.setUUID(old.getUUID());replacement.setPos(600,450,0);replacement.getPersistentData().putUUID(MotorArtilleryData.PROJECTILE_MISSION,old.getPersistentData().getUUID(MotorArtilleryData.PROJECTILE_MISSION));
        // Actual Entity.changeDimension ordering: destination addDuringTeleport, THEN source removeAfterChangingDimensions.
        MotorArtillery.joined(new EntityJoinLevelEvent(replacement,e.nether));replacement.added=true;e.nether.entities.put(replacement.getUUID(),replacement);
        old.added=false;old.remove(Entity.RemovalReason.CHANGED_DIMENSION);e.world.entities.remove(old.getUUID());MotorArtillery.left(new EntityLeaveLevelEvent(old,e.world));
        e.tick(601);e.tick(602);e.tick(603);check(e.data().busy(),"destination live shell survives late source leave");MotorArtilleryRound r=e.data().rounds.get(replacement.getUUID());check(r!=null&&r.entity==replacement,"late old leave preserves new instance identity");eq(NETHER,r.dimension,"late old leave preserves destination dimension");
        old.remove(Entity.RemovalReason.DISCARDED);MotorArtillery.left(new EntityLeaveLevelEvent(old,e.world));check(e.data().busy(),"stale old destroy cannot delete replacement record");e.end(replacement);check(!e.data().busy(),"only replacement terminal releases");
    }
    static void radioAndScatter(){
        Env e=new Env();ServerPlayer player=new ServerPlayer(e.world);player.setPos(0,64,0);MiluStrikePacket packet=new MiluStrikePacket();packet.volleys=2;
        check(MiluStrikeOps.call(player,packet).contains("已挂起"),"player radio request accepted");eq(95,player.inventory.balance,"one initial player volley charged");MiluStrikeOps.call(player,packet);eq(95,player.inventory.balance,"duplicate radio call not charged");
        check(e.ask(e.soldier(1,1,true)),"motor AI independent from player order");eq(95,player.inventory.balance,"motor call no charge");MiluStrikeOps.cancel(player);eq(100,player.inventory.balance,"waiting player cancellation refunds only own request");check(e.data().pending!=null,"player cancellation cannot cancel AI");MotorArtillery.cancelTown(1);
        MiluStrikeOps.call(player,packet);MiluStrikeOps.fireAt(player,160,64,0);for(long t=0;t<=720;t++)e.both(t);eq(10,e.world.accepted.size(),"player still receives selected two volleys");eq(90,player.inventory.balance,"player pays exactly two volleys");check(!e.data().busy(),"ordinary player shells do not occupy motor ledger");
        Env scatter=new Env();MiluStrikeJob job=new MiluStrikeJob(UUID.randomUUID(),Level.OVERWORLD,BlockPos.ZERO,(byte)4,(byte)40,1,true,new Vec3(0,64,0),AIM,0,80,0,600,5,false,0);double squares=0;boolean[] quadrants=new boolean[4];
        for(int i=0;i<2000;i++){Entity s=MiluStrikeOps.fireCannon(scatter.world,job,null,null);check(s!=null,"native sample accepted");double dx=s.getPersistentData().getDouble("target_x")-160,dz=s.getPersistentData().getDouble("target_z");double radius2=dx*dx+dz*dz;squares+=radius2;check(radius2<=6400.000001,"80m disk bound");close(64,s.getPersistentData().getDouble("target_y"),"no vertical scatter");quadrants[(dx>=0?1:0)+(dz>=0?2:0)]=true;check(Double.isFinite(s.getDeltaMovement().lengthSqr()),"finite shared ballistic velocity");}
        check(squares/2000>2900&&squares/2000<3500,"uniform disk second moment near R^2/2");for(boolean q:quadrants)check(q,"every scatter quadrant represented");
        int plays=MiluStrikeVolleyAudio.played;int rounds=job.roundsLeft;int volleys=job.volleysLeft;MiluStrikeOps.playOneVolley(scatter.world,job);eq(plays+1,MiluStrikeVolleyAudio.played,"single shared audio invocation");eq(rounds,job.roundsLeft,"audio does not mutate round count");eq(volleys,job.volleysLeft,"audio does not mutate volley count");
    }
    public static void main(String[] args){
        scenario("permission and global slot",MotorBehaviorChecks::permission);scenario("production observation hook",MotorBehaviorChecks::observationHook);scenario("world point and radio range",MotorBehaviorChecks::coordinates);scenario("one five-round volley and terminal release",MotorBehaviorChecks::volley);scenario("rejected/missing/unloaded/partial failures",MotorBehaviorChecks::failures);scenario("exceptions before/after native insertion",MotorBehaviorChecks::exceptions);scenario("cancellation and surviving squad members",MotorBehaviorChecks::cancellation);scenario("native unload and same UUID reload",MotorBehaviorChecks::unloadReload);scenario("persisted ledger and independent server",MotorBehaviorChecks::savedLedger);scenario("loaded absence proof and recovery tags",MotorBehaviorChecks::recoveredAbsent);scenario("dimension transfer and world unload",MotorBehaviorChecks::dimensionAndWorldUnload);scenario("hidden entities and cancelled joins",MotorBehaviorChecks::hiddenAndCancelledJoin);scenario("actual teleport join-before-leave order",MotorBehaviorChecks::teleportRealOrder);scenario("player radio regression and disk scatter",MotorBehaviorChecks::radioAndScatter);
        System.out.println("MotorBehaviorChecks scenarios="+scenarios+" assertions="+assertions+" failures="+failures);if(failures!=0)System.exit(1);
    }
}
