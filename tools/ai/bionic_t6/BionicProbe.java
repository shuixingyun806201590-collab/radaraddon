package com.yourname.radaraddon.campaign;
import com.yourname.radaraddon.campaign.road.*;
import com.yourname.radaraddon.ai.ground.body.*;
import com.yourname.radaraddon.ai.ground.guards.*;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.ground.ifv.*;
import com.yourname.radaraddon.campaign.soldier.*;
import com.yourname.radaraddon.campaign.front.*;
import com.yourname.radaraddon.limb.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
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
public final class BionicProbe {
    static final boolean combatOnly=BionicProbe.class.getResource("combat-only.txt")!=null;
    static int stage, checks, errors, y, age, start, round, lastBodies, lastBatch;
    static long killed,survivor;
    static UUID id;
    public static boolean done;
    public static volatile String photo="";
    public static volatile long site;
    public static volatile Set<UUID> tails=Set.of();
    static final Set<String> cues=new HashSet<>(),phases=new HashSet<>();
    static FrontPlatoon contacts;
    static String last="";
    static double initial,apex;
    static boolean shaken;
    static int landed, restored;
    static GroundTankBuild armor;
    static boolean hostileArmor, locked;
    static int stressBefore=-1;
    @SubscribeEvent public static void audio(net.minecraftforge.event.PlayLevelSoundEvent.AtPosition e) {
        if (e.getLevel().isClientSide || done || data==null || e.getSound()==null) return;
        String name=e.getSound().value().getLocation().toString();
        if (name.contains("bionic.") && cues.add(name)) say("cue "+name);
    }
    static void tail(ServerLevel l,long id) {
        var core=StalkerCore.bound(id);
        check(core!=null && core.ready(),"S50 bound "+id);
        if(core==null)return;
        var b=(LimbBaseBlockEntity)l.getBlockEntity(core.position().offset(5,2,0));
        Set<UUID> ids=new HashSet<>();
        if(b!=null)for(Entity e:b.boundParts())if(e!=null && e.isAlive())ids.add(e.getUUID());
        check(b!=null && b.jointCount()==15 && ids.size()==15 && Collections.disjoint(ids,tails),"tail "+ids.size()+" unique joints");
        tails=Set.copyOf(ids);
    }
    static void roster(CityRoadPatrol row,boolean loss){
        for(int i=0;i<11;i++){
            var s=row.troops.at(i);
            if(loss && i==10){check(s==null,"no replacement smoke operator");continue;}
            check(s!=null && (i<5?s.spiderHerder():s.ashFogWalker()) && s.beaconOperator()==(i==0)
                && s.smokeOperator()==(i==10) && s.member()==(i<5?i:i-5),"member "+i);
        }
    }

