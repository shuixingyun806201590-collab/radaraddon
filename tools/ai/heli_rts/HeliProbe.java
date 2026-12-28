package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.soldier.*;
import com.yourname.radaraddon.radionet.AirSupportOps;
import java.nio.file.*;
import java.util.*;
import net.minecraft.server.level.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Disposable TK-017 integration fixture. Compiled only into check-heli-suite.jar. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class HeliProbe {
    static final UUID unit=UUID.randomUUID();
    static final Vec3 pad=new Vec3(0,146,0);
    static int age,checks,errors,stage,started;
    static long sortie;
    static net.minecraft.world.entity.Mob target;
    static volatile boolean open,clicked,lockShown;
    static volatile int ui;
    static final net.minecraft.core.BlockPos radio=new net.minecraft.core.BlockPos(10,155,-8);
    static volatile double ax,az;
    static void say(String s){RadarAddonMod.LOGGER.info("[HeliProbe] t={} stage={} {}",age,stage,s);}
    static void check(boolean ok,String s){checks++;if(!ok)errors++;say((ok?"PASS ":"FAIL ")+s);}
    static void finish(){
        stage=99;open=true;
        String result="checks="+checks+" errors="+errors;
        say("END "+result);
        try{
            Files.writeString(Path.of("heli.tmp"),result);
            Files.move(Path.of("heli.tmp"),Path.of("heli.done"),StandardCopyOption.ATOMIC_MOVE);
        }catch(Exception e){throw new RuntimeException(e);}
    }
    static void command(ServerLevel l,String command){
        var s=l.getServer();s.getCommands().performPrefixedCommand(s.createCommandSourceStack().withSuppressedOutput(),command);
    }
    static void next(){started=age;stage++;}
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent e){
        if(e.phase!=TickEvent.Phase.END || System.getProperty("tk017.clientId")==null)return;
        if(stage==99){
            // Keep the non-siege target alive through the driver's delayed screenshot.
            if(target!=null && target.isAlive())target.tickCount=0;
            return;
        }
        var s=e.getServer();
        if(s.getPlayerList().getPlayerCount()!=1)return;
        try{run(s.overworld(),s.getPlayerList().getPlayers().get(0));}
        catch(Throwable t){RadarAddonMod.LOGGER.error("[HeliProbe] failure",t);errors++;finish();}
    }
    static void run(ServerLevel l,ServerPlayer player){
        age++;
        if(age==1){
            player.setGameMode(GameType.CREATIVE);player.teleportTo(l,8,155,-8,0,50);
            player.getAbilities().flying=true;player.onUpdateAbilities();
            command(l,"gamerule doMobSpawning false");command(l,"gamerule doDaylightCycle false");
            command(l,"weather clear");l.setDayTime(6000);
            command(l,"forceload add -48 -48 47 287");
        }
        if(age<125)return;
        if(age-started>740){
            check(false,"stage timeout");finish();return;
        }
        if(stage==0){
            if(age%30!=0)return;
            sortie=AirSupportOps.launch(l,player.getUUID(),unit,"rseji-AGM",pad,pad,189);
            if(sortie==0){say("launch deferred");return;}
            check(sortie==AirSupportOps.launch(l,player.getUUID(),unit,"rseji-AGM",pad,pad,189),"idempotent launch");
            check(AirSupportOps.hull(l,UUID.randomUUID(),unit)==0,"owner guard");
            next();return;
        }
        long ship=AirSupportOps.hull(l,player.getUUID(),unit);
        HeliPilot p=HeliDriver.pilot(ship);
        if(p==null || p.body==null || !p.stores.initialized){
            if(age%80==0)say("waiting ship="+ship+" pilot="+(p!=null));
            return;
        }
        ax=p.location().x;az=p.location().z;
        if(target!=null && target.isAlive())target.tickCount=0; // no siege in this test world
        if(age%80==0)say("pos="+p.location()+" target="+(p.target==null?"none":p.target.label())+
                " gun="+p.stores.gun+" laser="+p.stores.rounds(1)+" hold="+p.mission.hold+
                " ready="+p.combat.ready()+" nav="+p.navigation());
        if(stage==1){
            check(p.stores.gun==300 && p.stores.rounds(1)==8,"2x4 actual racks and 300 cannon");
            if(!p.stores.racks.isEmpty()){
                var r=p.stores.racks.get(0);
                for(int n=3;n>=0;n--){
                    p.stores.consume(r);
                    check(r.left==n && r.intact(p.stores.yard,ship),"rack transition "+n+" "+r.state);
                }
                check(p.stores.cost().getOrDefault("radaraddon:laser_guided_missile",0)==4,"physical cost");
                p.stores.reload(ship);check(p.stores.rounds(1)==8,"restore visuals");
                // Use one real VS slot for short, synchronous loadout transitions, then restore its original rack.
                for(String model:List.of("rseji-tv","rseji-kh38","rseji-aa","rseji-rk")){
                    int type=HeliRoster.kind(model);
                    String key=switch(model){
                        case "rseji-tv" -> "radaraddon:spike_nlos";
                        case "rseji-kh38" -> "radaraddon:kh38mt";
                        case "rseji-aa" -> "radaraddon:closemissile_1";
                        default -> "radaraddon:rockets";
                    };
                    var alt=new HeliRack(r.pos,type,r.facing,r.side);
                    var test=new HeliStores();
                    test.yard=p.stores.yard;
                    test.racks.add(alt);
                    boolean ok=alt.capacity>0 && alt.show(test.yard,alt.capacity) && alt.intact(test.yard,ship);
                    for(int n=alt.capacity-1;n>=0 && ok;n--){
                        ok=test.consume(alt) && alt.left==n && alt.intact(test.yard,ship)
                                && test.cost().getOrDefault(key,0)==alt.capacity-n;
                        if(type==HeliPlanner.KIND_TV || type==HeliPlanner.KIND_KH)
                            ok &= test.yard.getExistingBlockEntity(alt.pos) instanceof com.yourname.radaraddon.fleet.FleetLauncherBlockEntity be
                                    && be.ammo()==n;
                    }
                    test.reload(ship);
                    check(ok && alt.left==alt.capacity,model+" real slot, debit and rearm");
                }
                check(r.show(p.stores.yard,r.capacity) && r.intact(p.stores.yard,ship),"fixture restored laser rack");
            }
            p.mission.standby(p.location());
            HeliNet.handle(player,new HeliRequest(HeliRequest.HOLD,new long[]{sortie},0,null,0,0));
            check(p.mission.hold,"hold accepted");
            target=SoldierContent.SOLDIER.create(l);
            target.setNoAi(true);target.setNoGravity(true);target.setInvulnerable(true);
            target.setPos(0,122,231);target.setPersistenceRequired();
            check(l.addFreshEntity(target),"campaign infantry target");
            next();return;
        }
        if(stage==2){
            if(!p.combat.gun.ready)return;
            check(p.stores.gun==300 && p.shotsAgm==0,"no hold fire leakage");
            check(p.target!=null && target.getUUID().equals(p.target.player),"autonomous infantry acquire without zone");
            HeliNet.handle(player,new HeliRequest(HeliRequest.FOCUS,new long[]{sortie},0,target.getUUID(),0,0));
            check(p.mission.focus!=null,"server validates focus");
            next();return;
        }
        if(stage==3){
            if(age-started<5 || !p.combat.gun.ready)return;
            HeliNet.handle(player,new HeliRequest(HeliRequest.FREE,new long[]{sortie},0,null,0,0));
            next();return;
        }
        if(stage==4){
            if(p.stores.gun==300 && age-started<25)return;
            check(age-started<=2 && p.stores.gun<300,"free on lock delay="+(age-started));
            check(p.stores.gun+p.gunRounds==300 && p.shotsAgm==0,"gun only vs infantry");
            next();return;
        }
        if(stage==5){
            // Separate commands by the production server's two-tick rate limit.
            if(age-started<2)return;
            HeliNet.handle(player,new HeliRequest(HeliRequest.HOLD,new long[]{sortie},0,null,0,0));
            check(p.mission.hold,"hold after real gun release");
            p.mission.standby(p.location());
            check(l.setBlockAndUpdate(radio,RadarAddonMod.TACTICAL_RADIO.get().defaultBlockState()),"placed tactical radio");
            open=true;next();return;
        }
        if(stage==6 && ui==1 && p.mission.leg!=null && "前往".equals(p.mission.leg.action())){
            check(p.mission.focus==null && p.mission.hold && Math.abs(p.mission.leg.point().x-20)<2,"map MOVE coordinates");
            ui=2;
        }
        if(stage==6 && ui==3 && !p.mission.hold){check(true,"F release via screen");ui=4;}
        if(stage==6 && ui==5 && p.mission.hold){check(true,"H hold via screen");ui=6;}
        if(stage==6 && clicked && p.mission.focus!=null){
            check(p.mission.hold && target.getUUID().equals(p.mission.focus.player),"RTS network right click on infantry");
            next();return;
        }
        if(stage==7 && age-started>=75 && lockShown){
            check(lockShown,"client shows focus line and ready status");
            check(p.mission.focus!=null && p.mission.hold,"focused pre-aim survives HUD refresh");
            finish();
        }
    }
}
