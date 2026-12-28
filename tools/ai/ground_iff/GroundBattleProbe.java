package com.yourname.radaraddon.ai.ground.guards;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.ground.body.GroundTankBuild;
import com.yourname.radaraddon.ai.ground.body.GroundTankSpawner;
import com.yourname.radaraddon.ai.ground.ifv.*;
import com.yourname.radaraddon.arena.TaovAiBridge;
import com.yourname.radaraddon.combat.ShipDamageEvents;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.file.*;
import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;

import static com.yourname.radaraddon.ai.ground.ifv.GroundRelation.*;

/** TK-017 isolated fixture. Never include this subscriber in the deliverable mod. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class GroundBattleProbe {
    static final VarHandle WORLDS;
    static {
        try {
            WORLDS=MethodHandles.privateLookupIn(GroundGuardCombat.class, MethodHandles.lookup())
                .findStaticVarHandle(GroundGuardCombat.class,"WORLDS",Map.class);
        } catch(Exception ex){throw new ExceptionInInitializerError(ex);}
    }
    static int age, y, stage, start, errors, checks, locks, reverse, joined, enemyJoined;
    // Only in the second, explicitly selected motion drill. Default verification uses normal damage.
    static final boolean DRILL=false;
    static final List<Entity> inert = new ArrayList<>();
    public static boolean done;
    static long own, mate, enemy, cart, shots, otherShots;
    static GroundTankBuild build;
    static Mob body, screen;
    static PlayerTeam blue, red;
    static final GroundIfvTarget[] buffer = new GroundIfvTarget[32];
    @SuppressWarnings("unchecked")
    static GroundGuardState unit(ServerLevel l,long id){
        return ((Map<ServerLevel,Map<Long,GroundGuardState>>)WORLDS.get()).getOrDefault(l,Map.of()).get(id);
    }
    static void say(String s){RadarAddonMod.LOGGER.info("[GroundBattleProbe] t={} stage={} {}",age,stage,s);}
    static void check(boolean value,String reason){
        if(!value)errors++;
        checks++;
        say((value?"OK ":"FAIL ")+reason);
    }
    static void finish(){
        if(done)return;
        if(override!=null)restore();
        done=true;
        for(long id:ids)if(id>0 && !com.verr1.taov.unstable.AIServer.MANAGER.isInPool(id))TaovAiBridge.release(id);
        String result="checks="+checks+" errors="+errors;
        say("END "+result);
        try {
            Files.writeString(Path.of("groundbattle.tmp"),result);
            Files.move(Path.of("groundbattle.tmp"),Path.of("groundbattle.done"),StandardCopyOption.ATOMIC_MOVE);
        }catch(Exception ex){throw new RuntimeException(ex);}
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void weapon(EntityJoinLevelEvent e){
        if(done||age<1||e.loadedFromDisk()||!(e.getLevel() instanceof ServerLevel)
                ||!(e.getEntity() instanceof AbstractBigCannonProjectile round))return;
        long id=ShipDamageEvents.launchShipOf(round);
        if(id==own)joined++;
        if(id==enemy)enemyJoined++;
        say("CBC_JOIN ship="+id);
        if(DRILL && stage==4)inert.add(round);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void server(TickEvent.ServerTickEvent e){
        if(!GroundIffProbe.done || done||e.phase!=TickEvent.Phase.END||System.getProperty("tk017.clientId")==null)return;
        for(var round:inert)round.discard();
        inert.clear();
        var s=e.getServer();
        if(s.getPlayerList().getPlayerCount()!=1)return;
        try {tick(s.overworld(),s.getPlayerList().getPlayers().get(0),++age);}
        catch(Throwable ex){RadarAddonMod.LOGGER.error("[GroundBattleProbe] exception",ex);errors++;finish();}
    }
    static void cmd(ServerLevel l,String line){
        var s=l.getServer();
        s.getCommands().performPrefixedCommand(s.createCommandSourceStack().withSuppressedOutput(),line);
    }
    static long built(){
        if(build==null)throw new IllegalStateException("build rejected");
        if(!GroundTankSpawner.done(build))return 0;
        if(!GroundTankSpawner.ok(build))throw new IllegalStateException(GroundTankSpawner.result(build));
        return GroundTankSpawner.shipId(build);
    }
    static void next(){
        stage++;start=age;joined=enemyJoined=locks=reverse=0;
        say("start");
    }
    static void tick(ServerLevel l,ServerPlayer p,int t){
        if(t==1){
            say("world start");
            cmd(l,"gamerule doMobSpawning false");cmd(l,"gamerule doDaylightCycle false");
            cmd(l,"gamerule doWeatherCycle false");cmd(l,"weather clear");cmd(l,"gamerule doFireTick false");
            l.setDayTime(6000);p.setGameMode(GameType.SPECTATOR);p.teleportTo(l,0,120,0,0,60);
            cmd(l,"forceload add -80 -112 79 111");
        }
        if(t<115)return;
        if(t==115)y=Math.max(68,Math.min(118,l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,0,0)+1));
        if(t<171){
            int z=-112+(t-115)*4;
            cmd(l,"fill -80 "+y+" "+z+" 79 "+(y+38)+" "+(z+3)+" minecraft:air");
            cmd(l,"fill -80 "+(y-4)+" "+z+" 79 "+(y-1)+" "+(z+3)+" minecraft:grass_block");
            return;
        }
        if(t==185){
            for(String type:new String[]{"cow","sheep","pig","chicken"})
                cmd(l,"tp @e[type=minecraft:"+type+",x=0,y="+y+",z=0,distance=..119] -64 "+y+" 103");
            blue=l.getScoreboard().addPlayerTeam("BtBlue");
            red=l.getScoreboard().addPlayerTeam("BtRed");
            p.setGameMode(GameType.CREATIVE);
            p.getAbilities().flying=true;p.onUpdateAbilities();p.teleportTo(l,-58,y+26,-1,-90,24);
        }
        if(t<200)return;
        if(stage==0){
            if(build==null)build=GroundTankSpawner.ally(l,new Vec3(-50+spawned*32,y-1,67.5),"BtBlue","n54",180);
            long id=built();if(id==0)return;
            ids[spawned++]=id;build=null;own=ids[0];if(spawned==4)next();return;
        }
        int elapsed=t-start;
        if(stage==1){
            if(elapsed==42){
                var wheel=VsPhysics.wheelControllerIfPresent(VsPhysics.loadedShipById(l,own));
                if(wheel!=null && wheel.groundDrive()!=null)wheel.setGroundDrive(wheel.groundDrive().manual());
            }
            if(elapsed==43){
                var wheel=VsPhysics.wheelControllerIfPresent(VsPhysics.loadedShipById(l,own));
                check(wheel!=null && wheel.groundDrive()!=null && !wheel.groundDrive().ai()
                        && !unit(l,own).motion.autonomous,"manual driver priority");
            }
            if(elapsed==65)com.yourname.radaraddon.ai.ground.gun.GroundGunHold.hold(own,l.getGameTime());
            if(elapsed==66){
                check(!unit(l,own).motion.autonomous && unit(l,own).target==null,"manual cannon priority");
                com.yourname.radaraddon.ai.ground.gun.GroundGunHold.release(own);
            }
            if(elapsed<85)return;
            for(int j=0;j<4;j++){
                life[j]=life(l,ids[j]);
                if(life[j]==null||life[j].manager==null){if(elapsed>180)throw new IllegalStateException("no manager");return;}
            }
            GroundGuardCombat.setAttackEnabled(l,own,false);
            GroundGuardCasualties.managerTick(life[1].manager,
                com.yourname.radaraddon.ai.ground.body.GroundTaovTurret.inertiaMass(life[1].ship)*2,.75);
            l.removeBlock(((net.minecraft.world.level.block.entity.BlockEntity)life[2].core).getBlockPos(),false);
            var old=com.yourname.radaraddon.ai.ground.debris.ThrownTurretContent.TURRET;
            try {
                com.yourname.radaraddon.ai.ground.debris.ThrownTurretContent.TURRET=null;
                GroundGuardCasualties.campaignDeath(l,ids[3]);
            } finally {com.yourname.radaraddon.ai.ground.debris.ThrownTurretContent.TURRET=old;}
            check(life[1].dead && life[2].dead && life[3].dead && life[3].hullWreck==null,"three deaths latched and no-copy fallback");
            life[3].manager.getPersistentData().remove(GroundGuardCasualties.DEAD);
            life[3].manager.hpLeft=1;
            life[3].manager=null;
            next();return;
        }
        if(stage==2){
            if(elapsed==35){
                var manager=life[3].manager;
                check(manager!=null && manager.hpLeft==0 && manager.getPersistentData().getBoolean(GroundGuardCasualties.DEAD),"manager rebind");
                check(!retired(l,ids[3]) && unit(l,own)!=null && !unit(l,own).motion.autonomous,"delay/disabled");
            }
            if(elapsed==119){
                override=intercept();
                for(int j=1;j<=3;j++)say("before fallback j="+j+" pooled="+retired(l,ids[j])+" copied="+(life[j].hullWreck!=null));
            }
            if(elapsed==122){
                restore();
                check(life[3].failures>=1 && !life[3].cleanupDone && !retired(l,ids[3]),"retry retains failed hull");
            }
            if(elapsed<163)return;
            for(int j=1;j<=3;j++)check(retired(l,ids[j]),"retired j="+j+" id="+ids[j]+" retries="+life[j].failures);
            check(!retired(l,own)&&unit(l,own)!=null&&!life[0].dead,"nearby same-type survivor");
            GroundGuardCombat.setAttackEnabled(l,own,true);
            spawned=1;next();return;
        }
        if(stage==3){
            if(elapsed==1){
                if(DRILL)say("motion drill - rounds retired after launch before first impact");
                cmd(l,"fill -76 "+y+" 40 68 "+y+" 63 minecraft:grass_block");
                cmd(l,"fill -76 "+y+" -63 68 "+y+" -40 minecraft:grass_block");
                cmd(l,"fill -22 "+(y+1)+" 48 12 "+(y+1)+" 54 minecraft:grass_block");
                return;
            }
            if(build==null)build=spawned==1?GroundTankSpawner.ally(l,new Vec3(-9,y,61.5),"BtBlue","n90m",180):
                    GroundTankSpawner.request(l,"n54",new Vec3(spawned==2?-43:-4,y,-61.5),0);
            long id=built();if(id==0)return;
            ids[spawned++]=id;build=null;
            if(spawned==4){enemy=ids[2];next();}
            return;
        }
        for(int j=0;j<4;j++){
            var u=unit(l,ids[j]);if(u==null)continue;
            var m=u.motion;
            if(initial[j]==null)initial[j]=u.center;
            var pilot=com.yourname.radaraddon.ai.ground.GroundPilots.pilot(ids[j]);
            if(pilot!=null && pilot.lastState()!=null){
                var hull=pilot.lastState();
                maxRoll=Math.max(maxRoll,Math.abs(hull.roll()));
                maxSpeed=Math.max(maxSpeed,Math.abs(hull.speed()));
                maxPitch=Math.max(maxPitch,Math.abs(hull.pitch()));
            }
            if(m.move==GroundManeuver.ADVANCE)bound++;
            if(m.role==com.yourname.radaraddon.ai.ground.tac.GroundBoundRole.OVERWATCH)cover++;
            if(m.move==GroundManeuver.REVERSE)back++;
            if(m.move==GroundManeuver.RETURN)peek++;
            if(m.move==GroundManeuver.CREST)crest++;
            if(m.net!=null){swaps=Math.max(swaps,m.net.bounds.swaps);if(m.net.bounds.phase()==com.yourname.radaraddon.ai.ground.tac.GroundPush.ASSAULT)push++;}
            displacement=Math.max(displacement,GroundGuardRoute.flat(u.center.subtract(initial[j])).length());
            if (m.firingPoint!=null && m.axis!=null) {
                var delta=u.center.subtract(m.firingPoint);
                if (m.move==GroundManeuver.REVERSE || m.move==GroundManeuver.COVER)
                    backMeters[j]=Math.max(backMeters[j],-delta.dot(m.axis));
                if (m.move==GroundManeuver.RETURN && backMeters[j]>=3.5)
                    lateral[j]=Math.max(lateral[j],Math.abs(delta.x*m.axis.z-delta.z*m.axis.x));
            }
            if(elapsed%50==0)say("unit="+j+" "+u.describe()+" pos="+u.center+" drive="+m.goal+" hp="+m.crew.hp()+" blocked="+m.blocks+" tries="+m.tries+" swaps="+swaps);
        }
        if(elapsed<(DRILL?1150:850))return;
        say("TRENCH bound="+bound+" cover="+cover+" back="+back+" peek="+peek+" crest="+crest+" swaps="+swaps+" push="+push+" travel="+displacement);
        say("BODY speed="+maxSpeed+" roll="+maxRoll+" pitch="+maxPitch+" reverse="+java.util.Arrays.toString(backMeters)+" lateral="+java.util.Arrays.toString(lateral));
        check(maxRoll<.75,"avoids roll-over");
        check(bound>0 && cover>0,"split roles");
        check(displacement>33 && swaps>0,"moving and swapping");
        check(back>0 && peek>0,"peek");
        check(crest>0,"crest");
        if(DRILL) {
            check(push>0,"assault push");
            check(Arrays.stream(lateral).max().orElse(0)>=3.5,"measured setback and lateral shift");
        }
        finish();
    }
    static int spawned,back,peek,bound,cover,push,swaps,crest;
    static double displacement,maxRoll,maxSpeed,maxPitch;
    static double[] backMeters=new double[4], lateral=new double[4];
    static long[] ids=new long[4];
    static GroundGuardLife[] life=new GroundGuardLife[4];
    static Vec3[] initial=new Vec3[4];
    static java.lang.reflect.Method override;
    static final Class<?> MASS=com.yourname.radaraddon.munitions.AiCombatMass.class;
    static java.lang.reflect.Method intercept() {
        try{
            var f=MASS.getDeclaredField("discardMethod");f.setAccessible(true);
            var prior=(java.lang.reflect.Method)f.get(null);f.set(null,null);return prior;
        }catch(Exception e){throw new RuntimeException(e);}
    }
    static void restore(){
        try{var f=MASS.getDeclaredField("discardMethod");f.setAccessible(true);f.set(null,override);}
        catch(Exception e){throw new RuntimeException(e);}
    }
    static boolean retired(ServerLevel l,long id){return com.verr1.taov.unstable.AIServer.MANAGER.isInPool(id)||VsPhysics.shipById(l,id)==null;}
    @SuppressWarnings("unchecked")
    static GroundGuardLife life(ServerLevel l,long id){
        try{
            var f=GroundGuardCasualties.class.getDeclaredField("LIVE");f.setAccessible(true);
            return ((Map<ServerLevel,Map<Long,GroundGuardLife>>)f.get(null)).get(l).get(id);
        }catch(Exception e){throw new RuntimeException(e);}
    }
}
