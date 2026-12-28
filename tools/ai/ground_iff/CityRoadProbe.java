package com.yourname.radaraddon.campaign;
import com.yourname.radaraddon.campaign.road.*;
import com.yourname.radaraddon.ai.ground.guards.*;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.ground.ifv.*;
import com.yourname.radaraddon.campaign.FriendlyArmor;
import java.nio.file.*;
import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import static com.yourname.radaraddon.ai.ground.ifv.GroundRelation.*;

/** TK-017 isolated fixture. Never include this subscriber in the deliverable mod. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class CityRoadProbe {
    static final boolean SINGLE_LOSS=false;
    static boolean cookoff;
    static int stage, checks, errors, y, age, start, round, lastBodies, lastBatch, liveSince;
    static long killed,survivor;
    static UUID id;
    public static boolean done;
    static double initial;
    static CampaignSavedData data;
    static void next(){stage++;start=age;say("start");}
    static void say(String s){RadarAddonMod.LOGGER.info("[CityRoadProbe] t={} stage={} {}",age,stage,s);}
    static void check(boolean value,String reason){
        if(!value)errors++;
        checks++;
        say((value?"OK ":"FAIL ")+reason);
    }
    static void finish(){
        if(done)return;
        done=true;
        String result="checks="+checks+" errors="+errors;
        say("END "+result);
        try {
            Files.writeString(Path.of("groundcity.tmp"),result);
            Files.move(Path.of("groundcity.tmp"),Path.of("groundcity.done"),StandardCopyOption.ATOMIC_MOVE);
        }catch(Exception ex){throw new RuntimeException(ex);}
    }
    @SubscribeEvent
    public static void damage(net.minecraftforge.event.entity.living.LivingHurtEvent event) {
        if(done || data==null || !(event.getEntity() instanceof com.yourname.radaraddon.campaign.soldier.SoldierMob))return;
        say("damage "+event.getSource().getMsgId()+" "+event.getEntity().position()+" amount="+event.getAmount());
        if (SINGLE_LOSS && cookoff && stage<=4 && event.getSource().getMsgId().startsWith("explosion")) {
            var row=data.patrols.rows[0];
            if (row!=null && row.troops!=null) for(int j=0;j<row.strength();j++) {
                if(row.troops.at(j)!=event.getEntity())continue;
                say("single-loss fixture: excluding secondary cookoff injury to slot "+j);
                event.setCanceled(true);
                break;
            }
        }
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void beforeWorldEnd(TickEvent.LevelTickEvent event) {
        if(data!=null && event.phase==TickEvent.Phase.END && event.level instanceof ServerLevel l &&
                l==l.getServer().overworld())CampaignSavedData.get(l).enabled=false;
    }
    @SubscribeEvent
    public static void server(TickEvent.ServerTickEvent e){
        if(!GroundBattleProbe.done || done||e.phase!=TickEvent.Phase.END||System.getProperty("tk017.clientId")==null)return;
        var s=e.getServer();
        if(s.getPlayerList().getPlayerCount()!=1)return;
        try {tick(s.overworld(),s.getPlayerList().getPlayers().get(0),++age);}
        catch(Throwable ex){RadarAddonMod.LOGGER.error("[CityRoadProbe] exception",ex);errors++;finish();}
    }
    static void cmd(ServerLevel l,String line){
        var s=l.getServer();
        s.getCommands().performPrefixedCommand(s.createCommandSourceStack().withSuppressedOutput(),line);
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
            p.setGameMode(GameType.CREATIVE);
            p.getAbilities().flying=true;p.onUpdateAbilities();p.teleportTo(l,-920,y+30,0,-90,28);
            data=new CampaignSavedData();
            data.initialized=true;
            var cities=CampaignCityData.get(l);
            cities.state[0]=CampaignCityData.BUILT;cities.x[0]=0;cities.z[0]=-72;cities.own[0]=false;
            // BionicProbe verifies the mixed roster. This fixture exercises an ordinary two-tank city.
            for(int attempt=0;attempt<256 && CityDefense.forSite(0,OperationAtlas.site(cities,0)).has(CityCorps.BIONIC);attempt++)
                cities.seed[0]++;
            var graph=new RoadGraph();
            graph.vertices.add(new RoadVertex(CampaignCities.CITY_ID,0,-72,RoadVertex.CITY));
            graph.vertices.add(new RoadVertex(4,0,72,RoadVertex.NODE));
            var edge=new RoadEdge();edge.id=42;edge.a=CampaignCities.CITY_ID;edge.b=4;edge.state=RoadEdge.BUILT;
            edge.px=new int[]{0,0,0,0};edge.pz=new int[]{-72,-24,24,72};edge.py=new int[]{y,y,y,y};
            edge.kind=new byte[4];edge.length=144;
            graph.edges.add(edge);graph.signature=123;
            CampaignRoadData.get(l).graphs[0]=graph;
            next();
        }
        if(t<185)return;
        CampaignSavedData.get(l).enabled=data.enabled=true;
        data.clock++;
        if(l.getGameTime()%10==0)data.patrols.tick(l,data);
        int elapsed=t-start;
        if(elapsed>900 || t>3000){check(false,"timeout");finish();return;}
        var row=data.patrols.rows[0];
        if(row==null)return;
        int count=row.troops==null?0:row.troops.count();
        int cars=0;
        for(var tank:row.tanks)if(tank!=null && tank.present(l))cars++;
        if(t%40==0)say("x="+row.x+" z="+row.z+" state="+row.state+" cars="+cars+" men="+count+" opp="+row.attempts+" s0="+(row.tanks[0]==null?"none":row.tanks[0].id)+" s1="+(row.tanks[1]==null?"none":row.tanks[1].id));
        if(t%40==0 && count>0){
            for(int j=0;j<10;j++)if(row.troops.at(j)!=null){
                LivingEntity soldier=row.troops.at(j);
                var focus=CampaignCiws.pickGround(l,soldier.getEyePosition(),0,180);
                say("man="+soldier.position()+" contact="+row.troops.contact(l.getGameTime())+" aim="+focus);
                break;
            }
        }
        if(stage==1){
            if(elapsed<100)return;
            id=row.id;
            check(!row.active() && row.z>-62 && row.edge==42,"virtual 920m, along built road");
            p.teleportTo(l,row.x-700,y+21,row.z,-90,21);
            next();return;
        }
        if(stage==2) {
            if(t%100==0)say("batch="+row.turn+" cooldown="+(row.retry-l.getGameTime())
                    +" alive="+row.soldiers(0)+"+"+row.soldiers(1)+" forming="+(row.formUntil-l.getGameTime()));
            if(round==0 && (row.active() || elapsed>=40)){
                check(row.active() && Math.hypot(p.getX()-row.x,p.getZ()-row.z)==700,"enter at 700m");
                round++;
                p.teleportTo(l,-61,y+21,0,-90,21);
            }
            if(count+cars>lastBodies){
                say("deployed "+cars+" + "+count+" dt="+(t-lastBatch));
                check(t-lastBatch>=20 && count+cars-lastBodies<=5,"staggered");
                lastBatch=t;lastBodies=count+cars;
            }
            if(cars<2 || count<10)return;
            killed=row.tanks[0].id;survivor=row.tanks[1].id;
            check(GroundIff.ship(l,killed,survivor)==GroundRelation.FRIENDLY,"allied pair");
            check(id.equals(row.id),"same patrol");
            var copy=CampaignSavedData.load(((net.minecraft.world.level.saveddata.SavedData)data).save(new net.minecraft.nbt.CompoundTag())).patrols.rows[0];
            check(copy.id.equals(row.id)&&copy.tanks[0].id==killed&&copy.tanks[1].id==survivor&&copy.parked[1]==null,"restore live slots");
            initial=row.z;next();return;
        }
        if(stage==3){
            if(elapsed%40==0 || elapsed==1) for(var tank:row.tanks)if(tank!=null) {
                var pilot=com.yourname.radaraddon.ai.ground.GroundPilots.pilot(tank.id);
                say("drive "+tank.id+" start="+tank.roadStart+" pos="+com.yourname.radaraddon.vs2.VsPhysics.worldPos(
                        com.yourname.radaraddon.vs2.VsPhysics.loadedShipById(l,tank.id))+" "
                        +(pilot==null?"no pilot":pilot.describe(l.getGameTime()))+" "
                        +com.yourname.radaraddon.ai.ground.GroundNavGoto.describe(tank.id));
            }
            if(elapsed==180)p.teleportTo(l,-760,y+30,0,-90,25);
            if(elapsed<330)return;
            check(cars==2 && count==10 && row.tanks[0].id==killed && row.tanks[1].id==survivor,"760m retains same vehicles and squads");
            check(Math.abs(row.z-initial)>2,"patrol moving along road");
            com.yourname.radaraddon.munitions.AiCombatMass.restoreGroundWear(survivor,.22);
            cookoff=true;
            if(SINGLE_LOSS)say("controlled loss: one tank, one infantryman, no collateral blast damage");
            GroundGuardCasualties.campaignDeath(l,killed);
            var man=row.troops.at(3);
            ((LivingEntity)man).hurt(l.damageSources().genericKill(),1000);
            p.teleportTo(l,-920,y+30,0,-90,22);
            next();return;
        }
        if(stage==4){
            if(row.active() || elapsed<50 || l.getGameTime()/10%2!=0)return;
            check(row.parked[0]==null && row.parked[1]!=null && row.parked[1].service.loss()>=.20,"parked damaged survivor");
            check(row.soldiers(0)==4 && row.soldiers(1)==5,"preserve combat losses");
            var saved=((net.minecraft.world.level.saveddata.SavedData)data).save(new net.minecraft.nbt.CompoundTag());
            data=CampaignSavedData.load(saved);
            var copy=data.patrols.rows[0];
            check(copy.id.equals(id) && copy.parked[0]==null && copy.soldiers(0)==4,"save residual force");
            check(copy.x==row.x && copy.z==row.z && copy.dir==row.dir && copy.next==row.next
                    && Arrays.equals(copy.route,row.route),"restore route and direction");
            checkResupply(l,saved);
            p.teleportTo(l,-62,y+21,0,-90,21);
            next();return;
        }
        if(stage==5){
            if(cars<1 || count<9 || elapsed<140)return;
            check(row.tanks[0]==null && cars==1 && count==9 && row.id.equals(id),"re-enter one tank and nine men");
            check(com.yourname.radaraddon.munitions.AiCombatMass.groundWear(row.tanks[1].id)>.19,"physical hp restored");
            CampaignSiegeData.get(l).taken.add(0);
            next();return;
        }
        if(stage==6 && elapsed>=150 && cars>=1 && row.tanks[0]!=null) {
            check(row.home && !row.id.equals(id) && FriendlyArmor.armorSide(l,row.tanks[0].id)==1,"city liberated changes side");
            check(FriendlyArmor.campaignToken(l,row.tanks[0].id)!=null,"friendly patrol still bound after 5 ticks");
            finish();
        }
    }
    // A separate saved roster, beyond exit distance, never creates physical bodies.
    static void checkResupply(ServerLevel level,net.minecraft.nbt.CompoundTag saved){
        var sim=CampaignSavedData.load(saved);
        sim.enabled=true;
        var squad=sim.patrols.rows[0];
        Arrays.fill(squad.parked,null);
        squad.roster.missing=(1L<<squad.strength())-1;
        sim.patrols.tick(level,sim);
        check(squad.state==CityPatrolState.WIPED && squad.supply>sim.clock,"wiped waits for city supply");
        var reload=CampaignSavedData.load(((net.minecraft.world.level.saveddata.SavedData)sim).save(new net.minecraft.nbt.CompoundTag()));
        reload.enabled=true;
        reload.clock=squad.supply-1;
        reload.patrols.tick(level,reload);
        var before=reload.patrols.rows[0];
        check(before.id.equals(id) && before.supply==squad.supply && before.wiped(),"wiped cooldown survives reload");
        reload.clock++;
        reload.patrols.tick(level,reload);
        var after=reload.patrols.rows[0];
        check(!after.active() && !after.id.equals(id) && after.parked[0]!=null && after.parked[1]!=null
                && after.soldiers(0)+after.soldiers(1)==10,"replenish virtually at cooldown");
    }
}
