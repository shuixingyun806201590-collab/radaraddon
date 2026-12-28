package com.yourname.radaraddon.ai.ground.guards;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.ground.body.GroundTankBuild;
import com.yourname.radaraddon.ai.ground.body.GroundTankSpawner;
import com.yourname.radaraddon.ai.ground.ifv.*;
import com.yourname.radaraddon.arena.TaovAiBridge;
import com.yourname.radaraddon.campaign.CampaignPlayerShip;
import com.yourname.radaraddon.campaign.FriendlyArmor;
import com.yourname.radaraddon.campaign.soldier.SoldierContent;
import com.yourname.radaraddon.combat.ShipDamageEvents;
import com.yourname.radaraddon.limb.StalkerCore;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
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
public final class GroundIffProbe {
    static final VarHandle WORLDS;
    static {
        try {
            WORLDS=MethodHandles.privateLookupIn(GroundGuardCombat.class, MethodHandles.lookup())
                .findStaticVarHandle(GroundGuardCombat.class,"WORLDS",Map.class);
        } catch(Exception ex){throw new ExceptionInInitializerError(ex);}
    }
    static int age, y, stage, start, errors, checks, locks, reverse, joined, enemyJoined;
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
    static void say(String s){RadarAddonMod.LOGGER.info("[GroundIffProbe] t={} stage={} {}",age,stage,s);}
    static void check(boolean value,String reason){
        if(!value)errors++;
        checks++;
        say((value?"OK ":"FAIL ")+reason);
    }
    static void finish(){
        if(done)return;
        done=true;
        for(long id:new long[]{own,mate,enemy})if(id>0 && !com.verr1.taov.unstable.AIServer.MANAGER.isInPool(id))TaovAiBridge.release(id);
        String result="checks="+checks+" errors="+errors;
        say("END "+result);
        try {
            Files.writeString(Path.of("groundiff.tmp"),result);
            Files.move(Path.of("groundiff.tmp"),Path.of("groundiff.done"),StandardCopyOption.ATOMIC_MOVE);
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
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void server(TickEvent.ServerTickEvent e){
        if(done||e.phase!=TickEvent.Phase.END||System.getProperty("tk017.clientId")==null)return;
        var s=e.getServer();
        if(s.getPlayerList().getPlayerCount()!=1)return;
        try {tick(s.overworld(),s.getPlayerList().getPlayers().get(0),++age);}
        catch(Throwable ex){RadarAddonMod.LOGGER.error("[GroundIffProbe] exception",ex);errors++;finish();}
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
    static void team(ServerLevel l, LivingEntity entity, PlayerTeam team) {
        l.getScoreboard().addPlayerToTeam(entity.getScoreboardName(), team);
    }
    static Mob place(ServerLevel l, Mob mob, double x, double z){
        mob.moveTo(x,y+.5,z,0,0);
        mob.setNoAi(true);mob.setNoGravity(true);mob.setInvulnerable(true);
        if(!l.addFreshEntity(mob))throw new IllegalStateException("cannot place mob");
        return mob;
    }
    static GroundIfvTarget found(ServerLevel l, long id, Entity mob) {
        var s=unit(l,own);
        int n=GroundIfvTargets.gatherArmorFirst(l,own,s.center,384,buffer);
        for(int j=0;j<n;j++)if(id>0?buffer[j].shipId()==id:mob.getUUID().equals(buffer[j].entityUuid()))return buffer[j];
        return null;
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
            blue=l.getScoreboard().addPlayerTeam("IffBlue");
            red=l.getScoreboard().addPlayerTeam("IffRed");
            p.setGameMode(GameType.CREATIVE);
            p.getAbilities().flying=true;p.onUpdateAbilities();p.teleportTo(l,-58,y+26,-1,-90,24);
        }
        if(t<200)return;
        if(t==200){
            build=GroundTankSpawner.ally(l,new Vec3(-13.5,y-1,42.5),"IffBlue","n54",180);
            next();return;
        }
        int elapsed=t-start;
        if(elapsed>550 || t>3200){check(false,"scene timeout");finish();return;}
        if(stage==1){
            own=built();if(own==0)return;
            build=GroundTankSpawner.ally(l,new Vec3(38.5,y-1,16.5),"IffBlue","n54",-90);
            next();return;
        }
        if(stage==9 && own==0){
            if(elapsed<60)return;
            if(build==null)build=GroundTankSpawner.ally(l,new Vec3(14.5,y-1,46.5),"IffBlue","n54",180);
            own=built();
            return;
        }
        var s=unit(l,own);
        if(s==null || s.gun==null){if(t%30==0)say("waiting for tank "+own);return;}
        if(t%40==0)say("own="+own+" "+s.describe()+" friendlyBlocked="+s.friendlyBlocked+" pathBlocked="+s.laneBlocked);
        if(stage==2){
            mate=built();if(mate==0||unit(l,mate)==null)return;
            FriendlyArmor.registerTestVehicle(build);
            body=place(l,EntityType.COW.create(l),-13.5,-43.5);
            check(GroundIff.ship(l,own,null,own)==FRIENDLY,"same ship");
            check(GroundIff.ship(l,own,null,mate)==FRIENDLY && GroundIff.ship(l,mate,null,own)==FRIENDLY,"both allied tanks");
            check(GroundIff.entity(l,own,null,body)==NEUTRAL && found(l,0,body)==null,"unmarked living neutral");
            team(l,p,red);
            check(GroundIff.entity(l,own,null,p)==NEUTRAL && found(l,0,p)==null,"creative player body");
            p.setGameMode(GameType.SPECTATOR);
            check(GroundIff.entity(l,own,null,p)==NEUTRAL && found(l,0,p)==null,"spectator");
            p.setGameMode(GameType.SURVIVAL);
            check(GroundIff.entity(l,own,null,p)==HOSTILE && found(l,0,p)!=null,"opposing player on foot");
            p.setGameMode(GameType.CREATIVE);p.getAbilities().flying=true;p.onUpdateAbilities();
            team(l,body,red);
            var old=found(l,0,body);
            check(old!=null && GroundIfvTargets.refresh(l,own,s.center,250,old)!=null,"non-soldier team contact");
            team(l,body,blue);
            check(GroundIff.entity(l,own,null,body)==FRIENDLY && GroundIfvTargets.refresh(l,own,s.center,250,old)==null
                && GroundIfvTargets.friendlyInLine(l,own,s.center,body.position(),old),"switched sides before firing");
            BlockPos at=new BlockPos(48,y+2,-55);
            l.setBlockAndUpdate(at,Blocks.IRON_BLOCK.defaultBlockState());
            Object assembled=VS2ShipOps.createShipWithBlocks(l,at,List.of(at));
            cart=VsPhysics.shipId(assembled);
            say("assembled player hull "+cart);
            next();return;
        }
        if(stage==3){
            if(elapsed<60)return;
            var ally=unit(l,mate);
            check(s.target==null && s.shots==0 && ally!=null && ally.target==null && ally.shots==0,"60 ticks no allied locks or fire");
            check(ally!=null && GroundIfvTargets.friendlyInLine(l,own,s.center,ally.center,null),"friendly VS hull blocks line");
            TaovAiBridge.release(mate);
            Object ship=VsPhysics.loadedShipById(l,cart);
            check(ship!=null && GroundIff.ship(l,own,null,cart)==NEUTRAL && found(l,cart,null)==null,"neutral VS hull");
            if(ship!=null) {
                var local=VsPhysics.localBounds(ship);
                if(local!=null) {
                    var seat=EntityType.ARMOR_STAND.create(l);
                    seat.setPos(local.getCenter());seat.setNoGravity(true);seat.setInvisible(true);
                    l.addFreshEntity(seat);p.startRiding(seat,true);
                    CampaignPlayerShip.forget(p.getUUID());
                    var locked=found(l,cart,null);
                    check(VsPhysics.shipId(VsPhysics.seatedShip(p))==cart && locked!=null && found(l,0,p)==null
                            && GroundIfvTargets.refresh(l,own,s.center,250,locked)!=null
                            && !GroundIfvTargets.friendlyInLine(l,own,s.center,locked.position(),locked),"enemy creative pilot, hostile vehicle only");
                    p.stopRiding();seat.discard();p.teleportTo(l,-58,y+26,-1,-90,24);
                    CampaignPlayerShip.forget(p.getUUID());
                    check(locked!=null && GroundIfvTargets.refresh(l,own,s.center,250,locked)==null,"disembark clears lock");
                } else check(false,"missing local bounds");
            }
            team(l,body,red);
            screen=place(l,EntityType.GHAST.create(l),-11.5,1);
            team(l,screen,blue);
            shots=s.shots;next();return;
        }
        if(stage==4 || stage==5 || stage==6){
            if(t%60==0) {
                var c=found(l,0,body);
                var a=s.gun.muzzle();var b=c!=null?c.position():body.position();
                say("diag mob="+b+" relation="+GroundIff.entity(l,own,null,body)+" live="+body.isAlive()+" contact="+(c!=null)+" muzzle="+a+" center="+s.center+" look="+s.look+" ray="+s.sight.rayClear(a.x,a.y,a.z,b.x,b.y,b.z)+" hit="+s.terrain.hitHull()+" reserve="+(s.reserveArmorUntil-l.getGameTime())+" tests="+s.sightTests);
            }
            if(stage==6)body.tickCount=1; // no city is running in the fixture
            if(s.target!=null && body.getUUID().equals(s.target.entityUuid()))locks++;
            if(stage==4){
                if(s.friendlyBlocked==0 && elapsed<180)return;
                check(locks>0 && s.friendlyBlocked>0 && s.shots==shots && joined==0,"friendly living in actual firing lane");
                screen.discard();next();return;
            }
            if((s.shots<=shots || joined==0) && elapsed<300)return;
            check(locks>0 && s.shots>shots && joined>0,(stage==5?"non-soldier":"siege infantry")+" auto lock and CBC launch locks="+locks);
            body.discard();shots=s.shots;
            if(stage==5)body=place(l,SoldierContent.SOLDIER.create(l),-19.5,-54.5);
            else build=GroundTankSpawner.request(l,"n54",new Vec3(-13.5,y-1,-59.5),0);
            next();return;
        }
        if(stage==7){
            enemy=built();if(enemy==0 || unit(l,enemy)==null)return;
            var opponent=unit(l,enemy);
            check(GroundIff.ship(l,own,null,enemy)==HOSTILE && GroundIff.ship(l,enemy,null,own)==HOSTILE,"opposed tanks both hostile");
            var contact=found(l,enemy,null);
            check(contact!=null && GroundIfvTargets.attacker(l,own,enemy)!=null,"unregistered VS enemy discovered and retaliable");
            IffRegistry.setTransient(l,own,247);IffRegistry.setTransient(l,enemy,247);
            check(GroundIff.ship(l,own,null,enemy)==FRIENDLY && GroundIfvTargets.attacker(l,own,enemy)==null
                && GroundIfvTargets.refresh(l,own,s.center,384,contact)==null,"matching IFF overrides faction and retaliation");
            IffRegistry.setTransient(l,own,0);IffRegistry.setTransient(l,enemy,0);
            shots=s.shots;otherShots=opponent.shots;next();return;
        }
        if(s.target!=null && s.target.shipId()==enemy)locks++;
        if(stage==8){
            var opponent=unit(l,enemy);
            if(opponent!=null && opponent.target!=null && opponent.target.shipId()==own)reverse++;
            if(elapsed%40==0)say("other="+(opponent==null?"gone":opponent.describe()));
            if((joined==0 || enemyJoined==0) && elapsed<330)return;
            check(locks>0 && reverse>0 && joined>0 && enemyJoined>0 && s.shots>shots && opponent!=null && opponent.shots>otherShots,
                "two-way tank fire locks="+locks+"/"+reverse+" rounds="+joined+"/"+enemyJoined);
            TaovAiBridge.release(enemy);
            TaovAiBridge.release(own);
            enemy=own=shots=0;
            build=null;
            next();return;
        }
        if(stage==9){
            if(elapsed<160)return;
            build=GroundTankSpawner.request(l,"s50",new Vec3(-9.5,y-1,-88.5),180);
            next();return;
        }
        if(stage==10){
            enemy=built();if(enemy==0 || StalkerCore.bound(enemy)==null || !StalkerCore.bound(enemy).ready())return;
            check(GroundIff.ship(l,own,null,enemy)==HOSTILE && found(l,enemy,null)!=null,"hostile S50 via loaded hulls");
            next();return;
        }
        if(stage==11){
            if(elapsed%20==0)say("S50 muzzle="+s.gun.muzzle()+" center="+s.center+" target="+s.target
                    +" gun="+s.gun.status()+" angle="+s.gun.aimError()+" upper="+s.upper);
            if(joined==0 && elapsed<390)return;
            check(locks>0 && s.shots>shots && joined>0,"S50 lock and CBC launch locks="+locks);
            finish();
        }
    }
}
