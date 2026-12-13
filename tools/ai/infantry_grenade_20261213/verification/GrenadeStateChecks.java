package com.yourname.radaraddon.campaign.soldier;

import java.util.UUID;

/** Behavioral scenarios invoke the actual production inventory/action and squad reservation classes. */
public final class GrenadeStateChecks {
    private static int checks;
    private static void require(boolean ok,String why){checks++;if(!ok)throw new AssertionError(why);}
    private static SoldierGrenadeState armed(){var s=new SoldierGrenadeState();require(s.provision(true),"first provision");return s;}
    public static void main(String[] args) {
        var bare=new SoldierGrenadeState();
        require(!bare.provision(false),"unarmed soldier not provisioned");
        require(!bare.ready(100),"unarmed soldier cannot throw");
        require(!bare.begin(-1),"invalid start time refused");
        var s=armed();
        int expected=s.ammo();
        require(!s.provision(true)&&s.ammo()==expected,"kit cannot refill initialized inventory");
        long now=100;
        for(int shot=0;shot<SoldierGrenadeState.LOADOUT;shot++) {
            require(s.begin(now),"start with ammo and cooldown ready");
            require(!s.begin(now+1),"cannot overlap own actions");
            for(long t=now;t<now+SoldierGrenadePose.RELEASE;t++) {
                require(!s.due(t),"no premature release");
                require(!s.commitRelease(t),"premature callback cannot consume");
                require(!s.finish(t),"windup stays active");
            }
            long release=now+SoldierGrenadePose.RELEASE;
            require(s.due(release),"release tick due");
            require(s.commitRelease(release),"successful spawn commit");
            require(s.ammo()==--expected,"one grenade consumed");
            require(!s.commitRelease(release)&&!s.commitRelease(release+1),"duplicate callbacks cannot consume");
            require(!s.ready(release+1),"recovery blocks starting");
            require(!s.finish(now+SoldierGrenadePose.LENGTH-1),"last recovery tick active");
            require(s.finish(now+SoldierGrenadePose.LENGTH),"action finishes at deadline");
            require(!s.active()&&!s.released(),"finished state clears transient flags");
            require(!s.ready(release+SoldierGrenadeState.PERSONAL_GAP-1),"personal cooldown inclusive before boundary");
            now=release+SoldierGrenadeState.PERSONAL_GAP;
        }
        require(!s.ready(now)&&!s.begin(now),"empty inventory stays empty");
        require(!s.provision(true)&&s.ammo()==0,"cosmetic kit cannot replenish spent grenades");
        var cancelled=armed();
        require(cancelled.begin(500),"cancel scenario starts");
        cancelled.cancel(510);
        require(cancelled.ammo()==SoldierGrenadeState.LOADOUT,"cancel before spawn retains inventory");
        require(!cancelled.active()&&!cancelled.due(518),"cancel cannot release later");
        require(!cancelled.begin(549)&&cancelled.begin(550),"cancel retry interval");
        require(cancelled.finish(550+SoldierGrenadePose.LENGTH),"missed action times out");
        require(cancelled.ammo()==SoldierGrenadeState.LOADOUT,"missed release never costs ammo");
        require(!cancelled.due(900)&&!cancelled.commitRelease(900),"late tick cannot emit or spend");
        var rewind=armed();rewind.begin(1000);
        require(rewind.finish(999)&&!rewind.active(),"clock rewind cancels active action");
        require(rewind.ammo()==SoldierGrenadeState.LOADOUT,"rewind preserves inventory");
        for(int savedAmmo=-4;savedAmmo<=5;savedAmmo++)for(int cooldown:new int[]{-1,0,40,239,240,999}) {
            var load=armed();load.begin(100);
            load.restore(savedAmmo,cooldown,700);
            require(!load.active()&&!load.released(),"load never restores pending action");
            require(load.ammo()==Math.max(-1,Math.min(SoldierGrenadeState.LOADOUT,savedAmmo)),"bounded saved ammo");
            require(load.remainingCooldown(700)==Math.max(0,Math.min(SoldierGrenadeState.PERSONAL_GAP,cooldown)),"bounded saved cooldown");
            if(savedAmmo==0)require(!load.provision(true)&&load.ammo()==0,"saved empty remains empty");
        }
        var beforeRelease=armed();beforeRelease.begin(100);
        var loaded=new SoldierGrenadeState();
        loaded.restore(beforeRelease.ammo(),beforeRelease.remainingCooldown(110),900);
        require(!loaded.due(918)&&loaded.ammo()==beforeRelease.ammo(),"load during windup cannot replay");
        beforeRelease.commitRelease(118);
        loaded.restore(beforeRelease.ammo(),beforeRelease.remainingCooldown(120),900);
        require(loaded.ammo()==SoldierGrenadeState.LOADOUT-1&&!loaded.active(),"load after release retains spent grenade");
        require(!loaded.ready(1137)&&loaded.ready(1138),"remaining cooldown translates to new clock");
        var gate=new SoldierGrenadeGate();UUID a=new UUID(1,1),b=new UUID(2,2);
        require(!gate.reserve(null,100),"anonymous reservation refused");
        require(gate.reserve(a,100)&&gate.owns(a,100),"first owner obtains squad reservation");
        require(!gate.reserve(a,101)&&!gate.reserve(b,101),"one action at a time in squad");
        gate.cancel(b);require(gate.owns(a,102),"other soldier cannot cancel owner");
        require(!gate.released(b,118),"other soldier cannot commit owner");
        require(gate.released(a,118),"owner release commits squad interval");
        for(long t=100;t<100+SoldierGrenadePose.LENGTH;t++)
            require(gate.busy(t),"windup and recovery keep squad busy for smoke exclusion");
        gate.cancel(a);
        require(!gate.busy(132)&&!gate.reserve(b,237),"finished recovery clears busy but retains squad cooldown");
        require(gate.reserve(b,238),"next soldier becomes eligible at interval boundary");
        gate.cancel(b);require(gate.reserve(a,239),"cancel permits another safe candidate");
        require(!gate.busy(239+SoldierGrenadePose.LENGTH+8),"dead or abandoned owner expires");
        require(gate.reserve(b,300),"expired owner cannot block squad permanently");
        require(!gate.owns(b,299),"reservation clock rewind invalidates owner");
        System.out.println("GrenadeStateChecks PASS assertions="+checks);
    }
}
