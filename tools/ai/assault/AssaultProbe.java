package com.yourname.radaraddon.ai.ground.guards;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.ground.body.GroundTankBuild;
import com.yourname.radaraddon.ai.ground.body.GroundTankSpawner;
import com.yourname.radaraddon.vehicle.wheel.TrackRowWatch;
import com.yourname.radaraddon.combat.ShipDamageEvents;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.file.*;
import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;


/** TK-017 isolated fixture. Never include this subscriber in the deliverable mod. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class AssaultProbe {
    static final VarHandle WORLDS;
    static {
        try {
            WORLDS=MethodHandles.privateLookupIn(GroundGuardCombat.class, MethodHandles.lookup())
                .findStaticVarHandle(GroundGuardCombat.class,"WORLDS",Map.class);
        } catch(Exception ex){throw new ExceptionInInitializerError(ex);}
    }

    static int age, y, next, ready;
    static volatile int elapsed=-1;
    static long[] ids=new long[6];
    static GroundTankBuild build;
    static boolean done;
    static final boolean sideView=AssaultProbe.class.getResource("side.flag")!=null;
    static void say(String s){RadarAddonMod.LOGGER.info("[AssaultProbe] t={} {}",elapsed,s);}
    @SuppressWarnings("unchecked")
    static GroundGuardState unit(ServerLevel l,long id){
        return ((Map<ServerLevel,Map<Long,GroundGuardState>>)WORLDS.get()).getOrDefault(l,Map.of()).get(id);
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void weapon(EntityJoinLevelEvent e){
        if(done || age<1 || e.loadedFromDisk() || !(e.getLevel() instanceof ServerLevel)
                || !(e.getEntity() instanceof AbstractBigCannonProjectile round))return;
        long id=ShipDamageEvents.launchShipOf(round);
        for(int i=0;i<ids.length;i++)if(ids[i]==id && id>0){
            var p=com.yourname.radaraddon.ai.ground.GroundPilots.pilot(id);
            say("shot "+i+" speed="+(p==null||p.lastState()==null?"?":p.lastState().speed()));
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void server(TickEvent.ServerTickEvent e){
        if(done||e.phase!=TickEvent.Phase.END||System.getProperty("tk017.clientId")==null)return;
        var s=e.getServer();
        if(s.getPlayerList().getPlayerCount()!=1)return;
        try{tick(s.overworld(),s.getPlayerList().getPlayers().get(0),++age);}
        catch(Throwable ex){RadarAddonMod.LOGGER.error("[AssaultProbe] failed",ex); finish("error");}
    }
    static void finish(String status){
        done=true;
        try{Files.writeString(Path.of("assault.done"),status);}
        catch(Exception e){throw new RuntimeException(e);}
        say("END "+status);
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
    static void tick(ServerLevel l,ServerPlayer p,int t){
        if(t==1){
            say("world start");
            cmd(l,"gamerule doMobSpawning false");cmd(l,"gamerule doDaylightCycle false");
            cmd(l,"gamerule doWeatherCycle false");cmd(l,"weather clear");cmd(l,"gamerule doFireTick false");
            l.setDayTime(6000);p.setGameMode(GameType.SPECTATOR);p.teleportTo(l,0,120,0,0,60);
            cmd(l,"forceload add -80 -112 79 111");
        }
        if(t<115)return;
        if(t==115)y=96;
        if(t==175){
            // Verify the actual front of both tracks before releasing the crews.
            var ground=com.yourname.radaraddon.ai.ground.GroundTerrainLevel.of(l);
            ground.tracked(7);
            for(int z:new int[]{41,42,43,-43,-42}){
                int lip=(int)ground.height(0,z)-1;
                say("bridge z="+z+" ground="+lip);
                if(lip!=y-1)throw new AssertionError("invalid bank");
            }
        }
        if(t==174){
            l.getScoreboard().addPlayerTeam("BtBlue");
            // A dry 3-block cut under one formation and a 2-block cut with an open outer lane opposite.
            cmd(l,"fill -44 "+(y-3)+" 41 9 "+(y-1)+" 43 air");
            cmd(l,"fill -9 "+(y-3)+" -43 44 "+(y-1)+" -42 air");
            p.teleportTo(l,-15,y+61,0,-90,76);
        }
        if(t<195)return;
        if(next<6){
            int j=next%2==0?next/2:3+next/2;
            if(build==null){
                Vec3 at=new Vec3(.5+20*(j%3-1),y+1,j<3?58.5:-58.5);
                build=j<3?GroundTankSpawner.ally(l,at,"BtBlue","n54",180):GroundTankSpawner.request(l,"n54",at,0);
            }
            long id=built();if(id<=0)return;
            com.yourname.radaraddon.campaign.FriendlyArmor.registerTestVehicle(build);
            ids[j]=id;build=null;next++;ready=t+155;
            say("spawn "+j+" id="+id);
        }
        if(t<ready||next<6){
            for(long id:ids)if(id>0&&unit(l,id)!=null)GroundGuardCombat.setAttackEnabled(l,id,false);
            return;
        }
        if(t==ready)for(long id:ids)GroundGuardCombat.setAttackEnabled(l,id,true);
        elapsed=t-ready;
        if (sideView && elapsed==65) p.teleportTo(l,-40,y+3,42,-90,6);
        if (sideView && elapsed==230) p.teleportTo(l,-15,y+61,0,-90,76);
        if(elapsed%10==0)for(int j=0;j<6;j++){
            long id=ids[j];var u=unit(l,id);
            var p1=com.yourname.radaraddon.ai.ground.GroundPilots.pilot(id);
            if(u==null||u.center==null||p1==null||p1.lastState()==null)continue;
            var a=p1.lastState();
            if(j<3)for(int k=3;k<6;k++){
                var enemy=unit(l,ids[k]);
                if(enemy==null || enemy.center==null)continue;
                var b=VsPhysics.worldBounds(VsPhysics.loadedShipById(l,id));
                var d=VsPhysics.worldBounds(VsPhysics.loadedShipById(l,ids[k]));
                if(b==null||d==null)continue;
                double x=Math.max(0, Math.max(b.minX-d.maxX,d.minX-b.maxX));
                double z=Math.max(0, Math.max(b.minZ-d.maxZ,d.minZ-b.maxZ));
                say(String.format(Locale.ROOT,"gap %d %d %.2f",j,k,Math.hypot(x,z)));
            }
            var out=p1.lastOutput();
            say(String.format(Locale.ROOT,"car %d %.2f %.2f %.2f %.2f %.2f %d %s %d %s %s %s",j,u.center.x,u.center.y,u.center.z,a.speed(),a.yaw(),
                GroundGuardCombat.approachTarget(l,id),u.motion.role+"/"+u.motion.move,u.shots,
                out==null?"?":out.status()+"/"+out.brake(),"mobile="+u.motion.mobile()+" track="+TrackRowWatch.disabled(id)+" wear="+GroundGuardCasualties.wear(l,id)+" "+u.status,com.yourname.radaraddon.ai.ground.GroundNavGoto.describe(id)));
        }
        if(elapsed>=820)finish("ok");
    }
}