    static CampaignSavedData data;
    static void next(){stage++;start=age;say("start");}
    static void say(String s){RadarAddonMod.LOGGER.info("[BionicProbe] t={} stage={} {}",age,stage,s);}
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
            Files.writeString(Path.of("bionict6.tmp"),result);
            Files.move(Path.of("bionict6.tmp"),Path.of("bionict6.done"),StandardCopyOption.ATOMIC_MOVE);
        }catch(Exception ex){throw new RuntimeException(ex);}
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void beforeWorldEnd(TickEvent.LevelTickEvent event) {
        if(data!=null && event.phase==TickEvent.Phase.END && event.level instanceof ServerLevel l &&
                l==l.getServer().overworld())CampaignSavedData.get(l).enabled=false;
    }
    @SubscribeEvent
    public static void server(TickEvent.ServerTickEvent e){
        if(done||e.phase!=TickEvent.Phase.END||System.getProperty("tk017.clientId")==null)return;
        var s=e.getServer();
        if(s.getPlayerList().getPlayerCount()!=1)return;
        try {tick(s.overworld(),s.getPlayerList().getPlayers().get(0),++age);}
        catch(Throwable ex){RadarAddonMod.LOGGER.error("[BionicProbe] exception",ex);errors++;finish();}
    }
    static void cmd(ServerLevel l,String line){
        var s=l.getServer();
        s.getCommands().performPrefixedCommand(s.createCommandSourceStack().withSuppressedOutput(),line);
    }
    static void protect(LivingEntity actor){
        actor.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(1000);
        actor.setHealth(1000);
        actor.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE,1200,5,false,false));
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
            if(combatOnly) CampaignSiegeData.get(l).taken.add(0);
            var cities=CampaignCityData.get(l);
            cities.state[0]=CampaignCityData.BUILT;cities.x[0]=0;cities.z[0]=-72;cities.own[0]=false;
            for(int attempt=0;attempt<256 && CityDefense.forSite(0,OperationAtlas.site(cities,0))!=CityDefense.HUNTER;attempt++) cities.seed[0]++;
            site=OperationAtlas.site(cities,0);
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
        if(elapsed>1100 || t>4400){check(false,"timeout");finish();return;}
        var row=data.patrols.rows[0];
        if(row==null)return;
        int count=row.troops==null?0:row.troops.count();
        int cars=0;
        for(var tank:row.tanks)if(tank!=null && tank.present(l))cars++;
        if(t%40==0)say("x="+row.x+" z="+row.z+" state="+row.state+" cars="+cars+" men="+count+" opp="+row.attempts+" s0="+(row.tanks[0]==null?"none":row.tanks[0].id)+" s1="+(row.tanks[1]==null?"none":row.tanks[1].id));
        if(stage==1){
            if(elapsed<90)return;
            id=row.id;
            check(row.bionic && !row.active() && row.z>-62 && row.edge==42,"virtual HUNTER 920m");
            p.teleportTo(l,-42,y+17,row.z+18,-90,14);
            next();return;
        }
        if(stage==2){
            if(count+cars>lastBodies){
                say("deployed "+cars+" + "+count+" dt="+(t-lastBatch));
                check(t-lastBatch>=8 && count+cars-lastBodies<=6,"staggered");
                lastBatch=t;lastBodies=count+cars;
            }
            if(cars<2 || count<11)return;
            survivor=row.tanks[0].id;killed=row.tanks[1].id;
            check(row.tanks[0].model.equals("s50") && row.tanks[1].model.equals("n54"),"S50 N54 pair");
            check(GroundIff.ship(l,survivor,killed)==FRIENDLY,"ally vehicle");
            check(GroundIff.entity(l,survivor,row.troops.at(0))==FRIENDLY && GroundIff.entity(l,survivor,p)==NEUTRAL,"infantry and creative IFF");
            check(id.equals(row.id),"same patrol");
            check(row.soldiers(0)==5 && row.soldiers(1)==6 && row.strength()==11,"5+6");
            roster(row,false);tail(l,survivor);
            var copy=CampaignSavedData.load(((net.minecraft.world.level.saveddata.SavedData)data).save(new net.minecraft.nbt.CompoundTag())).patrols.rows[0];
            check(copy.id.equals(row.id)&&copy.bionic&&copy.tanks[0].id==survivor&&copy.tanks[0].model.equals("s50")
                &&copy.tanks[1].id==killed&&copy.parked[1]==null,"restore live slots");
            initial=VsPhysics.worldPos(VsPhysics.loadedShipById(l,survivor)).z;
            p.teleportTo(l,-33,y+10,initial+25,-125,8);
            if(combatOnly){
                check(row.home && FriendlyArmor.armorSide(l,survivor)==1,"friendly combat patrol");
                photo="ready";
                stage=6;
                round=3;
            } else photo="patrol";
            next();return;
        }
        if(stage==3){
            if(!photo.isEmpty())return;
            if(round==0){
                var scout=row.troops.at(0);
                p.teleportTo(l,scout.getX()-4,scout.getY()+1,scout.getZ()+9,-155,9);
                photo="herders";round++;return;
            }
            if(round==1){
                var scout=row.troops.at(10);
                p.teleportTo(l,scout.getX()+5,scout.getY()+1,scout.getZ()+8,150,10);
                photo="masks";round++;return;
            }
            if(round==2){photo="insignia";round++;return;}
            if(elapsed<140)return;
            double z=VsPhysics.worldPos(VsPhysics.loadedShipById(l,survivor)).z;
            check(Math.abs(z-initial)>1,"walking lead "+initial+" -> "+z);
            com.yourname.radaraddon.munitions.AiCombatMass.restoreGroundWear(survivor,.22);
            GroundGuardCasualties.campaignDeath(l,killed);
            ((LivingEntity)row.troops.at(10)).hurt(l.damageSources().genericKill(),1000);
            p.teleportTo(l,-920,y+30,0,-90,22);
            next();return;
        }
        if(stage==4){
            if(row.active() || elapsed<70)return;
            check(row.parked[1]==null && row.parked[0]!=null && row.parked[0].service.loss()>=.20,"parked damaged S50");
            check(row.soldiers(0)==5 && row.soldiers(1)==5,"slot 10 died, others retained");
            check(tails.stream().noneMatch(uuid -> l.getEntity(uuid)!=null),"retired tail=0");
            var copy=CampaignSavedData.load(((net.minecraft.world.level.saveddata.SavedData)data).save(new net.minecraft.nbt.CompoundTag())).patrols.rows[0];
            check(copy.id.equals(id) && copy.bionic && copy.parked[1]==null && copy.soldiers(1)==5
                && copy.roster.replacement(10),"save residual force");
            p.teleportTo(l,-45,y+19,row.z,-90,16);photo="retired";
            next();return;
        }
        if(stage==5){
            if(cars<1 || count<10 || elapsed<115 || !photo.isEmpty())return;
            if(restored!=0){
                CampaignSiegeData.get(l).taken.add(0);
                next();return;
            }
            check(row.tanks[1]==null && cars==1 && count==10 && row.id.equals(id),"re-enter one S50 and ten men");
            roster(row,true);tail(l,row.tanks[0].id);photo="reenter";
            check(com.yourname.radaraddon.munitions.AiCombatMass.groundWear(row.tanks[0].id)>.19,"health restored");
            restored=t;
            return;
        }
        if(stage==6 && elapsed>=130 && cars==2 && count==11 && row.home && photo.isEmpty()){
            check(!row.id.equals(id) && FriendlyArmor.armorSide(l,row.tanks[0].id)==1,"city changes side");
            check(tails.stream().noneMatch(uuid -> l.getEntity(uuid)!=null),"former garrison tail=0");
            survivor=row.tanks[0].id;
            check(GroundIff.ship(l,survivor,row.tanks[1].id)==FRIENDLY,"liberated allies");
            tail(l,survivor);roster(row,false);photo="liberated";
            p.teleportTo(l,56,y+30,row.z,90,12);
            next();return;
        }
        if(stage==7){
            var pos=VsPhysics.worldPos(VsPhysics.loadedShipById(l,survivor));
            if(elapsed<90 || !photo.isEmpty())return;
            // Let both sides spot and shoot naturally. Keep the squad leaders alive through the warning.
            for(int i=0;i<row.strength();i++)if(row.troops.at(i)!=null) protect(row.troops.at(i));
            contacts=new FrontPlatoon(false,475L,new FrontPressure(475),new FrontRoster());
            contacts.update(l.getGameTime(),data.clock,5);
            int az=(int)Math.max(-56,Math.min(40,pos.z+22));
            for(int k=0;k<5;k++){
                BlockPos at=new BlockPos(-54+k%2,y,az+3*k);
                check(contacts.spawn(l,k,at,at,-90,List.of()),"enemy "+k);
                LivingEntity enemy=contacts.at(k);
                protect(enemy);
                enemy.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED).setBaseValue(0);
            }
            check(contacts.at(0).onFront() && GroundIff.entity(l,survivor,contacts.at(0))==HOSTILE,"hostile soldier");
            p.teleportTo(l,-23,y+28,az+62,180,-4);
            next();return;
        }
        if(stage==8){
            contacts.update(l.getGameTime(),data.clock,5);
            String phase=StalkerCore.phase(survivor);
            if(!phase.equals(last)){say("phase "+phase);phases.add(phase);last=phase;}
            var pos=VsPhysics.worldPos(VsPhysics.loadedShipById(l,survivor));
            apex=Math.max(apex,pos.y-y);
            if(elapsed%80==0)say("hull "+pos+" "+StalkerCore.bound(survivor).status());
            if(elapsed%80==10)say("opposing patrol active="+contacts.count()+" sender="+row.troops.at(0)+" pressure="+BionicRadioTest.stress(contacts));
            if(phase.equals("HIGH_LEAP") && pos.y-y>36 && round==3){photo="leap";round++;}
            if(phase.equals("GLIDE_DESCENT") && pos.y-y<24 && round==4){
                p.teleportTo(l,pos.x+24,y+10,pos.z+26,137,11);
                round++;
            }
            if(phase.equals("GLIDE_DESCENT"))stressBefore=BionicRadioTest.stress(contacts);
            if(phase.equals("LAND_IMPACT") && landed==0){landed=t;photo="impact";}
            if(landed!=0 && t==landed+3)say("pressure before="+stressBefore+" after="+BionicRadioTest.stress(contacts));
            for(int k=0;k<5;k++)if(landed!=0 && contacts.at(k)!=null && BionicSignals.shaken(contacts.at(k)))shaken=true;
            if((landed!=0 && t-landed>50 && photo.isEmpty()) || elapsed>730) {
                say("flight apex="+apex+" phases="+phases+" audio="+cues+" stress="+shaken);
                check(phases.containsAll(List.of("SIGNAL_LOCK","HIGH_LEAP","GLIDE_DESCENT","LAND_IMPACT")),"full jump cycle");
                check(shaken,"stress response");
                check(cues.contains("radaraddon:bionic.herder.beacon_ping") && cues.contains("radaraddon:bionic.s50.leap_roar")
                    && cues.contains("radaraddon:bionic.s50.land_impact"),"cue events");
                contacts.close();
                next();
            }
            return;
        }
        if(stage==9){
            var pos=VsPhysics.worldPos(VsPhysics.loadedShipById(l,survivor));
            if(armor==null){
                int x=(int)Math.max(-55,Math.min(55,pos.x));
                int z=pos.z<0 ? 83 : -83;
                armor=GroundTankSpawner.request(l,"n54",new Vec3(x+.5,y-1,z+.5),z>0?180:0);
                if(armor!=null){
                    say("enemy tank at "+x+","+z+" walker="+pos);
                    p.teleportTo(l,x+40,y+26,(pos.z+z)*.5,90,21);
                }
                return;
            }
            if(!GroundTankSpawner.done(armor))return;
            if(!GroundTankSpawner.ok(armor)){check(false,GroundTankSpawner.result(armor));finish();return;}
            long target=GroundTankSpawner.shipId(armor);
            var relation=GroundIff.ship(l,survivor,target);
            hostileArmor|=relation==HOSTILE;
            locked|=BionicGunsTest.locked(l,survivor,target);
            int shots=BionicGunsTest.shots(survivor,target);
            if(elapsed%70==0)say("armor "+relation+" lock="+locked+" shots="+shots);
            if(shots>0 || elapsed>480){
                check(hostileArmor && locked && shots>0,"S50 vs N54 id="+target+" hostile="+hostileArmor+" lock="+locked+" confirmedShots="+shots);
                finish();
            }
        }
    }
}
