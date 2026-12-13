package com.yourname.radaraddon.ai.ground.secondary;

import com.yourname.radaraddon.ai.ground.guards.GroundGuardRules;
import com.yourname.radaraddon.ai.ground.ifv.*;
import com.yourname.radaraddon.bread.block.*;
import com.yourname.radaraddon.bread.hardkill.BreadApsBlockEntity;
import com.yourname.radaraddon.contraption.weapon.*;
import com.yourname.radaraddon.rcws.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;

/** Native shot boundaries are explicit facades. Every reload/selection/ownership/guard-budget path is production Java. */
public final class GuardAuxChecks {
    static int assertions;
    static void check(boolean value, String why) { assertions++; if (!value) throw new AssertionError(why); }
    static ServerLevel level() { return SecondaryBehaviorChecks.level(); }
    static boolean fire(ServerLevel level, GroundSecondaryRef ref) {
        return GroundSecondaryGuns.service(level, 42, ref, SecondaryBehaviorChecks.TARGET, Vec3.ZERO, 250,
                level.time, GroundGuardRules.MACHINE_GUN_RELOAD, path -> !GroundIfvTargets.friendly);
    }
    public static void main(String[] args) {
        check(GroundGuardRules.supports("n90m") && GroundGuardRules.supports("z90m") && !GroundGuardRules.supports("t72"), "model scope");
        check(GroundGuardRules.MACHINE_GUN_RELOAD == 160 && GroundGuardRules.CANNON_RELOAD == 110, "requested server tick timing");
        check(!GroundGuardRules.ready(209,100,210,true) && GroundGuardRules.ready(210,100,210,true), "cannon exact 5.5 second boundary");
        check(!GroundGuardRules.ready(90,100,210,true) && !GroundGuardRules.ready(100,110,210,true), "cannon clock rollback fails closed");
        {
            var l=level();var g=SecondaryBehaviorChecks.gun(l,0);g.rounds=0;var ref=SecondaryBehaviorChecks.ref(g);
            check(!fire(l,ref),"empty guard HMG starts cooldown");l.time=259;
            check(!fire(l,ref)&&g.rounds==0,"HMG cannot refill at 7.95 seconds");l.time=260;
            check(fire(l,ref)&&g.rounds==149,"HMG supplies real belt exactly at 8 seconds");
            l.time=263;GroundIfvTargets.friendly=true;
            check(!fire(l,ref)&&g.rounds==149,"guard additional current friendly-path veto");GroundIfvTargets.friendly=false;
            g.rounds=1;check(fire(l,ref)&&g.rounds==0,"last real belt round fires");
            l.time=422;check(!fire(l,ref),"last-shot cooldown not early");
            l.time=423;check(fire(l,ref),"eight seconds counted from accepted last shot, not next service");
        }
        {
            var l=level();var st=new RcwsStationBlockEntity(l,new BlockPos(0,0,0),SecondaryBehaviorChecks.GREEN);l.blocks.put(st.pos,st);
            st.ammo=0;var ref=new GroundSecondaryRef(st,null);check(!fire(l,ref),"green station starts same profile timer");
            l.time=259;check(!fire(l,ref),"green no early refill");l.time=260;
            check(fire(l,ref)&&st.ammo==249,"green native250-round box plus first shot at8seconds");
        }
        {
            var l=level();var g=SecondaryBehaviorChecks.gun(l,0);g.rounds=0;var ref=SecondaryBehaviorChecks.ref(g);fire(l,ref);
            var loaded=SecondaryBehaviorChecks.gun(l,0);loaded.rounds=0;loaded.data.values.putAll(g.data.values);
            l.time=259;check(!fire(l,new GroundSecondaryRef(loaded,null)),"saved timer survives instance replacement");
            l.time=260;check(fire(l,new GroundSecondaryRef(loaded,null)),"restored timer expires without reset");
            loaded.rounds=0;l.time=261;fire(l,new GroundSecondaryRef(loaded,null));l.time=200;
            check(!fire(l,new GroundSecondaryRef(loaded,null)),"rollback starts fresh full guard reload");
            l.time=359;check(!fire(l,new GroundSecondaryRef(loaded,null)),"rollback cannot bypass8seconds");
        }
        {
            var l=level();var core=new BlockEntity(l,new BlockPos(8,0,0),"radaraddon:ground_ai_core");
            var aps=new BreadApsBlockEntity(l,new BlockPos(0,1,0));l.blocks.put(aps.pos,aps);
            var devices=new GroundGuardDevices(42,core);int before=GroundTankAps.calls;
            devices.defend(l,l.time);check(GroundTankAps.calls==before+1&&aps.rounds()==4,"APS powers without offensive target");
            check(devices.apsRemaining()==4,"initial total4");
            for(int remaining=3;remaining>=0;remaining--){aps.ammo--;devices.apsRoundSpent(l,aps);check(devices.apsRemaining()==remaining,"successful native spend persists immediately "+remaining);}
            aps.ammo=4;devices.defend(l,++l.time);check(aps.rounds()==0&&devices.apsRemaining()==0,"repair cannot refill a spent core budget");
            var loaded=new BlockEntity(l,core.pos,"radaraddon:ground_ai_core");loaded.data.values.putAll(core.data.values);aps.ammo=4;
            new GroundGuardDevices(42,loaded).defend(l,++l.time);check(aps.rounds()==0,"save/load keeps sealed exhaustion");
        }
        {
            var l=level();var core=new BlockEntity(l,new BlockPos(8,0,0),"radaraddon:ground_ai_core");
            var a=new BreadApsBlockEntity(l,new BlockPos(0,1,0));var b=new BreadApsBlockEntity(l,new BlockPos(1,1,0));l.blocks.put(a.pos,a);l.blocks.put(b.pos,b);
            var devices=new GroundGuardDevices(42,core);devices.defend(l,l.time);
            check(a.rounds()+b.rounds()==4&&devices.apsRemaining()==4,"multiple launchers share four-round vehicle budget");
            devices.capApsRemaining(2);check(a.rounds()+b.rounds()==2,"campaign cap applies to devices immediately");
            devices.capApsRemaining(4);check(a.rounds()+b.rounds()==2&&devices.apsRemaining()==2,"campaign cannot increase budget");
            var impostor=new BreadApsBlockEntity(l,new BlockPos(99,0,0));devices.apsRoundSpent(l,impostor);
            check(devices.apsRemaining()==2,"foreign launcher cannot debit this vehicle");
        }
        {
            var l=level();var core=new BlockEntity(l,new BlockPos(8,0,0),"radaraddon:ground_ai_core");
            var devices=new GroundGuardDevices(42,core);devices.capApsRemaining(3);devices.defend(l,l.time);
            check(devices.apsRemaining()==3,"temporarily absent devices do not consume budget");
            var aps=new BreadApsBlockEntity(l,new BlockPos(0,1,0));l.blocks.put(aps.pos,aps);l.time+=20;devices.defend(l,l.time);
            check(aps.rounds()==3,"late-registered launcher inherits core cap");
            l.blocks.remove(aps.pos);devices.apsRoundSpent(l,aps);check(devices.apsRemaining()==3,"detached stale launcher cannot spend new state");
        }
        System.out.println("PASS guard auxiliary production paths: "+assertions+" assertions; native engine and shot bodies are explicit facades");
    }
}
